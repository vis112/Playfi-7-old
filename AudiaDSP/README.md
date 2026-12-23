# AudiaDSP — Real-Time C++17 & Android NDK Audio DSP Engine

Original, standalone, real-time float32 PCM audio DSP engine targeting Android 10+ (API 29+) and low-end ARM devices (`arm64-v8a`, `armeabi-v7a`).

## Architecture & Signal Flow

```
Input float32 PCM (44.1 kHz / 48 kHz, Mono or Stereo)
  -> Input validation & NaN/Inf/Denormal sanitization
  -> Input gain & headroom management
  -> 11-Band Parametric Equalizer (20, 32, 64, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz)
  -> Bass Boost (Low-shelf + 22 Hz subsonic protection + excursion guard)
  -> Treble Boost (High-shelf + ultrasonic smoothing + soft peak ceiling)
  -> Virtual 3D Stereo Surround (180 Hz bass stabilization, M/S, ITD micro-delay, APF phase, crossfeed)
  -> Stereo Control (Equal-power pan, L/C/R, channel balance, mono fold-down)
  -> Stereo Reverb (4 parallel damped combs + 2 series all-passes per channel, RT60 feedback)
  -> Output Limiter & Anti-Clipping Protection (Soft-knee linked peak limiter + safety ceiling)
  -> Output float32 PCM
```

## Directory Layout

- `CMakeLists.txt` — Multi-target CMake configuration (`audia_dsp_core`, `audia_dsp` JNI `.so`, and standalone C++ test executables)
- `include/` & `src/` — Independent C++17 DSP engine headers and implementations
- `android/AudiaJNI.cpp` — Complete JNI bridge (`com.audia.dsp.AudiaDSP`)
- `android/AudiaDSP.kt` — Kotlin wrapper class
- `android/AudiaDSP.java` — Java wrapper class (use either `AudiaDSP.kt` or `AudiaDSP.java`)
- `android/AudiaPCMExample.kt` — Standalone PCM buffer processing integration example
- `tests/DSPTests.cpp` — Structural, stability, safety, and stress unit tests
- `tests/AudioMeasurementTests.cpp` — Frequency response, correlation, decay, and positioning measurement tests

## Android NDK Build Instructions

### Via Android Gradle (`externalNativeBuild`)

In your Android module's `build.gradle.kts`:

```kotlin
android {
    defaultConfig {
        minSdk = 29
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17", "-O3")
                arguments += listOf("-DAUDIA_BUILD_TESTS=OFF", "-DAUDIA_BUILD_JNI=ON")
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("path/to/AudiaDSP/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}
```

### Direct Command-Line NDK Build (`arm64-v8a` and `armeabi-v7a`)

```bash
# arm64-v8a
cmake -B build-arm64 \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-29 \
  -DCMAKE_BUILD_TYPE=Release \
  -DAUDIA_BUILD_TESTS=OFF
cmake --build build-arm64 -j

# armeabi-v7a
cmake -B build-armv7 \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=armeabi-v7a \
  -DANDROID_PLATFORM=android-29 \
  -DCMAKE_BUILD_TYPE=Release \
  -DAUDIA_BUILD_TESTS=OFF
cmake --build build-armv7 -j
```

## Automated Test Execution Instructions

```bash
cmake -B build-host -DCMAKE_BUILD_TYPE=Release -DAUDIA_BUILD_TESTS=ON -DAUDIA_BUILD_JNI=OFF
cmake --build build-host -j
ctest --test-dir build-host --output-on-failure
```

## CPU & Memory Optimization Notes (Low-End ARM)

- **Zero real-time heap allocations**: All circular delay lines (`VirtualSurround`, `Reverb`) and 256-frame scratch buffers (`DSPProcessor`) are statically embedded inside fixed-size `std::array` members (`~64 KB` total per processor instance, L2 cache resident).
- **256-frame L1-cache chunking**: `DSPProcessor::process()` chunks arbitrary buffer sizes into `256`-frame blocks (`2 KB` working set) so filter loops stay inside L1 data cache on Cortex-A7/A53 cores.
- **Unity fast-path skipping**: Flat EQ bands (`0 dB`), disabled modules, and centered stereo controls short-circuit cleanly without wasting filter cycles.
- **Double-precision IIR state (`double`) with float32 PCM I/O**: Prevents 20 Hz / 32 Hz coefficient quantization noise while matching ARM VFP/NEON throughput, paired with explicit denormal flushing.
- **Lock-free parameter updates**: Parameter setters update relaxed/release `std::atomic` values and smooth exponentially on the audio thread with zero `std::mutex` contention.
- **Zero GC pinning in JNI**: `nativeProcess` processes `FloatArray` in 256-frame stack chunks via `GetFloatArrayRegion`/`SetFloatArrayRegion`, and `nativeProcessDirect` supports zero-copy direct `ByteBuffer` I/O.

## Known Limitations

- Supports `44100 Hz` and `48000 Hz` sample rates and `1` (mono) or `2` (stereo) interleaved float32 PCM channels; unsupported rates/channel counts are rejected cleanly.
- `VirtualSurround` is a stereo-to-stereo headphone/speaker spatializer; mono inputs pass through unaffected without synthesizing fake multi-channel formats.
- Does not include built-in audio file decoding, resampling, or OS `AudioTrack`/`Oboe` stream management (callers supply decoded float32 PCM buffers).
- Single-sample JNI calls are intentionally not provided to avoid per-sample JNI bridge overhead.
