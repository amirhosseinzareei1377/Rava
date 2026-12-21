#include "audio_engine.h"

#include <jni.h>
#include <cstdint>
#include <memory>
#include <vector>

using rava::audio::RavaNativeAudioEngine;

namespace {

RavaNativeAudioEngine* fromHandle(jlong handle) {
    return handle == 0 ? nullptr : reinterpret_cast<RavaNativeAudioEngine*>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_rava_core_audio_nativeengine_NativeAudioBridge_nativeCreate(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint sampleRateHz,
    jint frameDurationMs,
    jint authorizedOutputDeviceId) {
    auto engine = std::make_unique<RavaNativeAudioEngine>(sampleRateHz, frameDurationMs, authorizedOutputDeviceId);
    return reinterpret_cast<jlong>(engine.release());
}

JNIEXPORT jboolean JNICALL
Java_com_rava_core_audio_nativeengine_NativeAudioBridge_nativeStart(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle) {
    auto* engine = fromHandle(handle);
    if (!engine) return JNI_FALSE;
    return engine->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_rava_core_audio_nativeengine_NativeAudioBridge_nativeStop(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle) {
    auto* engine = fromHandle(handle);
    if (engine) engine->stop();
}

JNIEXPORT void JNICALL
Java_com_rava_core_audio_nativeengine_NativeAudioBridge_nativePushPacket(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jint seq,
    jlong arrivalTimeMs,
    jshortArray pcmArray) {
    auto* engine = fromHandle(handle);
    if (!engine || !pcmArray) return;

    const jsize length = env->GetArrayLength(pcmArray);
    if (length <= 0) return;

    std::vector<int16_t> localCopy(static_cast<size_t>(length));
    env->GetShortArrayRegion(pcmArray, 0, length, localCopy.data());
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return;
    }
    engine->enqueueRemotePacket(static_cast<uint32_t>(seq), arrivalTimeMs, localCopy.data(), localCopy.size());
}

JNIEXPORT jdoubleArray JNICALL
Java_com_rava_core_audio_nativeengine_NativeAudioBridge_nativeGetTelemetry(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle) {
    jdoubleArray arr = env->NewDoubleArray(7);
    if (!arr) return nullptr;

    double values[7] = {0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0};
    auto* engine = fromHandle(handle);
    if (engine) {
        const auto t = engine->getTelemetry();
        values[0] = t.playbackLatencyMs;
        values[1] = static_cast<double>(t.jitter.estimatedJitterMs);
        values[2] = static_cast<double>(t.jitter.currentDelayMs);
        values[3] = static_cast<double>(t.jitter.packetsReceived);
        values[4] = static_cast<double>(t.jitter.packetsLost);
        values[5] = static_cast<double>(t.jitter.plcFramesGenerated);
        values[6] = static_cast<double>(t.jitter.driftPpm);
    }
    env->SetDoubleArrayRegion(arr, 0, 7, values);
    return arr;
}

JNIEXPORT void JNICALL
Java_com_rava_core_audio_nativeengine_NativeAudioBridge_nativeDestroy(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle) {
    std::unique_ptr<RavaNativeAudioEngine> owned(fromHandle(handle));
    if (owned) {
        owned->stop();
    }
}

} // extern "C"
