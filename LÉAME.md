# TrailSync v17.0.1 - Registro de cambios

## Novedades y mejoras en v17.0.1

- **Apertura inmediata del menú de capas en navegador:** `openLayersModal()` abre el selector de capas al instante y actualiza la detección offline en segundo plano sin bloquear la interfaz en navegadores de escritorio.
- **Descarga acumulativa de ruta sin conexión (+500 m a cada lado):** Nuevo botón en **Mapas Offline** para descargar las teselas `z/x/y` de la ruta activa (GPX o ruta planificada) con margen de 500 m a izquierda y derecha y añadirlas al fichero `.tsmap` existente (o crear `TrailSync_Rutas_Offline.tsmap` si aún no existe) sin borrar lo descargado anteriormente.
- **Sincronización de versión `17.0.1`:** Actualizada en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v17-0-1`) y `LÉAME.md`, manteniendo intactos los iconos y el modelo 3D.
