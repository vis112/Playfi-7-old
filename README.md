# PlayFi Android Audio & Video Player

Kotlin/Jetpack Compose Android media player with a native C++17 AudiaDSP engine.

## Current DSP source configuration

- Master Gain: -20dB to +20dB.
- 11-band EQ: 32, 46, 64, 128, 256, 512, 1k, 2k, 4k, 8k and 16kHz; each band -20dB to +20dB.
- 3D Audio: independent Distance and Volume switches; parametric headphone far-ear cues, no stereo widening.
- Virtual 7.1: matrix-upmixed virtual speaker feeds rendered to stereo binaural output; Distance, Spread and Volume.
- Reverb: Distance, Spread and Volume.
- Sub Bass: mono-summed low-pass sub path, 20-60Hz cutoff (default 32Hz), 0-12dB boost, separate Sub Frequency and Sub Volume switches.
- No stereo-width parameter and no broad mid-bass boost.
- Three-band output protection to reduce bass-driven vocal/treble level pumping.

## Verification status

The native C++ core and host JNI library have been built (Native CTest 2/2 passing), and the Android Gradle build (`:app:assembleDebug`) including Android NDK/CMake builds (`arm64-v8a`, `armeabi-v7a`, `x86_64`) and debug APK packaging has been verified. A GitHub Actions workflow is configured at `.github/workflows/build-debug-apk.yml` to build and upload `PlayFi-debug-apk` on push to `main` or manual `workflow_dispatch`.

Physical-device headphone listening has not been verified in this cloud build environment. The Virtual 7.1 renderer is a parametric HRTF approximation/matrix upmix, not a measured personalized HRTF or discrete 8-channel decoder. Note that legacy unit tests in `PlayFiDspReferenceParityTest.kt` still reference the pre-11-band DSP API and have not been updated.

Use `DSP_IMPLEMENTATION_REPORT.md` for detailed DSP measurements and limitations.
