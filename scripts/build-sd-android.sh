#!/usr/bin/env bash
set -euo pipefail

# Builds libtavern_sd.so (stable-diffusion.cpp + GGML Vulkan GPU + ARM64 FP16/DotProd/I8MM CPU)
# for Android arm64-v8a (Snapdragon 8 Gen 5 / 8 Elite / modern Android flagships).

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/ndk/* 2>/dev/null | sort -V | tail -n 1)}}"
SD_CPP_DIR="${SD_CPP_DIR:-/tmp/sd-cpp-probe}"
BUILD_DIR="${BUILD_DIR:-/tmp/tavern-sd-build-arm64}"
OUT_DIR="$ROOT_DIR/app/src/main/jniLibs/arm64-v8a"

if [ ! -d "$NDK_DIR" ]; then
  echo "Android NDK not found. Set ANDROID_NDK_HOME." >&2
  exit 1
fi

if [ ! -d "$SD_CPP_DIR/include" ]; then
  echo "Cloning stable-diffusion.cpp into $SD_CPP_DIR..."
  git clone --depth 1 --recursive --shallow-submodules https://github.com/leejet/stable-diffusion.cpp.git "$SD_CPP_DIR"
fi

GLSLC="$(command -v glslc || echo "$NDK_DIR/shader-tools/linux-x86_64/glslc")"
SPIRV_DIR="${SPIRV_HEADERS_DIR:-/usr/share/cmake/SPIRV-Headers}"
VK_HOST_INC="${VULKAN_INCLUDE_DIR:-/usr/include}"
VK_LIB="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/28/libvulkan.so"

echo "NDK:   $NDK_DIR"
echo "GLSLC: $GLSLC"
echo "SD:    $SD_CPP_DIR"

mkdir -p "$BUILD_DIR/vk_inc"
ln -sfn "$VK_HOST_INC/vulkan" "$BUILD_DIR/vk_inc/vulkan"
if [ -d "$VK_HOST_INC/vk_video" ]; then
  ln -sfn "$VK_HOST_INC/vk_video" "$BUILD_DIR/vk_inc/vk_video"
fi
if [ -d "$VK_HOST_INC/spirv" ]; then
  ln -sfn "$VK_HOST_INC/spirv" "$BUILD_DIR/vk_inc/spirv"
fi

cmake -S "$ROOT_DIR/app/src/main/cpp" -B "$BUILD_DIR" -G Ninja \
  -DSD_CPP_DIR="$SD_CPP_DIR" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK_DIR/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-28 \
  -DANDROID_STL=c++_static \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_FIND_ROOT_PATH_MODE_PACKAGE=BOTH \
  -DSPIRV-Headers_DIR="$SPIRV_DIR" \
  -DVulkan_INCLUDE_DIR="$BUILD_DIR/vk_inc" \
  -DVulkan_GLSLC_EXECUTABLE="$GLSLC" \
  -DVulkan_LIBRARY="$VK_LIB" \
  -DCMAKE_CXX_FLAGS="-march=armv8.2-a+fp16+dotprod+i8mm -I$BUILD_DIR/vk_inc" \
  -DCMAKE_C_FLAGS="-march=armv8.2-a+fp16+dotprod+i8mm"

cmake --build "$BUILD_DIR" --target tavern_sd -j "$(nproc)"

mkdir -p "$OUT_DIR"
cp "$BUILD_DIR/libtavern_sd.so" "$OUT_DIR/libtavern_sd.so"
"$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$OUT_DIR/libtavern_sd.so"

ls -lh "$OUT_DIR/libtavern_sd.so"
"$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" -d "$OUT_DIR/libtavern_sd.so" | grep NEEDED || true
