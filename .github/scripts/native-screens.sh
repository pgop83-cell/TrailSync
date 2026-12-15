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
adb shell settings put global hide_error_dialogs 1 || true
sleep 20
adb shell input keyevent KEYCODE_WAKEUP; adb shell input keyevent KEYCODE_MENU
adb install -r -g "$APK"
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS RECORD_AUDIO; do adb shell pm grant $PKG android.permission.$p || true; done
# Posición simulada: Sierra de Guadarrama
adb emu geo fix -3.9850 40.7810 1400

# Cierra el aviso "X isn't responding" del sistema si aparece (pulsa "Wait")
noanr() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  if grep -q "isn't responding\|no responde" /tmp/ui.xml; then
    python3 - <<'PY' > /tmp/xy
import re, xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').iter('node'):
    if (n.get('text') or '') in ('Wait', 'Esperar'):
        a, b, c, d = map(int, re.findall(r'\d+', n.get('bounds'))); print((a + c) // 2, (b + d) // 2); break
PY
    [ -s /tmp/xy ] && adb shell input tap $(cat /tmp/xy); sleep 1
  fi
}
shot() { sleep "${2:-3}"; noanr; adb exec-out screencap -p > "$OUT/$1.png"; }

# Pulsa el primer elemento cuyo texto o descripción contiene el texto dado
tap() {
  noanr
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

back() { adb shell input keyevent KEYCODE_BACK; sleep 1; }

adb shell am start -n $PKG/.MainActivity
sleep 12
tap "Escribe tu nombre"; sleep 1; adb shell input text Pablo; adb shell input keyevent KEYCODE_BACK
shot 01-portada 2
adb shell input swipe 540 1800 540 500 300
shot 02-portada-abajo 2
tap "Ir al mapa sin grupo"
for i in 1 2 3; do adb emu geo fix -3.9850 40.7810 1400; sleep 2; done
shot 03-mapa 15
tap "Menú"; shot 04-menu 3
tap "Navegar"; shot 05-navegar 3
adb shell input swipe 540 1800 540 700 300; shot 05b-navegar-abajo 2
back
tap "Menú"; sleep 1; tap "Track y GPX"; shot 06-track-gpx 3; back
tap "Menú"; sleep 1; tap "Descarga de mapas"; shot 07-mapas 3; back
tap "Ajustes"; shot 08-ajustes 3; back
tap "Capas"; shot 09-capas 3; back
tap "POIs"; shot 10-pois 3; back
tap "KM/H"; shot 11-telemetria 3; back
tap "Familia"; shot 12-familia 3; back
tap "Buscar"; shot 13-buscar 3; back
tap "BLOQ"; shot 14-bloqueo 3
adb shell input swipe 540 2050 540 2051 2000; sleep 1
tap "DÍA"; shot 15-mapa-oscuro 6
tap "Menú"; shot 16-menu-oscuro 3; back
tap "NOCHE"; sleep 2
tap "Atrás"; sleep 3
shot 17-tras-salir 2
tap "No guardar"; sleep 2
tap "Crear nuevo grupo en vivo"; sleep 8
shot 18-mapa-grupo 6
tap "#"; shot 19-grupo 3; back
tap "Menú"; sleep 1; tap "Grupo"; shot 20-qr 3; back
ls -la "$OUT"
