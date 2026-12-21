cmake_minimum_required(VERSION 3.22.1)
project(rava_audio_engine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)
find_library(log-lib log)

add_library(rava_audio_engine SHARED
    jitter_buffer.cpp
    audio_engine.cpp
    rava_audio_jni.cpp
)

target_compile_options(rava_audio_engine PRIVATE
    -Wall
    -Wextra
    -Werror=return-type
    -O3
)

target_link_options(rava_audio_engine PRIVATE "-Wl,-z,max-page-size=16384")

target_link_libraries(rava_audio_engine
    oboe::oboe
    ${log-lib}
)
