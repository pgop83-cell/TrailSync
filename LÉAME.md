# TrailSync v19.0.5 - Notas de version

## Cambios en v19.0.5 (actualizacion de version y empaquetado de release)

- **Versionado**: actualizada la version a `19.0.5` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-0-5`), `README.md` y `LÉAME.md`.
- **Integridad de recursos**: conservados sin modificaciones los iconos (`icon-192.png`, `icon-512.png`), el modelo 3D (`icono_motorista.glb`) y los distintivos (`badge_*.png`).

---

# TrailSync v19.0.4 - Notas de version

## Cambios en v19.0.4 (actualizacion de version y empaquetado de release)

- **Versionado**: actualizada la version a `19.0.4` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-0-4`), `README.md` y `LÉAME.md`.
- **Integridad de recursos**: conservados sin modificaciones los iconos (`icon-192.png`, `icon-512.png`), el modelo 3D (`icono_motorista.glb`) y los distintivos (`badge_*.png`).

---

# TrailSync v19.0.3 - Notas de version

## Cambios en v19.0.3 (repostaje del grupo por kilometraje y gasolineras siempre visibles)

- **Selector de repostaje en planificador de ruta (`#routePlannerModal`)**: añadido encima de los perfiles de Carretera y Off-Road el bloque de repostaje del grupo con el distintivo `badge_fuel_stop.png` y accesos rápidos de autonomía (`100 km`, `150 km`, `200 km`, `250 km` y `300 km`) para adaptarse a la moto de menor autonomía sin lanzar alertas automáticas.
- **Paradas automáticas en la ruta generada**: si el usuario activa el intervalo de repostaje al crear una ruta rutable, se calculan y marcan sobre el trazado las paradas cada `N` kilómetros (vinculadas a la gasolinera más cercana cuando hay datos disponibles) y se incluyen como waypoints `<wpt>` al exportar el GPX.
- **Gasolineras siempre visibles en el mapa**: añadida la capa permanente `fuelStationsMapLayer` que muestra estaciones de servicio (`amenity=fuel`) en el área visible del mapa de forma continua.
- **Versionado**: actualizada la version a `19.0.3` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-0-3`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.0.2 - Notas de version

## Cambios en v19.0.2 (actualizacion de version y empaquetado de release)

- **Versionado**: actualizada la version a `19.0.2` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-0-2`) y `LÉAME.md`.
- **Integridad de recursos**: conservados sin modificaciones los iconos (`icon-192.png`, `icon-512.png`), el modelo 3D (`icono_motorista.glb`) y los distintivos (`badge_*.png`).

---

# TrailSync v19.0.1 - Notas de version

## Cambios en v19.0.1 (protección permanente de mapas en carpeta)

