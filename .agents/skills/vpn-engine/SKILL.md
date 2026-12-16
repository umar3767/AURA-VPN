---
name: vpn-engine
description: Implement or review VPN Gate discovery, OpenVPN integration, Android VPN routing and connection safety.
---
Read PROJECT.md. Verify upstream engine APIs and license before choosing integration. Use real tunnel lifecycle callbacks, not timers or simulated success. Validate untrusted CSV and profiles; preserve certificate verification. Bound connection attempts, cancel stale attempts, handle network changes, DNS and IPv6. Unit-test parser, ranking and state transitions with fixtures. Distinguish TCP reachability from a successful VPN tunnel. Never claim TikTok works without device testing.