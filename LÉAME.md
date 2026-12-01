# TrailSync v18.0.0 - Notas de versión

## Cambios en v18.0.0 (versión de seguridad)

- **Código de grupo**: 12 caracteres generados con `crypto.getRandomValues` (alfabeto sin ambiguos). Mínimo 8 para unirse; los códigos cortos de v17 ya no se aceptan.
- **Cifrado**: PBKDF2-SHA256 con 600 000 iteraciones y salt derivado del código; la clave se cachea por código (se deriva una sola vez).
- **Topic MQTT**: `trailsync/e2e/v18/<hash SHA-256 del código>`; el código ya no viaja en claro en el topic.
- **XSS**: se escapan nick, estado, incidencias y datos remotos; se eliminan datos remotos de los `onclick` inline y se validan coordenadas, nick y peerId recibidos.
- **Integridad**: SRI (`sha384`) + `crossorigin` en todas las librerías (Leaflet, MapLibre, PMTiles, MQTT, QR, jsQR), incluidos los fallbacks de unpkg; se elimina el fallback cdnjs sin hash.
- **QR de invitación**: se genera en local con `qrcode-generator`; se elimina `api.qrserver.com` (ya no se filtra el código a terceros).
- **CSP** mínima (`object-src 'none'; base-uri 'self'; form-action 'self'`).
- **sw.js**: caché `v18-0-0`; el POST `share_gpx` solo se acepta del mismo origen y con límite de 15 MB; solo se cachean librerías de jsDelivr/unpkg.
- **manifest.json**: eliminados los comodines `*/*` de `file_handlers` y `share_target`.
- Corregido `generateGroupCode` inexistente al abrir un GPX desde el lobby.

### Incompatibilidad
v18 **no interopera con v17** (cambian topic y clave). Todos los miembros de un grupo deben actualizar y crear un grupo nuevo.

### Pendiente / limitaciones conocidas
- Los brokers MQTT públicos (EMQX/HiveMQ) y el TURN público `openrelayproject` siguen siendo servicios compartidos; para uso serio conviene un broker y TURN propios.
- El enlace de seguimiento familiar sigue conteniendo el código del grupo y su caducidad (`exp`) solo se valida en el cliente.
- No hay protección anti-replay estricta (solo ventana temporal de 12 h).

## Cambios en v17.0.13

- Detección y conmutación automática de salida y micrófono ante cambios de dispositivo de audio (`devicechange`, vigilancia periódica de ruta de audio y regreso a primer plano `visibilitychange`): cuando se conectan o desconectan auriculares Bluetooth, intercomunicadores de casco o dispositivos USB, TrailSync actualiza automáticamente `setSinkId()` (incluyendo el retorno a salida predeterminada del sistema al desconectar Bluetooth), sustituye la pista de micrófono en vivo mediante `replaceTrack()` sin cortar la llamada grupal y reactiva la reproducción en todos los `<audio>` remotos.
- Selector inteligente de dispositivos de salida y entrada (`pickPreferredAudioOutput` y `pickPreferredAudioInput`) que prioriza auriculares/intercomunicadores externos y vuelve limpiamente a la salida predeterminada del sistema al desconectarlos.
- Conservados intactos el grabador incremental asíncrono diferido (+30 s), el almacenamiento offline OPFS en `TrailSync/mapas/opentopo/`, los iconos (`icon-192.png`, `icon-512.png`) y el modelo 3D (`icono_motorista.glb`).
