#!/usr/bin/env bash
set -euo pipefail
apk=$1
tools="$ANDROID_HOME/build-tools/35.0.0"
"$tools/apksigner" verify "$apk"
"$tools/aapt" dump badging "$apk" > "$apk.manifest.txt"
grep "^package: name='dev.aura.vpn'" "$apk.manifest.txt"
grep "^application-label:'AURA VPN'" "$apk.manifest.txt"
grep '^native-code:' "$apk.manifest.txt"
for abi in arm64-v8a armeabi-v7a x86_64; do
  for lib in libflutter.so libhiddify-core.so; do
    unzip -p "$apk" "lib/$abi/$lib" > "$apk.check.so"
    readelf -h "$apk.check.so" | grep Machine
    if [[ "$lib" = libhiddify-core.so ]]; then
      readelf -Ws "$apk.check.so" | grep JNI_OnLoad > "$apk.jni.txt"
    fi
  done
done
sha256sum "$apk"
