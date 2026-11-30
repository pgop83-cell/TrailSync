# TrailSync v17.0.10 - Notas de versión

## Cambios en v17.0.10

- Corregido el error `MEDIA_ERR_DECODE (error=3)` en `RemoteAudioEl` en Android Chrome: eliminada la doble conexión del `MediaStream` remoto hacia `voiceAudioCtx.createMediaStreamSource()` y evitada la llamada innecesaria a `setSinkId('')` cuando solo hay una salida del sistema, permitiendo que ambos teléfonos reproduzcan exclusivamente el audio remoto de los compañeros sin pausarse ni acoplarse.
- Sustituido el medidor de recepción por lectura directa de estadísticas WebRTC (`pc.getStats()` sobre `inbound-rtp`) y añadida autorecuperación de `<audio>` si el sistema interrumpe la reproducción.
- Declarado `heartbeatTimer` antes de `startHeartbeatLoop()` para eliminar el aviso `heartbeatTimer is not defined` en el arranque.
- Conservados intactos el grabador incremental asíncrono diferido (+30 s), el almacenamiento offline en `TrailSync/mapas/opentopo/`, los iconos (`icon-192.png`, `icon-512.png`) y el modelo 3D (`icono_motorista.glb`).
