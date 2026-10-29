# riegel.

**Block apps and websites on Android so they stay blocked.**

riegel. is an open-source app blocker and website blocker for Android. It runs entirely on the device and sends nothing to third-party servers. As Device Owner it removes blocked apps, filters blocked domains through a local DNS filter, and closes the usual ways around it.

![License: AGPL-3.0](https://img.shields.io/badge/license-AGPL--3.0-blue) ![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84) ![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7f52ff) ![No tracking](https://img.shields.io/badge/tracking-none-2ea44f)

The app interface is in German.

Two things at once:

- **Block apps**: a blocked app gets uninstalled. If it is installed again, it is removed right away. Preinstalled system apps (for example the manufacturer's browser) are hidden instead.
- **Block websites**: a local DNS filter sends blocked domains nowhere, including all subdomains.

So that this cannot be bypassed, riegel. makes itself **Device Owner**. In the locked state, safe mode, factory reset and uninstalling riegel. itself are blocked as well.

> Brand: gedacht.gemacht. · License: AGPL-3.0 · Package: `app.gedachtgemacht.riegel`
>
> Copyright (C) 2026 gedacht.gemacht.

---

## What you need

- Android Studio (current version), to build the APK.
- An Android device with **Android 10 (API 29)** or newer.
- A USB cable and `adb` once (it is part of the Android SDK Platform-Tools).

Device Owner mode **only works on a device without a Google account set up**. The easiest way is right after a factory reset, before you add an account. If there is already an account on it: remove the account (Settings > Accounts), set Device Owner, then add the account again.

---

## 1. Build

```bash
# im Projektordner
./gradlew assembleRelease     # oder assembleDebug zum Testen
```

Or in Android Studio: open the folder, let Gradle sync, then `Build > Build App Bundle(s) / APK(s) > Build APK(s)`.

The finished APK is at
`app/build/outputs/apk/release/app-release-unsigned.apk`
(or `.../debug/app-debug.apk`).

You can install a debug APK directly. A release APK has to be signed (Android Studio: `Build > Generate Signed App Bundle / APK`), otherwise it will not install.

## 2. + 3. Install and set Device Owner (script)

With USB debugging on and exactly one device connected:

```bash
tools/setup.sh              # nimmt app/build/outputs/apk/debug/app-debug.apk
tools/setup.sh pfad/zur.apk # oder eine andere APK
tools/setup.sh --check      # prüft nur, ob das Gerät bereit ist
```

The script checks the Android version and accounts, installs the APK, makes riegel. Device Owner, checks the result and starts the app. If something fails, it tells you what to do. It finds `adb` in your PATH or under `ANDROID_HOME`.

By hand it works like this:

```bash
adb install app-debug.apk
adb shell dpm set-device-owner app.gedachtgemacht.riegel/.RiegelAdmin
```

Success looks like this:

```
Success: Device owner set to package app.gedachtgemacht.riegel
```

Common error messages:

| Message | Reason |
|---|---|
| `not allowed to set the device owner because there are already some accounts` | There is still an account on the device. Remove it and try again. |
| `device owner cannot be set because device is already provisioned` | The device has already been fully set up and has user data. Only a factory reset helps. |
| `Unknown admin` | Typo in the package or receiver name, or the app is not installed. |

## 4. Set up

Open the app. On first start you set a **PIN**. You need it every time after that, and above all for the emergency exit. Remember it well. As soon as you leave the app, it locks again and asks for the PIN.

- Tab **Apps**: **Schnell sperren** ("quick block") for ready-made bundles (TikTok, Instagram, YouTube, Snapchat ...) or **+ App** for single apps.
- Tab **Websites**: **+ Website**, type the address. Subdomains are always included.
- Tab **Status**: the switch **Riegel zu** ("lock on") engages the lock. Only then are uninstalling, safe mode and factory reset blocked.

The switch **Stores sperren** ("block stores") disables Play Store, Galaxy Store, F-Droid and Aurora and forbids installing apps altogether. Blocking single apps in the Play Store is not possible without Managed Google Play, so the switch applies to all stores together. While it is on, no app updates run either, not even for riegel. itself: turn the switch off before an update.

The switch **Ohne Filter kein Netz** ("no filter, no internet", lockdown) is optional: if the website filter ever fails, you get no internet at all instead of unfiltered internet. Safer, but less convenient. Off by default.

---

## Emergency exit (important)

There is exactly one clean way back: in the **Status** tab, the button **Riegel ganz aufheben** ("remove the lock completely"). It lifts all blocks, shows hidden apps again and gives up device administration. After that riegel. can be uninstalled normally. The button sits behind the PIN.

**If you lose the PIN while the lock is on:** there is deliberately no back door. `adb` does not help, because the locked state turns off the USB developer options. The only way out is then a **factory reset through recovery mode** (turn the device off, boot into recovery with your model's key combination, "wipe data/factory reset"). This erases the whole device.

So: **only turn the lock on once the apps and websites are fully set up, and write the PIN down somewhere safe.** For trying it out, leave the "Riegel zu" switch off, then you can always get out via adb:

```bash
# nur solange der Riegel NICHT zu ist:
adb shell dpm remove-active-admin app.gedachtgemacht.riegel/.RiegelAdmin
```

---

## How it works

- **App guard** (`AppGuard`, `RiegelApp`): listens for newly installed packages and removes blocked ones immediately (as Device Owner this happens silently, without a prompt). System apps are hidden instead of uninstalled.
- **DNS filter** (`DnsVpnService`): a local VPN tunnel that routes **only** its own DNS address. Allowed queries go to the DNS servers of your real network (Wi-Fi or mobile), with Quad9 as fallback. Blocked domains get a "does not exist" answer (NXDOMAIN). All other traffic runs normally and untouched.
- **Policies** (`Policy`): as Device Owner it sets the filter as always-on VPN, pins Private DNS to default (otherwise DNS would bypass the filter), and pushes a `URLBlocklist` to the browser (Chrome, Edge) and turns off DNS-over-HTTPS there.

## Limits (honestly)

- **Without Device Owner**, riegel. is just a normal filter: it can be switched off and uninstalled. The hard lock comes from Device Owner mode alone.
- **Another browser with its own DNS-over-HTTPS, or a VPN/Tor**, can bypass the DNS filter. So block such browsers as apps too (prepared in the bundle **Umgehungs-Browser**, "bypass browsers"). Known DoH providers are also blocked permanently.
- The DNS filter blocks **whole domains**, not single paths. "Only youtube.com/shorts, allow the rest" is not possible over DNS. In Chrome, the `URLBlocklist` pushed by policy also covers paths.
- Content reached by plain IP address without a DNS lookup is not seen by the filter (irrelevant in practice for normal websites).
- A second active VPN at the same time is not possible. While the riegel. filter runs, no other VPN can run.

## Brand fonts

For now the UI uses system fonts. For the real gedacht.gemacht. look, put the TTF files of JetBrains Mono and DM Sans into `app/src/main/res/font/` and register them in `ui/Theme.kt` for `Mono` and `Sans` via `FontFamily(Font(R.font.…))`.

**Deutsch:** riegel. ist ein Open-Source App-Blocker und Website-Blocker für Android, der Apps und Websites per Device Owner und lokalem DNS-Filter sperrt, ohne Tracking, alles bleibt auf dem Gerät.

---

**gedacht.gemacht.** Small, honest software. Everything stays on your device. · [More projects](https://github.com/gedachtgemacht)
