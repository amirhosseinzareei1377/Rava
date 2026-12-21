#pragma once

#include <cstdint>
#include <map>
#include <mutex>
#include <vector>

namespace rava::audio {

struct JitterStats {
    uint64_t packetsReceived = 0;
    uint64_t packetsLost = 0;
    uint64_t packetsReordered = 0;
    uint64_t plcFramesGenerated = 0;
    float estimatedJitterMs = 0.0f;
    float currentDelayMs = 0.0f;
    float driftPpm = 0.0f;
};

/**
 * Adaptive jitter buffer with packet reordering, RFC 3550 jitter estimation,
 * packet loss concealment (PLC fade), and fractional clock-drift resampling.
 */
class AdaptiveJitterBuffer {
public:
    AdaptiveJitterBuffer(int sampleRateHz, int frameDurationMs, int minDelayMs = 20, int maxDelayMs = 160);

    void pushPacket(uint32_t sequenceNumber, int64_t arrivalTimeMs, const int16_t* pcm, size_t sampleCount);
    bool popFrame(int16_t* outPcm, size_t expectedSampleCount);
    JitterStats getStats() const;
    void reset();

private:
    void applyClockDriftCompensation(const std::vector<int16_t>& inFrame, int16_t* outPcm, size_t outSamples);
    void generatePlcFrame(int16_t* outPcm, size_t sampleCount);

    const int sampleRateHz_;
    const int frameDurationMs_;
    const int minDelayMs_;
    const int maxDelayMs_;

    mutable std::mutex mutex_;
    std::map<uint32_t, std::vector<int16_t>> orderedPackets_;
    std::vector<int16_t> lastGoodFrame_;

    bool initialized_ = false;
    uint32_t nextPlaySeq_ = 0;
    uint32_t highestSeq_ = 0;
    int64_t lastArrivalMs_ = 0;
    int consecutivePlc_ = 0;
    float ewmaJitterMs_ = 4.0f;
    float targetDepthFrames_ = 2.0f;
    float driftRatio_ = 1.0f;

    JitterStats stats_{};
};

} // namespace rava::audio
