# Full tunnel: the plan, and what is still unproven

Status: design only. Nothing in this branch is wired into the app, and 1.9.x ships
with the DNS-only filter. Written 19 Dec 2026, after the leak of 18 Dec.

## What it is for

Today the filter is a DNS-only VPN: only Guard's DNS address is routed into the
tunnel, every other byte takes the normal path. That is why Lockdown cannot be
switched on (with lockdown, everything not in the tunnel is blocked, so the phone
would have no internet the moment the filter stops), and it is why a dead filter
means unfiltered DNS until Android or the watchdog brings it back.

A full tunnel routes 0.0.0.0/0 into the tun device and forwards every flow in
userspace. Then Lockdown becomes a real fail-closed switch: no forwarder, no
internet, rather than an unfiltered one.

## The component

Do not write a TCP stack. Use hev-socks5-tunnel (heiher/hev-socks5-tunnel).

- Licence: MIT (checked in the repository's own LICENSE file, 19 Dec 2026).
- It publishes prebuilt Android binaries in its releases: for 2.21.0 the
  `hev-socks5-tunnel-android-arm64-v8a` asset is 250 KB. That removes the need for an
  NDK in CI if the binary can be used; building from source stays the fallback.
- It forwards TCP and UDP from a tun fd to a SOCKS5 server. The SOCKS5 server is the
  sibling project hev-socks5-server (same author, same licence family), also C.
- Alternatives checked, same day: xjasonlyu/tun2socks (Go, MIT, needs gomobile in
  CI); sing-box (Go, GPL-3.0-or-later, would make the whole app GPL).

## The shape in Guard

1. One VpnService, two modes, chosen by a switch that is OFF by default.
   - DNS-only: what 1.9.x does today.
   - Full tunnel: addRoute("0.0.0.0", 0), the same DNS address, and the tun fd handed
     to the forwarder.
2. DNS stays Guard's: the tunnel's DNS address is Guard's own, so every lookup still
   gets the phone-wide list. The forwarder carries transport, not policy.
3. Transactional bring-up: start the forwarder, wait for its "up" signal (a line on
   stdout or a socket that answers), and only then consider the tunnel established.
   If it does not come up within a few seconds, or it exits at any point, tear the
   tunnel down and rebuild the DNS-only one, and say so on the screen in plain words.
4. Lockdown stays unsetsettable until that fallback has been seen working on his
   phone at least once.
5. IPv6: v1 routes IPv4 only, and the report must say so. Any carrier that hands out
   IPv6 has a path the forwarder does not carry; the honest fix is to route ::/0 as
   well and have the forwarder drop what it cannot carry, which needs its own test.

## Open questions for the next run

- Whether the prebuilt binary can be executed from nativeLibraryDir and given the tun
  fd (fd passing, or a config file with a tun name the app cannot create without root).
  If not, build from source with the NDK in CI.
- What the forwarder's own DNS behaviour is when the tunnel's DNS address is Guard's:
  it must not try to proxy DNS itself.
- Battery: every packet crosses the kernel-userspace boundary twice. Measure with
  `dumpsys batterystats` over a day of normal use before turning the switch on by
  default anywhere.

## Recovery, if this ever ships and the net dies

Turn Full tunnel off in the app; the service tears down the tunnel and rebuilds the
DNS-only one. If the app itself cannot be opened, turning Lock VPN off (if reachable)
or uninstalling nothing: the always-on VPN is only Guard, so a phone restart with the
switch off in stored settings comes back DNS-only.