- **Mapas protegidos ante cambios de versión y limpieza**: desactivado cualquier borrado programático de `TrailSync/mapas` y paquetes de mapas desde el código (`clearOfflineMapCache` y `deleteTsmapPackage`), manteniendo intactos los mapas en el dispositivo salvo borrado manual del usuario.
- **Versionado**: actualizada la versión a `19.0.1` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-0-1`) y `LÉAME.md`.

---

# TrailSync v19.0.0 - Notas de version

## Cambios en v19.0.0 (eliminado botón de voz en el mapa)

- **Pantalla del mapa**: retirado el botón flotante de micrófono (`#btnVoice` / `.voice-control-wrap`) de la barra lateral sin alterar el código JavaScript ni el resto de controles.
- **Versionado**: actualizada la versión a `19.0.0` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-0-0`) y `LÉAME.md`.

---

# TrailSync v18.2.13 - Notas de version

## Cambios en v18.2.13 (limpieza TURN, estado fuera de ruta y log del grabador)

- **ICE y TURN**: retirado el servidor y credenciales publicas no fiables de openrelay.metered.ca en DEFAULT_RTC_ICE_SERVERS, conservando servidores STUN base y el soporte de TURN personalizado via localStorage (trailsync_custom_turn_url, trailsync_custom_turn_user y trailsync_custom_turn_pass).
- **Estado fuera de ruta**: declarada explicitamente la variable wasOffRouteState en el bloque de alertas de desvio para evitar referencias sin inicializar.
- **Grabador incremental**: mejorado el registro de errores en catch (eTileSave) para mostrar nombre, mensaje o serializacion util en lugar de un objeto vacio.
- **Versionado**: actualizada la version a 18.2.13 en index.html, manifest.json, sw.js y LÉAME.md.

---

# TrailSync v18.2.12 - Notas de versión

## Cambios en v18.2.12 (voz de grupo, arquitectura actual: malla WebRTC + MQTT)

- **Seguridad**: eliminadas del cliente las credenciales TURN privadas de Metered (estaban visibles en el código). Revócalas en tu cuenta de Metered. Para TURN propio usa Ajustes (`trailsync_custom_turn_*`).
- **Reinicio ICE real** (`restartIceForPeer`): `restartIce()` no generaba ninguna oferta. Ahora, tras 3 s en `disconnected` o en `failed`, se envía una oferta con `iceRestart:true`.
- **Reconexión tras recarga**: cada sesión de voz lleva un `epoch`; si cambia, se descarta la conexión vieja. Una oferta con otra huella DTLS sustituye la conexión; los candidatos ICE de una negociación posterior se guardan en cola en vez de perderse.
- **Señalización de voz limpia**: `VOICE_SIG` va a su propio topic (`voice_<peer>`), sin `retain`, QoS 1, sin posición GPS y caduca a los 90 s (antes compartía topic con la posición, con retain y 12 h de validez).
- **Reenvíos**: oferta sin respuesta se reenvía a los 6 s; una oferta repetida reenvía la respuesta si se perdió.
- **Micrófono**: ya no se corta tu micro al oír a otro (semidúplex desactivado; `localStorage trailsync_loop_guard=1` lo reactiva). El micrófono ya NO se activa por una señal remota: aparece un aviso y te unes pulsando el botón (`trailsync_voice_autojoin=1` restaura la unión automática).
- **Temporizador ICE** de relay forzado: de 4,5 s a 12 s. `isMobileCellularConnection()` ya no da verdadero en wifi.
- **Rendimiento**: el log se guarda en `localStorage` cada 5 s (antes por cada línea), bucles de estadísticas a 1-1,5 s y en pausa con la app oculta, vigilante de dispositivos cada 5 s.
- **Diagnóstico**: los errores de señalización (`SIG_OFFER_ERR`, `SIG_ANSWER_ERR`, `SIG_ICE_ERR`, `SIG_OFFER_TX_ERR`, `ICE_RESTART_ERR`) se registran en el log único.
- Eliminado código muerto en `forceUnlockAndReconnectVoice`.
- **Compatibilidad**: todos los miembros del grupo deben actualizar a esta versión; las versiones anteriores no entienden el nuevo topic de voz.

---

# TrailSync v18.2.11 - Notas de versión

## Cambios en v18.2.11

- **Reintento limpio en modo relay y desbloqueo de oferta tras `RTC_RELAY_FALLBACK` (`index.html`)**:
  - Se limpia el temporizador antirebote `lastOfferSentAtByPeer` antes de lanzar la oferta en modo `relay` (`iceTransportPolicy: 'relay'`), evitando que se descarte la reconexión cuando el primer intento en `checking` supera los 4,5 segundos.
  - Se registra explícitamente `relayOnly=true` en `RTC_RELAY_FALLBACK` para distinguir el paso a conexión forzada por TURN.
- **Deduplicación de señales de voz sin `sigId` y estabilización de `<audio>` remoto (`index.html`)**:
  - Se añade huella de deduplicación temporal en `handleIncomingVoiceSignal()` para absorber ráfagas duplicadas de señalización entre múltiples brókeres MQTT.
  - En `pc.ontrack` se reutiliza el `MediaStream` activo si la pista de audio en vivo ya está adjunta, evitando reasignaciones innecesarias de `srcObject` y errores `MEDIA_ERR_DECODE` (`code=3`).
- **Actualización de versión y caché (`index.html`, `manifest.json`, `sw.js`, `LÉAME.md`)**:
  - Versión incrementada de `18.2.10` a `18.2.11` y caché de aplicación actualizada a `trailsync-app-shell-v18-2-11`.

---

# TrailSync v18.2.10 - Notas de versión

## Cambios en v18.2.10

- **Corrección de negociación WebRTC/ICE en redes móviles 4G/5G con CGNAT (`index.html`)**:
  - Se añaden servidores TURN adicionales (`a.relay.metered.ca` y `standard.relay.metered.ca` en puertos 80/443 TCP/TLS) junto a `openrelay.metered.ca` para garantizar candidatos `relay` cuando el operador móvil bloquea UDP P2P directo (`host`/`srflx`).
  - Se añade un temporizador de respaldo de 4,5 segundos (`checking-timeout-4.5s`) cuando `iceConnectionState` queda atascado en `checking`, conmutando automáticamente a `iceTransportPolicy: 'relay'` (`RTC_RELAY_FALLBACK`) sin esperar los 15 segundos de caída del navegador.
  - Se filtra la ráfaga de ofertas SDP duplicadas por doble bróker MQTT (`HiveMQ` + `EMQX`) en ventanas de 2,2 segundos para evitar reiniciar la negociación ICE mientras los candidatos están conectando.

---

# TrailSync v18.2.9 - Notas de versión

## Cambios en v18.2.9

- **Procesamiento prioritario de `STOP` y `STOP_CLEAR` y trazas de diagnóstico (`index.html`)**:
  - `handleIncomingGroupMessage()` procesa `STOP` y `STOP_CLEAR` al inicio antes de filtros de coordenadas o estado de compañero, garantizando que el aviso visual (`stopScreenGlowBorder`, `stopPersistentBanner`, `btnStopAction`) y por voz salte en los demás dispositivos.
  - Se registran eventos `STOP_TX`, `STOP_RX` y `STOP_CLEAR_RX` en el log unificado para diagnosticar cualquier envío o recepción.

---

# TrailSync v18.2.8 - Notas de versión

## Cambios en v18.2.8

- **Entrega fiable del aviso de parada (`STOP` / `STOP_CLEAR`) entre dispositivos del grupo (`index.html`)**:
  - Además del topic del compañero, se publica el aviso de parada en un topic dedicado (`stop_<peerId>`) con `qos: 1` y reintento a `1500 ms` para asegurar que salta en los demás dispositivos del grupo, evitando duplicados en 4 segundos.

---

# TrailSync v18.2.7 - Notas de versión

## Cambios en v18.2.7

- **Prioridad y fiabilidad al abrir enlaces de invitación (`?grupo=...&nombre=...`) (`index.html`)**:
  - Al abrir un enlace de invitación con `?grupo=`, se prioriza siempre el código invitado sobre un grupo anterior guardado en memoria (`savedActiveCode`) y se muestra el aviso de invitación para unirse al grupo indicado.
  - `joinExistingGroup()` conserva el código de invitación si el campo está vacío o si el usuario entra desde el enlace de invitación.

---

# TrailSync v18.2.6 - Notas de versión

## Cambios en v18.2.6

- **Limpieza completa al cerrar el track para navegación libre (`index.html`)**:
  - `clearSharedRoute()` oculta de inmediato el aviso rojo de desvío de track (`offRouteAlertPill`), limpia `plannedCoords` y el estado de desvío (`wasOffRouteState`) y registra el instante de cierre (`clearedRouteTimestamp`) para que un mensaje retenido antiguo no vuelva a activar la ruta cerrada.

---

# TrailSync v18.2.5 - Notas de versión

## Cambios en v18.2.5

- **Envío de toda la ficha del track entre usuarios del grupo (`index.html`)**:
  - Al cargar o compartir un track del grupo (`SHARED_ROUTE`), se transmiten junto con el trazado el creador (`creatorAuthor`), origen, destino, lugares de paso, dificultad, estrellas de disfrute, temporada recomendada y nota de terreno.
- **Guardar en favoritos conservando los datos del creador (`index.html`)**:
  - Al pulsar **Guardar** en la tarjeta de ruta compartida o dentro de **Tracks guardados**, el formulario carga los datos del creador y permite a cualquier compañero guardarlo en sus favoritos manteniendo el autor original y los metadatos del track.

---

# TrailSync v18.2.4 - Notas de versión

## Cambios en v18.2.4

- **Ficha previa al guardar ruta favorita (`index.html`)**:
  - Al pulsar guardar ruta (tanto desde **Tracks guardados** como desde el menú rápido) se abre un formulario rápido para elegir **Dificultad** (`🟢 Fácil`, `🟡 Media`, `🔴 Difícil`, `🟣 Extrema`), **Nivel de disfrute** (`1⭐` a `5⭐`), **Temporada** (`❄️ Invierno / Todo el año` o `☀️ Solo verano`) y **Nota de terreno**.
- **Insignias con iconos bajo los kilómetros en la lista (`index.html`)**:
  - Cada track guardado muestra bajo el título y los kilómetros sus etiquetas visuales con iconos de dificultad, estrellas de disfrute y temporada recomendada.

---

# TrailSync v18.2.3 - Notas de versión

## Cambios en v18.2.3

- **Nombre automático con origen, destino y hasta 3 lugares de paso (`index.html`)**:
  - Al guardar una ruta o track en favoritos, `resolveTrackRouteDescriptor` consulta el inicio, el final y 3 puntos intermedios del trazado para componer un nombre descriptivo (`Origen → Destino (Lugar 1, Lugar 2, Lugar 3)`) y guardar esos datos en el registro del track.
- **Botón «Ver» desplegable sin salir de la lista (`index.html`)**:
  - Cada track guardado incluye un botón **Ver** que abre o cierra (con un toque cada vez) los detalles guardados directamente dentro de la tarjeta sin cerrar la ventana ni navegar al mapa.
- **Confirmación previa al borrar con el aspa (`index.html`)**:
  - Pulsar `✕` abre una confirmación dentro de la misma ventana preguntando si deseas borrar el track antes de eliminarlo.

---

# TrailSync v18.2.2 - Notas de versión

## Cambios en v18.2.2 (Corrección de errores en runtime)

- **Declarada variable global `offRouteAlertsEnabled` (`index.html`)**:
  - Se define explícitamente `let offRouteAlertsEnabled` al inicio del bloque de alertas de ruta para evitar `Uncaught ReferenceError: offRouteAlertsEnabled is not defined` en la comprobación de desvío de track.
- **Añadida función `escapeHtml` y protección en `renderSavedTracksList` (`index.html`)**:
  - Se define `escapeHtml` y se envuelve el renderizado de tracks guardados en `try/catch` para evitar `Uncaught ReferenceError: escapeHtml is not defined` al abrir **Tracks guardados y terreno** o cargar un GPX.

---

# TrailSync v18.2.1 - Notas de versión

## Cambios en v18.2.1 (Bloque 2: Preparación rápida de salidas, favoritos y notas de terreno)

- **Historial de tracks favoritos y notas de terreno (`index.html`)**:
  - Nuevo acceso **Tracks guardados y terreno** en el menú rápido inferior izquierdo que abre el gestor `savedTracksModal` para guardar rutas/GPX probadas, cargarlas de nuevo al grupo en un toque o eliminarlas.
  - En el resumen de ruta (`routeSummaryModal`), se añade campo de **Nota de terreno y favoritos** con etiquetas rápidas (`+ Grava seca`, `+ Barro`, `+ Piedra suelta`, `+ Tramo técnico`), botón **Guardar track y nota** y acceso directo a **Viabilidad** legal antes de salir.

---

# TrailSync v18.2.0 - Notas de versión

## Cambios en v18.2.0

- **Modo guante 100 % automático y menú rápido más limpio (`index.html`)**:
  - Eliminado el botón manual de **Modo guante** del desplegable rápido inferior izquierdo, ya que se activa y desactiva automáticamente en función de si hay una ruta o track GPX activo en el mapa (dejando el desplegable limpio con las 4 acciones principales en verde).

---

# TrailSync v18.1.9 - Notas de versión

## Cambios en v18.1.9

- **Asistente de enlace al cargar un track GPX (`index.html`)**:
  - Al importar o abrir un archivo `.gpx`, se muestra automáticamente el selector `gpxJoinEntryModal` preguntando si deseas ir **al principio del track** o **al punto más cercano del track** respecto a tu ubicación actual (mostrando la distancia exacta a cada opción y los kilómetros restantes hasta el final).
  - Tras elegir el punto de entrada y el perfil de enlace (**Rápida**, **Divertida** sin autovías o **Trail Fácil**), calcula la ruta desde tu posición actual hasta ese punto y la une de forma continua con el tramo del track GPX hasta el final, compartiendo la ruta completa con el grupo (conservando también la opción de cargar solo el track original sin enlace).

---

# TrailSync v18.1.8 - Notas de versión

## Cambios en v18.1.8 (Ajustes finos del Bloque 1)

- **Botones del menú rápido unificados en verde con texto blanco (`index.html`)**:
  - Todos los botones del desplegable inferior izquierdo (`Invitar amigos`, `QR del grupo`, `Descargar mapa offline`, `Cargar GPX al grupo` y `Modo guante`) pasan a tener fondo verde (`#16a34a`) y texto blanco de alto contraste para facilitar su lectura.
