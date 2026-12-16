---
name: android-release
description: Configure Android Gradle builds, tests, GitHub Actions and APK delivery.
---
Inspect existing files and installed toolchain first. Pin mutually compatible JDK, AGP, Kotlin and Gradle wrapper; verify native engine ABIs and licenses. Run lint, unit tests and assembleDebug; inspect APK contents. Configure CI on push and workflow_dispatch with read-only permissions, pinned action versions, Gradle cache and APK upload. Inspect real failing logs and fix root causes. Do not expose signing keys; debug APK is acceptable for personal testing. Report exact artifact path and checks actually executed.