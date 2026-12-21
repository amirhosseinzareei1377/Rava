import { DurableObject } from "cloudflare:workers";

export interface Env {
  SIGNALING_DO: DurableObjectNamespace<SignalingSessionDO>;
  DB: D1Database;
  APNS_ENVIRONMENT: string;
  APNS_BUNDLE_ID: string;
  TURN_PROVIDER_ENDPOINT: string;
  // Configured via `wrangler secret put`, NEVER hardcoded:
  APNS_PRIVATE_KEY_P8?: string;
  APNS_KEY_ID?: string;
  APNS_TEAM_ID?: string;
  TURN_API_TOKEN?: string;
  TURN_KEY_ID?: string;
  ADMIN_API_TOKEN?: string;
}

/**
 * Per-pairing-session Durable Object coordinating WebRTC SDP/ICE signaling
 * and presence between one Android gateway and its paired iPhone.
 * Uses SQLite storage + WebSocket Hibernation API; never persists audio or SMS.
 */
export class SignalingSessionDO extends DurableObject<Env> {
  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    ctx.blockConcurrencyWhile(async () => {
      this.ctx.storage.sql.exec(`
        CREATE TABLE IF NOT EXISTS session_meta (
          key TEXT PRIMARY KEY,
          value TEXT NOT NULL
        )
      `);
    });
  }

  override async fetch(request: Request): Promise<Response> {
    if (request.headers.get("Upgrade") !== "websocket") {
      return Response.json({ error: "Expected WebSocket upgrade" }, { status: 426 });
    }

    const url = new URL(request.url);
    const role = url.searchParams.get("role") === "ios" ? "ios" : "android";

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);

    // Hibernatable WebSocket tagged with device role
    this.ctx.acceptWebSocket(server, [role]);
    await this.ctx.storage.setAlarm(Date.now() + 15 * 60_000);

    return new Response(null, { status: 101, webSocket: client });
  }

  override async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
    // Enforce 64 KiB max control/signaling frame limit
    const size = typeof message === "string" ? message.length : message.byteLength;
    if (size > 65_536) {
      ws.close(1009, "Frame exceeds 64 KiB RAVA Link v1 limit");
      return;
    }

    // Relay opaque encrypted RAVA Link v1 / WebRTC signaling frame to peer role only
    const senderTags = this.ctx.getTags(ws);
    const targetRole = senderTags.includes("android") ? "ios" : "android";
    const peers = this.ctx.getWebSockets(targetRole);
    for (const peer of peers) {
      try {
        peer.send(message);
      } catch {
        peer.close(1011, "Relay send error");
      }
    }
  }

  override async webSocketClose(ws: WebSocket, code: number, reason: string): Promise<void> {
    ws.close(code, reason);
  }

  override async alarm(): Promise<void> {
    const active = this.ctx.getWebSockets();
    if (active.length === 0) {
      this.ctx.storage.sql.exec("DELETE FROM session_meta");
    } else {
      await this.ctx.storage.setAlarm(Date.now() + 15 * 60_000);
    }
  }
}
