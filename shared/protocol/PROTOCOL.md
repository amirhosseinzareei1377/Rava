# RAVA Link v1 — Cross-Platform Protocol Specification

**Protocol Version:** `1` (`RAVA Link v1`)  
**Schema Source of Truth:** [rava.proto](./rava.proto)  
**Platforms:** Native Android Gateway (Kotlin + Protobuf-JavaLite) & Native iOS Companion (Swift + SwiftProtobuf)

Both Android and iOS **MUST** compile directly from `/shared/protocol/rava.proto`. Creating a separate or divergent iOS schema is strictly forbidden.

---

## 1. Envelope & Framing

Every control message is serialized as a `rava.link.v1.RavaEnvelope` Protocol Buffers message containing:
- `protocol_version`: `1` (unsigned 32-bit integer)
- `message_id`: UUIDv4 string uniquely identifying the logical operation (used for idempotency & duplicate detection)
- `session_id`: Active authenticated session UUID (empty only during `HELLO` / `PAIR_REQUEST`)
- `device_id`: Stable anonymous device UUID
- `sequence_number`: Strictly increasing 64-bit unsigned counter per sender per session (replay protection)
- `timestamp`: UTC epoch milliseconds
- `message_type`: Explicit `MessageType` enum discriminator
- `correlation_id`: Matches the originating `message_id` for acknowledgments, responses, and `ERROR` messages
- `payload`: Matching `oneof` field

### 1.1 Stream Framing (Local Wi-Fi TLS 1.3 & WebSocket/DataChannel)
Each protobuf envelope is framed with a 4-byte big-endian unsigned length prefix followed by the raw protobuf bytes:

```
+---------------------------+----------------------------------------+
| uint32_be payload_length  | RavaEnvelope protobuf bytes (N bytes)  |
+---------------------------+----------------------------------------+
```

- Maximum single control frame size: `65,536` bytes (`64 KiB`). Frames larger than `64 KiB` MUST be rejected with `ERR_INVALID_PAYLOAD`.
- Contact sync batches paginate via `ContactSyncPayload.sync_cursor` and `has_more` so every message stays comfortably below `32 KiB`.

### 1.2 BLE GATT Fragmentation & Reassembly Framing (CoreBluetooth Compatible)
BLE GATT characteristics operate over negotiated ATT MTU (`23` to `517` bytes, effective payload `ATT_MTU - 3`). RAVA applies a deterministic 6-byte fragment header over every BLE GATT characteristic write/notify:

```
Byte 0:     Flags (bit 0 = FIRST_FRAG, bit 1 = LAST_FRAG, bits 2..7 = reserved 0)
Byte 1..2:  uint16_be transfer_id  (per-link monotonic transfer counter)
Byte 3:     uint8     fragment_index (0..255)
Byte 4:     uint8     fragment_count (1..255)
Byte 5:     uint8     crc8_ccitt     (CRC-8 over fragment payload bytes)
Byte 6..N:  Fragment payload slice   (max size = negotiated_mtu - 3 - 6)
```

- **GATT Service UUID:** `7A200001-6B4C-4D5A-9F83-2A6E1C0D91B0`
- **RX Control Characteristic (Write Without Response / Write):** `7A200002-6B4C-4D5A-9F83-2A6E1C0D91B0`
- **TX Control Characteristic (Notify / Indicate):** `7A200003-6B4C-4D5A-9F83-2A6E1C0D91B0`
- **Capabilities Characteristic (Read):** `7A200004-6B4C-4D5A-9F83-2A6E1C0D91B0`
- Reassembly timeout: `5,000 ms`. Incomplete transfers are purged and reported via `ERROR(ERR_INVALID_PAYLOAD)`.

---

## 2. Version Negotiation

1. Initiator sends `HELLO` with `min_supported_version = 1`, `max_supported_version = 1`, ephemeral X25519 public key, and 32-byte nonce.
2. Responder computes `negotiated = min(local_max, remote_max)`. If `negotiated < max(local_min, remote_min)`, responder replies with `ERROR(ERR_UNSUPPORTED_PROTOCOL_VERSION)` and closes the transport.
3. Unknown protobuf fields in future `1.x` minor extensions MUST be ignored safely (standard proto3 forward compatibility).

