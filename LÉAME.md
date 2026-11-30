# TrailSync v17.0.13 - Notas de versión

## Cambios en v17.0.13

- Detección y conmutación automática de salida y micrófono ante cambios de dispositivo de audio (`devicechange`, vigilancia periódica de ruta de audio y regreso a primer plano `visibilitychange`): cuando se conectan o desconectan auriculares Bluetooth, intercomunicadores de casco o dispositivos USB, TrailSync actualiza automáticamente `setSinkId()` (incluyendo el retorno a salida predeterminada del sistema al desconectar Bluetooth), sustituye la pista de micrófono en vivo mediante `replaceTrack()` sin cortar la llamada grupal y reactiva la reproducción en todos los `<audio>` remotos.
- Selector inteligente de dispositivos de salida y entrada (`pickPreferredAudioOutput` y `pickPreferredAudioInput`) que prioriza auriculares/intercomunicadores externos y vuelve limpiamente a la salida predeterminada del sistema al desconectarlos.
- Conservados intactos el grabador incremental asíncrono diferido (+30 s), el almacenamiento offline OPFS en `TrailSync/mapas/opentopo/`, los iconos (`icon-192.png`, `icon-512.png`) y el modelo 3D (`icono_motorista.glb`).
