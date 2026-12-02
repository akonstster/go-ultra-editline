cmake_minimum_required(VERSION 3.22)
project(project_whisper LANGUAGES C CXX)
include(FetchContent)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
# Keep machine-specific paths out of native assertions and debug information.
add_compile_options(
    "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=src"
    "-ffile-prefix-map=${CMAKE_CURRENT_BINARY_DIR}=build")
FetchContent_Declare(whisper_upstream
    URL https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/refs/tags/v1.8.2
    URL_HASH SHA256=bcee25589bb8052d9e155369f6759a05729a2022d2a8085c1aa4345108523077)
FetchContent_MakeAvailable(whisper_upstream)
add_library(project_whisper SHARED project_whisper.cpp)
target_link_libraries(project_whisper PRIVATE whisper)
target_link_options(project_whisper PRIVATE "-Wl,-z,max-page-size=16384")
