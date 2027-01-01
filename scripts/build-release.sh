#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${FYNE_RELEASE_KEYSTORE:?Path to the EXISTING production keystore}"
: "${FYNE_RELEASE_STORE_PASSWORD:?Set the store password in your local environment}"
: "${FYNE_RELEASE_KEY_ALIAS:?Set the existing production key alias}"
: "${FYNE_RELEASE_KEY_PASSWORD:?Set the key password in your local environment}"
: "${FYNE_PRIVACY_POLICY_URL:?Set the published HTTPS privacy policy}"
[[ -f "$FYNE_RELEASE_KEYSTORE" ]] || { echo "Keystore not found." >&2; exit 1; }
export FYNE_RELEASE_KEYSTORE="$(cd "$(dirname "$FYNE_RELEASE_KEYSTORE")" && pwd)/$(basename "$FYNE_RELEASE_KEYSTORE")"
[[ "$FYNE_PRIVACY_POLICY_URL" == https://* ]] || { echo "Privacy policy must use HTTPS." >&2; exit 1; }
# No key generation, no uploads, no changes to store or GitHub release.
bash scripts/setup-llama.sh
./gradlew --no-daemon :app:verifyProductionSigning
./gradlew --no-daemon :app:testStandardDebugUnitTest :app:testQwenDebugUnitTest :app:assembleStandardRelease :app:assembleQwenRelease
echo "Signed release candidates: app/build/outputs/apk/{standard,qwen}/release/"
