#include "AncEngine.h"

#include <algorithm>
#include <android/log.h>

#define TAG "AhSilence-Native"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace anc::audio {

namespace {
constexpr float kDegreesToRadians = 3.14159265358979323846f / 180.0f;
}

AncEngine::AncEngine(int32_t preferredSampleRate)
        : mPreferredSampleRate(preferredSampleRate) {}

AncEngine::~AncEngine() {
    stop();
}

oboe::Result AncEngine::start() {
    // Shared mode is more widely supported across Android devices and USB-C
    // audio adapters than Exclusive/MMAP mode. Keep LowLatency as a request,
    // but do not require exclusive hardware access.
    oboe::AudioStreamBuilder outBuilder;
    outBuilder.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Shared)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Mono)
            ->setSampleRate(mPreferredSampleRate)
            ->setDataCallback(this)
            ->setErrorCallback(this);

    oboe::Result result = outBuilder.openStream(mOutputStream);
    if (result != oboe::Result::OK) {
        LOGE("Failed to open output stream: %s", oboe::convertToText(result));
        return result;
    }
    setOutputStream(mOutputStream.get());
    mActualSampleRate = mOutputStream->getSampleRate();

    oboe::AudioStreamBuilder inBuilder;
    inBuilder.setDirection(oboe::Direction::Input)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Shared)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Mono)
            ->setSampleRate(mActualSampleRate)
            ->setBufferCapacityInFrames(mOutputStream->getBufferCapacityInFrames() * 2);

    result = inBuilder.openStream(mInputStream);
    if (result != oboe::Result::OK) {
        LOGE("Failed to open input stream: %s", oboe::convertToText(result));
        mOutputStream->close();
        mOutputStream.reset();
        setOutputStream(nullptr);
        return result;
    }
    setInputStream(mInputStream.get());

    mReferenceOscillator.setFrequency(
            mTargetFrequencyHz.load(std::memory_order_relaxed),
            static_cast<float>(mActualSampleRate));

    mIsRunning.store(true, std::memory_order_relaxed);
    result = oboe::FullDuplexStream::start();
    if (result != oboe::Result::OK) {
        LOGE("Failed to start duplex streams: %s", oboe::convertToText(result));
        mIsRunning.store(false, std::memory_order_relaxed);
        return result;
    }

    LOGI("ANC engine started @ %d Hz", mActualSampleRate);
    return oboe::Result::OK;
}

oboe::Result AncEngine::stop() {
    mIsRunning.store(false, std::memory_order_relaxed);
    oboe::Result result = oboe::FullDuplexStream::stop();
    setOutputStream(nullptr);
    setInputStream(nullptr);
    if (mOutputStream) {
        mOutputStream->close();
        mOutputStream.reset();
    }
    if (mInputStream) {
        mInputStream->close();
        mInputStream.reset();
    }
    return result;
}

void AncEngine::setTargetFrequency(float frequencyHz) noexcept {
    mTargetFrequencyHz.store(frequencyHz, std::memory_order_relaxed);
}

void AncEngine::updateParameters(float gainPercent, float phaseDegrees) noexcept {
    mGainCoefficient.store(std::clamp(gainPercent, 0.0f, 100.0f) / 100.0f,
                            std::memory_order_relaxed);
    mPhaseOffsetRad.store(phaseDegrees * kDegreesToRadians, std::memory_order_relaxed);
}

oboe::DataCallbackResult AncEngine::onBothStreamsReady(
        const void *inputData, int numInputFrames,
        void *outputData, int numOutputFrames) {

    const auto *in = static_cast<const float *>(inputData);
    auto *out = static_cast<float *>(outputData);

    if (in == nullptr || out == nullptr) {
        if (out != nullptr) {
            std::fill(out, out + numOutputFrames, 0.0f);
        }
        return mIsRunning.load(std::memory_order_relaxed)
                       ? oboe::DataCallbackResult::Continue
                       : oboe::DataCallbackResult::Stop;
    }

    const float gain = mGainCoefficient.load(std::memory_order_relaxed);
    const float phaseOffset = mPhaseOffsetRad.load(std::memory_order_relaxed);
    const float freqHz = mTargetFrequencyHz.load(std::memory_order_relaxed);
    mReferenceOscillator.setFrequency(freqHz, static_cast<float>(mActualSampleRate));

    const int numFrames = std::min(numInputFrames, numOutputFrames);

    for (int i = 0; i < numFrames; ++i) {
        const float error = in[i];

        float cosRef, sinRef;
        mReferenceOscillator.nextSample(cosRef, sinRef, phaseOffset);
        cosRef *= gain;
        sinRef *= gain;
        const std::array<float, kReferenceTaps> referenceVector{cosRef, sinRef};

        float y = mAdaptiveFilter.computeOutput(referenceVector);
        y = std::clamp(y, -1.0f, 1.0f);
        out[i] = y;

        const std::array<float, kReferenceTaps> filteredReferenceVector{
                mSecondaryPathCos.process(cosRef),
                mSecondaryPathSin.process(sinRef)};

        mAdaptiveFilter.adapt(filteredReferenceVector, error);
    }

    for (int i = numFrames; i < numOutputFrames; ++i) {
        out[i] = 0.0f;
    }

    return mIsRunning.load(std::memory_order_relaxed)
                   ? oboe::DataCallbackResult::Continue
                   : oboe::DataCallbackResult::Stop;
}

void AncEngine::onErrorAfterClose(oboe::AudioStream *stream, oboe::Result error) {
    if (stream) {
        LOGE("Stream closed after error: %s. direction=%d",
             oboe::convertToText(error), static_cast<int>(stream->getDirection()));
    } else {
        LOGE("Stream closed after error: %s.", oboe::convertToText(error));
    }
    mIsRunning.store(false, std::memory_order_relaxed);
}

} // namespace anc::audio
