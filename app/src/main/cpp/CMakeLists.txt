cmake_minimum_required(VERSION 3.22.1)
project("osraworm" CXX)

set(CMAKE_CXX_STANDARD 17)

# Prebuilt llama.cpp / whisper.cpp shared libraries live in
#   app/src/main/jniLibs/<abi>/
# (that folder is also what Gradle packages into the APK, so one copy
# serves both the linker and the packaging step).
# See README.md ("Building the AI libraries") or the GitHub Actions
# workflow, which builds them automatically on every push.
set(PREBUILT_DIR ${CMAKE_SOURCE_DIR}/../../../jniLibs/${ANDROID_ABI})

add_library(llama SHARED IMPORTED)
set_target_properties(llama PROPERTIES IMPORTED_LOCATION ${PREBUILT_DIR}/libllama.so)

add_library(whisper SHARED IMPORTED)
set_target_properties(whisper PROPERTIES IMPORTED_LOCATION ${PREBUILT_DIR}/libwhisper.so)

# Our thin JNI bridge over both libraries.
add_library(osraworm SHARED
        llama_jni.cpp
        whisper_jni.cpp)

target_include_directories(osraworm PRIVATE
        ${CMAKE_SOURCE_DIR}/include/llama.cpp
        ${CMAKE_SOURCE_DIR}/include/whisper.cpp)

target_link_libraries(osraworm
        llama
        whisper
        log
        android)