- **Eliminado el botón redundante de bloqueo de lluvia del menú rápido (`index.html`)**:
  - Se retira de ese desplegable al estar ya accesible mediante el botón superior derecho del candado (`BLOQ`).
- **Desbloqueo de pantalla por lluvia reducido a 1,5 segundos (`index.html`)**:
  - La pulsación larga necesaria en el candado rojo para desbloquear la pantalla pasa de `3 s` a `1,5 s` (`UNLOCK_HOLD_DURATION_MS = 1500`).
- **Modo guante automático según track activo (`index.html`)**:
  - Por defecto funciona en modo `AUTO`: se activa automáticamente en cuanto hay una ruta o track GPX activo en el mapa y se desactiva al retirar o finalizar la ruta (manteniendo opción de fijarlo manualmente en `ON`, `OFF` o volver a `AUTO`).

---

# TrailSync v18.1.7 - Notas de versión

## Cambios en v18.1.7 (Bloque 1: Experiencia en moto, fiabilidad sin cobertura y alertas prácticas)

- **Modo guante / conducción (`index.html`)**:
  - Nuevo interruptor en el menú rápido (`Modo guante / conducción: ON/OFF`) y en **Ajustes de ruta y App** que amplía botones táctiles de acción, menú, zoom y barra de telemetría para operar con guantes o en marcha, junto con acceso directo al bloqueo de pantalla por lluvia.
