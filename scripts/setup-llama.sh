#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LLAMA_DIR="$ROOT/libs/llama.kt"
LLAMA_COMMIT="d3c306d60007a714d820cb50c76086bc07aec055"
NATIVE_STAMP="$LLAMA_COMMIT:armv8-a:16k"

command -v git >/dev/null 2>&1 || { echo "Git is required." >&2; exit 1; }
command -v bash >/dev/null 2>&1 || { echo "Bash is required." >&2; exit 1; }

mkdir -p "$ROOT/libs"

# llama.kt's bootstrap uses GNU sed's "sed -i SCRIPT FILE" form. macOS ships
# BSD sed, whose in-place syntax requires an explicit backup suffix. Put a
# compatibility shim first on PATH so the upstream bootstrap is portable.
if [ "$(uname -s)" = "Darwin" ]; then
  SED_SHIM_DIR="$(mktemp -d "${TMPDIR:-/tmp}/fynetrack-sed-shim.XXXXXX")"
  cat > "$SED_SHIM_DIR/sed" <<'SED_SHIM'
#!/bin/sh
if [ "${1:-}" = "-i" ]; then
  shift
  if [ "${1-}" = "" ]; then shift; fi
  exec /usr/bin/sed -i '' "$@"
fi
case "${1:-}" in
  -i?*)
    extension="${1#-i}"
    shift
    exec /usr/bin/sed -i "$extension" "$@"
    ;;
esac
exec /usr/bin/sed "$@"
SED_SHIM
  cat > "$SED_SHIM_DIR/nproc" <<'NPROC_SHIM'
#!/bin/sh
exec /usr/sbin/sysctl -n hw.logicalcpu
NPROC_SHIM
  chmod +x "$SED_SHIM_DIR/sed" "$SED_SHIM_DIR/nproc"
  PATH="$SED_SHIM_DIR:$PATH"
  export PATH
  trap 'rm -rf "$SED_SHIM_DIR"' EXIT
fi

# Never let git walk up to the application repository when the dependency
# directory exists but its .git metadata is missing.
if [ ! -e "$LLAMA_DIR/.git" ]; then
  if [ -e "$LLAMA_DIR" ]; then
    echo "Incomplete llama.kt checkout: $LLAMA_DIR. Move this directory aside and retry." >&2
    exit 1
  fi
  git clone https://github.com/tensai-app/llama.kt "$LLAMA_DIR"
fi
if [ "$(git -C "$LLAMA_DIR" rev-parse --show-toplevel)" != "$(cd "$LLAMA_DIR" && pwd -P)" ]; then
  echo "Refusing to modify a checkout outside the pinned llama.kt directory." >&2
  exit 1
fi

STAMP="$LLAMA_DIR/.fynetrack-native-ready"
rm -f "$STAMP"
git -C "$LLAMA_DIR" fetch origin "$LLAMA_COMMIT"
git -C "$LLAMA_DIR" checkout --force --detach "$LLAMA_COMMIT"
git -C "$LLAMA_DIR" submodule sync --recursive
git -C "$LLAMA_DIR" submodule update --init --recursive --force

# Resolve the SDK before bootstrap: its shader-generation step also needs CMake.
if [ -z "${ANDROID_HOME:-}" ] && [ -n "${ANDROID_SDK_ROOT:-}" ]; then
  ANDROID_HOME="$ANDROID_SDK_ROOT"
  export ANDROID_HOME
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -f "$ROOT/local.properties" ]; then
  ANDROID_HOME="$(sed -n 's/^sdk.dir=//p' "$ROOT/local.properties" | head -n 1)"
  export ANDROID_HOME
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Library/Android/sdk" ]; then
  ANDROID_HOME="$HOME/Library/Android/sdk"
  export ANDROID_HOME
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Android/Sdk" ]; then
  ANDROID_HOME="$HOME/Android/Sdk"
  export ANDROID_HOME
fi
if [ -z "${ANDROID_HOME:-}" ]; then
  echo "Android SDK was not found. Set ANDROID_HOME or add sdk.dir to local.properties." >&2
  exit 1
fi
if [ ! -d "$ANDROID_HOME/ndk/27.2.12479018" ]; then
  echo "Android NDK 27.2.12479018 was not found under $ANDROID_HOME/ndk." >&2
  exit 1
fi
if [ -x "$ANDROID_HOME/cmake/3.22.1/bin/cmake" ]; then
  PATH="$ANDROID_HOME/cmake/3.22.1/bin:$PATH"
  export PATH
