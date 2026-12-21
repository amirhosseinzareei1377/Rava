# RAVA Android — Device Compatibility Report & Matrix

**Honesty Policy:** No passing physical-device test result is fabricated in this report. Statuses strictly separate:
- `PASS` — Verified on physical device
- `FAIL` — Tested and failed
- `BLOCKED` — Blocked by OS platform security boundary (documented exact cause)
- `NOT_TESTED` — Not yet executed on physical hardware
- `SIMULATED_ONLY` — Verified via JVM/unit tests only

---

## 1. Compatibility Classifications

| Classification | Meaning |
| :--- | :--- |
| `FULLY_SUPPORTED` | Verified bidirectional cellular audio via an authorized `CellularAudioProvider` (USB-C UAC bridge, HFP bridge, or OEM-signed privileged telephony HAL) + `ROLE_DIALER`. |
| `CALL_CONTROL_ONLY` | Incoming/outgoing call signaling, answer/reject/hold/resume/mute/DTMF, dual-SIM, and SMS work; stock OS blocks direct cellular Rx/Tx PCM capture/injection without an authorized bridge. |
| `MESSAGING_ONLY` | Authorized SMS synchronization active without default dialer role or audio bridge. |
| `AUDIO_UNAVAILABLE` | No authorized cellular audio path available on the current runtime configuration. |
| `REQUIRES_SETUP` | Authorized hardware/role detected or pending explicit user setup. |
| `UNTESTED` | Live capability probe not yet executed on hardware. |
| `UNSUPPORTED` | Below Android 11 (API 30) or missing telephony hardware. |

---

## 2. Manufacturer & Chipset Compatibility Matrix

| Manufacturer / Brand | Target Chipset Families | Android 11–16 Call Control (`InCallService`) | Stock Direct Cellular Audio (No Bridge, No Root) | Authorized USB-C UAC / HFP Bridge Audio | Background Battery Restriction Risk | Current Lab Verification Status |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: |
| **Samsung Galaxy** | Snapdragon / Exynos | Supported | `BLOCKED` (OS `CAPTURE_AUDIO_OUTPUT` / `MODIFY_AUDIO_ROUTING`) | Supported (Hardware Bridge) | High (One UI Deep Sleep) | `NOT_TESTED` |
| **Xiaomi** | Snapdragon / Dimensity | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | Very High (HyperOS/MIUI Autostart) | `NOT_TESTED` |
| **Redmi** | Snapdragon / Dimensity / Helio | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | Very High (HyperOS/MIUI) | `NOT_TESTED` |
| **POCO** | Snapdragon / Dimensity / Helio | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | Very High (HyperOS/MIUI) | `NOT_TESTED` |
| **Google Pixel** | Google Tensor / Snapdragon | Supported | `BLOCKED` (Strict AOSP AudioPolicy) | Supported (Clean `CallEndpoint`) | Low | `NOT_TESTED` |
| **OnePlus** | Snapdragon / Dimensity | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | High (OxygenOS) | `NOT_TESTED` |
| **Motorola** | Snapdragon / Dimensity / Unisoc | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | Low | `NOT_TESTED` |
| **Honor** | Snapdragon / Dimensity / Kirin | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | Very High (MagicOS App Launch) | `NOT_TESTED` |
| **Oppo** | Snapdragon / Dimensity / Helio | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | High (ColorOS) | `NOT_TESTED` |
| **Vivo** | Snapdragon / Dimensity / Helio | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | High (FuntouchOS / OriginOS) | `NOT_TESTED` |
| **Realme** | Snapdragon / Dimensity / Unisoc | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | High (Realme UI) | `NOT_TESTED` |
| **Nothing** | Snapdragon / Dimensity | Supported | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | Low | `NOT_TESTED` |
| **Huawei** | HiSilicon Kirin / Snapdragon | Supported (EMUI Android layer) | `BLOCKED` (OS telephony HAL isolation) | Supported (Hardware Bridge) | Very High (EMUI; GMS-free local mode) | `NOT_TESTED` |

---

## 3. Signed Configuration Update Model
- Device-specific OEM battery guidance and verified bridge metadata can be updated via Ed25519-signed declarative JSON envelopes (`SignedConfigVerifier.kt`).
- RAVA **never** infers `FULLY_SUPPORTED` from `Build.MODEL` alone and **never** downloads or executes remote code.
