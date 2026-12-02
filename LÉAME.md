# TrailSync v18.0.3 - Notas de versión

## Cambios en v18.0.3

- **Reversión de la grabación pasiva al mover el mapa y descarga explícita por Rutas y Provincias (`index.html`)**:
  - Desactivado el grabador pasivo automático al desplazarse por el mapa (`persistLoadedOnlineTileToStorage` / `scheduleAsyncIncrementalTileRecorder`) para evitar que queden teselas sueltas e incompletas al explorar.
  - Conservada intacta la descarga explícita del corredor de la ruta (`Descargar mapa de la ruta`, margen de 500 m a cada lado hasta Z16) y alrededor de la posición actual (`Descargar alrededor de donde estoy`).
  - Añadido selector de **Provincias de España** en el modal de mapas offline (`Añadir provincia al mapa offline`) con cálculo previo de teselas y tamaño aproximado (Z10–Z15 según tamaño de provincia, cubriendo desde vista general hasta cruces de pista) que se suma acumulativamente a la carpeta `TrailSync/mapas/opentopo/` y al paquete offline sin duplicar teselas ya guardadas.
  - Renombrada la capa sin conexión a **OpenTopoMap Offline (Rutas y Provincias)** para reflejar con claridad las rutas y provincias descargadas en el dispositivo.

---

# TrailSync v18.0.2 - Notas de versión

## Cambios en v18.0.2

- **Conectividad de voz en redes móviles (4G/5G entre distintas operadoras)**:
  - Añadidos candidatos `turn:` y `turns:` por TCP/TLS en puerto `443` junto con `iceCandidatePoolSize: 2` para atravesar CGNAT y cortafuegos de operadoras móviles cuando no hay Wi-Fi.
  - Añadida configuración opcional de **Servidor TURN propio** (`turns:tu-servidor:443?transport=tcp`, usuario y contraseña) dentro de Ajustes para garantizar enlace de voz dedicado en el monte sin depender de relays públicos.
  - Eliminado el reinicio falso del micrófono (`AUDIO_ROUTE_CHANGE` / `forceRefresh=true`) provocado cuando el navegador revelaba las etiquetas de los dispositivos tras conceder permiso de audio en medio de la negociación ICE (`checking`), y ampliado el margen de recuperación ICE con `restartIce()`.
- **Activación y diagnóstico de permisos de GPS y Micrófono en el lobby**:
  - Nuevo panel en la pantalla inicial (`Permisos del dispositivo`) con estado en tiempo real y botón directo (`Activar permisos de GPS y Micrófono`) que dispara los diálogos nativos del navegador y guía al usuario si están bloqueados en los ajustes del sitio web.
  - Ampliado `maxlength` del campo de código de grupo en el lobby a 16 caracteres para permitir escribir códigos seguros de 12 caracteres sin recortes.

---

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
