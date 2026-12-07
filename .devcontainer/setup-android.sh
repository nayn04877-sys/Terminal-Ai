#!/usr/bin/env bash
set -euo pipefail

ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
ANDROID_SDK_ROOT="$ANDROID_HOME"
CMDLINE_URL="https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
export ANDROID_HOME ANDROID_SDK_ROOT

missing_packages=()
for command_name in curl unzip dpkg-deb zip; do
  if ! command -v "$command_name" >/dev/null 2>&1; then
    case "$command_name" in
      dpkg-deb) missing_packages+=(dpkg) ;;
      *) missing_packages+=("$command_name") ;;
    esac
  fi
done
if ((${#missing_packages[@]})); then
  sudo -A apt-get update
  sudo -A apt-get install -y "${missing_packages[@]}"
fi

mkdir -p "$ANDROID_HOME/cmdline-tools"
if [[ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]]; then
  temp_dir="$(mktemp -d)"
  trap 'rm -rf "$temp_dir"' EXIT
  curl -fsSL --retry 3 "$CMDLINE_URL" -o "$temp_dir/cmdline-tools.zip"
  unzip -q "$temp_dir/cmdline-tools.zip" -d "$temp_dir"
  mv "$temp_dir/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi

export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
license_log="$(mktemp)"
set +e
yes | sdkmanager --sdk_root="$ANDROID_HOME" --licenses >"$license_log" 2>&1
license_status=${PIPESTATUS[1]}
set -e
if [[ "$license_status" -ne 0 ]]; then
  cat "$license_log" >&2
  rm -f "$license_log"
  exit "$license_status"
fi
rm -f "$license_log"

sdkmanager --sdk_root="$ANDROID_HOME" \
  "platform-tools" \
  "platforms;android-34" \
  "build-tools;34.0.0" \
  "ndk;26.3.11579264" \
  "cmake;3.22.1"

chmod +x gradlew scripts/fetch-native-assets.sh
./gradlew --version
./scripts/fetch-native-assets.sh
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > local.properties

echo "[ForgeLab] Android build environment ready. Run ./gradlew testDebugUnitTest assembleDebug."
