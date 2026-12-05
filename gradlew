#!/usr/bin/env sh
# Lightweight wrapper bootstrap. Downloads the pinned Gradle distribution
# without requiring gradle-wrapper.jar in this archive.
set -eu
GRADLE_VERSION="9.3.1"
CACHE_ROOT="${GRADLE_USER_HOME:-$HOME/.gradle}/fyne-track-wrapper"
DIST_DIR="$CACHE_ROOT/gradle-$GRADLE_VERSION"
GRADLE_BIN="$DIST_DIR/gradle-$GRADLE_VERSION/bin/gradle"
if [ ! -x "$GRADLE_BIN" ]; then
  mkdir -p "$CACHE_ROOT"
  ARCHIVE="$CACHE_ROOT/gradle-$GRADLE_VERSION-bin.zip"
  URL="https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
  echo "Downloading Gradle $GRADLE_VERSION..."
  if command -v curl >/dev/null 2>&1; then curl -fL "$URL" -o "$ARCHIVE"
  elif command -v wget >/dev/null 2>&1; then wget -O "$ARCHIVE" "$URL"
  else echo "curl or wget is required" >&2; exit 1; fi
  mkdir -p "$DIST_DIR"
  unzip -q "$ARCHIVE" -d "$DIST_DIR"
  rm -f "$ARCHIVE"
fi
exec "$GRADLE_BIN" "$@"
