# RAVA Android — Security & Privacy Architecture

## 1. Core Security Guarantees
- **Hardware-Backed Device Identity:** Long-term ECDSA P-256 identity keys are generated inside `AndroidKeyStore` (`KeystoreIdentityManager.kt`) and never exported.
- **Short-Lived Authenticated Pairing:** QR pairing sessions expire after `120 seconds` (`PairingSessionManager.kt`), exchange ephemeral X25519 keys, derive directional AES-256-GCM keys via HKDF-SHA256, and enforce human verification of a 6-digit Short Authentication String (SAS).
- **Independent of Android Debugging:** RAVA pairing never relies on Developer Options, Wireless Debugging, or ADB authorization.
- **Replay Protection & Idempotency:** Every RAVA Link v1 session enforces a 64-packet sliding replay window over strictly increasing `sequence_number` and deduplicates commands by UUIDv4 `message_id`.
- **Instant Revocation:** Unpairing wipes peer keys locally, broadcasts `UNPAIR`, and terminates active sessions immediately.
- **Zero Hardcoded Secrets:** Release signing credentials, APNs keys, and TURN tokens are injected strictly through CI/Wrangler secrets and never committed to source control.
- **No Remote Code Execution:** Compatibility updates are strictly Ed25519-signed declarative JSON data.

## 2. Privacy Guarantees
- **Local-First Operation:** Local Wi-Fi (Mode A) and BLE GATT (Mode B) operate directly between Android and iPhone with zero cloud dependency after pairing.
- **Zero Cloud Audio / SMS / Contacts Storage:** The optional Cloudflare Workers/D1 backend handles only opaque signaling relay, short-lived pairing coordination, APNs wakeups, signed compatibility JSON, and scrubbed technical diagnostics. It **never** stores raw call audio, SMS message bodies, or contact lists.
- **Sensitive Verification / OTP Controls:**
  - Separate opt-in consent is required before forwarding detected banking/OTP SMS (`SensitiveOtpFilter.kt`).
  - Verification codes are hidden from lock-screen previews by default.
  - Authentication codes are never extracted or sent to third-party services or analytics.
- **Android Cloud Backup Disabled:** `android:allowBackup="false"` and `data_extraction_rules.xml` exclude local databases and preferences from cloud backup.
- **Emergency Call Safety:** Emergency numbers (`TelephonyManager.isEmergencyNumber` plus Iranian `110`, `115`, `125`, `112` and international `911`) are hard-blocked on the remote bridge and directed exclusively to the native Android emergency dialer.
