# TrailSync v17.0.2 - Registro de cambios

## Novedades y mejoras en v17.0.2

- **Descarga directa en OpenStreetMap + Curvas de relieve:** Eliminado el selector de capa en la descarga de ruta; todas las descargas de corredor (+500 m a cada lado) se realizan siempre sobre `opentopo` (OpenStreetMap + Curvas de relieve) y se acumulan en el almacenamiento local y paquete `.tsmap` sin sobrescribir tramos anteriores.
- **Fusión asíncrona por lotes sin saturar ni desbordar:** La consolidación en `.tsmap` se ejecuta de forma asíncrona en lotes pequeños cediendo el hilo entre ciclos y con salvaguarda de tamaño (>420 MB), manteniendo las teselas en `TrailSync/mapas/opentopo/` listas sin bloquear la interfaz ni fallar por memoria.
- **Menú de capas simplificado con capa offline única:** Eliminadas las dos opciones antiguas de mapas offline de España (`Carreteras y pistas de España .pmtiles` y `España OpenStreetMap .osm.pbf`) en la pantalla de capas, dejando únicamente **OpenStreetMap + Curvas de relieve (Offline)** seleccionable directamente con contador de teselas acumuladas.
- **Sincronización de versión `17.0.2`:** Actualizada en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v17-0-2`) y `LÉAME.md`, conservando intactos los iconos y el modelo 3D.
