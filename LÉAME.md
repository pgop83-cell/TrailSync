# TrailSync v17.0.7 - Notas de versión

## Cambios en v17.0.7

- Corregida la recursión infinita en `clearOfflineRuntimeCaches()` (sustituida la llamada recursiva por `offlineResolvedTileCache.clear()`), que provocaba el error `Maximum call stack size exceeded` justo después de completar la fusión del paquete offline.
- Eliminada la línea residual de mapas de España en el log de diagnóstico offline.
- Mantenidas intactas las dos únicas opciones de descarga en **OpenTopoMap (Relieve)** (`Descargar mapa de la ruta` y `Descargar alrededor de donde estoy`) y la capa **OpenTopoMap Offline (Incremental)**.
- Conservados intactos todos los iconos (`icon-192.png`, `icon-512.png`) y el modelo 3D (`icono_motorista.glb`).
