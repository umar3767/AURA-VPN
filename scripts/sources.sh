#!/usr/bin/env bash
set -euo pipefail
dir=$(mktemp -d)
git archive HEAD | tar -x -C "$dir"
git clone --depth 1 --branch v0.7.69 https://github.com/schwabe/ics-openvpn.git "$dir/ics-openvpn"
test "$(git -C "$dir/ics-openvpn" rev-parse HEAD)" = f669267e2547fddca04d0bc699739137085eb633
git -C "$dir/ics-openvpn" submodule update --init --depth 1 --jobs 4
tar --exclude=.git -czf aura-sources.tar.gz -C "$dir" .