- **Aviso de desvío de track en tiempo real (`index.html`)**:
  - Cálculo continuo de distancia respecto a la ruta activa (`checkOffRouteDeviation`): si te sales más de `85 m` del track, muestra una píldora visible de alerta con los metros de desvío (tocable para centrar) y emite aviso por intercomunicador con protección anti-repetición, confirmando automáticamente al volver al trazado.
- **Verificación de estado offline y cola sin cobertura (`index.html`)**:
  - Tarjeta de estado en el modal **Descargar Mapa Offline** con botón **✓ Verificar** que audita las teselas guardadas en `TrailSync/mapas/opentopo/` y muestra los mensajes pendientes en la cola local sin cobertura (`offlineMessageQueue`).

---

# TrailSync v18.1.6 - Notas de versión

## Cambios en v18.1.6

- **Versión alineada con v18.1.4 sin enlaces a páginas externas (`index.html`)**:
  - Se mantiene íntegramente la base de **TrailSync v18.1.4** (resumen completo de ruta/GPX al pulsar «Ver ruta» con mapa de altura, kilometraje, tiempo estimado, tipos y porcentaje de vías, número de curvas e inclinaciones máximas; búsqueda de direcciones, montes y picos con vista previa y confirmación «¿Quieres ir?»; 6 emblemas circulares de ruta y exclusión de autovías en «Divertida») sin incluir botones ni enlaces hacia páginas externas.

