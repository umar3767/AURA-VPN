# AURA VPN
- Kotlin/Compose, Android 9+, OpenVPN 2 via ics-openvpn 0.7.69 native executables and private Unix management. Pinned TLS identity, TCP profiles only. See README for limitations.
- Local JDK 17 / SDK 35: 9 unit tests passed, lint clean, debug APK built. Offline VPN Gate CSV snapshot: 79 TCP profiles accepted, 16 UDP skipped.
- Official feed blocked by cloud network policy (403). Verify live TLS/tunnel, handover, DNS/IP leaks and per-app TikTok traffic on Android before use.
- Android 9 x86_64 software emulator: APK installed, dashboard rendered. Native management smoke check with local endpoint reached HOLD, TCP_CONNECT and PROTECTFD with ancillary FD. No external VPN session. Set TMPDIR to app cache and verified contrast in dark mode.
- GitHub Actions run 49858829768 passed after replacing bare sdkmanager invocation with explicit SDK detection.
