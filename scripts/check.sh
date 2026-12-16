#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../build/client"
flutter test --no-pub --concurrency=2 --reporter expanded test/aura_test.dart test/features/connection \
  test/features/profile/data/profile_parser{,_download}_test.dart
dart analyze lib/features/home/widget/{home_page,policy}.dart lib/features/connection/notifier/connection_notifier.dart \
  lib/features/app/widget/app.dart lib/features/profile/add/widgets/free_btns.dart test/aura_test.dart
