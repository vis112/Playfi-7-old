#include <jni.h>
#include "DSPProcessor.h"
#include <algorithm>
#include <cstdint>
#include <new>

namespace {

audia::DSPProcessor* fromHandle(jlong handle) noexcept {
    if (handle == 0) {
        return nullptr;
    }
    return reinterpret_cast<audia::DSPProcessor*>(static_cast<intptr_t>(handle));
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_audia_dsp_AudiaDSP_nativeCreate(JNIEnv* /*env*/, jobject /*thiz*/) {
    auto* processor = new (std::nothrow) audia::DSPProcessor();
    return static_cast<jlong>(reinterpret_cast<intptr_t>(processor));
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeDestroy(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    auto* processor = fromHandle(handle);
    delete processor;
}

JNIEXPORT jboolean JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetSampleRate(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint sampleRate
) {
    auto* processor = fromHandle(handle);
    if (processor == nullptr) {
        return JNI_FALSE;
    }
    return processor->setSampleRate(static_cast<int>(sampleRate)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetChannelCount(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint channelCount
) {
    auto* processor = fromHandle(handle);
    if (processor == nullptr) {
        return JNI_FALSE;
    }
    return processor->setChannelCount(static_cast<int>(channelCount)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_audia_dsp_AudiaDSP_nativeProcess(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray input,
    jfloatArray output,
    jint numFrames
) {
    auto* processor = fromHandle(handle);
    if (env == nullptr || processor == nullptr || input == nullptr || output == nullptr || numFrames <= 0) {
        return JNI_FALSE;
    }

    const int channels = processor->getChannelCount();
    if (!audia::isSupportedChannelCount(channels)) {
        return JNI_FALSE;
    }

    const jsize inputLen = env->GetArrayLength(input);
    const jsize outputLen = env->GetArrayLength(output);
    const size_t totalFrames = static_cast<size_t>(numFrames);
    const size_t requiredSamples = totalFrames * static_cast<size_t>(channels);

    if (inputLen < 0 || outputLen < 0 ||
        requiredSamples > static_cast<size_t>(inputLen) ||
        requiredSamples > static_cast<size_t>(outputLen)) {
        return JNI_FALSE;
    }

    // Stack-allocated fixed chunk buffer: zero heap allocation, zero GC array pinning
    float chunkBuffer[audia::kProcessBlockFrames * audia::kMaxChannels];

    size_t frameOffset = 0;
    while (frameOffset < totalFrames) {
        const size_t chunkFrames = std::min(audia::kProcessBlockFrames, totalFrames - frameOffset);
        const jsize sampleStart = static_cast<jsize>(frameOffset * static_cast<size_t>(channels));
        const jsize chunkSamples = static_cast<jsize>(chunkFrames * static_cast<size_t>(channels));

        env->GetFloatArrayRegion(input, sampleStart, chunkSamples, chunkBuffer);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            return JNI_FALSE;
        }

        if (!processor->process(chunkBuffer, chunkBuffer, chunkFrames)) {
            return JNI_FALSE;
        }

        env->SetFloatArrayRegion(output, sampleStart, chunkSamples, chunkBuffer);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            return JNI_FALSE;
        }

        frameOffset += chunkFrames;
    }

    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_audia_dsp_AudiaDSP_nativeProcessDirect(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jobject directInputBuffer,
    jobject directOutputBuffer,
    jint numFrames
) {
    auto* processor = fromHandle(handle);
    if (env == nullptr || processor == nullptr ||
        directInputBuffer == nullptr || directOutputBuffer == nullptr || numFrames <= 0) {
        return JNI_FALSE;
    }

    const int channels = processor->getChannelCount();
    if (!audia::isSupportedChannelCount(channels)) {
        return JNI_FALSE;
    }

    auto* inPtr = static_cast<const float*>(env->GetDirectBufferAddress(directInputBuffer));
    auto* outPtr = static_cast<float*>(env->GetDirectBufferAddress(directOutputBuffer));
    const jlong inCapBytes = env->GetDirectBufferCapacity(directInputBuffer);
    const jlong outCapBytes = env->GetDirectBufferCapacity(directOutputBuffer);

    const size_t requiredBytes =
        static_cast<size_t>(numFrames) * static_cast<size_t>(channels) * sizeof(float);

    if (inPtr == nullptr || outPtr == nullptr ||
        inCapBytes < 0 || outCapBytes < 0 ||
        requiredBytes > static_cast<size_t>(inCapBytes) ||
        requiredBytes > static_cast<size_t>(outCapBytes)) {
        return JNI_FALSE;
    }

    return processor->process(inPtr, outPtr, static_cast<size_t>(numFrames)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeReset(JNIEnv* /*env*/, jobject /*thiz*/, jlong handle) {
    if (auto* processor = fromHandle(handle)) {
        processor->reset();
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetEnabled(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jboolean enabled
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setEnabled(enabled == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetEqualizerEnabled(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jboolean enabled
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setEqualizerEnabled(enabled == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetEqualizerPreamp(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jfloat preampDb
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setEqualizerPreampDb(static_cast<float>(preampDb));
    }
}

JNIEXPORT jboolean JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetEqualizerBand(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint bandIndex,
    jfloat gainDb,
    jfloat q
) {
    auto* processor = fromHandle(handle);
    if (processor == nullptr || bandIndex < 0) {
        return JNI_FALSE;
    }
    return processor->setEqualizerBand(
        static_cast<size_t>(bandIndex),
        static_cast<float>(gainDb),
        static_cast<float>(q)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetBassBoost(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jboolean enabled,
    jfloat strength,
    jfloat centerFreqHz,
    jfloat q
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setBassBoost(
            enabled == JNI_TRUE,
            static_cast<float>(strength),
            static_cast<float>(centerFreqHz),
            static_cast<float>(q)
        );
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetSubBass(
    JNIEnv* /*env*/, jobject /*thiz*/, jlong handle,
    jboolean frequencyEnabled, jboolean volumeEnabled,
    jfloat strengthDb, jfloat cutoffHz
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setSubBass(frequencyEnabled == JNI_TRUE, volumeEnabled == JNI_TRUE,
                              static_cast<float>(strengthDb), static_cast<float>(cutoffHz));
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetTrebleBoost(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jboolean enabled,
    jfloat strength,
    jfloat centerFreqHz,
    jfloat q
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setTrebleBoost(
            enabled == JNI_TRUE,
            static_cast<float>(strength),
            static_cast<float>(centerFreqHz),
            static_cast<float>(q)
        );
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetReverb(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jboolean enabled,
    jfloat roomSizePercent,
    jfloat decaySeconds,
    jfloat dampingPercent,
    jfloat wetPercent,
    jfloat dryPercent,
    jfloat spreadPercent,
    jfloat distancePercent
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setReverb(
            enabled == JNI_TRUE,
            static_cast<float>(roomSizePercent),
            static_cast<float>(decaySeconds),
            static_cast<float>(dampingPercent),
            static_cast<float>(wetPercent),
            static_cast<float>(dryPercent),
            static_cast<float>(spreadPercent),
            static_cast<float>(distancePercent)
        );
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetReverbAlgorithm(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jint algorithm
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setReverbAlgorithm(static_cast<int>(algorithm));
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetStereoPosition(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jfloat pan,
    jfloat balance
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setStereoPosition(static_cast<float>(pan), static_cast<float>(balance));
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetMonoMode(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jboolean monoEnabled
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setMonoMode(monoEnabled == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetMasterGain(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jfloat gainDb
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setMasterGainDb(static_cast<float>(gainDb));
    }
}

JNIEXPORT void JNICALL
Java_com_audia_dsp_AudiaDSP_nativeSetInputHeadroom(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jfloat headroomDb
) {
    if (auto* processor = fromHandle(handle)) {
        processor->setInputHeadroomDb(static_cast<float>(headroomDb));
    }
}

} // extern "C"
