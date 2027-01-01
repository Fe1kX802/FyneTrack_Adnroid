#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${FYNE_RELEASE_KEYSTORE:?Path to the EXISTING production keystore}"
: "${FYNE_RELEASE_STORE_PASSWORD:?Set the store password in your local environment}"
: "${FYNE_RELEASE_KEY_ALIAS:?Set the existing production key alias}"
: "${FYNE_RELEASE_KEY_PASSWORD:?Set the key password in your local environment}"
: "${FYNE_PRIVACY_POLICY_URL:?Set the published HTTPS privacy policy}"
: "${FYNE_RELEASE_CERT_SHA256:?SHA-256 certificate fingerprint of the previously published APK}"
[[ -f "$FYNE_RELEASE_KEYSTORE" ]] || { echo "Keystore not found." >&2; exit 1; }
export FYNE_RELEASE_KEYSTORE="$(cd "$(dirname "$FYNE_RELEASE_KEYSTORE")" && pwd)/$(basename "$FYNE_RELEASE_KEYSTORE")"
[[ "$FYNE_PRIVACY_POLICY_URL" == https://* ]] || { echo "Privacy policy must use HTTPS." >&2; exit 1; }
# Resolve Android build tools explicitly. Do not select an arbitrary version.
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK_ROOT" && -f local.properties ]]; then
  SDK_ROOT="$(sed -n 's/^sdk.dir=//p' local.properties | head -n 1)"
fi
if [[ -z "$SDK_ROOT" && -d "$HOME/Library/Android/sdk" ]]; then SDK_ROOT="$HOME/Library/Android/sdk"; fi
if [[ -z "$SDK_ROOT" && -d "$HOME/Android/Sdk" ]]; then SDK_ROOT="$HOME/Android/Sdk"; fi
BUILD_TOOLS="$SDK_ROOT/build-tools/36.0.0"
[[ -x "$BUILD_TOOLS/apksigner" && -x "$BUILD_TOOLS/aapt2" && -x "$BUILD_TOOLS/zipalign" ]] || { echo "Install Android SDK Build Tools 36.0.0." >&2; exit 1; }
export ANDROID_HOME="$SDK_ROOT"
# No key generation, no uploads, no changes to store or GitHub release.
bash scripts/setup-llama.sh
./gradlew --no-daemon :app:verifyProductionSigning
./gradlew --no-daemon :app:testStandardDebugUnitTest :app:testQwenDebugUnitTest :app:assembleStandardRelease :app:assembleQwenRelease
for flavor in standard qwen; do
  apk="app/build/outputs/apk/$flavor/release/app-$flavor-release.apk"
  python3 scripts/verify-release-apk.py --apk "$apk" --flavor "$flavor" \
    --build-tools "$BUILD_TOOLS" --version-code 23500 --version-name 2.3.5 \
    --certificate-sha256 "$FYNE_RELEASE_CERT_SHA256"
done
echo "Verified signed release candidates: app/build/outputs/apk/{standard,qwen}/release/"
echo "Still required: clean install/update and offline Qwen test on a physical ARM64 device."
