# riegel.

Ein App- und Website-Riegel für Android. Open Source, läuft komplett auf dem
Gerät, schickt nichts an fremde Server.

Zwei Dinge auf einmal:

- **Apps sperren**: Eine gesperrte App wird deinstalliert. Wird sie neu
  installiert, fliegt sie sofort wieder runter. Vorinstallierte System-Apps
  (z.B. der Hersteller-Browser) werden stattdessen versteckt.
- **Websites sperren**: Ein lokaler DNS-Filter lässt gesperrte Domains ins
  Leere laufen. Samt allen Subdomains.

Damit das nicht umgangen werden kann, macht sich riegel. zum **Device Owner**.
Dann sind im gesperrten Zustand auch der abgesicherte Modus, das Zurücksetzen
auf Werkseinstellungen und die eigene Deinstallation blockiert.

> Marke: gedacht.gemacht. · Lizenz: AGPL-3.0 · Paket: `app.gedachtgemacht.riegel`
>
> Copyright (C) 2026 gedacht.gemacht.

---

## Was du brauchst

- Android Studio (aktuell), zum Bauen der APK.
- Ein Android-Gerät mit **Android 10 (API 29)** oder neuer.
- Ein USB-Kabel und einmal `adb` (steckt in den Android SDK Platform-Tools).

Der Device-Owner-Modus geht **nur auf einem Gerät ohne eingerichtetes
Google-Konto**. Am einfachsten direkt nach dem Zurücksetzen, bevor ein Konto
hinzugefügt wird. Hast du schon ein Konto drauf: Konto entfernen
(Einstellungen > Konten), Device Owner setzen, Konto danach wieder hinzufügen.

---

## 1. Bauen

```bash
# im Projektordner
./gradlew assembleRelease     # oder assembleDebug zum Testen
```

Oder in Android Studio: Ordner öffnen, Gradle synchronisieren lassen, dann
`Build > Build App Bundle(s) / APK(s) > Build APK(s)`.

Die fertige APK liegt unter
`app/build/outputs/apk/release/app-release-unsigned.apk`
(bzw. `.../debug/app-debug.apk`).

Eine Debug-APK kannst du direkt installieren. Eine Release-APK musst du
signieren (Android Studio: `Build > Generate Signed App Bundle / APK`), sonst
lässt sie sich nicht installieren.

## 2. + 3. Installieren und Device Owner setzen (Skript)

Mit USB-Debugging an und genau einem angesteckten Gerät:

```bash
tools/setup.sh              # nimmt app/build/outputs/apk/debug/app-debug.apk
tools/setup.sh pfad/zur.apk # oder eine andere APK
tools/setup.sh --check      # prüft nur, ob das Gerät bereit ist
```

Das Skript prüft Android-Version und Konten, installiert die APK, setzt riegel.
zum Device Owner, prüft das Ergebnis und startet die App. Bei Fehlern sagt es,
was zu tun ist. Es findet `adb` im PATH oder unter `ANDROID_HOME`.

Von Hand geht es so:

```bash
adb install app-debug.apk
adb shell dpm set-device-owner app.gedachtgemacht.riegel/.RiegelAdmin
```

Erfolg sieht so aus:

```
Success: Device owner set to package app.gedachtgemacht.riegel
```

Häufige Fehlermeldungen:

| Meldung | Grund |
|---|---|
| `not allowed to set the device owner because there are already some accounts` | Es ist noch ein Konto auf dem Gerät. Konto entfernen, nochmal probieren. |
| `device owner cannot be set because device is already provisioned` | Das Gerät wurde schon vollständig eingerichtet und hat Nutzerdaten. Nur ein Zurücksetzen hilft. |
| `Unknown admin` | Tippfehler im Paket/Receiver-Namen, oder die App ist nicht installiert. |

## 4. Einrichten

App öffnen. Beim ersten Start legst du eine **PIN** fest. Die brauchst du
danach jedes Mal und vor allem für den Notausgang. Gut merken. Sobald du die
App verlässt, sperrt sie sich wieder und fragt die PIN neu ab.

- Reiter **Apps**: "Schnell sperren" für fertige Pakete (TikTok, Instagram,
  YouTube, Snapchat …) oder "+ App" für einzelne.
- Reiter **Websites**: "+ Website", Adresse eintippen. Subdomains sind immer
  mit drin.
- Reiter **Status**: Schalter **Riegel zu** legt den Riegel um. Erst dann sind
  Deinstallation, abgesicherter Modus und Werksreset gesperrt.

