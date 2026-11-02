#!/usr/bin/env bash
set -euo pipefail
: "${KIOSKO_KEYSTORE_FILE:?Set KIOSKO_KEYSTORE_FILE to a keystore outside this repository}"
: "${KIOSKO_KEY_ALIAS:?Set KIOSKO_KEY_ALIAS}"
: "${KIOSKO_KEYSTORE_PASSWORD:?Set KIOSKO_KEYSTORE_PASSWORD in your secret manager}"
: "${KIOSKO_KEY_PASSWORD:?Set KIOSKO_KEY_PASSWORD in your secret manager}"
export KIOSKO_KEYSTORE_FILE="$(realpath "$KIOSKO_KEYSTORE_FILE")"
case "$KIOSKO_KEYSTORE_FILE" in "$(pwd)"/*) echo "Refusing a keystore inside the repository" >&2; exit 2;; esac
[ -f "$KIOSKO_KEYSTORE_FILE" ] || { echo "Keystore not found" >&2; exit 2; }
TASKS=( :app:assembleRelease :apps:bootik:assembleRelease :apps:zipple:assembleRelease :apps:naxa-services:assembleRelease :apps:cotiz:assembleRelease :apps:loyable:assembleRelease :apps:naxa-hotel:assembleRelease )
if [[ -x ./gradlew ]]; then
  ./gradlew "${TASKS[@]}"
elif command -v gradle >/dev/null 2>&1; then
  gradle "${TASKS[@]}"
else
  echo "Gradle or the Gradle Wrapper is required. Install Gradle locally; no download or CI is started by this script." >&2
  exit 2
fi