fi
# Android Studio's Gradle daemon and Finder-launched terminals do not inherit
# the CI runner's PATH. Find glslc in the actual installed NDK.
GLSLC="$(find "$ANDROID_HOME/ndk/27.2.12479018" -type f -name glslc -print -quit)"
if [ -z "$GLSLC" ] || [ ! -x "$GLSLC" ]; then
  echo "glslc not found in Android NDK 27.2.12479018." >&2
  exit 1
fi
PATH="$(dirname "$GLSLC"):$PATH"
export PATH
if ! "$GLSLC" --version >/dev/null; then
  echo "The NDK shader compiler cannot run on this host. On Apple Silicon check Rosetta and the installed NDK." >&2
  exit 1
fi
command -v cmake >/dev/null || { echo "Install Android SDK CMake 3.22.1." >&2; exit 1; }
# A successful preparation must match this pin AND the generated files.
# Remove only generated, untracked vendored C++ files. Tracked JNI glue and
# CMakeLists.txt remain intact; bootstrap recreates the generated sources.
git -C "$LLAMA_DIR" clean -fdx -- llama-kt/src/main/cpp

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
# The NDK r27 default can produce 4 KiB-aligned ELF segments. A 16 KiB
# linker page also runs on older 4 KiB Android devices.
grep -Fq 'target_link_options(llamakt PRIVATE' "$NATIVE_CMAKE"
printf '\ntarget_link_options(llamakt PRIVATE -Wl,-z,max-page-size=16384)\n' >> "$NATIVE_CMAKE"
if ! grep -Fq -- "-march=armv8-a" "$NATIVE_CMAKE" || grep -Fq -- "+dotprod" "$NATIVE_CMAKE"; then
  echo "llama.kt must use the ARMv8-A baseline for broad Redmi compatibility." >&2
  exit 1
fi
echo "Qwen native target: $(grep -F -- '-march=' "$NATIVE_CMAKE" | tail -n 1)"

# Fail here with a useful message instead of allowing hundreds of opaque C++
# errors if the vendored GGML namespace rewrite did not complete.
CPP_DIR="$LLAMA_DIR/llama-kt/src/main/cpp"
require_symbol() {
  local file="$1"
  local symbol="$2"
  if ! grep -Fq -- "$symbol" "$file"; then
    echo "Generated llama.kt source is inconsistent: $file is missing $symbol." >&2
    echo "The native source bootstrap did not apply the LM_GGML namespace rewrite." >&2
    exit 1
  fi
}
require_symbol "$CPP_DIR/ggml.h" "LM_GGML_ROPE_TYPE_NEOX"
require_symbol "$CPP_DIR/ggml.h" "lm_ggml_type"
require_symbol "$CPP_DIR/ggml.h" "lm_ggml_abort_callback"
require_symbol "$CPP_DIR/ggml-backend.h" "lm_ggml_backend_buffer_type_t"
require_symbol "$CPP_DIR/ggml-backend.h" "lm_ggml_backend_dev_t"
require_symbol "$CPP_DIR/ggml-backend.h" "lm_ggml_backend_sched_eval_callback"
require_symbol "$CPP_DIR/ggml-cpu.h" "lm_ggml_threadpool_t"
require_symbol "$CPP_DIR/llama.h" "lm_ggml_backend_buffer_type_t"
echo "Verified generated GGML headers use the LM_GGML namespace."


command -v cmake >/dev/null 2>&1 || { echo "CMake is required to build the Android OpenCL loader." >&2; exit 1; }
OPENCL_SCRIPT="$LLAMA_DIR/scripts/build-opencl.sh"
grep -Fq -- '-DANDROID_ABI=$ABI' "$OPENCL_SCRIPT"
sed 's/-DANDROID_ABI=$ABI/-DANDROID_ABI=$ABI -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON/' "$OPENCL_SCRIPT" > "$OPENCL_SCRIPT.fyne"
mv "$OPENCL_SCRIPT.fyne" "$OPENCL_SCRIPT"
bash "$OPENCL_SCRIPT"

OPENCL_LOADER="$LLAMA_DIR/llama-kt/src/main/jniLibs/arm64-v8a/libOpenCL.so"
if [ ! -s "$OPENCL_LOADER" ]; then
  echo "Android OpenCL loader was not produced: $OPENCL_LOADER" >&2
  exit 1
fi

# Reject stale CMake object/dependency metadata referencing the old GGML headers.
# These directories belong only to the generated third-party build.
rm -rf "$LLAMA_DIR/llama-kt/.cxx" "$LLAMA_DIR/llama-kt/build/intermediates/cxx"
printf '%s\n' "$NATIVE_STAMP" > "$STAMP"
printf '\nllama.kt pinned at %s.\n' "$LLAMA_COMMIT"
printf 'Next: install Android NDK 27.2.12479018 and JDK 21, sync Gradle, then build for arm64-v8a.\n'