---

# TrailSync v18.1.4 - Notas de versión

## Cambios en v18.1.4

- **Busqueda de direcciones, montes y picos con vista previa en mapa y confirmacion de ruta (`index.html`)**:
  - Anadido boton de busqueda en la cabecera (`openPlaceSearchModal`) y modal `placeSearchModal` con geocodificacion OpenStreetMap / Nominatim para localizar direcciones, pueblos, montes, cumbres y picos.
  - Al seleccionar un resultado, centra el mapa en el lugar elegido y muestra la confirmacion **¿Quieres ir?** con distancia y coordenadas antes de abrir el selector de ruta (**Carretera** u **Off-Road**).

---

# TrailSync v18.1.3 - Notas de versión

## Cambios en v18.1.3

- **Resumen completo de ruta y GPX al pulsar «Ver ruta» (`index.html`)**:
  - Añadido el modal `routeSummaryModal` y la función `openRouteSummaryModal()` vinculados al botón **Ver ruta** cuando ya hay una ruta activa.
  - Incluye **mapa de altura (perfil SVG de altitud con cota mínima, máxima y distancia)**, **kilometraje**, **tiempo estimado de duración**, **tipos y porcentaje de carreteras/vías**, **número de curvas** (en carretera) e **inclinaciones máximas** de subida y bajada (destacadas especialmente en rutas de monte/off-road).

