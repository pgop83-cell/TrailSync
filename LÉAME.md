# TrailSync v17.0.3 - Registro de cambios

## Novedades y mejoras en v17.0.3

- **Descarga de track con pasillo de 500 m a cada lado:** Nuevo botón en **Mapas Offline** que calcula el corredor de 500 m a izquierda y derecha del track o ruta activa y descarga sus teselas `z/x/y` hasta el nivel seleccionado en un paquete `.tsmap` acumulativo.
- **Acumulación progresiva de zonas y navegación online:** Al solicitar nuevas zonas con el mismo nombre de paquete o navegar con conexión sobre un paquete `.tsmap` montado, las teselas nuevas se fusionan en el paquete sin borrar las anteriores para conservar el detalle en salidas posteriores sin cobertura.
- **Sincronización de versión `17.0.3`:** Actualizada en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v17-0-3`) y `LÉAME.md`, conservando intactos los iconos y el modelo 3D.
