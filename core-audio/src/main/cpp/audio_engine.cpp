#include "audio_engine.h"

#include <android/log.h>
#include <cstring>

namespace rava::audio {

namespace {
constexpr const char* kTag = "RavaNativeAudio";
}

RavaNativeAudioEngine::RavaNativeAudioEngine(int32_t sampleRateHz, int32_t frameDurationMs, int32_t authorizedOutputDeviceId)
    : sampleRateHz_(sampleRateHz),
      frameDurationMs_(frameDurationMs),
      authorizedOutputDeviceId_(authorizedOutputDeviceId),
      jitterBuffer_(sampleRateHz, frameDurationMs) {}

RavaNativeAudioEngine::~RavaNativeAudioEngine() {
    stop();
}

bool RavaNativeAudioEngine::start() {
    if (running_.load()) return true;

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setUsage(oboe::Usage::VoiceCommunication)
        ->setContentType(oboe::ContentType::Speech)
        ->setFormat(oboe::AudioFormat::I16)
        ->setChannelCount(oboe::ChannelCount::Mono)
        ->setSampleRate(sampleRateHz_)
        ->setDataCallback(this)
        ->setErrorCallback(this);

    if (authorizedOutputDeviceId_ > 0) {
        builder.setDeviceId(authorizedOutputDeviceId_);
    }

    const oboe::Result openResult = builder.openStream(outputStream_);
    if (openResult != oboe::Result::OK || !outputStream_) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "Failed to open Oboe stream: %s", oboe::convertToText(openResult));
        return false;
    }

    const oboe::Result startResult = outputStream_->requestStart();
    if (startResult != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "Failed to start Oboe stream: %s", oboe::convertToText(startResult));
        outputStream_->close();
        outputStream_.reset();
        return false;
    }

    running_.store(true);
    return true;
}

void RavaNativeAudioEngine::stop() {
    running_.store(false);
    if (outputStream_) {
        outputStream_->requestStop();
        outputStream_->close();
        outputStream_.reset();
    }
    jitterBuffer_.reset();
}

void RavaNativeAudioEngine::enqueueRemotePacket(uint32_t seq, int64_t arrivalTimeMs, const int16_t* pcm, size_t sampleCount) {
    jitterBuffer_.pushPacket(seq, arrivalTimeMs, pcm, sampleCount);
}

oboe::DataCallbackResult RavaNativeAudioEngine::onAudioReady(oboe::AudioStream* /*audioStream*/, void* audioData, int32_t numFrames) {
    auto* out = static_cast<int16_t*>(audioData);
    if (!running_.load()) {
        std::memset(out, 0, static_cast<size_t>(numFrames) * sizeof(int16_t));
        return oboe::DataCallbackResult::Stop;
    }
    jitterBuffer_.popFrame(out, static_cast<size_t>(numFrames));
    return oboe::DataCallbackResult::Continue;
}

void RavaNativeAudioEngine::onErrorAfterClose(oboe::AudioStream* /*audioStream*/, oboe::Result error) {
    __android_log_print(ANDROID_LOG_WARN, kTag, "Oboe stream disconnected/error: %s", oboe::convertToText(error));
    running_.store(false);
    if (error == oboe::Result::ErrorDisconnected) {
        start();
    }
}

EngineTelemetry RavaNativeAudioEngine::getTelemetry() const {
    EngineTelemetry t{};
    t.sampleRateHz = sampleRateHz_;
    t.frameDurationMs = frameDurationMs_;
    t.running = running_.load();
    t.jitter = jitterBuffer_.getStats();
    if (outputStream_) {
        t.usingAAudio = (outputStream_->getAudioApi() == oboe::AudioApi::AAudio);
        auto latency = outputStream_->calculateLatencyMillis();
        if (latency) {
            t.playbackLatencyMs = latency.value();
        }
    }
    return t;
}

} // namespace rava::audio
