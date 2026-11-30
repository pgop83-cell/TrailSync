# TrailSync v17.0.8 - Notas de versión

## Cambios en v17.0.8

- Implementado grabador incremental asíncrono diferido: tras entrar en la pantalla del mapa (`enterTracker()`), espera 30 segundos y comienza a guardar en segundo plano y sin bloquear la interfaz las teselas de **OpenTopoMap (Relieve)** descargadas en online que aún no existan en `TrailSync/mapas/opentopo/`.
- Pausado automático del grabador incremental si se sale al lobby, si no hay cobertura o mientras haya una descarga manual activa.
- Conservada la persistencia del mapa offline al actualizar la versión de la aplicación, las dos únicas opciones de descarga en **OpenTopoMap (Relieve)** y la capa **OpenTopoMap Offline (Incremental)**.
- Conservados intactos todos los iconos (`icon-192.png`, `icon-512.png`) y el modelo 3D (`icono_motorista.glb`).
