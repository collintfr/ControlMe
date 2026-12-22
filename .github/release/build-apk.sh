#!/usr/bin/env bash
# Builds the signed APK for a release. semantic-release runs this with the new version, like 1.2.3.
set -euo pipefail
v="$1"
if ! [[ "$v" =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
  echo "The version must look like 1.2.3. This one is $v." >&2
  exit 1
fi
# Android needs a number that goes up with each version. 1.2.3 becomes 10203.
code=$(( BASH_REMATCH[1] * 10000 + BASH_REMATCH[2] * 100 + BASH_REMATCH[3] ))
if [ -z "${KEYSTORE_BASE64:-}" ]; then
  echo "Add the KEYSTORE_BASE64 secret first. The README says how." >&2
  exit 1
fi
export KEYSTORE_FILE="${RUNNER_TEMP:-/tmp}/release.jks"
echo "$KEYSTORE_BASE64" | base64 -d > "$KEYSTORE_FILE"
./gradlew :app:assembleRelease -PversionName="$v" -PversionCode="$code"
mkdir -p out
cp app/build/outputs/apk/release/app-release.apk "out/controlme-$v.apk"
(cd out && sha256sum "controlme-$v.apk" > "controlme-$v.apk.sha256")
