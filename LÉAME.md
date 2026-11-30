# TrailSync v17.0.2 - Registro de cambios

## Novedades y mejoras en v17.0.2

- **Descargador web integrado en formato `.tsmap`:** Nuevo generador dentro de **Mapas Offline** que descarga directamente las teselas `z/x/y` de la web (IGN Topográfico MTN25/50, OpenTopoMap u OpenStreetMap) hasta **Z17** sobre la vista actual o un radio de 10/20 km, las empaqueta automáticamente en un archivo `.tsmap` validado dentro de `TrailSync/paquetes/` y activa su capa offline.
- **Exportación directa para Google Drive (`📤`):** Cada paquete `.tsmap` generado puede descargarse con un toque desde la lista de paquetes instalados para subirlo a Google Drive y compartirlo con el grupo.
- **Motor único y capas dinámicas validadas:** Mantiene el motor único de teselas `z/x/y` y la creación dinámica de capas offline exclusivamente a partir de paquetes `.tsmap` validados.
- **Sincronización de versión `17.0.2`:** Actualizada en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v17-0-2`) y `LÉAME.md`, conservando intactos los iconos y el modelo 3D.
