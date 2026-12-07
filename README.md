# MareGPS — Aplicación web (PWA) de visibilidad del estado del mar, swell y oleaje por GPS

Esta carpeta contiene los archivos necesarios para ejecutar una aplicación web ligera que obtiene tu ubicación mediante **GPS (`navigator.geolocation`)** y muestra el estado del mar, **swell**, **altura y periodo de ola**, **viento**, **temperatura superficial** y una **estimación práctica de visibilidad** en el punto en el que te encuentras.

## Archivos incluidos
- `index.html`: Interfaz principal de la aplicación.
- `styles.css`: Estilos visuales adaptados a móvil y escritorio.
- `app.js`: Lógica de geolocalización GPS, consulta a **Open-Meteo Marine API** y **Open-Meteo Forecast API**, cálculo de visibilidad y modo demo/manual.
- `manifest.json` y `sw.js`: Configuración básica de PWA para instalar o cachear los recursos estáticos.

## Cómo ejecutarla en local
Por seguridad del navegador, la geolocalización GPS funciona mejor en **HTTPS** o en **`localhost` / `127.0.0.1`** (no abriendo `index.html` directamente con `file://`).

Con Python:
```bash
python3 -m http.server 8080
```
Luego abre `http://localhost:8080` en tu navegador y concede permiso de ubicación.

## Nota importante
La estimación de visibilidad combina factores meteorológicos y de oleaje (viento/chop, altura de ola y periodo de swell), pero no sustituye la observación directa en el lugar ni los partes o avisos oficiales de seguridad marítima.
