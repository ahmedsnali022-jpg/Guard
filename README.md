# Guard

A small device-owner app for one phone, built for self-control. It locks the
settings that matter, keeps DNS filtering in place, and stays out of the way.

Guard replaces Andoff on the same phone by taking ownership from it through
Andoff's own **Transfer ownership** button. No ADB, no account removal, no
factory reset.

## What it does

- **Lock VPN**: keeps its own DNS filter as the always-on VPN, with lockdown
  **off**, so the rest of the internet keeps working while DNS stays filtered.
- **Lock Private DNS**: pins Private DNS to a NextDNS profile and blocks
  changes, so filtering survives even when the VPN is off.
- **Block installs from outside the store**, block new users and profiles
  (guests, work profiles, Private Space, app cloning), block safe mode, block
  factory reset from Settings, block developer options, block clock changes,
  block hotspot and tethering, block clearing or force-stopping other apps.
- **Protect chosen apps** against uninstall, including itself.
- **DNS blocklist** of domains; a blocked domain always covers its subdomains.
- **PIN** in front of the app, and a **time lock** from one week to six months
  during which nothing inside can change.
- **Transfer ownership** to another app, and **release device owner**, both
  only after a one-hour waiting period started with the PIN.
- A status section that reads each policy back from Android, so "locked" is
  what the system reports, not what the switch says.

## Installing on the phone

1. Install the APK from the latest release on this repository.
2. Open Guard once. It shows the admin component string; tap Copy.
3. In Andoff: Protection Features → Transfer ownership → paste → Transfer.
4. Guard becomes device owner. Everything Andoff had set migrates with the
   transfer, and Guard clears Andoff's VPN lockdown immediately, so the phone
   keeps its internet.
5. Uninstall Andoff, now an ordinary app.

## Credit and licence

Guard is a fork of [riegel.](https://github.com/gedachtgemacht/riegel) by
gedacht.gemacht, which is licensed under the GNU Affero General Public License
v3.0. The DNS filter, the DNS packet handling and the PIN handling come from
that project. Guard keeps the same licence: see [LICENSE](LICENSE).

The signing key in `keystore/` is committed on purpose so that every build can
install over the last one; a device owner cannot be uninstalled, so a changing
signature would strand the phone. Install only from this repository's releases.
