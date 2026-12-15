#!/usr/bin/env bash
# Instala la app nativa en el emulador y saca capturas de las pantallas principales.
set -x
OUT="${OUT:-$RUNNER_TEMP/screens}"; mkdir -p "$OUT"
PKG=com.trailsync.nativo
APK="$1"

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb install -r -g "$APK"
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS RECORD_AUDIO; do adb shell pm grant $PKG android.permission.$p || true; done
# Posición simulada: Sierra de Guadarrama
adb emu geo fix -3.9850 40.7810 1400

shot() { sleep "${2:-3}"; adb exec-out screencap -p > "$OUT/$1.png"; }

# Pulsa el primer elemento cuyo texto o descripción contiene el texto dado
tap() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  python3 - "$1" <<'PY' > /tmp/xy
import re, sys, xml.etree.ElementTree as ET
want = sys.argv[1]
for n in ET.parse('/tmp/ui.xml').iter('node'):
    if want in (n.get('text') or '') or want in (n.get('content-desc') or ''):
        a, b, c, d = map(int, re.findall(r'\d+', n.get('bounds')))
        print((a + c) // 2, (b + d) // 2); break
PY
  if [ -s /tmp/xy ]; then adb shell input tap $(cat /tmp/xy); else echo "No encuentro: $1"; fi
}

adb shell am start -n $PKG/.MainActivity
shot 01-portada 12
adb shell input swipe 540 1800 540 600 300
shot 02-portada-abajo 2
tap "Ir al mapa sin grupo"
for i in 1 2 3; do adb emu geo fix -3.9850 40.7810 1400; sleep 2; done
shot 03-mapa 15
tap "≡"
shot 04-menu 3
tap "Navegar"
shot 05-navegar 3
adb shell input keyevent KEYCODE_BACK
tap "≡"; sleep 1; tap "Grupo"
shot 06-grupo 3
adb shell input keyevent KEYCODE_BACK
tap "⚙"
shot 07-ajustes 3
adb shell input keyevent KEYCODE_BACK
tap "POIs"
shot 08-pois 3
adb shell input keyevent KEYCODE_BACK
tap "DÍA"
shot 09-mapa-oscuro 6
tap "≡"
shot 10-menu-oscuro 3
ls -la "$OUT"
