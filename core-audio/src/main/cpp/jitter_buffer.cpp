#include "jitter_buffer.h"

#include <algorithm>
#include <cmath>
#include <cstring>

namespace rava::audio {

AdaptiveJitterBuffer::AdaptiveJitterBuffer(int sampleRateHz, int frameDurationMs, int minDelayMs, int maxDelayMs)
    : sampleRateHz_(sampleRateHz),
      frameDurationMs_(frameDurationMs),
      minDelayMs_(minDelayMs),
      maxDelayMs_(maxDelayMs) {
    const size_t frameSamples = static_cast<size_t>((sampleRateHz_ * frameDurationMs_) / 1000);
    lastGoodFrame_.assign(frameSamples, 0);
}

void AdaptiveJitterBuffer::reset() {
    std::lock_guard<std::mutex> lock(mutex_);
    orderedPackets_.clear();
    std::fill(lastGoodFrame_.begin(), lastGoodFrame_.end(), 0);
    initialized_ = false;
    nextPlaySeq_ = 0;
    highestSeq_ = 0;
    lastArrivalMs_ = 0;
    consecutivePlc_ = 0;
    ewmaJitterMs_ = 4.0f;
    targetDepthFrames_ = std::max(1.0f, static_cast<float>(minDelayMs_) / static_cast<float>(frameDurationMs_));
    driftRatio_ = 1.0f;
    stats_ = JitterStats{};
}

void AdaptiveJitterBuffer::pushPacket(uint32_t sequenceNumber, int64_t arrivalTimeMs, const int16_t* pcm, size_t sampleCount) {
    if (!pcm || sampleCount == 0) return;
    std::lock_guard<std::mutex> lock(mutex_);

    stats_.packetsReceived++;
    if (!initialized_) {
        initialized_ = true;
        nextPlaySeq_ = sequenceNumber;
        highestSeq_ = sequenceNumber;
        lastArrivalMs_ = arrivalTimeMs;
    } else {
        // Drop late packets already played
        if (sequenceNumber < nextPlaySeq_) {
            return;
        }
        if (sequenceNumber < highestSeq_) {
            stats_.packetsReordered++;
        } else {
            highestSeq_ = sequenceNumber;
        }

        // RFC 3550 simplified inter-arrival jitter EWMA
        const float delta = std::abs(static_cast<float>(arrivalTimeMs - lastArrivalMs_) - static_cast<float>(frameDurationMs_));
        ewmaJitterMs_ += (delta - ewmaJitterMs_) / 16.0f;
        lastArrivalMs_ = arrivalTimeMs;

        const float desiredMs = std::clamp(ewmaJitterMs_ * 2.5f + static_cast<float>(frameDurationMs_),
                                           static_cast<float>(minDelayMs_),
                                           static_cast<float>(maxDelayMs_));
        targetDepthFrames_ = desiredMs / static_cast<float>(frameDurationMs_);
    }

    orderedPackets_[sequenceNumber] = std::vector<int16_t>(pcm, pcm + sampleCount);

    // Cap buffer to avoid unbounded latency growth; adjust gentle clock drift compensation
    const size_t maxFrames = static_cast<size_t>(std::max(2, maxDelayMs_ / frameDurationMs_));
    while (orderedPackets_.size() > maxFrames) {
        orderedPackets_.erase(orderedPackets_.begin());
        nextPlaySeq_ = orderedPackets_.begin()->first;
    }

    const float fillError = static_cast<float>(orderedPackets_.size()) - targetDepthFrames_;
    // Bounded +/- 250 ppm clock drift compensation to keep long 2+ hour calls drift-free
    driftRatio_ = std::clamp(1.0f + fillError * 0.00005f, 0.99975f, 1.00025f);
    stats_.estimatedJitterMs = ewmaJitterMs_;
    stats_.currentDelayMs = static_cast<float>(orderedPackets_.size() * frameDurationMs_);
    stats_.driftPpm = (driftRatio_ - 1.0f) * 1e6f;
}

bool AdaptiveJitterBuffer::popFrame(int16_t* outPcm, size_t expectedSampleCount) {
    if (!outPcm || expectedSampleCount == 0) return false;
    std::lock_guard<std::mutex> lock(mutex_);

    if (!initialized_ || orderedPackets_.empty()) {
        std::memset(outPcm, 0, expectedSampleCount * sizeof(int16_t));
        return false;
    }

    auto it = orderedPackets_.find(nextPlaySeq_);
    if (it != orderedPackets_.end()) {
        applyClockDriftCompensation(it->second, outPcm, expectedSampleCount);
        lastGoodFrame_.assign(outPcm, outPcm + expectedSampleCount);
        orderedPackets_.erase(it);
        nextPlaySeq_++;
        consecutivePlc_ = 0;
        return true;
    }

    // Packet missing -> generate PLC frame and advance expected sequence
    stats_.packetsLost++;
    stats_.plcFramesGenerated++;
    generatePlcFrame(outPcm, expectedSampleCount);
    nextPlaySeq_++;
    return true;
}

void AdaptiveJitterBuffer::applyClockDriftCompensation(const std::vector<int16_t>& inFrame, int16_t* outPcm, size_t outSamples) {
    if (inFrame.empty()) {
        std::memset(outPcm, 0, outSamples * sizeof(int16_t));
        return;
    }
    if (inFrame.size() == outSamples && std::abs(driftRatio_ - 1.0f) < 1e-6f) {
        std::memcpy(outPcm, inFrame.data(), outSamples * sizeof(int16_t));
        return;
    }
    const double step = (static_cast<double>(inFrame.size() - 1) / static_cast<double>(std::max<size_t>(1, outSamples - 1))) * driftRatio_;
    for (size_t i = 0; i < outSamples; ++i) {
        const double pos = std::clamp(static_cast<double>(i) * step, 0.0, static_cast<double>(inFrame.size() - 1));
        const size_t idx0 = static_cast<size_t>(pos);
        const size_t idx1 = std::min(idx0 + 1, inFrame.size() - 1);
        const double frac = pos - static_cast<double>(idx0);
        const double interp = static_cast<double>(inFrame[idx0]) * (1.0 - frac) + static_cast<double>(inFrame[idx1]) * frac;
        outPcm[i] = static_cast<int16_t>(std::clamp(interp, -32768.0, 32767.0));
    }
}

void AdaptiveJitterBuffer::generatePlcFrame(int16_t* outPcm, size_t sampleCount) {
    consecutivePlc_++;
    // Smooth exponential attenuation across consecutive lost frames (graceful mute after ~100ms)
    const float gain = std::pow(0.65f, static_cast<float>(consecutivePlc_));
    if (consecutivePlc_ > 5 || lastGoodFrame_.size() < sampleCount) {
        std::memset(outPcm, 0, sampleCount * sizeof(int16_t));
        return;
    }
    for (size_t i = 0; i < sampleCount; ++i) {
        outPcm[i] = static_cast<int16_t>(static_cast<float>(lastGoodFrame_[i]) * gain);
    }
}

JitterStats AdaptiveJitterBuffer::getStats() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return stats_;
}

} // namespace rava::audio
