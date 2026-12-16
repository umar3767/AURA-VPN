#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/build/engine
cd app/build/engine
if [[ ! -f engine.apk ]]; then
  curl -fLsS --retry 3 https://github.com/schwabe/ics-openvpn/releases/download/v0.7.69/ics-openvpn-0.7.69.apk -o engine.part
  mv engine.part engine.apk
fi
echo '883b90c4640c94ed3fc1fb6e078341d85276fb66cecb277cb8cd4c3ba4426efb  engine.apk' | sha256sum -c -
for abi in arm64-v8a armeabi-v7a x86 x86_64; do
  unzip -oq engine.apk "lib/$abi/libopenvpn.so" "lib/$abi/libovpnexec.so"
done