Der Schalter **Stores sperren** legt Play Store, Galaxy Store, F-Droid und
Aurora still und verbietet das Installieren grundsätzlich. Einzelne Apps im Play
Store zu verbieten geht ohne Managed Google Play nicht, deshalb gilt der Schalter
für alle Stores zusammen. Solange er an ist, laufen auch keine App-Updates, auch
nicht für riegel. selbst: Vor einem Update den Schalter ausmachen.

Der Schalter **Ohne Filter kein Netz** (Lockdown) ist optional: Fällt der
Website-Filter mal aus, gibt es dann gar kein Internet statt ungefiltertem.
Sicherer, aber unbequemer. Standardmäßig aus.

---

## Notausgang (wichtig)

Es gibt genau einen sauberen Weg zurück: im Reiter **Status** der Knopf
**"Riegel ganz aufheben"**. Der hebt alle Sperren auf, blendet versteckte Apps
wieder ein und gibt die Geräteverwaltung ab. Danach lässt sich riegel. normal
deinstallieren. Der Knopf sitzt hinter der PIN.

**Wenn die PIN weg ist, während der Riegel zu ist:** Dann ist bewusst keine
Hintertür da. `adb` hilft nicht, weil der gesperrte Zustand die
USB-Entwickleroptionen abschaltet. Der einzige Ausweg ist dann ein
**Zurücksetzen auf Werkseinstellungen über den Recovery-Modus** (Gerät aus,
mit der Tastenkombination deines Modells in Recovery booten, "wipe
data/factory reset"). Das löscht das ganze Gerät.

Deshalb: **Riegel erst zumachen, wenn App und Websites fertig eingerichtet
sind, und die PIN sicher notieren.** Zum Ausprobieren den Schalter "Riegel zu"
aus lassen, dann kommst du jederzeit per adb wieder raus:

```bash
# nur solange der Riegel NICHT zu ist:
adb shell dpm remove-active-admin app.gedachtgemacht.riegel/.RiegelAdmin
```

---

## Wie es funktioniert

- **App-Wächter** (`AppGuard`, `RiegelApp`): lauscht auf neu installierte
  Pakete und entfernt gesperrte sofort (als Device Owner geht das still, ohne
  Nachfrage). System-Apps werden versteckt statt deinstalliert.
- **DNS-Filter** (`DnsVpnService`): ein lokaler VPN-Tunnel, durch den **nur**
  die eigene DNS-Adresse geleitet wird. Erlaubte Anfragen gehen an die
  DNS-Server deines echten Netzes (WLAN/Mobilfunk), ersatzweise an Quad9.
  Gesperrte Domains werden mit "gibt es nicht" (NXDOMAIN) beantwortet. Der
  restliche Datenverkehr läuft ganz normal und unangetastet.
- **Richtlinien** (`Policy`): setzt als Device Owner den Filter als Always-on,
  pinnt das private DNS auf Standard (sonst liefe DNS am Filter vorbei) und
  verteilt im Browser (Chrome, Edge) eine `URLBlocklist` plus Abschalten von
  DNS-over-HTTPS.

## Grenzen (ehrlich)

- **Ohne Device Owner** ist riegel. nur ein normaler Filter: abschaltbar,
  deinstallierbar. Die harte Sperre kommt allein aus dem Device-Owner-Modus.
- Ein **anderer Browser mit eigenem DNS-over-HTTPS oder VPN/Tor** kann den
  DNS-Filter umgehen. Deshalb: solche Browser als App mitsperren (im Paket
  "Umgehungs-Browser" vorbereitet). Bekannte DoH-Anbieter sind zusätzlich fest
  blockiert.
- Der DNS-Filter sperrt **ganze Domains**, nicht einzelne Pfade. "Nur
  youtube.com/shorts, Rest erlaubt" geht über DNS nicht. In Chrome deckt die
  per Richtlinie verteilte `URLBlocklist` auch Pfade ab.
- Inhalte über reine IP-Adresse ohne DNS-Abfrage sieht der Filter nicht (in der
  Praxis bei normalen Websites irrelevant).
- Ein zweites aktives VPN gleichzeitig geht nicht. Läuft der riegel.-Filter,
  ist kein anderes VPN gleichzeitig möglich.

## Markenschriften

Das UI nutzt vorerst System-Schriften. Für den echten gedacht.gemacht.-Look
die TTF-Dateien von JetBrains Mono und DM Sans nach
`app/src/main/res/font/` legen und in `ui/Theme.kt` bei `Mono` und `Sans`
über `FontFamily(Font(R.font.…))` eintragen.
