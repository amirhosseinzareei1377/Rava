# RAVA Android — Troubleshooting Guide

## 1. Device Shows `CALL_CONTROL_ONLY` or `AUDIO_UNAVAILABLE`
- **Cause:** Stock unrooted Android 11–16 prohibits third-party apps from accessing cellular modem Rx/Tx PCM (`CAPTURE_AUDIO_OUTPUT` / `MODIFY_AUDIO_ROUTING` / `CALL_AUDIO_INTERCEPTION`).
- **Resolution:**
  - Attach an authorized **USB-C UAC companion audio bridge** or pair a verified **RAVA Bluetooth HFP bridge**, then tap **Reset Audio** in Diagnostics.
  - RAVA intentionally refuses acoustic speakerphone-to-microphone loopback to prevent echo, noise, and privacy leaks.

## 2. Connection Drops When Screen Turns Off (Doze / OEM Killing)
- Verify RAVA's persistent foreground notification is visible.
- Exempt RAVA from Android Battery Optimization in **Permissions**.
- Apply the brand-specific instructions in [INSTALLATION_MANUAL_FA.md](./INSTALLATION_MANUAL_FA.md) for Samsung, Xiaomi/Redmi/POCO, Honor/Huawei, Oppo/OnePlus/Realme, or Vivo.

## 3. Local Wi-Fi Discovery Fails
- Confirm both Android and iPhone are on the same Wi-Fi LAN or Android Wi-Fi Hotspot without AP Client Isolation enabled.
- Tap **Reconnect** in the Diagnostics screen to re-register the NSD service (`_rava-link._tcp.`).

## 4. Internet WebRTC Fails Behind Strict Carrier NAT
- Ensure a standards-compliant external TURN server is configured in the optional backend (`TURN_API_TOKEN` & `TURN_KEY_ID` via Wrangler secrets).
- Ordinary Cloudflare Workers cannot act as a UDP/TCP TURN relay.

## 5. SMS OTP Messages Not Appearing on iPhone
- By design, sensitive verification / banking OTP messages are held locally until you explicitly enable **Forward Sensitive OTP SMS** in **Settings > Privacy**.
