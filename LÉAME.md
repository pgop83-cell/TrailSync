# TrailSync v17.0.9 - Notas de versión

## Cambios en v17.0.9

- Corregida la condición de carrera en `setGroupVoiceMode()` y `ensureLocalMicrophoneStream()` mediante bloqueo único de inicialización (`micInitPromise`) y sincronización inmediata del estado (`syncLocalMicTrackState()`), evitando que el micrófono quedara silenciado (`Sender[0].enabled=false`) al entrar en el canal abierto.
- Eliminado el bucle de eco acústico en Android Chrome: ahora se envía directamente la pista `getUserMedia` con cancelación de eco por hardware (AEC) en lugar de pasar por `MediaStreamAudioDestinationNode` ni conectar el micrófono a `voiceAudioCtx.destination` (que desactivaba el AEC del teléfono y provocaba que un móvil reprodujera el audio de ambos micros incluido el suyo propio).
- Configurado el transceptor de audio WebRTC como `sendrecv` bidireccional desde el inicio de la negociación.
- Corregidos los avisos de arranque (`updateDeviceFolderUi` y `urlGroupParam`) detectados en el log de diagnóstico.
- Conservados intactos el grabador incremental asíncrono diferido (+30 s), el almacenamiento offline en `TrailSync/mapas/opentopo/`, los iconos (`icon-192.png`, `icon-512.png`) y el modelo 3D (`icono_motorista.glb`).
