#!/usr/bin/env bash
# Instala la app nativa en el emulador y prueba el lector OBD2 con la moto simulada:
# ventana de ajustes, errores, y la pantalla sin ruta y navegando, en vertical y horizontal.
set -x
OUT="${OUT:-$RUNNER_TEMP/screens}"; mkdir -p "$OUT"
PKG=com.trailsync.nativo
APK="$1"

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell settings put global hide_error_dialogs 1 || true
# Sin el aviso «Viewing full screen» del sistema, que tapa la app
adb shell settings put secure immersive_mode_confirmations confirmed
sleep 20
adb shell input keyevent KEYCODE_WAKEUP; adb shell input keyevent KEYCODE_MENU
adb install -r -g "$APK"
# Pantalla con hueco de cámara, para ver que la barra de revoluciones no queda debajo
adb shell cmd overlay enable com.android.internal.display.cutout.emulation.hole || true
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS RECORD_AUDIO; do adb shell pm grant $PKG android.permission.$p || true; done
# Posición simulada: provincia de Cuenca
adb emu geo fix -2.11439 40.20949 1000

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

# Espera hasta [2] segundos a que aparezca el texto
waitfor() {
  for _ in $(seq 1 $(($2 / 4))); do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    grep -q "$1" /tmp/ui.xml && return 0
    sleep 3
  done
  echo "No aparece: $1"; return 1
}

# Si falta un paso imprescindible se corta aquí, con captura y los textos que había en pantalla
need() {
  waitfor "$1" "${2:-16}" && return 0
  grep -oE '(text|content-desc)="[^"]+"' /tmp/ui.xml | head -60
  adb logcat -d -b crash | tail -40
  shot obd-99-fallo 0; exit 1
}

# Baja la ventana hasta que se vea el texto
down() { for _ in 1 2 3 4 5 6 7 8; do waitfor "$1" 4 && return 0; adb shell input swipe 540 1700 540 900 400; sleep 1; done; need "$1" 4; }

adb shell am start -n $PKG/.MainActivity
sleep 12
adb shell input swipe 540 1800 540 300 300; sleep 2
need "Ir al mapa sin grupo"; tap "Ir al mapa sin grupo"
for i in 1 2 3 4; do adb emu geo fix -2.11439 40.20949 1000; sleep 2; done
shot obd-01-sin-activar 4
tap "Ajustes"; need "Lector OBD2"; shot obd-02-ajustes 0; tap "Lector OBD2"
need "Lector DESACTIVADO"; shot obd-03-ventana 1
# Sin Bluetooth o sin aparatos cerca no debe fallar
tap "Buscar y emparejar"; shot obd-04-buscar 4; back
waitfor "Lector DESACTIVADO" 8 || { tap "Ajustes"; sleep 2; tap "Lector OBD2"; }
down "Probar sin lector"; tap "Probar sin lector"; sleep 4
down "Leer errores"; tap "Leer errores"; need "P0113"; shot obd-05-errores 1
down "Borrar errores"; tap "Borrar errores"; need "Sí, borrar"; tap "Sí, borrar"; need "Para el motor"; shot obd-06-borrar-en-marcha 0
for _ in 1 2 3 4 5 6; do adb shell input swipe 540 700 540 1700 300; done; sleep 1
need "Moto simulada en marcha"; shot obd-07-conectado 1
adb shell input swipe 540 1700 540 900 400; shot obd-08-datos 2
back; sleep 2
for i in 1 2 3; do shot obd-09-sin-ruta-$i 2; done
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 6
shot obd-10-sin-ruta-horizontal 1
adb shell settings put system user_rotation 0; sleep 6
need "Menú"; tap "Menú"; need "Destino o ida y vuelta"; tap "Destino o ida y vuelta"; sleep 2
adb shell input swipe 540 1800 540 700 300; sleep 1
need "Continuar"; tap "Continuar"; need "Coordenadas"; tap "Coordenadas"; sleep 2
need "43.3420"; tap "43.3420"; sleep 1; for t in 40.197 13,-2 .11; do adb shell input text "$t"; sleep 2; done; adb shell input keyevent KEYCODE_BACK; sleep 1
need "Ir a estas coordenadas"; tap "Ir a estas coordenadas"; need "Generar ruta"; tap "Generar ruta"
waitfor "Repasar uno a uno\|Legalidad sin revisar" 90; grep -q "Repasar uno a uno" /tmp/ui.xml && back
sleep 4
for i in 1 2 3 4; do shot obd-11-navegando-$i 1; done
adb shell settings put system user_rotation 1; sleep 6
for i in 1 2 3 4; do shot obd-12-horizontal-$i 1; done
adb shell settings put system user_rotation 3; sleep 6; shot obd-13-horizontal-inverso 1
adb shell settings put system user_rotation 0; sleep 5
# Al terminar la simulación la pantalla vuelve a ser la de siempre
tap "Ajustes"; need "Lector OBD2"; tap "Lector OBD2"; down "Terminar la simulación"; tap "Terminar la simulación"; back; shot obd-14-desactivado 3
adb logcat -d -b crash | tail -60
ls -la "$OUT"
