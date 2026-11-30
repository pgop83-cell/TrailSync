# TrailSync v17.0.3 - Registro de cambios

## Novedades y mejoras en v17.0.3

- **Descarga única en OpenTopoMap (Relieve) con solo 2 acciones:** Eliminadas las descargas de mapas completos de España y los selectores extra; solo se descarga **OpenTopoMap (Relieve)** mediante dos botones: **Descargar mapa de la ruta (+500 m a cada lado)** y **Descargar alrededor de donde estoy (acumulativo)**.
- **Capa offline única incremental en el menú de capas:** En el selector de capas offline queda únicamente **OpenTopoMap (Relieve) · Incremental Offline**, seleccionable directamente y con contador acumulado en `TrailSync/mapas/opentopo/`.
- **Grabación incremental asíncrona sin saturación:** Las teselas cargadas en modo online y las descargadas por lote se encolan y escriben en segundo plano en lotes pequeños con pausas (`14–16 ms`) y deduplicación para evitar cuellos de botella o bloqueos en el móvil.
- **Sincronización de versión `17.0.3`:** Actualizada en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v17-0-3`) y `LÉAME.md`, conservando intactos los iconos y el modelo 3D.
