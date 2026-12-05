#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
mkdir -p libs
if [ ! -d libs/llama.kt/.git ]; then
  git clone https://github.com/tensai-app/llama.kt libs/llama.kt
fi
git -C libs/llama.kt submodule update --init --recursive
bash libs/llama.kt/scripts/bootstrap.sh
printf '\nllama.kt sources are prepared. Re-sync Gradle in Android Studio and build for arm64-v8a.\n'