---

## 3. Reliability, Idempotency & Replay Protection

1. **Idempotency:** Every mutating command (`CALL_OUTGOING_REQUEST`, `CALL_ANSWER`, `CALL_REJECT`, `CALL_END`, `CALL_HOLD`, `CALL_RESUME`, `CALL_MUTE`, `CALL_DTMF`, `SIM_SELECT`, `SMS_SEND`, `UNPAIR`) is deduplicated by `message_id` in an LRU cache of the last `1,024` processed IDs (`TTL = 10 minutes`). Re-receiving a processed `message_id` re-emits the cached response/state without re-executing the cellular action.
2. **Explicit Acknowledgments & Timeouts:**
   - Control commands expect a correlated response (`CALL_STATE`, `SMS_STATUS`, `HEARTBEAT_ACK`, `HELLO_ACK`, `PAIR_CONFIRM`, or `ERROR`) within `4,000 ms` (`10,000 ms` over BLE/high-latency cellular).
   - Call actions retry at most twice with exponential backoff (`500 ms`, `1,500 ms`) preserving the **exact same `message_id`** while advancing `sequence_number` only if re-transmitted on a new transport frame.
3. **Replay Protection:** Receivers maintain a 64-packet sliding replay window over `sequence_number` per authenticated `session_id`. Any `sequence_number` below the window floor or already marked received triggers `ERROR(ERR_REPLAY_DETECTED)` and is dropped.
4. **Reconciliation After Reconnect:** Immediately after establishing or recovering any transport, the Android gateway pushes an authoritative `STATE_SYNC` containing all active calls, SIM list, capabilities, and device status. The iPhone reconciles its CallKit and UI state strictly to `STATE_SYNC.state_revision`.

---

## 4. Security Architecture

- **Pairing:** Out-of-band QR code carries ephemeral pairing session ID, gateway public key fingerprint, local discovery hint, and short-lived token (`TTL = 120 seconds`). Both devices derive a 6-digit Short Authentication String (SAS) from `HKDF-SHA256(X25519(e_A, e_B), transcript)` and require explicit human confirmation before persisting the peer identity key in Android Keystore / iOS Secure Enclave.
- **Transport Encryption:**
  - Local Wi-Fi: Mutual-authenticated TLS 1.3 (or Noise_IK / AES-256-GCM session framing derived from X25519 + long-term identity keys).
  - BLE GATT: Application-layer AEAD (AES-256-GCM with per-direction session keys and `sequence_number` as nonce/AAD) independent of OS BLE pairing.
  - Internet: DTLS-SRTP for WebRTC media + WSS TLS 1.3 for signaling + end-to-end AEAD for control DataChannel envelopes.
- **Revocation:** Sending `UNPAIR` or deleting a paired device locally wipes stored peer keys and increments the revocation epoch, immediately rejecting future handshakes with `ERR_UNAUTHORIZED_SESSION`.

---

## 5. WebRTC Media Negotiation

- Media negotiation uses standard RFC 8829 / JSEP SDP via `AUDIO_OFFER`, `AUDIO_ANSWER`, and trickle `ICE_CANDIDATE`.
- Mandatory audio codec preference: `opus/48000/2` configured with `stereo=0;sprop-stereo=0;useinbandfec=1;usedtx=1;maxaveragebitrate=32000;ptime=20` (and `10` ms option when configured on low-jitter LAN).
- **Audio Honesty Rule:** The Android gateway MUST NOT initiate or accept an `AUDIO_OFFER` pretending to carry cellular call voice when `CapabilitiesPayload.can_capture_cellular_downlink == false || can_inject_cellular_uplink == false`. If requested while unavailable, Android responds with `ERROR(ERR_CELLULAR_AUDIO_UNAVAILABLE)`.
