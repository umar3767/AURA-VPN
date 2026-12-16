# AURA VPN
- Replaced VPN Gate build with Hiddify App 5.9.15 and the official SHA-256 checked Android core. Original implementation remains at 2759a74.
- Aether is offered by Hiddify for region "other". Use the catalogue and provider consent, no credentials in AURA. Native TikTok routing fails closed if the selected package disappears before TUN creation.
- Local Flutter 3.38.5 tests: 104 passed (profile parsing/download, connection and AURA policy).
- Device checks remain: import in Uzbekistan, Android permissions, actual WARP/MASQUE connection, IPv4/IPv6 and DNS, connection recovery, notification stop, TikTok-only UID and browser bypass. The user's 120 ms observation applies to original Hiddify only.
