#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build
if [[ ! -d build/client/.git ]]; then
  git clone --depth 1 --branch v5.9.15 https://github.com/hiddify/hiddify-app.git build/client
fi
python3 scripts/adapt.py build/client
fork_commit=$(cat aura/revision)
cd build/client
git fetch --depth 1 https://github.com/umar3767/hiddify-app.git "$fork_commit"
git add -N lib/features/home/widget/policy.dart test/aura_test.dart
git diff --exit-code --stat "$fork_commit" --
test "$(git rev-parse HEAD:hiddify-core)" = b736fe9926bea6680b429e0900f040eed2aeee45
test "$(cat dependencies.properties)" = core.version=5.9.15
curl -fsSL --retry 4 -o ../core.tgz https://github.com/hiddify/hiddify-core/releases/download/v5.9.15/hiddify-lib-android.tar.gz
echo 'f63b14e4ef2b88bdf893f25c42169c09074e38db03a8f26b64961406a8d22d5d  ../core.tgz' | sha256sum -c -
mkdir -p android/app/libs
tar xzf ../core.tgz -C android/app/libs
flutter pub get --enforce-lockfile
make gen translate
