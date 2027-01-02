#!/usr/bin/env bash
# Instala la app nativa en el emulador y prueba los avisos de incidencia entre el grupo, con un
# compañero de mentira (companero.py) 1,2 km por delante y un código de grupo nuevo cada vez.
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
  shot grupo-99-fallo 0; exit 1
}

# Baja la ventana hasta que se vea el texto
down() { for _ in 1 2 3 4 5 6 7 8; do waitfor "$1" 4 && return 0; adb shell input swipe 540 1700 540 900 400; sleep 1; done; need "$1" 4; }

D=$(mktemp -d); CODE=$(python3 -c "import random; print(''.join(random.SystemRandom().choices('ABCDEFGHJKLMNPQRSTUVWXYZ23456789', k=12)))")
python3 -m venv "$D/v" && "$D/v/bin/pip" -q install paho-mqtt cryptography
"$D/v/bin/python" "$(dirname "$0")/companero.py" "$CODE" 40.22029 -2.11439 "$D" & trap 'touch "$D/fin"' EXIT
LAT=40.20949
ride() {
  for _ in $(seq 1 "$1"); do
    LAT=$(python3 -c "print(round($LAT+0.000135,6))")
    adb emu geo fix -2.11439 "$LAT" 1000 10 29 >/dev/null; sleep 0.9
  done
}
mira() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1; grep -o '[^"]*Incidencia · Nora' /tmp/ui.xml | head -1; }
{ set +x; } 2>/dev/null
# Entra ya en el grupo, como quien se unió antes
adb root; sleep 5; adb wait-for-device
P=/data/data/$PKG; U=$(adb shell stat -c %u $P | tr -d '\r')
printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="code">%s</string><string name="name">Prueba</string><string name="nick">Leo</string></map>\n' "$CODE" > "$D/grupo.xml"
adb push "$D/grupo.xml" /data/local/tmp/grupo.xml; adb shell "mkdir -p $P/shared_prefs; cp /data/local/tmp/grupo.xml $P/shared_prefs/grupo.xml; chown -R $U:$U $P/shared_prefs; restorecon -R $P/shared_prefs"
adb shell am start -n $PKG/.MainActivity
sleep 15; ride 12
need "Marcar incidencia" 30
for _ in $(seq 1 20); do grep -q '"nick": "Leo"' "$D/recibido" 2>/dev/null && break; sleep 2; done
grep -q '"nick": "Leo"' "$D/recibido" || { echo "El grupo no se ha conectado"; shot grupo-99-fallo 0; exit 1; }
sleep 12 # el saludo de «Nora ha entrado al grupo»
touch "$D/marca"; sleep 5; adb exec-out screencap -p > "$OUT/grupo-01-llega.png"
A=$(mira); echo "Aviso: $A"; [ -n "$A" ] || { echo "El aviso no llega"; exit 1; }
# Hasta unos 350 m: el primero ya se ha quitado solo y vuelve a salir al acercarse
ride 46; sleep 1; adb exec-out screencap -p > "$OUT/grupo-02-cerca.png"
A=$(mira); echo "Aviso: $A"; [ -n "$A" ] || { echo "No avisa al acercarse"; exit 1; }
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 5; adb exec-out screencap -p > "$OUT/grupo-03-horizontal.png"
adb shell settings put system user_rotation 0; sleep 4
ride 36; sleep 1
[ -z "$(mira)" ] || { echo "El aviso no se quita al pasar"; shot grupo-99-fallo 0; exit 1; }
# Y al revés: la mía le llega al compañero, en el momento y también con la posición
tap "Marcar incidencia"; adb exec-out screencap -p > "$OUT/grupo-04-mia.png"; ride 8; sleep 4
adb logcat -d -b crash | tail -40
python3 - "$D/recibido" <<'PY'
import json, sys
M = [json.loads(l) for l in open(sys.argv[1])]
w = [m['waypoint'] for m in M if m['kind'] == 'WAYPOINT']
p = [i for m in M if m['kind'] in ('POS', 'HELLO') for i in m.get('incidents', [])]
print(len(M), 'mensajes;', w[:1], len(p))
assert w and w[0]['incident'] and w[0]['author'] == 'Leo' and len({x['id'] for x in w}) == 1, 'al momento'
assert p and {x['id'] for x in p} == {w[0]['id']}, 'con la posición, y sin reenviar las ajenas'
print('AVISOS DEL GRUPO CORRECTOS')
PY
