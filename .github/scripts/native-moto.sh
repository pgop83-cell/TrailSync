#!/usr/bin/env bash
# Instala la app nativa en el emulador y graba un trayecto con GPS y sensores simulados
# (recta, curva a izquierdas y un salto): ventana de telemetría y GPX guardado.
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
  shot moto-99-fallo 0; exit 1
}

# Baja la ventana hasta que se vea el texto
down() { for _ in 1 2 3 4 5 6 7 8; do waitfor "$1" 4 && return 0; adb shell input swipe 540 1700 540 900 400; sleep 1; done; need "$1" 4; }

sensor() { adb emu sensor set "$1" "$2" >/dev/null; }
LAT=40.20949
# [1] segundos hacia el norte a unos 15 m/s (29 nudos)
ride() {
  for _ in $(seq 1 "$1"); do
    LAT=$(python3 -c "print(round($LAT+0.000135,6))")
    adb emu geo fix -2.11439 "$LAT" 1000 10 29 >/dev/null; sleep 0.9
  done
}
# Última posición que ha dado Android, para distinguir un fallo de la app de uno del GPS del emulador
gps() { echo "[$1] $(date +%T) enviada $LAT; Android:"; adb shell dumpsys location | grep -iE 'last location=|last .*location.*gps' | head -4; }
{ set +x; } 2>/dev/null
sensor acceleration 0:9.81:0; sensor gyroscope 0:0:0
adb shell am start -n $PKG/.MainActivity
sleep 12
adb shell input swipe 540 1800 540 300 300; sleep 2
need "Ir al mapa sin grupo"; down "Grabando la salida"; shot moto-00-inicio 1
tap "Ir al mapa sin grupo"; sleep 4
ride 25
# Una incidencia, con un solo toque
tap "Marcar incidencia"; shot moto-06-incidencia 1; ride 2
gps recta; sensor gyroscope 0:0.4:0; ride 6; gps curva; sensor gyroscope 0:0:0; ride 5
sensor acceleration 0:0:0; sleep 0.5; sensor acceleration 0:28:0; sensor acceleration 0:9.81:0; ride 5; gps salto
shot moto-01-mapa 1
need "KM/H"; tap "KM/H"; need "Telemetría del trayecto"; sleep 1
adb shell input swipe 540 1700 540 700 400; shot moto-02-telemetria 2
# Pantalla apagada: se sigue grabando
back; adb shell input keyevent KEYCODE_SLEEP; ride 10; gps apagada; adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard; sleep 3
need "Atrás"; tap "Atrás"
need "Subirla al grupo"; need "Quién eres"; shot moto-03-guardar 1
# Con nombre, pero sin subirla: la prueba no debe llegar al servidor de verdad
tap "El mismo nombre que en"; adb shell input text Prueba; adb shell input keyevent KEYCODE_ESCAPE; sleep 1; shot moto-04-nombre 1
tap "Subirla al grupo"; sleep 1; shot moto-05-sin-subir 1; tap "💾 Guardar ruta"; sleep 4
adb root; sleep 5; adb wait-for-device
# Copia en la carpeta común, sin permiso de archivos, y marcada como no compartida
adb shell 'cat /sdcard/Documents/RutasMoto/*.gpx' > /tmp/comun.gpx; grep -q 'app="trailsync" mounted="[01]" share="0"' /tmp/comun.gpx && echo "CARPETA COMÚN CORRECTA" || { adb shell ls -laR /sdcard/Documents; adb logcat -d | grep -i salidas | tail; exit 1; }
F=$(adb shell "ls -t /data/data/$PKG/files/rutas/*.gpx | head -1" | tr -d '\r')
adb shell "cat '$F'" > "$OUT/moto-ruta.gpx"
wc -c "$OUT/moto-ruta.gpx"
adb logcat -d -b crash | tail -60
python3 - "$OUT/moto-ruta.gpx" <<'PY'
import sys, xml.etree.ElementTree as ET
M = '{urn:moto-telemetry:1}'
r = ET.parse(sys.argv[1]).getroot()
v = lambda n: [float(e.text) for e in r.iter(M + n)]
pts = len(list(r.iter('{http://www.topografix.com/GPX/1/1}trkpt')))
print('hora de cada punto', [e.text[11:19] for e in r.iter('{http://www.topografix.com/GPX/1/1}time')])
print('puntos', pts, 'lean', v('leanMax'), 'saltos', [e.attrib for e in r.iter(M + 'jump')])
assert pts > 30 and -45 < min(v('leanMax')) < -25 and len(list(r.iter(M + 'jump'))) == 1
print('TELEMETRÍA CORRECTA')
G = '{http://www.topografix.com/GPX/1/1}'
w = [x for x in r.iter(G + 'wpt') if x.findtext(G + 'type') == 'incidencia']
print('incidencias', [(x.attrib, x.findtext(G + 'time')) for x in w])
assert len(w) == 1 and abs(float(w[0].get('lon')) + 2.11439) < .001 and w[0].findtext(G + 'time')
print('INCIDENCIA CORRECTA')
PY
