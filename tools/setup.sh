#!/usr/bin/env bash
# riegel. einrichten: APK installieren und per adb zum Device Owner machen.
#
#   tools/setup.sh                 baut nichts, nimmt die Debug-APK aus app/build
#   tools/setup.sh pfad/zur.apk    nimmt diese APK
#   tools/setup.sh --check         prüft nur, ob das Gerät bereit ist
#
# Voraussetzung: USB-Debugging an, Gerät per USB, Gerät ohne Google-Konto.
set -euo pipefail

PKG="app.gedachtgemacht.riegel"
ADMIN="$PKG/.RiegelAdmin"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

ok()   { printf '\033[32m✓\033[0m %s\n' "$*"; }
warn() { printf '\033[33m!\033[0m %s\n' "$*"; }
die()  { printf '\033[31m✗\033[0m %s\n' "$*" >&2; exit 1; }

# adb finden: PATH, ANDROID_HOME, übliche SDK-Orte
find_adb() {
  if command -v adb >/dev/null 2>&1; then command -v adb; return; fi
  local d
  for d in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Android/Sdk" "$HOME/.local/android-sdk" "$HOME/Library/Android/sdk"; do
    [ -n "$d" ] && [ -x "$d/platform-tools/adb" ] && { echo "$d/platform-tools/adb"; return; }
  done
  return 1
}

ADB="$(find_adb)" || die "adb nicht gefunden. Android SDK Platform-Tools installieren oder ANDROID_HOME setzen."
CHECK_ONLY=0
APK=""
for a in "$@"; do
  case "$a" in
    --check) CHECK_ONLY=1 ;;
    -h|--help) sed -n '2,8p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) APK="$a" ;;
  esac
done
[ -n "$APK" ] || APK="$HERE/app/build/outputs/apk/debug/app-debug.apk"

# 1. Gerät
"$ADB" start-server >/dev/null 2>&1 || true
mapfile -t DEVICES < <("$ADB" devices | awk 'NR>1 && $2=="device" {print $1}')
UNAUTH="$("$ADB" devices | awk 'NR>1 && $2=="unauthorized" {print $1}')"
if [ "${#DEVICES[@]}" -eq 0 ]; then
  [ -n "$UNAUTH" ] && die "Gerät nicht autorisiert. Auf dem Handy die USB-Debugging-Anfrage bestätigen."
  die "Kein Gerät gefunden. USB-Debugging einschalten und Kabel prüfen."
fi
[ "${#DEVICES[@]}" -eq 1 ] || die "Mehrere Geräte angeschlossen (${DEVICES[*]}). Nur eins anstecken."
SERIAL="${DEVICES[0]}"
adb() { "$ADB" -s "$SERIAL" "$@"; }

MODEL="$(adb shell getprop ro.product.model | tr -d '\r')"
SDK="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
ok "Gerät: $MODEL (Android API $SDK)"
[ "$SDK" -ge 29 ] || die "riegel. braucht Android 10 (API 29) oder neuer."

# 2. Schon Device Owner?
if adb shell dpm list-owners 2>/dev/null | tr -d '\r' | grep -q "$PKG"; then
  ok "riegel. ist schon Device Owner. Nichts zu tun."
  exit 0
fi
if adb shell dpm list-owners 2>/dev/null | tr -d '\r' | grep -qi "DeviceOwner"; then
  die "Auf dem Gerät ist schon eine andere App Device Owner. Nur ein Zurücksetzen hilft."
fi

# 3. Konten (blockieren set-device-owner)
ACCOUNTS="$(adb shell dumpsys account 2>/dev/null | tr -d '\r' | grep -c 'Account {' || true)"
if [ "${ACCOUNTS:-0}" -gt 0 ]; then
  warn "Auf dem Gerät sind $ACCOUNTS Konto/Konten. Android erlaubt Device Owner dann nicht."
  warn "Einstellungen > Konten: alle entfernen, Skript nochmal starten, Konten danach wieder hinzufügen."
  [ "$CHECK_ONLY" -eq 1 ] || die "Abbruch."
else
  ok "Keine Konten auf dem Gerät."
fi
[ "$CHECK_ONLY" -eq 0 ] || { ok "Gerät ist bereit."; exit 0; }

# 4. Installieren
[ -f "$APK" ] || die "APK nicht gefunden: $APK (erst './gradlew assembleDebug' oder Pfad angeben)"
adb install -r "$APK" >/dev/null || die "Installation fehlgeschlagen."
ok "Installiert: $(basename "$APK")"

# 5. Device Owner setzen
OUT="$(adb shell dpm set-device-owner "$ADMIN" 2>&1 | tr -d '\r' || true)"
if echo "$OUT" | grep -q "Success"; then
  ok "riegel. ist jetzt Device Owner."
else
  echo "$OUT" >&2
  case "$OUT" in
    *"already some accounts"*)  die "Es ist noch ein Konto auf dem Gerät (auch Samsung-, Work- oder Zweitnutzer-Konten). Entfernen und nochmal." ;;
    *"already provisioned"*)    die "Gerät schon eingerichtet. Konto-Freiheit reicht dann nicht, nur Zurücksetzen hilft." ;;
    *"Unknown admin"*)          die "Admin-Receiver nicht gefunden. APK passt nicht zu $ADMIN." ;;
    *)                          die "set-device-owner fehlgeschlagen." ;;
  esac
fi

adb shell dpm list-owners 2>/dev/null | tr -d '\r' | grep -q "$PKG" \
  && ok "Geprüft: Device Owner ist gesetzt." \
  || warn "Konnte den Device Owner nicht gegenprüfen."

adb shell am start -n "$PKG/.MainActivity" >/dev/null 2>&1 && ok "App gestartet. PIN festlegen, dann Apps und Websites einrichten."
echo
warn "Riegel erst zumachen, wenn alles eingerichtet ist, und die PIN sicher notieren."
