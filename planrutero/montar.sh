#!/bin/sh
# Monta la web y compila la APK. Uso: montar.sh <site de la previa> <datos-site> <salida de datos/sitios.py> <rutas-gpx>
set -e
cd "$(dirname "$0")"
A=android/app/src/main/assets; mkdir -p $A/perfiles
python3 -I motor/perfiles.py motor/perfiles
cp motor/perfiles/* $A/perfiles/
python3 -I adaptar.py "$1" "$2" "$3" "$4" $A/www
cd android && gradle --no-daemon -q "${TAREA:-assembleRelease}"
