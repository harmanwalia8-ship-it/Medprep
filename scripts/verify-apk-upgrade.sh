#!/usr/bin/env bash
# Usage: bash scripts/verify-apk-upgrade.sh current-installation.apk new-candidate.apk
# Compares the installed/original APK and candidate without needing a private signing key.
set -euo pipefail
if [ "$#" -ne 2 ]; then
  echo "Usage: bash scripts/verify-apk-upgrade.sh OLD_APK CANDIDATE_APK" >&2
  exit 2
fi
OLD="$1"
NEW="$2"
for apk in "$OLD" "$NEW"; do
  if [ ! -s "$apk" ]; then echo "Missing APK: $apk" >&2; exit 2; fi
done
find_tool() {
  local name="$1"
  if command -v "$name" >/dev/null 2>&1; then command -v "$name"; return; fi
  if [ -n "${ANDROID_HOME:-}" ]; then
    find "$ANDROID_HOME/build-tools" -type f -name "$name" | sort -V | tail -n 1
  fi
}
AAPT="${AAPT:-$(find_tool aapt)}"
APKSIGNER="${APKSIGNER:-$(find_tool apksigner)}"
if [ -z "$AAPT" ] || [ -z "$APKSIGNER" ]; then
  echo "Install Android SDK build-tools (aapt + apksigner) or set AAPT and APKSIGNER." >&2
  exit 2
fi
badging() { "$AAPT" dump badging "$1" | grep '^package:'; }
package() { badging "$1" | sed -nE "s/^package: name='([^']+)'.*/\1/p"; }
version_code() { badging "$1" | sed -nE "s/^package:.*versionCode='([0-9]+)'.*/\1/p"; }
cert() {
  "$APKSIGNER" verify --print-certs "$1" |
    sed -n 's/^Signer #1 certificate SHA-256 digest: //p' |
    tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]'
}
OLD_PACKAGE="$(package "$OLD")"
NEW_PACKAGE="$(package "$NEW")"
OLD_VERSION="$(version_code "$OLD")"
NEW_VERSION="$(version_code "$NEW")"
OLD_CERT="$(cert "$OLD")"
NEW_CERT="$(cert "$NEW")"
if [ -z "$OLD_PACKAGE" ] || [ -z "$NEW_PACKAGE" ] || [ "$OLD_PACKAGE" != "$NEW_PACKAGE" ]; then
  echo "BLOCKED: package names differ; this is not an in-place Android update." >&2
  exit 1
fi
if ! [[ "$OLD_VERSION" =~ ^[0-9]+$ && "$NEW_VERSION" =~ ^[0-9]+$ ]] ||
   [ "$NEW_VERSION" -le "$OLD_VERSION" ]; then
  echo "BLOCKED: new versionCode must exceed the currently installed versionCode." >&2
  exit 1
fi
if [ "${#OLD_CERT}" -ne 64 ] || [ "$OLD_CERT" != "$NEW_CERT" ]; then
  echo "BLOCKED: signing certificate mismatch; installing may require uninstalling and losing app-private data." >&2
  exit 1
fi
echo "PASS: APK update compatible — $OLD_PACKAGE, versionCode $OLD_VERSION -> $NEW_VERSION, same signing SHA-256."
echo "Note: This checks APK metadata only; back up study data before updating and test on-device."
