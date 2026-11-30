# TrailSync v17.0.11 - Notas de versión

## Cambios en v17.0.11

- Sala de voz grupal multipunto (N motoristas) en malla WebRTC P2P: cada móvil transmite su micrófono únicamente a los demás miembros del grupo y reproduce en elementos `<audio>` independientes las voces de todos los compañeros conectados, mezclándolas en el auricular Bluetooth sin reproducir su propio micrófono.
- Entrada automática en modo activo (`open`) al abrirse la sala de voz en el grupo, permitiendo hablar y escuchar en ambos sentidos desde el primer instante (con botón de silencio individual `muted` o desconexión `off` disponibles en cualquier momento).
- Eliminado el doble enganche del micrófono local con `AudioContext.createMediaStreamSource()` para preservar la cancelación de eco por hardware (`echoCancellation`) de Android Chrome y evitar retorno local.
- Deduplicación de ofertas SDP (`OFFER`) idénticas recibidas por los dos brokers MQTT paralelos, enlace rápido de nuevos miembros que entran tarde al grupo y limpieza automática de conexiones WebRTC al abandonar un compañero el grupo.
- Conservados intactos el grabador incremental asíncrono diferido (+30 s), el almacenamiento offline OPFS en `TrailSync/mapas/opentopo/`, los iconos (`icon-192.png`, `icon-512.png`) y el modelo 3D (`icono_motorista.glb`).