---

# TrailSync v18.1.2 - Notas de versión

## Cambios en v18.1.2

- **Exclusión estricta de autovías y autopistas (tipo A-8) en «Carretera · Divertida» (`index.html`)**:
  - Sustituido el perfil base de `road_fun` de `car-eco` por `moped` (bloqueando `highway=motorway`, `highway=trunk` y `motorroad=yes` en BRouter) con respaldo `fastbike-lowtraffic`.
  - Evaluadas múltiples alternativas en `fetchBrouterCandidate` para priorizar siempre el trazado con menor kilometraje en vías rápidas, junto con `&exclude=motorway` en el respaldo OSRM.
- **Nuevos iconos circulares ilustrados para todas las rutas de Carretera (Asfalto) y Off-Road (`index.html`, `sw.js`, PNGs)**:
  - Integrados los 3 emblemas circulares de carretera (`badge_road_fast.png`, `badge_road_fun.png`, `badge_road_curvy.png`) y los 3 emblemas circulares off-road (`badge_trail_easy.png`, `badge_trail_medium.png`, `badge_trail_hard.png`) en el selector «Crear ruta rutable para el grupo».

---

# TrailSync v18.1.1 - Notas de versión

## Cambios en v18.1.1

- **Log único continuo de funcionamiento y acceso centralizado en Ajustes (`index.html`)**:
  - Registrados todos los eventos de funcionamiento (`appendUnifiedLogEntry`, `logAudioDiag`, `console.log/warn/error`, `error` y `unhandledrejection`) en un único buffer persistente y exportable en un solo archivo (`trailsync_log_unico.txt`).
  - Añadido un único botón **Log de funcionamiento (WhatsApp / Copiar / Archivo)** dentro de **Ajustes de ruta y App** con opciones para enviar por WhatsApp, copiar al portapapeles o descargar el archivo único `.txt`.
  - Retirados los botones de log dispersos de otras vistas/modales (`btnShareAudioLogWa` en cabecera y botones de log en el modal de mapas offline).
- **Estabilidad al entrar en grupo, lobby simplificado y respaldo de voz en redes móviles (`index.html`)**:
  - Definida `refreshPeerMarkers()` para evitar `ReferenceError` al iniciar el mapa.
  - Mantenido el lobby limpio con indicativo en caché, nombre de grupo automático (`Grupo <CÓDIGO>`), sin modal de permisos ni bloque TURN manual, con respaldo automático en redes móviles y límite de 1 a 10 participantes (`MAX_GROUP_PARTICIPANTS = 10`).

