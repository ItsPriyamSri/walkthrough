cmake_minimum_required(VERSION 3.22.1)
project(walkthrough_llama LANGUAGES C CXX)

# NDK 28.2.13676358, minSdk 26. Deliberately target baseline ARMv8-A:
# no dotprod, i8mm, FP16 arithmetic, GPU driver, or dynamic backend requirement.
if(ANDROID AND NOT ANDROID_ABI STREQUAL "arm64-v8a")
    message(FATAL_ERROR "Walkthrough's native engine supports arm64-v8a only")
endif()
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "Static embedded dependencies" FORCE)
foreach(option_name IN ITEMS
        LLAMA_BUILD_COMMON LLAMA_BUILD_TESTS LLAMA_BUILD_TOOLS LLAMA_BUILD_EXAMPLES
        LLAMA_BUILD_SERVER LLAMA_BUILD_APP LLAMA_BUILD_UI LLAMA_TOOLS_INSTALL
        LLAMA_TESTS_INSTALL LLAMA_CURL LLAMA_OPENSSL LLAMA_SUBPROCESS LLAMA_LLGUIDANCE
        MTMD_VIDEO GGML_NATIVE GGML_OPENMP GGML_BACKEND_DL GGML_CPU_ALL_VARIANTS
        GGML_CPU_KLEIDIAI GGML_LLAMAFILE GGML_BLAS GGML_ACCELERATE GGML_METAL
        GGML_CUDA GGML_VULKAN GGML_OPENCL GGML_RPC GGML_SYCL GGML_CANN GGML_MUSA
        GGML_CCACHE)
    set(${option_name} OFF CACHE BOOL "Disabled for embedded CPU engine" FORCE)
endforeach()
set(GGML_CPU ON CACHE BOOL "CPU backend" FORCE)
set(GGML_CPU_ARM_ARCH "armv8-a" CACHE STRING "Baseline Android arm64" FORCE)
set(LLAMA_BUILD_MTMD ON CACHE BOOL "Standalone multimodal library" FORCE)

include(FetchContent)
# Official ggml-org source. APIs in llama_bridge.cpp are verified against this
# exact revision; do not update independently of the bridge and native tests.
# Archive SHA-256 avoids mutable tags and requires no git checkout at build time.
FetchContent_Declare(llama_cpp
    URL https://codeload.github.com/ggml-org/llama.cpp/tar.gz/dd3417bdc5072487e8d3b2e2e631de29eefd3c23
    URL_HASH SHA256=4eeb7018dba3c693d9b9756b2052c50bab1f4bb7865898ba4ce8fd8d5f158099
)
FetchContent_MakeAvailable(llama_cpp)

add_library(walkthrough_llama SHARED llama_bridge.cpp)
target_link_libraries(walkthrough_llama PRIVATE mtmd llama)
target_compile_options(walkthrough_llama PRIVATE -Wall -Wextra -Werror)
# Hide embedded libraries; only JNI entry points belong to the public ABI.
target_link_options(walkthrough_llama PRIVATE "-Wl,--exclude-libs,ALL")
if(ANDROID)
    # Explicitly compatible with Android 16 KiB page-size devices too.
    target_link_options(walkthrough_llama PRIVATE "-Wl,-z,max-page-size=16384")
else()
    # Allows a host JNI smoke test without modifying Android Gradle configuration.
    find_package(JNI REQUIRED)
    target_include_directories(walkthrough_llama PRIVATE ${JNI_INCLUDE_DIRS})
endif()
