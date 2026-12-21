# RAVA Link v1 — Authoritative State Machines

## 1. Authoritative Cellular Call State Machine

Android Telecom (`InCallService` / `Call`) is the **single authoritative source of truth** for cellular call state. The iPhone companion renders optimistic UI feedback only while a command is in flight and always converges to Android's `CALL_STATE` / `STATE_SYNC` updates.

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> RINGING : Cellular incoming call detected
    IDLE --> DIALING : Explicit user outgoing call (Android or iPhone)
    RINGING --> CONNECTING : CALL_ANSWER accepted by Telecom
    RINGING --> DISCONNECTING : CALL_REJECT / remote hangup
    DIALING --> CONNECTING : Carrier alerting / early media
    DIALING --> ACTIVE : Remote party answered
    DIALING --> FAILED : Telecom error / no service / SIM error
    CONNECTING --> ACTIVE : Telecom STATE_ACTIVE
    CONNECTING --> FAILED : Setup timeout / drop
    ACTIVE --> HELD : CALL_HOLD / second call swap
    HELD --> ACTIVE : CALL_RESUME
    ACTIVE --> DISCONNECTING : CALL_END / remote hangup
    HELD --> DISCONNECTING : CALL_END
    DISCONNECTING --> ENDED : Telecom STATE_DISCONNECTED
    FAILED --> IDLE : Cleanup & STATE_SYNC
    ENDED --> IDLE : Cleanup & STATE_SYNC
```

### Conflict Resolution Rules (Simultaneous Android & iPhone Actions)
1. Every call state transition on Android increments `state_revision` monotonically.
2. If iPhone sends `CALL_ANSWER` at the exact moment the user rejects the call on Android:
   - Android Telecom transitions `RINGING -> DISCONNECTING -> ENDED` (`state_revision = N+1`).
   - Android processes `CALL_ANSWER`, sees the call is no longer in `RINGING`, does **not** crash or resurrect the call, and replies with `ERROR(ERR_INVALID_CALL_TRANSITION)` followed by authoritative `CALL_STATE(ENDED, state_revision = N+1)`.
3. If both Android and iPhone press **Answer** simultaneously:
   - The second answer is treated as an idempotent no-op because the call is already `CONNECTING`/`ACTIVE`, and Android emits the current `CALL_STATE`.
4. **Emergency Call Override:** If `destination_number` matches `TelephonyManager.isEmergencyNumber(number)`:
   - Android immediately rejects `CALL_OUTGOING_REQUEST` with `ERROR(ERR_EMERGENCY_CALL_BLOCKED_ON_BRIDGE)`.
   - Emergency calls MUST ALWAYS be placed directly through the native Android emergency dialer and never depend on RAVA Link.

---

## 2. Session & Pairing State Machine

```mermaid
stateDiagram-v2
    [*] --> UNPAIRED
    UNPAIRED --> PAIRING_AWAITING_CONFIRM : QR scanned / PAIR_REQUEST received
    PAIRING_AWAITING_CONFIRM --> UNPAIRED : Timeout (120s) / User rejected / SAS mismatch
    PAIRING_AWAITING_CONFIRM --> PAIRED_DISCONNECTED : Mutual PAIR_CONFIRM verified & keys persisted
    PAIRED_DISCONNECTED --> HANDSHAKING : Transport link opened (HELLO/HELLO_ACK)
    HANDSHAKING --> CONNECTED_SYNCING : Mutual auth OK
    HANDSHAKING --> PAIRED_DISCONNECTED : Auth failed / Timeout
    CONNECTED_SYNCING --> CONNECTED_READY : Authoritative STATE_SYNC complete
    CONNECTED_READY --> HANDOVER_IN_PROGRESS : Better transport passes hysteresis threshold
    HANDOVER_IN_PROGRESS --> CONNECTED_READY : New path verified & old path drained (make-before-break)
    HANDOVER_IN_PROGRESS --> RECONNECTING : Both paths lost
    CONNECTED_READY --> RECONNECTING : Heartbeat timeout / socket drop
    RECONNECTING --> HANDSHAKING : Backoff reconnect succeeded
    RECONNECTING --> PAIRED_DISCONNECTED : Manual disconnect
    CONNECTED_READY --> UNPAIRED : UNPAIR / Local revocation
    PAIRED_DISCONNECTED --> UNPAIRED : Local revocation
```

---

## 3. Transport Mode Automatic Handover & Hysteresis

The `AutomaticTransportRouter` scores each available transport `[0..100]` every `2,000 ms` using:
- Packet loss penalty (`-5` per 1% loss)
- RTT penalty (`-0.2` per ms above 20 ms)
- Jitter penalty (`-1.0` per ms above 5 ms)
- Stability bonus (`+15` if continuously healthy for > 15 s)
- Battery efficiency bonus (`Local Wi-Fi: +10`, `BLE GATT: +12` for control-only idle, `Internet WebRTC/TURN: -8`)

**Hysteresis Rules:**
1. Candidate route MUST beat the active route by at least **`+15` points** continuously for **`8 seconds`** before initiating handover (unless active route is dead/disconnected, in which case failover is immediate).
2. Minimum cooldown between non-emergency handovers: **`20 seconds`**.
3. **Make-Before-Break:**
   - Open and authenticate the candidate transport first (`HELLO` / `HELLO_ACK` carrying the same `session_id`).
   - Run an ICE restart / WebRTC path migration for active media if IP-based.
   - Deduplicate in-flight packets across both links using `(session_id, message_id)` and RTP SSRC/sequence numbers so audio is never duplicated or replayed.
   - Drain and close the old transport cleanly only after `HEARTBEAT_ACK` succeeds on the new transport.
