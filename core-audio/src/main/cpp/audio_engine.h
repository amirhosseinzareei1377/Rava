#pragma once

#include "jitter_buffer.h"
#include <oboe/Oboe.h>
#include <atomic>
#include <memory>

namespace rava::audio {

struct EngineTelemetry {
    double playbackLatencyMs = 0.0;
    double captureLatencyMs = 0.0;
    int32_t sampleRateHz = 16000;
    int32_t frameDurationMs = 20;
    bool usingAAudio = false;
    bool running = false;
    JitterStats jitter{};
};

/**
 * Low-latency Oboe/AAudio voice engine bound strictly to authorized AudioDeviceIds
 * (e.g., USB-C UAC companion bridge). Never routes through phone speaker/mic loopback.
 */
class RavaNativeAudioEngine : public oboe::AudioStreamDataCallback,
                              public oboe::AudioStreamErrorCallback {
public:
    RavaNativeAudioEngine(int32_t sampleRateHz, int32_t frameDurationMs, int32_t authorizedOutputDeviceId);
    ~RavaNativeAudioEngine() override;

    bool start();
    void stop();

    void enqueueRemotePacket(uint32_t seq, int64_t arrivalTimeMs, const int16_t* pcm, size_t sampleCount);
    EngineTelemetry getTelemetry() const;

    // Oboe callbacks
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* audioStream, void* audioData, int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) override;

private:
    const int32_t sampleRateHz_;
    const int32_t frameDurationMs_;
    const int32_t authorizedOutputDeviceId_;

    std::atomic<bool> running_{false};
    std::shared_ptr<oboe::AudioStream> outputStream_;
    AdaptiveJitterBuffer jitterBuffer_;
};

} // namespace rava::audio