---

# TrailSync v18.0.9 - Notas de versión

## Cambios en v18.0.9

- **Ventana dedicada de gestión de permisos siempre accesible (`index.html`)**:
  - Añadido el modal `permissionsManagerModal` que se abre siempre al pulsar **Activar permisos de GPS y Micrófono** en el lobby, incluso cuando los permisos ya están concedidos.
  - Muestra el estado en tiempo real de GPS y Micrófono, el entorno de ejecución (`App instalada (PWA)` o `Navegador web` sobre `HTTPS`), botón de revalidación nativa (`triggerNativePermissionsPrompt()`), enlace directo `target="_blank"` para abrir la web en el navegador `HTTPS` (`?permisos=1`) y acceso rápido a los ajustes de aplicación en Android (`openAndroidAppSettingsFallback()`).

---

# TrailSync v18.0.8 - Notas de versión

## Cambios en v18.0.8

- **Renombrado del archivo de documentación a `README.md`**:
  - Sustituido `LÉAME.md` por `README.md` manteniendo todo el historial de cambios y actualizando la versión a `18.0.8`.

---

# TrailSync v18.0.7 - Notas de versión

## Cambios en v18.0.7

- **Navegación forzada a `https://` al arrancar (`index.html`)**:
  - Añadida `enforceHttpsNavigation()` para redirigir automáticamente a `https://` si se abre sobre `http://` fuera de `localhost`.
- **Apertura de ajustes/navegador desde la app instalada cuando falta algún permiso (`index.html`)**:
  - Añadida `openBrowserPermissionsIntent()` en `requestEssentialDevicePermissions()` para intentar lanzar los ajustes de aplicación/navegador cuando corre en modo `standalone` y un permiso sigue bloqueado o pendiente.

---

# TrailSync v18.0.6 - Notas de versión

## Cambios en v18.0.6

- **Diagnóstico claro en modo app instalada (`standalone`) al pulsar Activar permisos (`index.html`)**:
  - Actualizada `requestEssentialDevicePermissions()` para identificar cuando la aplicación corre desde el icono de escritorio (`display-mode: standalone`) y mostrar mensajes precisos si el permiso está denegado a nivel de app/sistema operativo o si falta fijación de señal GPS.

---

# TrailSync v18.0.5 - Notas de versión

## Cambios en v18.0.5

- **Provincias offline en Z10, Z12, Z14 y Z15 y detalle Z16 bajo demanda (`index.html`)**:
  - Configurada la descarga de provincias (`PROVINCE_DISCRETE_ZOOMS = [10, 12, 14, 15]`) para descargar provincias completas de forma ligera y rápida, reservando el zoom `Z16` (`DETAIL_DISCRETE_ZOOMS = [10, 12, 14, 16]`) para cuando se descarga la ruta, alrededor de la posición o se apunta a un barrio/zona concreta.
- **Comprobación previa antes de encolar/grabar en incremental y descargas (`index.html`)**:
  - Añadida `isTileAlreadySavedOffline()` y `enqueueOpentopoDiscreteTileIfMissing()` para verificar primero si la tesela ya existe en paquetes `.tsmap` montados o en la carpeta local `TrailSync/mapas/opentopo/` antes de encolarla o descargarla, evitando saturación de red y escritura redundante.
  - Reducido el tiempo de inicio del grabador incremental de **30 s a 2 s** (`scheduleAsyncIncrementalTileRecorder(2000)`).
- **Entrega fiable de `STOP` / `STOP_CLEAR` entre distintas redes móviles (`index.html`)**:
  - Permitido el envío de `STOP` y `STOP_CLEAR` aun sin fijación GPS fresca (`!hasValidGpsFix`), con `qos: 1`, cola offline si no hay conexión en el instante y reintento a los `1,5 s`.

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
