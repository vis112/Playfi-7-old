# XPlayer 3D — Original DSP Reference Findings

**Source inspected:** `Original-file-XPlayer_3D.apk` supplied in this conversation  
**Native library inspected:** `lib/arm64-v8a/libdsp.so`  
**Architecture:** ELF 64-bit AArch64 (ARM64)  
**Build ID:** `4289e2bedee13a4e6e1bd6eec12e9d4daae9af7a`  
**Purpose:** Technical description of the original APK's observable DSP structure for clean-room implementation. This document does not contain copied proprietary source code or a replacement implementation.

---

## 1. Native symbols confirmed in the APK

The ARM64 shared library retains exported C++ symbols. The following functions were confirmed from its ELF dynamic symbol table and demangled names.

| Component | Original exported function | Address | Size |
|---|---|---:|---:|
| Biquad | `Biquad::processBiquad(float*, int, int)` | `0x5b30` | 132 bytes |
| Band-pass | `BandPassFilter::setParameters(float, float)` | `0x5c14` | 216 bytes |
| Band-pass | `BandPassFilter::reset(float)` | `0x5cf0` | 16 bytes |
| Bass | `BassBoost::setParameters(float, float, float, Equilizer*)` | `0x5d68` | 552 bytes |
| Bass | `BassBoost::reset(float, Equilizer*)` | `0x5fb0` | 20 bytes |
| Bass | `BassBoost::processData(float*, int, int)` | `0x5fc4` | 8 bytes |
| Treble | `TrebleBoost::setParameters(float, float, float)` | `0x602c` | 312 bytes |
| Treble | `TrebleBoost::reset(float)` | `0x616c` | 20 bytes |
| Treble | `TrebleBoost::processData(float*, int, int)` | `0x6180` | 80 bytes |
| EQ | `Equilizer::setParameters(int, float, float, float)` | `0x69b8` | 300 bytes |
| EQ | `Equilizer::reset(float)` | `0x6b84` | 88 bytes |
| EQ | `Equilizer::processDataLowRange(float*, int)` | `0x6bdc` | 172 bytes |
| EQ | `Equilizer::processDataMidRange(float*, int)` | `0x6c88` | 216 bytes |
| EQ | `Equilizer::processDataHighRange(float*, int)` | `0x6d60` | 228 bytes |
| EQ | `Equilizer::getFrequency(int)` | `0x6e50` | 12 bytes |
| EQ | `Equilizer::getGain(int)` | `0x6e5c` | 12 bytes |
| EQ | `Equilizer::getQ(int)` | `0x6e68` | 12 bytes |
| Compressor | `Compressor::process(float*, int)` | `0x9078` | 72 bytes |

The library also exports separate global state symbols for left/right bass and treble processing, including `bassBoost_Left`, `bassBoost_Right`, `trebleBoost_Left` and `trebleBoost_Right`.

## 2. Original Equalizer mechanism

### Confirmed observations

- The EQ exposes per-band getters for frequency, gain and Q.
- `Equilizer::setParameters` accepts an integer band index and three floating-point parameters.
- Its ARM64 routine stores the supplied frequency and gain/Q-related parameters in indexed per-band storage.
- The routine uses `pow`, `sin` and `cos` when calculating filter coefficients.
- The disassembly contains the familiar `10^(gain/40)`-style peaking-filter amplitude calculation, followed by frequency-dependent trigonometric coefficient calculations.
- EQ processing is divided into three separate methods: low-range, mid-range and high-range processing.
- The low/mid/high functions process a sample buffer rather than exposing a single UI-only gain operation.

### What this does not establish

The exported function signature alone does not prove the exact number of EQ bands, the UI frequency list, default gains, or the precise Q convention used by every preset. Those details should be read from the APK's Java/Kotlin layer and runtime configuration before being asserted.

## 3. Original Bass Booster mechanism

### Confirmed observations from ARM64 disassembly

The original exported setup function is:

`BassBoost::setParameters(float, float, float, Equilizer*)`

Its implementation:

1. Stores two of its incoming float parameters in the BassBoost object.
2. Checks whether the supplied `Equilizer*` is null.
3. When an EQ object is available, calls `Equilizer::getGain(0)`, `getGain(1)` and `getGain(2)`.
4. Adds those three gain values together.
5. Combines that sum with another supplied parameter using a multiply-add operation with `0.5` as the multiplier.
6. Uses the result in the subsequent coefficient calculation.
7. Selects a frequency-related constant based on the gains of the first three EQ bands when the explicit frequency-related parameter is zero.
8. The constants visible in the disassembly are 125, 64 and 32 (decimal). The branch associated with the third EQ band selects 125; the branch associated with the second selects 64; the branch associated with the first selects 32.
9. Uses `sin`, `cos`, `exp` and `sqrt` in calculating the filter coefficients.
10. Writes the resulting coefficients into an allocated filter-state object.

