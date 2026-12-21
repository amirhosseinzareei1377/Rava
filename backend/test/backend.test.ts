import { describe, expect, it } from "vitest";
import { constantTimeEqual, generateSecureToken, sanitizePrivacyDiagnosticPayload } from "../src/crypto";

describe("RAVA Backend Security & Privacy Controls", () => {
  it("generates cryptographically random base64url tokens", () => {
    const a = generateSecureToken(24);
    const b = generateSecureToken(24);
    expect(a).not.toEqual(b);
    expect(a.length).toBeGreaterThanOrEqual(32);
  });

  it("performs constant-time equality verification", async () => {
    expect(await constantTimeEqual("rava-secret-1", "rava-secret-1")).toBe(true);
    expect(await constantTimeEqual("rava-secret-1", "rava-secret-2")).toBe(false);
  });

  it("rejects diagnostic payloads containing SMS, audio, contacts, or OTP fields", () => {
    expect(
      sanitizePrivacyDiagnosticPayload({
        manufacturer: "Samsung",
        androidSdk: 34,
        compatibilityClass: "CALL_CONTROL_ONLY",
        rttMs: 22,
      }),
    ).toBe(true);

    expect(
      sanitizePrivacyDiagnosticPayload({
        manufacturer: "Samsung",
        smsBody: "OTP 123456",
      }),
    ).toBe(false);

    expect(
      sanitizePrivacyDiagnosticPayload({
        rawAudioPcm: "AAAA",
      }),
    ).toBe(false);
  });
});
