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

printf '\nllama.kt pinned at %s.\n' "$LLAMA_COMMIT"
printf 'Next: install Android NDK 27.2.12479018 and JDK 21, sync Gradle, then build for arm64-v8a.\n'
