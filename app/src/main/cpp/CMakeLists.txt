cmake_minimum_required(VERSION 3.19)
project(tavern_sd LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if (NOT DEFINED SD_CPP_DIR)
    message(FATAL_ERROR "Set -DSD_CPP_DIR=/path/to/stable-diffusion.cpp")
endif()

set(SD_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(SD_BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(SD_BUILD_SHARED_GGML_LIB OFF CACHE BOOL "" FORCE)
set(SD_WEBP OFF CACHE BOOL "" FORCE)
set(SD_WEBM OFF CACHE BOOL "" FORCE)
set(SD_OPENSSL OFF CACHE BOOL "" FORCE)
set(SD_BUILD_PCH OFF CACHE BOOL "" FORCE)
set(SD_VULKAN ON CACHE BOOL "" FORCE)
set(GGML_VULKAN ON CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE OFF CACHE BOOL "" FORCE)

add_subdirectory("${SD_CPP_DIR}" "${CMAKE_BINARY_DIR}/sd_cpp" EXCLUDE_FROM_ALL)

add_library(tavern_sd SHARED
    tavern_sd_jni.cpp
)

target_include_directories(tavern_sd PRIVATE
    "${SD_CPP_DIR}/include"
    "${SD_CPP_DIR}/ggml/include"
)

target_link_libraries(tavern_sd PRIVATE
    stable-diffusion
    ggml
    log
    android
)

# Strip unused sections for compact APK size
target_compile_options(tavern_sd PRIVATE -O3 -ffunction-sections -fdata-sections)
target_link_options(tavern_sd PRIVATE -Wl,--gc-sections)
