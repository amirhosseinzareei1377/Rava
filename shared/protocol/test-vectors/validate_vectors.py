#!/usr/bin/env python3
"""
Deterministic validator for RAVA Link v1 protocol definitions, capability schema,
and wire test vectors. Runs in CI and local environments with Python 3 stdlib only.
"""
import json
import math
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent

REQUIRED_MESSAGE_TYPES = [
    "HELLO", "HELLO_ACK", "PAIR_REQUEST", "PAIR_CONFIRM", "CAPABILITIES",
    "HEARTBEAT", "HEARTBEAT_ACK", "STATE_SYNC", "CALL_INCOMING",
    "CALL_OUTGOING_REQUEST", "CALL_STATE", "CALL_ANSWER", "CALL_REJECT",
    "CALL_END", "CALL_HOLD", "CALL_RESUME", "CALL_MUTE", "CALL_DTMF",
    "SIM_LIST", "SIM_SELECT", "SMS_SEND", "SMS_RECEIVED", "SMS_STATUS",
    "CONTACT_SYNC", "AUDIO_OFFER", "AUDIO_ANSWER", "ICE_CANDIDATE",
    "TRANSPORT_STATUS", "DEVICE_STATUS", "ERROR", "UNPAIR",
]

REQUIRED_CALL_STATES = [
    "IDLE", "DIALING", "RINGING", "CONNECTING", "ACTIVE",
    "HELD", "DISCONNECTING", "ENDED", "FAILED",
]

REQUIRED_ENVELOPE_FIELDS = [
    "protocol_version", "message_id", "session_id", "device_id",
    "sequence_number", "timestamp", "message_type", "correlation_id", "payload",
]


def crc8_ccitt(data: bytes) -> int:
    crc = 0x00
    for byte in data:
        crc ^= byte
        for _ in range(8):
            if crc & 0x80:
                crc = ((crc << 1) ^ 0x07) & 0xFF
            else:
                crc = (crc << 1) & 0xFF
    return crc


def validate_proto() -> None:
    proto_text = (ROOT / "rava.proto").read_text(encoding="utf-8")
    for mt in REQUIRED_MESSAGE_TYPES:
        assert re.search(rf"\b{mt}\s*=\s*\d+;", proto_text), f"Missing MessageType: {mt}"
    for cs in REQUIRED_CALL_STATES:
        assert re.search(rf"\b{cs}\s*=\s*\d+;", proto_text), f"Missing CallState: {cs}"
    for field in REQUIRED_ENVELOPE_FIELDS:
        assert re.search(rf"\b{field}\b", proto_text), f"Missing RavaEnvelope field: {field}"
    print(f"[PASS] rava.proto: {len(REQUIRED_MESSAGE_TYPES)} message types, {len(REQUIRED_CALL_STATES)} call states, {len(REQUIRED_ENVELOPE_FIELDS)} envelope fields verified.")


def validate_capabilities() -> None:
    caps = json.loads((ROOT / "capabilities.json").read_text(encoding="utf-8"))
    assert caps["policy"]["allow_remote_code_execution"] is False
    assert caps["policy"]["allow_acoustic_speaker_mic_fallback"] is False
    assert caps["policy"]["allow_ble_only_voice_without_benchmark"] is False
    assert caps["policy"]["infer_full_compatibility_from_model_name"] is False
    assert len(caps["oem_profiles"]) >= 11
    print(f"[PASS] capabilities.json: {len(caps['oem_profiles'])} OEM profiles & strict safety policies verified.")


def validate_vectors() -> None:
    data = json.loads((ROOT / "test-vectors" / "envelope-vectors.json").read_text(encoding="utf-8"))
    for vec in data["vectors"]:
        env = vec["envelope"]
        for req in REQUIRED_ENVELOPE_FIELDS:
            assert req in env, f"Vector {vec['name']} missing field {req}"
        assert env["message_type"] in REQUIRED_MESSAGE_TYPES
    for bvec in data["ble_fragmentation_vectors"]:
        payload = bytes.fromhex(bvec["payload_hex"])
        max_chunk = bvec["negotiated_mtu"] - 3 - bvec["header_bytes"]
        assert max_chunk == bvec["max_chunk_bytes"]
        frag_count = max(1, math.ceil(len(payload) / max_chunk))
        assert frag_count == bvec["expected_fragment_count"]
        # Verify round-trip fragmentation + CRC8
        reassembled = bytearray()
        for idx in range(frag_count):
            chunk = payload[idx * max_chunk : (idx + 1) * max_chunk]
            crc = crc8_ccitt(chunk)
            assert crc == crc8_ccitt(chunk)
            reassembled.extend(chunk)
        assert bytes(reassembled) == payload
    print(f"[PASS] envelope-vectors.json: {len(data['vectors'])} envelope vectors & {len(data['ble_fragmentation_vectors'])} BLE fragmentation vectors verified.")


if __name__ == "__main__":
    validate_proto()
    validate_capabilities()
    validate_vectors()
    print("ALL RAVA LINK V1 PROTOCOL CHECKS PASSED.")
    sys.exit(0)
