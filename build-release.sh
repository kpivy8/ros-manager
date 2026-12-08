#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
[[ -f "$ANDROID_HOME/platforms/android-35/android.jar" ]] || { echo '请先安装 Android SDK Platform 35'; exit 1; }
if [[ -x ./gradlew ]]; then G=./gradlew; else G=${GRADLE_BIN:-gradle}; fi
command -v "$G" >/dev/null || { echo '请安装 Gradle 8.9 或设置 GRADLE_BIN'; exit 1; }
if [[ -z "${ROS_KEY_PASSWORD:-}" ]]; then read -rsp 'Release 签名密码（至少6字符）: ' ROS_KEY_PASSWORD; echo; fi
export ROS_KEY_PASSWORD
if [[ ! -f release.jks ]]; then keytool -genkeypair -keystore release.jks -storetype PKCS12 -storepass:env ROS_KEY_PASSWORD -keypass:env ROS_KEY_PASSWORD -alias routeros -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=RouterOS Manager'; fi
"$G" --no-daemon :app:assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
[[ -f "$APK" ]]
if [[ -x "$ANDROID_HOME/build-tools/35.0.0/apksigner" ]]; then "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose "$APK"; fi
printf 'APK: %s/%s\n' "$PWD" "$APK"
