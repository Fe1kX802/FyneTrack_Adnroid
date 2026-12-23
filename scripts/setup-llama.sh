#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LLAMA_DIR="$ROOT/libs/llama.kt"
LLAMA_COMMIT="d3c306d60007a714d820cb50c76086bc07aec055"

command -v git >/dev/null 2>&1 || { echo "Git is required." >&2; exit 1; }
command -v bash >/dev/null 2>&1 || { echo "Bash is required." >&2; exit 1; }

mkdir -p "$ROOT/libs"

if [ ! -d "$LLAMA_DIR/.git" ]; then
  git clone https://github.com/tensai-app/llama.kt "$LLAMA_DIR"
fi

git -C "$LLAMA_DIR" fetch origin "$LLAMA_COMMIT"
git -C "$LLAMA_DIR" checkout --detach "$LLAMA_COMMIT"
git -C "$LLAMA_DIR" submodule sync --recursive
git -C "$LLAMA_DIR" submodule update --init --recursive
bash "$LLAMA_DIR/scripts/bootstrap.sh"

NATIVE_CMAKE="$LLAMA_DIR/llama-kt/src/main/cpp/CMakeLists.txt"
if [ ! -f "$NATIVE_CMAKE" ]; then
  echo "llama.kt native CMakeLists.txt was not generated." >&2
  exit 1
fi
PATCHED_CMAKE="${NATIVE_CMAKE}.tmp"
sed \
  -e 's/# ARM64 target — armv8.2-a+dotprod only (no i8mm \/ no smmla)/# ARM64 baseline target — ARMv8-A for Cortex-A53\/A73 and newer/' \
  -e '/# i8mm (ARMv8.6) is NOT present/d' \
  -e '/# → keeping +i8mm here causes SIGILL/d' \
  -e 's/-march=armv8.2-a+dotprod/-march=armv8-a/' \
  "$NATIVE_CMAKE" > "$PATCHED_CMAKE"
mv "$PATCHED_CMAKE" "$NATIVE_CMAKE"
if ! grep -Fq -- "-march=armv8-a" "$NATIVE_CMAKE" || grep -Fq -- "+dotprod" "$NATIVE_CMAKE"; then
  echo "llama.kt must use the ARMv8-A baseline for broad Redmi compatibility." >&2
  exit 1
fi
echo "Qwen native target: $(grep -F -- '-march=' "$NATIVE_CMAKE" | tail -n 1)"

if [ -z "${ANDROID_HOME:-}" ]; then
  echo "ANDROID_HOME must point to the installed Android SDK." >&2
  exit 1
fi

if [ -x "$ANDROID_HOME/cmake/3.22.1/bin/cmake" ]; then
  PATH="$ANDROID_HOME/cmake/3.22.1/bin:$PATH"
  export PATH
fi

command -v cmake >/dev/null 2>&1 || { echo "CMake is required to build the Android OpenCL loader." >&2; exit 1; }
bash "$LLAMA_DIR/scripts/build-opencl.sh"

OPENCL_LOADER="$LLAMA_DIR/llama-kt/src/main/jniLibs/arm64-v8a/libOpenCL.so"
if [ ! -s "$OPENCL_LOADER" ]; then
  echo "Android OpenCL loader was not produced: $OPENCL_LOADER" >&2
  exit 1
fi

printf '\nllama.kt pinned at %s.\n' "$LLAMA_COMMIT"
printf 'Next: install Android NDK 27.2.12479018 and JDK 21, sync Gradle, then build for arm64-v8a.\n'
