export function generateSecureToken(byteLength = 32): string {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  return toBase64Url(bytes);
}

export function toBase64Url(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

/**
 * Constant-time equality using HMAC-SHA256 digest comparison (Web Crypto).
 */
export async function constantTimeEqual(a: string, b: string): Promise<boolean> {
  const enc = new TextEncoder();
  const keyBytes = new Uint8Array(32);
  crypto.getRandomValues(keyBytes);
  const key = await crypto.subtle.importKey(
    "raw",
    keyBytes,
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const [sigA, sigB] = await Promise.all([
    crypto.subtle.sign("HMAC", key, enc.encode(a)),
    crypto.subtle.sign("HMAC", key, enc.encode(b)),
  ]);
  const arrA = new Uint8Array(sigA);
  const arrB = new Uint8Array(sigB);
  let diff = 0;
  for (let i = 0; i < arrA.length; i++) {
    diff |= arrA[i] ^ arrB[i];
  }
  return diff === 0;
}

/**
 * Privacy guard ensuring diagnostic submissions never accidentally include
 * SMS bodies, contacts, raw audio, or auth tokens.
 */
const FORBIDDEN_DIAGNOSTIC_KEYS = new Set([
  "sms", "body", "message", "contact", "contacts", "phone", "number",
  "audio", "pcm", "opus", "otp", "token", "secret", "password", "private_key",
]);

export function sanitizePrivacyDiagnosticPayload(payload: Record<string, unknown>): boolean {
  for (const key of Object.keys(payload)) {
    const lower = key.toLowerCase();
    for (const forbidden of FORBIDDEN_DIAGNOSTIC_KEYS) {
      if (lower.includes(forbidden)) return false;
    }
  }
  return true;
}
