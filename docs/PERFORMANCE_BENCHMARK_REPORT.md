# RAVA Android — Performance Benchmark Report

**Verification Status:** `NOT_TESTED` (Pending physical Android 11–16 + iPhone + authorized audio bridge lab run).  
Per RAVA engineering policy, **no performance target is claimed as achieved until physically measured**.

---

## 1. Engineering Targets vs Measured Results

| Metric | Engineering Target | 10 ms Opus Frame (Measured) | 20 ms Opus Frame (Measured) | Status |
| :--- | :--- | :---: | :---: | :---: |
| Capture Latency | <= 15 ms | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| Encoding Latency (Opus Mono) | <= 8 ms | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| LAN Transport One-Way Latency | <= 15 ms | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| Adaptive Jitter Buffer Delay | 20–40 ms | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| Decoding Latency (Opus Mono) | <= 6 ms | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| Playback Latency (Oboe AAudio) | <= 15 ms | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| **Total Added One-Way Latency (LAN)** | **< 100 ms** | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| 2-Hour Continuous Call Stability | Zero drift / zero one-way drop | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| Packet Loss Resilience (1%, 3%, 5%, 10%) | Intelligible voice via FEC + PLC | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| BLE-Only Full-Duplex Voice Throughput | Sustainable duplex required to unlock | `NOT_TESTED` | `NOT_TESTED` | `BLOCKED` (Disabled until proven) |
| CPU Usage (Active Call) | < 15% single mid-core | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| Thermal Impact (2-hour call) | <= `THERMAL_STATUS_LIGHT` | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |
| Idle Standby Battery Drain | < 1.5% / hour | `NOT_TESTED` | `NOT_TESTED` | `NOT_TESTED` |

---

## 2. Measurement Instrumentation Built Into Codebase
- Native C++ `AdaptiveJitterBuffer::getStats()` & `RavaNativeAudioEngine::getTelemetry()` expose real-time Oboe `calculateLatencyMillis()`, EWMA jitter, buffer delay, PLC count, packet loss, and drift compensation in ppm (`core-audio/src/main/cpp/audio_engine.cpp`).
- Kotlin `AudioTelemetryCollector` aggregates stage latencies and only sets `lanUnder100msTargetVerified = true` after >= 50 live measured frames below 100 ms (`AudioTelemetryCollector.kt`).
- Hardware acoustic/electrical loopback test procedure: inject 1 kHz pulse train into cellular Rx bridge input, record pulse arrival at paired iPhone audio output with dual-channel oscilloscope / audio interface, and compute exact glass-to-glass one-way delta.
