cmake_minimum_required(VERSION 3.22.1)
project(edubrain_inference LANGUAGES C CXX)

include(FetchContent)

set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
set(GGML_CUDA OFF CACHE BOOL "" FORCE)
set(GGML_METAL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG 50283ac0e2d0eb3ff3b7b12cbf24cb46ffad9abb
    GIT_SHALLOW FALSE
)
FetchContent_MakeAvailable(llama_cpp)

add_library(edubrain_inference SHARED llama_jni.cpp)
target_compile_features(edubrain_inference PRIVATE cxx_std_17)
target_link_libraries(edubrain_inference PRIVATE llama android log)

# Keep the Rust runtime in a small separate library so creating Dispatcher
# tasks does not load the much larger llama.cpp inference library.
add_library(edubrain_rust_core SHARED rust_jni.cpp)
target_compile_features(edubrain_rust_core PRIVATE cxx_std_17)

set(RUST_CORE_LIB "${CMAKE_CURRENT_SOURCE_DIR}/../../../build/rust/libedubrain_core.a")
if(EXISTS "${RUST_CORE_LIB}")
    target_compile_definitions(edubrain_rust_core PRIVATE EDUBRAIN_RUST_CORE_LINKED=1)
    target_link_libraries(edubrain_rust_core PRIVATE "${RUST_CORE_LIB}" log dl m)
else()
    message(STATUS "Rust core archive not found; using safe JNI fallback for local builds.")
    target_link_libraries(edubrain_rust_core PRIVATE log)
endif()
