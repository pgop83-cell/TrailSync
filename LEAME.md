# TrailSync v17.0.5 - Notas de version

## Cambios en v17.0.5

- Corregida recursion infinita en `clearOfflineRuntimeCaches()` (reemplazada la llamada recursiva por `offlineResolvedTileCache.clear()`) que bloqueaba el hilo principal al actualizar caches o paquetes offline.
- Evitado el montaje automatico bloqueante de archivos `.pmtiles` grandes (>150 MB) durante el escaneo inicial en la pantalla de grupo.
- Reforzado el flujo de entrada al mapa en `createAndEnterGroup()` y `joinExistingGroup()` con respaldo automatico de indicativo y arranque del bucle de seguimiento.
- Actualizada la version visible de la aplicacion y la cache del Service Worker a `17.0.5` en `index.html`, `manifest.json` y `sw.js`, conservando intactos todos los iconos y recursos.
