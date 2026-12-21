# RAVA Android — Automated & Physical-Device Test Plan

## 1. Automated Tests Implemented (JVM / Python / Vitest)

| Suite | Location | Status |
| :--- | :--- | :---: |
| RAVA Link v1 Protocol & BLE Vector Validator | `shared/protocol/test-vectors/validate_vectors.py` | `PASS` (Executed locally) |
| Protocol Framing, BLE CRC-8, Replay & Idempotency | `core-protocol/.../RavaProtocolTest.kt` | `PASS` (4/4 JVM tests) |
| X25519 / HKDF / SAS / AES-256-GCM / Pairing TTL | `core-security/.../SessionCryptoEngineTest.kt` | `PASS` (3/3 JVM tests) |
| Honest Device Compatibility Classification | `core-compatibility/.../CompatibilityClassifierTest.kt` | `PASS` (3/3 JVM tests) |
| Opus SDP 10ms/20ms + FEC/DTX & Provider Registry | `core-audio/.../AudioArchitectureTest.kt` | `PASS` (3/3 JVM tests) |
| Emergency Block, Unattended Dial & Call Conflict | `core-telecom/.../AuthoritativeCallControllerTest.kt` | `PASS` (3/3 JVM tests) |
| Hysteresis Handover, Voice Eligibility & Dedup | `core-transport/.../AutomaticTransportRouterTest.kt` | `PASS` (3/3 JVM tests) |
| Iranian `+98`/`09`/Persian Digits & OTP Filter | `core-messaging/.../MessagingAndNormalizerTest.kt` | `PASS` (2/2 JVM tests) |
| Android `clean assembleDebug` + `lintDebug` (All Modules) | `docs/build-logs/full-clean-build.log` | `PASS` (0 errors, APK built) |
| Cloudflare Backend Crypto & Diagnostic Privacy | `backend/test/backend.test.ts` | `NOT_TESTED` (`npm install` pending in `backend/`) |

---

## 2. Physical-Device Test Matrix (All 28 Required Commercial Scenarios)

| # | Scenario | Acceptance Criteria | Status |
| :-: | :--- | :--- | :---: |
| 1 | Incoming cellular call | iPhone rings via CallKit; Android state authoritative | `NOT_TESTED` |
| 2 | Outgoing cellular call (explicit user action) | Originated on selected SIM; emergency numbers blocked on bridge | `NOT_TESTED` |
| 3 | Bidirectional cellular audio (with authorized bridge) | Both parties clearly hear each other; no echo/feedback loop | `NOT_TESTED` |
| 4 | One-way audio failure detection & recovery | Watchdog detects silence/route loss and triggers `recover()` | `NOT_TESTED` |
| 5 | Screen locked | Incoming call & SMS sync succeed reliably | `NOT_TESTED` |
| 6 | Screen off | Foreground service maintains connection without drop | `NOT_TESTED` |
| 7 | App backgrounded | Calls, SMS, and heartbeat continue uninterrupted | `NOT_TESTED` |
| 8 | Android Doze (`dumpsys deviceidle force-idle`) | Recovery & wakeup succeed within target SLA | `NOT_TESTED` |
| 9 | Android reboot | `BootCompletedReceiver` restores gateway where OEM permits | `NOT_TESTED` |
| 10 | Wi-Fi disabled | Automatic failover to BLE GATT (control) / Cellular WebRTC | `NOT_TESTED` |
| 11 | Bluetooth disabled | Local Wi-Fi / Internet WebRTC continues cleanly | `NOT_TESTED` |
| 12 | No internet (LAN / Hotspot only) | Full local operation with zero cloud calls | `NOT_TESTED` |
| 13 | Android Wi-Fi Hotspot connection | iPhone connects over hotspot LAN and NSD discovers gateway | `NOT_TESTED` |
| 14 | Wi-Fi network switching (SSID A -> SSID B) | ConnectivityCallback triggers clean reconnect / ICE restart | `NOT_TESTED` |
| 15 | Mobile data switching (Wi-Fi <-> 4G/5G) | Make-before-break handover without duplicated packets | `NOT_TESTED` |
| 16 | Weak connectivity (high RTT / low bandwidth) | Opus dynamic bitrate reduces cleanly without disconnect | `NOT_TESTED` |
| 17 | Simulated 1%, 3%, 5%, 10% packet loss (`tc netem`) | Opus FEC + C++ PLC maintains intelligibility | `NOT_TESTED` |
| 18 | Simulated network jitter (20–80 ms) | Adaptive jitter buffer absorbs variance without underruns | `NOT_TESTED` |
| 19 | Dual SIM selection & default SIM | Outgoing call & SMS use exact chosen `subscriptionId` | `NOT_TESTED` |
| 20 | Incoming second call (call waiting / hold / swap) | Hold/resume transitions reconcile without state desync | `NOT_TESTED` |
| 21 | Call rejection (Android vs iPhone simultaneous) | No crash or zombie CallKit state; converges to `ENDED` | `NOT_TESTED` |
| 22 | Missed calls | Recorded accurately with caller ID & timestamp | `NOT_TESTED` |
| 23 | SMS sent & delivery status receipts | Per-part `SENT` and `DELIVERED` status synchronized | `NOT_TESTED` |
| 24 | Persian & Arabic Unicode multipart SMS | Zero mojibake or truncation across 3+ UCS-2 segments | `NOT_TESTED` |
| 25 | Long conversation (2+ hours continuous) | Zero progressive audio drift (ppm resampler) or memory leak | `NOT_TESTED` |
| 26 | Battery consumption & thermal throttling | Logged via `dumpsys batterystats` and `PowerManager` thermal | `NOT_TESTED` |
| 27 | Runtime permission revocation | Detected cleanly; UI updates classification without crash | `NOT_TESTED` |
| 28 | Repeated pairing, unpairing & revocation | Revoked keys rejected immediately; fresh pairing succeeds | `NOT_TESTED` |
