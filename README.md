# RAVA Android — Production Cellular Gateway for Paired iPhone

RAVA is a native Kotlin + C++ (NDK/Oboe) Android cellular gateway application using the shared cross-platform **RAVA Link v1** protocol (`shared/protocol/rava.proto`) and an optional Cloudflare Workers / Durable Objects / D1 signaling backend.

---

## Honest Implementation & Verification Status

| Component | Source Implementation | Local Execution Status | Commercial Readiness Note |
| :--- | :---: | :---: | :--- |
| **Phase 1: Cellular Audio Feasibility Audit** | Complete (`docs/CELLULAR_AUDIO_FEASIBILITY_REPORT.md`) | Verified against AOSP/iOS docs | Stock unrooted Android **blocks** third-party direct baseband Rx/Tx PCM access. Genuine bidirectional audio requires an authorized USB-C UAC bridge, HFP bridge, or OEM system signature. |
| **Shared Protocol (`RAVA Link v1`)** | Complete (`shared/protocol/`) | **PASS** (`validate_vectors.py`) | Ready for shared Android & iOS codegen from single `rava.proto`. |
| **Security & Pairing (`:core-security`)** | Complete (Keystore ECDSA, X25519, HKDF, SAS, AES-256-GCM) | `NOT_TESTED` (No JDK/SDK in host env) | Ready to compile/test in Android Studio or GitHub Actions CI. |
| **Compatibility Engine (`:core-compatibility`)** | Complete (13 OEMs, 7 chipsets, Ed25519 signed config) | `NOT_TESTED` (No JDK/SDK in host env) | Never infers `FULLY_SUPPORTED` from model name alone. |
| **Audio Engine (`:core-audio` + C++ NDK)** | Complete (`CellularAudioProvider`, Oboe, Jitter Buffer, PLC, Drift Resampler, Opus SDP) | `NOT_TESTED` (No NDK/CMake in host env) | Acoustic speaker-mic loopback is strictly prohibited. |
| **Telecom Call Control (`:core-telecom`)** | Complete (`RavaInCallService`, Dual SIM, Emergency Guard) | `NOT_TESTED` (No JDK/SDK in host env) | Emergency numbers (`110`, `115`, `125`, `112`, `911`) hard-blocked on remote bridge. |
| **Multi-Mode Transports (`:core-transport`)** | Complete (Local Wi-Fi NSD/TCP, BLE GATT MTU, WebRTC/TURN, Auto Router Hysteresis) | `NOT_TESTED` (No JDK/SDK in host env) | BLE-only voice gated off (`BLE_VOICE_BENCHMARK_VERIFIED = false`) until proven on hardware. |
| **SMS & Contacts (`:core-messaging`)** | Complete (Dual-SIM UCS-2 Persian SMS, OTP filter, `+98`/`09` normalizer) | `NOT_TESTED` (No JDK/SDK in host env) | Separate opt-in consent for OTP SMS; lock-screen preview hidden by default. |
| **Persistence (`:core-data`)** | Complete (Room v2 + `MIGRATION_1_2` + DataStore) | `NOT_TESTED` (No JDK/SDK in host env) | `allowBackup="false"` protects local credentials and messages. |
| **App & Persian-First UI (`:app`)** | Complete (Hilt, Foreground Service, Self-Healing, 13 Compose screens, RTL/Dark mode) | `NOT_TESTED` (No JDK/SDK in host env) | Debug APK & Release AAB configured in `app/build.gradle.kts` and `.github/workflows/ci.yml`. |
| **Optional Backend (`backend/`)** | Complete (Cloudflare Workers, SQLite Durable Objects, D1 migrations, Vitest) | `NOT_TESTED` (No Node.js in host env) | Zero cloud storage of raw audio, SMS content, or contacts; external TURN required. |
| **Physical-Device Acceptance Test** | Test Plan Ready (`docs/TEST_PLAN.md`) | **BLOCKED / NOT_TESTED** | Requires physical Android + iPhone + authorized audio bridge hardware. |

---

## Project Structure

- `shared/protocol/` — Single source of truth `rava.proto`, `PROTOCOL.md`, `state-machine.md`, `capabilities.json`, and `test-vectors/`.
- `core-protocol/` — Protobuf-JavaLite build, stream framing, BLE MTU fragmenter, replay/idempotency reliability engine.
- `core-security/` — Android Keystore identity, X25519/HKDF/AES-256-GCM session crypto, 120s QR/SAS pairing.
- `core-compatibility/` — Hardware/SoC/OEM/Telecom detector, Ed25519 signed config verifier, honest classifier.
- `core-audio/` — Modular `CellularAudioProvider` + C++17 NDK Oboe/AAudio + Adaptive Jitter Buffer/PLC/Drift Resampler + WebRTC Opus SDP optimizer.
- `core-telecom/` — `RavaInCallService` (API 34+ `CallEndpoint` & API 30–33 `CallAudioState`), `AuthoritativeCallController`, `DualSimManager`, `EmergencyNumberGuard`.
- `core-transport/` — `LocalWifiTransport`, `BleGattTransport`, `InternetWebRtcTransport`, `AutomaticTransportRouter` (hysteresis + make-before-break).
- `core-messaging/` — `SmsGatewayManager`, `SensitiveOtpFilter`, `ContactsSyncManager`, `IranianPhoneNormalizer`.
- `core-data/` — Room v2 database, `MIGRATION_1_2`, and `RavaPreferencesStore`.
- `app/` — Hilt DI, platform-compliant `RavaGatewayService`, self-healing `RavaGatewayCoordinator`, SMS/Boot receivers, and 13-screen Persian-first Material 3 Compose UI (`#0070FF`).
- `backend/` — Optional Cloudflare Workers + SQLite `SignalingSessionDO` + D1 migrations + Vitest tests.
- `docs/` — Feasibility report, compatibility matrix, security & privacy, Persian installation manual, troubleshooting, benchmarks, test plan, and reproducible build instructions.
- `.github/workflows/ci.yml` — Automated protocol validation, Android NDK/APK/AAB build & tests, and backend typecheck/tests.