The function therefore has a real dependency on the first three EQ band gains. It is not merely a standalone bass-strength setting followed by an unrelated low-shelf filter.

### Bass processing path

`BassBoost::processData(float*, int, int)` loads the BassBoost object's filter-state pointer and forwards the buffer processing to `Biquad::processBiquad(float*, int, int)`.

This confirms that the bass stage uses the shared Biquad processing routine.

### Important qualification

The disassembly confirms the data dependencies and branch constants above. It does not, by itself, establish every user-facing control mapping or the intended acoustic meaning of each input float. Do not invent names such as “strength”, “Q” or “center frequency” for arguments until the Java/JNI call sites and UI parameter mapping have been traced.

## 4. Original Biquad processing

`Biquad::processBiquad(float*, int, int)` is an in-place sample-buffer routine.

The ARM64 instructions show:

- Multiple stored filter coefficients are loaded from the Biquad object.
- Two stored delay/state values are read and updated during each sample iteration.
- The current input sample and previous state values are combined using floating-point multiply-add operations.
- The processed sample is written back into the input buffer.
- Processing continues across the requested index range.

This is consistent with a stateful second-order IIR/biquad filter. The exact internal state naming and topology should be confirmed by tracing coefficient writes and state offsets together, not guessed from the function name alone.

## 5. Original processing order observed in JNI

The JNI entry point `Java_com_tamalbasak_musicplayer_DSPManager_processData` contains calls to the following DSP stages.

A visible processing path includes:

1. `BassBoost::processData`
2. `Compressor::process`
3. `LowPass::processData`
4. Optional `Virtual3D::processData`
5. `Equilizer::processDataMidRange`
6. Further conditional EQ high-range / band-pass processing paths

A second branch also invokes a BassBoost → Compressor → LowPass sequence using another channel's state. The JNI routine contains channel/mode-dependent branches, so this list should not be treated as one universal ordering for every mode and channel.

The EQ implementation itself separates low-, mid- and high-range processing. Its full ordering and conditions need to be traced across the complete JNI function before implementing an exact pipeline clone.

## 6. Other original DSP components confirmed

The same native library exports:

- `TrebleBoost` with independent parameter setup, reset and process functions.
- `BandPassFilter` with parameter setup and reset functions.
- `LowPass` with parameter setup and processing functions.
- `HighPass` with parameter setup and processing functions.
- `Compressor` with initialization, processing and internal envelope/buffer-related methods.
- `Virtual3D::processData` for a separate spatial processing stage.

These are distinct components in the native library. Do not assume that every component is necessarily enabled in every playback mode.

## 7. Clean-room implementation requirements for PlayFi

Use the observations above as a behavioural reference, not as permission to copy the binary or its implementation.

For PlayFi:

1. Keep the existing 23-band Equalizer and existing AudiaDSP architecture.
2. Trace PlayFi's existing bass parameter setters and EQ gain storage.
3. Implement an original BassBoost parameter calculation that consumes the relevant first three EQ band gains, following the verified dependency and branch behaviour where it can be justified.
4. Preserve the user's independent bass controls; do not overwrite a user setting as a side effect of EQ changes.
5. Keep left/right filter state independent.
6. Keep the existing C++ and Kotlin processing paths behaviourally consistent.
7. Add tests that prove changing EQ bands 0, 1 and 2 updates the derived bass parameters, while unrelated bands do not accidentally change them.
8. Verify frequency response and clipping behaviour with generated test signals.
9. Do not claim bit-for-bit equivalence unless the reference behaviour has been measured and compared under controlled conditions.

## 8. Source limitations and provenance

This report was produced by inspecting the supplied APK's ARM64 ELF metadata, exported dynamic symbols, string table and selected ARM64 disassembly ranges.

It is a technical description of observed behaviour. It intentionally excludes copied native machine-code listings, proprietary source code, and any attempt to reconstruct or redistribute XPlayer's `libdsp.so`.

Where the APK's exported symbols or inspected disassembly do not establish a fact, the report marks it as unknown rather than filling the gap with assumptions.
