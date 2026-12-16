---
name: vpn-engine
description: Adapt Hiddify upstream VPN core, profile discovery and routing without breaking working tunnel behavior.
---
Read PROJECT.md. Pin official upstream source and verify version and licenses. Preserve native core and supported WARP/MASQUE/Psiphon behavior; no new protocol implementation. Verify Aether terms and official provisioning mechanism; use user import if automatic provisioning cannot be verified. Never embed shared secrets or disable certificate checks. Preserve diagnostics, DNS, IPv6, consent and real lifecycle callbacks. Test profile parsing and connection state; report device-only tests.