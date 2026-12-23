cmake_minimum_required(VERSION 3.22.1)
project(AudiaDSP VERSION 1.0.0 LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

option(AUDIA_BUILD_TESTS "Build standalone C++ DSP unit and measurement tests" ON)
option(AUDIA_BUILD_JNI "Build Android JNI shared library" ON)

set(AUDIA_CORE_SOURCES
    src/BiquadFilter.cpp
    src/Equalizer.cpp
    src/BassBoost.cpp
    src/TrebleBoost.cpp
    src/StereoControl.cpp
    src/Reverb.cpp
    src/DynamicsProcessor.cpp
    src/DSPProcessor.cpp
)

add_library(audia_dsp_core STATIC ${AUDIA_CORE_SOURCES})

target_include_directories(audia_dsp_core
    PUBLIC
        ${CMAKE_CURRENT_SOURCE_DIR}/include
)

target_compile_features(audia_dsp_core PUBLIC cxx_std_17)

if(MSVC)
    target_compile_options(audia_dsp_core PRIVATE /W4 /O2)
else()
    target_compile_options(audia_dsp_core PRIVATE
        -Wall
        -Wextra
        -Wpedantic
        -Werror=return-type
        -fno-exceptions
        -fno-rtti
        -fvisibility=hidden
        -O2
        -fno-math-errno
        -funroll-loops
    )
endif()

if(ANDROID)
    # Optimize specifically for Android 10+ (API 29+) low-end ARM targets
    if(ANDROID_ABI STREQUAL "armeabi-v7a")
        target_compile_options(audia_dsp_core PRIVATE -mfpu=neon -mfloat-abi=softfp)
    elseif(ANDROID_ABI STREQUAL "arm64-v8a")
        target_compile_options(audia_dsp_core PRIVATE -march=armv8-a)
    endif()
    # 16 KB ELF page alignment support for modern Android devices
    target_link_options(audia_dsp_core INTERFACE "-Wl,-z,max-page-size=16384")
endif()

if(AUDIA_BUILD_JNI)
    if(ANDROID)
        add_library(audia_dsp SHARED android/AudiaJNI.cpp)
        target_link_libraries(audia_dsp PRIVATE audia_dsp_core)
        target_compile_options(audia_dsp PRIVATE
            -Wall
            -Wextra
            -fvisibility=hidden
            -O2
            -fno-math-errno
        )
        target_link_options(audia_dsp PRIVATE "-Wl,-z,max-page-size=16384")
    else()
        find_package(JNI QUIET)
        if(JNI_FOUND)
            add_library(audia_dsp SHARED android/AudiaJNI.cpp)
            target_include_directories(audia_dsp PRIVATE ${JNI_INCLUDE_DIRS})
            target_link_libraries(audia_dsp PRIVATE audia_dsp_core)
            target_compile_options(audia_dsp PRIVATE -Wall -Wextra -O2 -fno-math-errno)
        else()
            message(STATUS "JNI headers not found on host; skipping audia_dsp shared JNI target.")
        endif()
    endif()
endif()

if(AUDIA_BUILD_TESTS AND NOT ANDROID)
    enable_testing()

    add_executable(audia_dsp_tests tests/DSPTests.cpp)
    target_link_libraries(audia_dsp_tests PRIVATE audia_dsp_core)
    target_compile_options(audia_dsp_tests PRIVATE -Wall -Wextra -O2)
    add_test(NAME AudiaDSPUnitTests COMMAND audia_dsp_tests)

    add_executable(audia_measurement_tests tests/AudioMeasurementTests.cpp)
    target_link_libraries(audia_measurement_tests PRIVATE audia_dsp_core)
    target_compile_options(audia_measurement_tests PRIVATE -Wall -Wextra -O2)
    add_test(NAME AudiaAudioMeasurementTests COMMAND audia_measurement_tests)
endif()
