# TrailSync v17.0.6 - Notas de versión

## Cambios en v17.0.6 (retomado desde v17.0.2)

- Ventana de descarga offline simplificada a una única fuente fija: **OpenTopoMap (Relieve)**, eliminando las descargas completas de España (`.pmtiles` y `.osm.pbf`) y los selectores de capa o zoom.
- Añadidas únicamente las dos acciones solicitadas en la ventana de descarga:
  - **Descargar mapa de la ruta**: descarga el corredor de la ruta activa (+500 m a cada lado) y lo suma al mapa offline existente.
  - **Descargar alrededor de donde estoy**: descarga el área alrededor de la posición actual (radio de 4,5 km) en OpenTopoMap (Relieve) y lo suma al mapa offline existente.
- Menú de capas (`MAPAS OFFLINE`) actualizado: eliminadas las entradas anteriores de España y sustituido por la capa **OpenTopoMap Offline (Incremental)** que va acumulando automáticamente las teselas de relieve al navegar o descargar.
- Conservados intactos todos los iconos (`icon-192.png`, `icon-512.png`) y modelos 3D (`icono_motorista.glb`).
