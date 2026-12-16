---
name: android-release
description: Build and test the adapted Hiddify Android app and publish APK artifacts using GitHub Actions.
---
Use upstream verified Flutter/native build instructions and pinned toolchain, submodules and native dependencies. Do not assume old Kotlin/Gradle pipeline is compatible. Preserve license notices and required corresponding source. Run upstream checks and build APK; inspect actual logs, ABI packaging and artifact. Configure CI with least privilege and no secrets in repository. Debug APK acceptable for personal testing. Report exact artifact and actual test results.