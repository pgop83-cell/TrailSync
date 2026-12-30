# PlanRutero para Android

La aplicación es la web de la previa dentro de un WebView, con un motor de rutas propio en el móvil.

- `web/movil.js`: une la web con el móvil (rutas, zonas, sitios, mapa en directo, tiempo, fotos, guardado, GPX).
- `adaptar.py`: monta la web final a partir de la previa. Si la previa cambia y un enganche no encaja, falla y dice cuál.
- `motor/`: BRouter 1.6.1 (licencia MIT, https://brouter.de), `Moto.java` y los perfiles de moto (`perfiles.py`). Los caminos (`.rd5`) se descargan en la aplicación por zonas.
- `datos/`: `descargar.py` y `sitios.py` sacan pueblos y sitios de Overture Maps; `es.json` es la máscara de España para la ortofoto.
- `servidor/`: `planrutero_servidor.py`, un solo archivo de Python con SQLite.
- `android/`: proyecto Gradle.

## Compilar
`PLANRUTERO_KEYSTORE=… PLANRUTERO_KEYSTORE_PASSWORD=… ANDROID_HOME=… ./montar.sh <site de la previa> <datos-site> <salida de sitios.py> <rutas-gpx>`

La clave de firma **no** está en el repositorio, que es público. Sin ella no se pueden publicar actualizaciones que se instalen encima.

## Servidor
`python3 planrutero_servidor.py` crea la base y la clave del grupo y escucha en el puerto 8765. Para usarlo fuera de casa, ponlo detrás de un túnel o proxy con https y arráncalo con `--solo-local`.

## Datos y licencias
Caminos: © colaboradores de OpenStreetMap (ODbL). Sitios: Overture Maps. Ortofoto: PNOA CC-BY 4.0 scne.es y Esri World Imagery. Tiempo: MET Norway. Las rutas de MotoRuta no se incluyen: hace falta permiso de sus autores.
