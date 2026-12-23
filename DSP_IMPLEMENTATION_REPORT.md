# PlayFi DSP implementation report

Date: 2026-12-05

This report describes the source changes in this archive. It separates source-level implementation and host tests from Android/device verification.

## Requested control specification

- Master Gain: -20 dB to +20 dB.
- 11-band EQ: 32, 46, 64, 128, 256, 512, 1k, 2k, 4k, 8k and 16kHz; every band -20 dB to +20 dB.
- 3D: independent Distance and Volume switches.
- Virtual 7.1: Distance, Spread and Volume.
- Reverb: Distance, Spread and Volume.
- Sub-bass booster: mono-summed sub path, independent Sub Frequency and Sub Volume switches; no broad mid-bass shelf.
- No stereo-width control or M/S stereo widening.

## Source changes

### Gain and EQ

- Replaced the 15-band grid with the requested 11 exact centre frequencies in C++, JNI/Kotlin wrapper constants, UI labels and settings model.
- EQ gain remains clamped to -20 dB .. +20 dB per band.
- Master Gain is applied after the effect chain. It is no longer used as EQ preamp.
- Saved 10-, 11-, 15- and 23-band settings are migrated to the current grid. New settings store an EQ frequency schema marker so the new 11-band grid is not mistaken for an older 11-band grid.

### Bass

- Replaced the broad low-shelf Bass Boost with a mono subwoofer path.
- L/R are summed to mono, low-passed at a selectable 20-60Hz cutoff (default 32Hz), boosted by 0-12dB, then added equally to L/R.
- Sub Frequency and Sub Volume have separate switches and controls.
- The Bass Boost stage is independent of EQ bands. The 128Hz measurement shows less than 1dB change in the sub-only test.

### 3D and Virtual 7.1

- Added separate 3D Distance and Volume switches. The 3D stage uses interaural delay and far-ear filtering/crossfeed. It does not increase the M/S side signal.
- Replaced the previous width-style surround control with a matrix-upmixed virtual 7.1 binaural renderer: Front L/R, Centre, LFE, Side L/R and Rear L/R feeds are rendered to stereo using virtual speaker azimuth, interaural delay, far-ear attenuation/filtering, Distance, Spread and Volume.
- Removed width and crossfeed parameters from the Virtual 7.1 API. Spread controls virtual speaker azimuth; it is not a stereo-width slider.
- Mono source PCM is converted to stereo before the binaural renderer in both the audio-controller and Media3 video PCM paths.

**Important renderer limitation:** this is an original parametric HRTF approximation and matrix upmix, not a measured/personalized HRTF database and not a discrete 8-channel 7.1 decoder. A mono recording contains no recoverable rear/side direction information; the renderer keeps the direct mono image centred and can only create synthetic decorrelated rear ambience. The signal tests do not prove perceptual 7.1 accuracy on headphones.

### Reverb and output protection

- Reverb Distance, Spread and Volume are wired to the native and Kotlin DSP settings. The wet volume slider maps across 0-100% wet.
- Replaced the full-band limiter behaviour with independent low-, mid- and high-band gain protection followed by a final anti-clip ceiling. This prevents low-frequency limiter gain reduction from automatically pulling down the vocal/treble bands.
- Removed a second Kotlin-side limiter from the outer playback engine; the Kotlin fallback now runs one three-band limiter, matching the native processing order.

### Audio/video integration

- Removed the unused duplicate `app/applet/AudiaDSP` snapshot. The active Android CMake configuration points to the root `AudiaDSP/` engine, so there is one authoritative native DSP source tree.

- Audio-controller and Media3 video PCM paths normalize mono to stereo before DSP so binaural output has two channels.
- Both paths apply the same Gain, EQ, sub-bass, 3D, Virtual 7.1 and Reverb settings.
- Kotlin fallback stages were updated to match the native EQ grid, mono sub-bass, 3D, Virtual 7.1 renderer and three-band limiter.

## Reproducible verification performed

- Native C++ build: passed.
- CTest: 2/2 test executables passed (`AudiaDSPUnitTests`, `AudiaAudioMeasurementTests`).
- Host JNI shared library: built; `nativeSet3D`, `nativeSetSubBass`, `nativeSetSurround` and `nativeSetMasterGain` exports verified.
- Kotlin AudiaDSP wrapper: compiled with a minimal Android `Build` stub.
- Kotlin DSP fallback/primitives: compiled with minimal model/wrapper stubs.
- Standalone Java JNI wrapper: compiled with `javac`.

Selected signal measurements from the included report:

- Master Gain requested -20 / 0 / +20dB: measured -20.00 / +0.00 / +20.00dB.
- Sub-only 32Hz test at the 9dB setting: +4.32dB at 32Hz; -0.02dB at 1kHz.
- Bass-burst test: vocal change -0.11dB; treble change -0.05dB.
- Multi-band bass stress test: 3.05% THD, peak 0.9782 (this is a stress test, not a claim of zero distortion).
- Virtual 7.1 signal tests: Distance, Spread and Volume each changed the binaural output; mono input remained finite and bounded.
- Reverb decay, sub-bass attenuation and damping tests passed.

Full console output is in `AudiaDSP/reports/`.

## Not verified

- Full Android Gradle build and APK packaging were not completed in this environment (Android SDK/Gradle distribution unavailable).
- Android ABI-specific NDK builds were not run; the JNI shared library built on the host only.
- No physical Android device or headphone listening test was performed.
- The Compose UI and repository wiring are included in source but were not validated by a complete Android app build.

Therefore this archive is an updated **source project**, not a verified installable APK or a device-certified audio result. Do not interpret host signal tests as proof of subjective sound quality.
