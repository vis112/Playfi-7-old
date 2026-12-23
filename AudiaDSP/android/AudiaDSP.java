package com.audia.dsp;

import java.io.Closeable;
import java.nio.ByteBuffer;

/**
 * Standalone Java wrapper for the native AudiaDSP C++17 engine.
 */
public final class AudiaDSP implements Closeable {

    static {
        System.loadLibrary("audia_dsp");
    }

    public static final float[] EQ_CENTER_FREQUENCIES_HZ = new float[]{
        32f, 46f, 64f, 128f, 256f, 512f, 1000f, 2000f, 4000f, 8000f, 16000f
    };

    private long nativeHandle;

    public AudiaDSP(int sampleRate, int channelCount) {
        this.nativeHandle = nativeCreate();
        if (this.nativeHandle == 0L) {
            throw new IllegalStateException("Failed to allocate native AudiaDSP processor.");
        }
        if (!setSampleRate(sampleRate)) {
            close();
            throw new IllegalArgumentException("Unsupported sample rate: " + sampleRate);
        }
        if (!setChannelCount(channelCount)) {
            close();
            throw new IllegalArgumentException("Unsupported channel count: " + channelCount);
        }
    }

    public boolean setSampleRate(int sampleRate) {
        return nativeHandle != 0L && nativeSetSampleRate(nativeHandle, sampleRate);
    }

    public boolean setChannelCount(int channelCount) {
        return nativeHandle != 0L && nativeSetChannelCount(nativeHandle, channelCount);
    }

    public boolean process(float[] input, float[] output, int numFrames) {
        if (nativeHandle == 0L || input == null || output == null || numFrames <= 0) {
            return false;
        }
        return nativeProcess(nativeHandle, input, output, numFrames);
    }

    public boolean processDirect(ByteBuffer input, ByteBuffer output, int numFrames) {
        if (nativeHandle == 0L || input == null || output == null || numFrames <= 0) {
            return false;
        }
        if (!input.isDirect() || !output.isDirect()) {
            throw new IllegalArgumentException("Both ByteBuffers must be direct.");
        }
        return nativeProcessDirect(nativeHandle, input, output, numFrames);
    }

    public void reset() {
        if (nativeHandle != 0L) {
            nativeReset(nativeHandle);
        }
    }

    public void setEnabled(boolean enabled) {
        if (nativeHandle != 0L) {
            nativeSetEnabled(nativeHandle, enabled);
        }
    }

    public void setEqualizerEnabled(boolean enabled) {
        if (nativeHandle != 0L) {
            nativeSetEqualizerEnabled(nativeHandle, enabled);
        }
    }

    public void setEqualizerPreamp(float preampDb) {
        if (nativeHandle != 0L) {
            nativeSetEqualizerPreamp(nativeHandle, preampDb);
        }
    }

    public boolean setEqualizerBand(int bandIndex, float gainDb, float q) {
        return nativeHandle != 0L && nativeSetEqualizerBand(nativeHandle, bandIndex, gainDb, q);
    }

    public void setBassBoost(boolean enabled, float strength, float centerFreqHz, float q) {
        if (nativeHandle != 0L) {
            nativeSetBassBoost(nativeHandle, enabled, strength, centerFreqHz, q);
        }
    }

    public void setSubBass(boolean frequencyEnabled, boolean volumeEnabled, float strengthDb, float cutoffHz) {
        if (nativeHandle != 0L) {
            nativeSetSubBass(nativeHandle, frequencyEnabled, volumeEnabled, strengthDb, cutoffHz);
        }
    }

    public void setTrebleBoost(boolean enabled, float strength, float centerFreqHz, float q) {
        if (nativeHandle != 0L) {
            nativeSetTrebleBoost(nativeHandle, enabled, strength, centerFreqHz, q);
        }
    }

    public void setReverb(
        boolean enabled,
        float roomSizePercent,
        float decaySeconds,
        float dampingPercent,
        float wetPercent,
        float dryPercent,
        float spreadPercent,
        float distancePercent
    ) {
        if (nativeHandle != 0L) {
            nativeSetReverb(
                nativeHandle,
                enabled,
                roomSizePercent,
                decaySeconds,
                dampingPercent,
                wetPercent,
                dryPercent,
                spreadPercent,
                distancePercent
            );
        }
    }

    public void setStereoPosition(float pan, float balance) {
        if (nativeHandle != 0L) {
            nativeSetStereoPosition(nativeHandle, pan, balance);
        }
    }

    public void setMonoMode(boolean monoEnabled) {
        if (nativeHandle != 0L) {
            nativeSetMonoMode(nativeHandle, monoEnabled);
        }
    }

    public void setMasterGain(float gainDb) {
        if (nativeHandle != 0L) {
            nativeSetMasterGain(nativeHandle, gainDb);
        }
    }

    @Override
    public void close() {
        if (nativeHandle != 0L) {
            long handle = nativeHandle;
            nativeHandle = 0L;
            nativeDestroy(handle);
        }
    }

    private native long nativeCreate();
    private native void nativeDestroy(long handle);
    private native boolean nativeSetSampleRate(long handle, int sampleRate);
    private native boolean nativeSetChannelCount(long handle, int channelCount);
    private native boolean nativeProcess(long handle, float[] input, float[] output, int numFrames);
    private native boolean nativeProcessDirect(long handle, ByteBuffer input, ByteBuffer output, int numFrames);
    private native void nativeReset(long handle);
    private native void nativeSetEnabled(long handle, boolean enabled);
    private native void nativeSetEqualizerEnabled(long handle, boolean enabled);
    private native void nativeSetEqualizerPreamp(long handle, float preampDb);
    private native boolean nativeSetEqualizerBand(long handle, int bandIndex, float gainDb, float q);
    private native void nativeSetBassBoost(long handle, boolean enabled, float strength, float centerFreqHz, float q);
    private native void nativeSetSubBass(long handle, boolean frequencyEnabled, boolean volumeEnabled, float strengthDb, float cutoffHz);
    private native void nativeSetTrebleBoost(long handle, boolean enabled, float strength, float centerFreqHz, float q);
    private native void nativeSetReverb(long handle, boolean enabled, float roomSizePercent, float decaySeconds, float dampingPercent, float wetPercent, float dryPercent, float spreadPercent, float distancePercent);
    private native void nativeSetStereoPosition(long handle, float pan, float balance);
    private native void nativeSetMonoMode(long handle, boolean monoEnabled);
    private native void nativeSetMasterGain(long handle, float gainDb);
}
