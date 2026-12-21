import { generateSecureToken, sanitizePrivacyDiagnosticPayload } from "./crypto";
import { Env, SignalingSessionDO } from "./signaling-do";

export { SignalingSessionDO };

interface RateEntry {
  count: number;
  windowStartMs: number;
}

function logEvent(level: "info" | "warn" | "error", event: string, fields: Record<string, unknown> = {}): void {
  console.log(JSON.stringify({ ts: new Date().toISOString(), level, event, ...fields }));
}

export default {
  async fetch(request: Request, env: Env, _ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url);
    const path = url.pathname;
    const method = request.method;

    try {
      if (path === "/health" && method === "GET") {
        return Response.json({ ok: true, service: "rava-signaling-backend", protocol: "rava-link-v1" });
      }

      // 1. Device Registration (Anonymous UUID + Public Identity Key only)
      if (path === "/v1/devices/register" && method === "POST") {
        const body = (await request.json()) as {
          deviceId?: string;
          platform?: string;
          identityPublicKeyB64?: string;
          apnsVoipToken?: string;
          appVersion?: string;
        };
        if (!body.deviceId || !body.identityPublicKeyB64 || (body.platform !== "android" && body.platform !== "ios")) {
          return Response.json({ error: "Invalid device registration payload" }, { status: 400 });
        }
        const now = Date.now();
        await env.DB.prepare(
          `INSERT INTO devices (device_id, platform, identity_public_key_b64, apns_voip_token, app_version, created_at_ms, last_seen_ms, revoked)
           VALUES (?, ?, ?, ?, ?, ?, ?, 0)
           ON CONFLICT(device_id) DO UPDATE SET
             identity_public_key_b64 = excluded.identity_public_key_b64,
             apns_voip_token = excluded.apns_voip_token,
             app_version = excluded.app_version,
             last_seen_ms = excluded.last_seen_ms`,
        )
          .bind(body.deviceId, body.platform, body.identityPublicKeyB64, body.apnsVoipToken ?? null, body.appVersion ?? "1.0.0", now, now)
          .run();
        logEvent("info", "device_registered", { platform: body.platform });
        return Response.json({ registered: true, deviceId: body.deviceId });
      }

      // 2. Short-Lived Pairing Coordination (TTL <= 120s)
      if (path === "/v1/pairing/sessions" && method === "POST") {
        const body = (await request.json()) as { gatewayDeviceId?: string; ephemeralPublicKeyB64?: string };
        if (!body.gatewayDeviceId || !body.ephemeralPublicKeyB64) {
          return Response.json({ error: "Missing pairing session fields" }, { status: 400 });
        }
        const now = Date.now();
        const expiresAtMs = now + 120_000;
        const tokenId = generateSecureToken(24);
        await env.DB.prepare(
          `INSERT INTO pairing_sessions (pairing_token_id, gateway_device_id, ephemeral_public_key_b64, expires_at_ms, consumed, created_at_ms)
           VALUES (?, ?, ?, ?, 0, ?)`,
        )
          .bind(tokenId, body.gatewayDeviceId, body.ephemeralPublicKeyB64, expiresAtMs, now)
          .run();
        return Response.json({ pairingTokenId: tokenId, expiresAtMs });
      }

      // 3. WebSocket Signaling Upgrade -> Per-Session Durable Object
      if (path.startsWith("/v1/signaling/")) {
        const sessionId = path.replace("/v1/signaling/", "").trim();
        if (sessionId.length < 8 || sessionId.length > 128) {
          return Response.json({ error: "Invalid sessionId" }, { status: 400 });
        }
        const stub = env.SIGNALING_DO.getByName(sessionId);
        return stub.fetch(request);
      }

      // 4. Signed Compatibility Config Distribution (Data-only, Ed25519 signed, NO remote code)
      if (path === "/v1/compatibility/config" && method === "GET") {
        const row = await env.DB.prepare(
          `SELECT config_version, published_at_utc, payload_json, ed25519_signature_b64
           FROM compatibility_configs WHERE is_active = 1 LIMIT 1`,
        ).first();
        if (!row) {
          return Response.json({ error: "No active signed config published" }, { status: 404 });
        }
        return Response.json(row, { headers: { "Cache-Control": "public, max-age=300" } });
      }

      // 5. External Standards-Compliant TURN Credential Minting
      // Cloudflare Workers do NOT act as a UDP/TCP TURN media relay; delegate to dedicated TURN service.
      if (path === "/v1/turn/credentials" && method === "POST") {
        if (!env.TURN_API_TOKEN || !env.TURN_KEY_ID) {
          return Response.json(
            {
              error: "TURN_NOT_CONFIGURED",
              message: "Configure an external standards-compliant TURN service (e.g., Cloudflare Calls TURN or coturn) via Wrangler secrets.",
            },
            { status: 503 },
          );
        }
        const turnResp = await fetch(`${env.TURN_PROVIDER_ENDPOINT}/${env.TURN_KEY_ID}/credentials/generate-ice-servers`, {
          method: "POST",
          headers: {
            Authorization: `Bearer ${env.TURN_API_TOKEN}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ ttl: 3600 }),
        });
        if (!turnResp.ok) {
          logEvent("error", "turn_mint_failed", { status: turnResp.status });
          return Response.json({ error: "Failed to mint TURN credentials" }, { status: 502 });
        }
        return new Response(turnResp.body, {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }

      // 6. Privacy-Preserving Diagnostics Ingestion (Zero PII / Zero Audio / Zero SMS)
      if (path === "/v1/diagnostics" && method === "POST") {
        const body = (await request.json()) as Record<string, unknown>;
        if (!sanitizePrivacyDiagnosticPayload(body)) {
          logEvent("warn", "diagnostic_privacy_rejected");
          return Response.json({ error: "Diagnostic payload rejected by privacy filter" }, { status: 400 });
        }
        await env.DB.prepare(
          `INSERT INTO privacy_diagnostics (received_at_ms, manufacturer, model_hash, android_sdk, compatibility_class, active_transport, packet_loss_pct, jitter_ms, rtt_ms)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        )
          .bind(
            Date.now(),
            String(body.manufacturer ?? "unknown").slice(0, 64),
            String(body.modelHash ?? "unknown").slice(0, 64),
            Number(body.androidSdk ?? 0),
            String(body.compatibilityClass ?? "UNTESTED").slice(0, 32),
            String(body.activeTransport ?? "UNKNOWN").slice(0, 32),
            Number(body.packetLossPct ?? 0),
            Number(body.jitterMs ?? 0),
            Number(body.rttMs ?? 0),
          )
          .run();
        return Response.json({ accepted: true });
      }

      return Response.json({ error: "Not Found" }, { status: 404 });
    } catch (err) {
      logEvent("error", "unhandled_worker_error", { message: err instanceof Error ? err.message : String(err) });
      return Response.json({ error: "Internal Server Error" }, { status: 500 });
    }
  },
} satisfies ExportedHandler<Env>;
