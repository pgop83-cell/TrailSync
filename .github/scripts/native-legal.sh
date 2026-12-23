#!/usr/bin/env bash
# Instala la app nativa en el emulador y prueba el repaso legal con una ruta real
# de Cuenca que va en parte por la Cañada Real de Rodrigo Ardaz.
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
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS RECORD_AUDIO; do adb shell pm grant $PKG android.permission.$p || true; done
# Posición simulada: inicio de la cañada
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
  shot legal-99-fallo 0; exit 1
}

adb shell am start -n $PKG/.MainActivity
sleep 12
# Si el servidor ofrece una versión más nueva de la app, se prueba la actualización hasta la pantalla de Android
if waitfor "Hay una versión nueva" 12; then
  shot legal-20-version-nueva 0
  adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow
  tap "Actualizar ahora"; sleep 8; shot legal-21-descargando-app 0
  waitfor "Update\|Install\|Actualizar\|Instalar" 90; sleep 15; shot legal-22-instalador 0
  tap "Update"; sleep 25; shot legal-23-actualizada 0
  adb shell dumpsys package $PKG | grep -E "versionCode|lastUpdateTime"
  adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity; sleep 12
  waitfor "Más tarde" 12 && tap "Más tarde"; sleep 2
fi
# El botón está al final de la portada
adb shell input swipe 540 1800 540 300 300; sleep 2
need "Ir al mapa sin grupo"; tap "Ir al mapa sin grupo"
for i in 1 2 3 4; do adb emu geo fix -2.11439 40.20949 1000; sleep 2; done
sleep 6
# El mapa legal de verdad, descargado de la release «actualizaciones», y su capa encima del mapa
tap "Capas"; need "Descargar mapa legal" 60; shot legal-00a-capas 1
tap "Descargar mapa legal"; sleep 5; shot legal-00b-descargando 0
need "Mapa legal listo" 400; tap "Ver zonas no aptas"; shot legal-00c-listo 2
back; sleep 8; shot legal-00d-zonas-cerca 2
for i in 1 2 3; do tap "−"; sleep 1; done; shot legal-00e-zonas-lejos 8
need "Menú"; tap "Menú"; need "Destino o ida y vuelta"; tap "Destino o ida y vuelta"; sleep 2
adb shell input swipe 540 1800 540 700 300; sleep 1
need "Continuar"; tap "Continuar"; need "Coordenadas"; tap "Coordenadas"; sleep 2
need "43.3420"; tap "43.3420"; sleep 1; adb shell input text "40.19713,-2.11"; adb shell input keyevent KEYCODE_BACK; sleep 1
shot legal-00-coordenadas 1
need "Ir a estas coordenadas"; tap "Ir a estas coordenadas"; need "Generar ruta"; tap "Generar ruta"
waitfor "legalidad" 30; shot legal-01-revisando 0
need "prohibido" 120; shot legal-02-resumen 4
tap "Repasar uno a uno"; shot legal-03-ficha 4
tap "Buscar alternativa"; sleep 2; shot legal-04-buscando 0
waitfor "esquivarlo\|No encuentro" 120; shot legal-05-alternativas 4
tap "Volver"; sleep 2
for i in 1 2 3 4 5; do tap "Dejarlo así"; sleep 2; done
tap "Cerrar"; sleep 3
# De una vez: cada tramo prohibido con su mejor alternativa
shot legal-05b-sin-cartel 2
tap "Menú"; need "Legal"; tap "Legal"; need "Esquivar"; tap "Esquivar"; sleep 2; shot legal-06-esquivando 0
need "Revisión terminada" 300; shot legal-07-resultado 4
tap "Usar esta ruta"; shot legal-08-navegando 6
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 6
shot legal-09-horizontal 2
tap "Menú"; sleep 2; tap "Legal"; shot legal-10-horizontal-panel 4
adb shell settings put system user_rotation 0; sleep 5
tap "Ajustes"; sleep 2; adb shell input swipe 540 1800 540 300 300; sleep 1; adb shell input swipe 540 1800 540 300 300; sleep 1
shot legal-11-ajustes 1
tap "Log de funcionamiento"; shot legal-12-log 3
adb logcat -d -b crash | tail -60
ls -la "$OUT"
