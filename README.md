# TrailSync v23.1.3 - Notas de la version

## Correcciones en v23.1.3

1. **Mapas PMTiles del dispositivo (modo offline):** el puente Leaflet-MapLibre (`maplibre-gl-leaflet`) se cargaba en el `<head>` antes que Leaflet y fallaba al arrancar, asi que abrir un `.pmtiles` siempre daba error. Ahora se carga en `ensureLibraries()` despues de Leaflet, con su hash SRI.
2. **Seguridad del grupo:** los puntos compartidos (`WAYPOINT`) que llegan de otros miembros se escapan antes de pintarlos en el mapa y se validan sus coordenadas; antes se insertaba su texto como HTML.
3. **Descarga por paises reanudable:** se guarda la huella del fichero (ETag, Last-Modified, tamaño). Si al reanudar el servidor tiene otra version, se descarta lo guardado y se descarga entero, en vez de mezclar trozos de dos versiones.
4. **Service worker:** las tipografias de OpenFreeMap van en su propia cache (`trailsync-ofm-fonts-v1`) y ya no se borran al recortar teselas; el recorte se hace por lotes en vez de leer toda la cache en cada tesela.
5. Eliminados `app.js` y `styles.css`, que eran de otra aplicacion y no se usaban.
6. **Versionado**: 23.1.3 en `index.html`, `manifest.json` y `sw.js` (`trailsync-app-shell-v23-1-3`).

---

# TrailSync v22.0.0 - Notas de version

## Cambios en v22.0.0 (mapa vectorial y descarga offline por paises)
- **Mapa vectorial** (capa por defecto): estilo OpenMapTiles sobre OpenFreeMap con paletas dia, contraste, noche y contraste noche; edificios, picos con altitud y etiquetas.
- **Pistas por nivel**: `tracktype` (grado 1 verde claro, 2 marron, 3 naranja, 4-5 rojo) y `sac_scale` en senderos; senderos en linea continua. OpenFreeMap no trae esos atributos: ver `tools/planetiler/` para generar teselas propias.
- **Descarga offline por paises** en PMTiles (reanudable, guardada en el dispositivo, sin borrado automatico). Requiere alojar `<iso2>.pmtiles` (o extraerlos del planeta en la fase APK).
- Capas raster (OpenTopoMap, IGN, satelite) solo online; descarga raster oculta.
- **Boton POIs** propio (fuera del menu rapido) con selector de categorias.
- Inclinacion maxima 45 grados, lienzo inclinado mas grande y horizonte difuminado.
- Service worker: cache de tipografias y teselas vistas de OpenFreeMap (max. 3000).
- Versionado: 22.0.0 en `index.html`, `manifest.json` y `sw.js` (`trailsync-app-shell-v22-0-0`).

## Cambios en v21.3.0 (anterior)

## Cambios en v21.3.0 (ir a ubicacion, rutas circulares y pulido del tema crema)

- **Ir a ubicacion** (menu rapido): destino por coordenadas (decimales, con coma, grados/minutos/segundos con N/S/E/W/O) o enlace de Google Maps; tambien «Buscar un lugar» y «Centro del mapa». Luego se elige el tipo de ruta como siempre. Sin conexion se dibuja una linea recta de orientacion.
- **Ruta circular** (menu rapido): bucle que sale y vuelve a tu posicion de 50/100/150/200 km o a medida (10-400 km), con los 6 perfiles. Se generan puntos intermedios en una circunferencia y BRouter los une; la distancia se ajusta hasta ~15 % o se informa de la real. Cada pulsacion da una vuelta distinta.
- **Tema crema**: revision de todos los modales; corregidos textos con poco contraste, botones secundarios y colores de acento.
- **Correccion**: `isDefaultStartCoords` no estaba definida y rompia la alerta de separacion del lider y la desviacion de companeros; ahora existe.
- El guardado automatico del mapa de la ruta ya no muestra un error si no hay carpeta TrailSync configurada.
- **Versionado**: 21.3.0 en `index.html`, `manifest.json` y `sw.js` (`trailsync-app-shell-v21-3-0`).

---

# TrailSync v21.2.0 - Notas de version

## Cambios en v21.2.0 (seccion «Mapas» por provincias + gestos de dos dedos)

- **Seccion «Mapas»** (antes modal de descarga): lista de provincias de España con buscador, tamaño estimado, estado (Descargada / Parcial, calculado comprobando una muestra de teselas guardadas), progreso por provincia y boton Cancelar. Se mantienen «Mapa de la ruta activa» y «Alrededor de mí».
- **Guardado automatico del mapa de la ruta** (activado por defecto): al cargar una ruta con conexion se descarga su corredor de 500 m.
- **Gestos tipo Google Maps / OffTrail**: pellizco = zoom, giro con dos dedos = rotar, arrastrar dos dedos arriba/abajo = inclinar (3D, max. 55°). Un dedo = desplazar teniendo en cuenta giro e inclinacion, con inercia. La brujula restablece norte/vista plana. Los marcadores y popups se mantienen erguidos. En escritorio: Ctrl/Alt + arrastrar gira e inclina.
- Leaflet deja de gestionar el arrastre y el pellizco tactiles (`map.dragging` y `map.touchZoom` desactivados); los gestiona `installTwoFingerPerspectiveGestures()`.
- **Versionado**: 21.2.0 en `index.html`, `manifest.json` y `sw.js` (`trailsync-app-shell-v21-2-0`).

---

# TrailSync v21.1.0 - Notas de version

## Cambios en v21.1.0 (tema crema estilo OffTrail + portada nueva)

- **Tema claro crema por defecto (`#F5F2EB`)** con tema oscuro conservado: los colores de superficies, bordes y textos pasan a variables CSS (`--ts-*`). Se alterna desde el boton "Tema" de la portada y se guarda en `localStorage` (`ts_theme`).
- **Portada nueva**: titular grande con parte en cursiva, fila de datos (Offline / GPX / BRouter / En vivo) y pasos 01-03.
- `manifest.json`: `background_color` y `theme_color` en crema.
- **Versionado**: 21.1.0 en `index.html`, `manifest.json` y `sw.js` (`trailsync-app-shell-v21-1-0`).

---

# TrailSync v19.1.21 - Notas de version

## Cambios en v19.1.21 (icono rapido para silenciar voz de avisos manteniendo activa la alerta sonora de parada)

- **Icono de silenciar voz de avisos en la barra superior (`🔊` / `🔇`)**:
  - Permite silenciar o activar con un toque los locutores/avisos hablados (conexiones o desconexiones del grupo, giros pendientes, desvíos, rutas compartidas y avisos generales) y queda sincronizado con el ajuste de avisos de voz.
- **Sonido de alerta de parada del grupo no silenciable**:
  - Cuando alguien del grupo (o tú mismo) solicita parada, se dispara siempre el sonido de alerta acústico (`playMandatoryStopAlertSound()`) aunque tengas silenciadas las locuciones de voz.
- **Versionado**: actualizada la version a `19.1.21` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-21`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.20 - Notas de version

## Cambios en v19.1.20 (selector instantaneo de 5 colores de alto contraste para la linea de ruta en el menu de herramientas y ajustes)

- **Selector rapido de color de ruta en el menu de herramientas y en Ajustes**:
  - Incorpora 5 botones circulares de alto contraste disenados para maxima visibilidad bajo luz solar directa y sobre cualquier capa cartografica:
    - **Verde Neon (`#22c55e`)**
    - **Magenta Intenso (`#ff007f`)**
    - **Cian Electrico (`#00e5ff`)**
    - **Naranja Fuego (`#ff5500`)**
    - **Amarillo Voltio (`#ffe600`)**
- **Cambio instantaneo y doble trazo (halo oscuro de contraste)**:
  - Al pulsar cualquiera de los 5 colores, la linea principal de navegacion (`plannedLine`) y su contorno oscuro (`plannedHaloLine`) cambian al instante sin recargar el mapa ni perder la ruta activa, guardando la eleccion en `localStorage`.
- **Versionado**: actualizada la version a `19.1.20` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-20`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.19 - Notas de version

## Cambios en v19.1.19 (proporciones porcentuales `dvh`/`vw` para cualquier densidad de pantalla, 8 botones circulares iguales un poco mas grandes y desplazados a la derecha, y botones `+` / `-` fijos sin parpadeo abajo a la derecha)

- **Escalado por porcentaje de pantalla (`dvh` / `vw`) en lugar de píxeles fijos**:
  - Los 8 botones de la columna izquierda (4 arriba y 4 abajo) usan exactamente el mismo tamaño circular (`clamp(38px, 9.8dvh, 50px)`), un poco más grandes y desplazados ligeramente a la derecha (`left: 1.4vw`) para adaptarse a cualquier densidad de píxeles (DPI) del móvil.
- **Doble tarjeta giro a giro y telemetría `2x2` proporcionadas en porcentaje**:
  - Mantienen el mismo ancho estrecho alineado a la izquierda y una altura holgada en `dvh` en cualquier resolución.
- **Botones de zoom `+` y `-` fijos en horizontal abajo a la derecha sin parpadeo**:
  - Fijados en `z-index: 1200` con capa compositada (`transform: translateZ(0)`, `backface-visibility: hidden`, `transition: none`) en la esquina inferior derecha (`+` a la izquierda, `-` a la derecha).
- **Versionado**: actualizada la versión a `19.1.19` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-19`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.18 - Notas de version

## Cambios en v19.1.18 (correccion de cascada CSS en horizontal: columna unica izquierda uniforme, tarjetas paso a paso estrechas del mismo ancho que la telemetria, telemetria 2x2 mas alta y zoom horizontal abajo a la derecha)

- **Prioridad final de reglas horizontales (`@media (orientation: landscape)` al cierre de `<style>` en `index.html`)**:
  - Eliminado el bloque horizontal temprano que quedaba sobrescrito por las reglas posteriores de `.zoom-box`, `.bottom-actions`, `.circle-action`, `.display-mode-btn`, `.gmaps-compass-btn`, `#turnByTurnHudCard` y `.telemetry-bar`.
- **Columna unica izquierda uniforme (`48px`, botones circulares de `36px`)**:
  - Todos los botones laterales (pantalla completa, brujula/3D, estilo de mapa, `BLOQ`, balanza legal, centrar, `STOP` y menu de 3 rayas) quedan igualados a exactamente `36px` de diametro y alineados en una sola columna vertical pegada al borde izquierdo (`left: 6px`).
- **Tarjetas giro a giro apiladas con exactamente el mismo ancho estrecho que la telemetria (`clamp(205px, 28vw, 240px)`)**:
  - Tanto el recuadro superior de la siguiente maniobra como el recuadro inferior de la curva actual mantienen el mismo ancho compacto que el bloque inferior de telemetria (`left: 54px`), sin invadir el centro del mapa.
- **Caja de telemetria 2x2 mas alta (`min-height: 92px`) y zoom `+` / `-` en horizontal abajo a la derecha**:
  - Los 4 datos con iconos quedan holgados dentro del recuadro inferior izquierdo y los botones `+` y `-` se muestran en fila horizontal (`+` a la izquierda, `-` a la derecha) pegados a la esquina inferior derecha (`right: 6px; bottom: 6px`).
- **Versionado**: actualizada la version a `19.1.18` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-18`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.17 - Notas de version

## Cambios en v19.1.17 (columna unica izquierda con botones uniformes, doble recuadro paso a paso sin contador, telemetria mas alta con iconos y zoom horizontal abajo a la derecha)

- **Columna unica izquierda pegada al borde (`48px`, `index.html`)**:
  - Reunidos los 8 botones circulares del mismo diametro (`36px`, igualado al boton de las 3 rayas) en una sola columna vertical pegada al margen izquierdo (`left: 6px`): pantalla completa, brujula/3D, estilo/capas, bloqueo (`BLOQ`), legalidad, centrar, `STOP` y menu de 3 rayas, dejando limpia toda la esquina superior derecha del mapa.
- **Doble recuadro giro a giro apilado sin contador (`#turnByTurnHudCard`)**:
  - Eliminado el indicador `Paso X/Y` y dividido el aviso en dos recuadros independientes del mismo ancho estrecho que la telemetria (`clamp(205px, 29vw, 252px)`): arriba la siguiente maniobra y debajo la curva actual en curso, avanzando secuencialmente.
- **Caja de telemetria mas alta y sin desbordes (`.telemetry-bar`, `min-height: 92px`)**:
  - Aumentada la altura y el espaciado interno de las 4 celdas con iconos (desnivel, tiempo, velocidad y distancia) para que todos los valores queden holgados dentro del recuadro sin solaparse con ningun otro elemento.
- **Botones de zoom (`+` / `-`) en horizontal abajo a la derecha (`.zoom-box`)**:
  - Colocados uno al lado del otro (`+` a la izquierda y `-` a la derecha) pegados a la esquina inferior derecha (`right: 6px; bottom: 6px`).
- **Versionado**: actualizada la version a `19.1.17` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-17`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.16 - Notas de version

## Cambios en v19.1.16 (ancho igualado entre paso a paso y telemetria con iconos, botones derechos integrados a la izquierda y zoom abajo a la derecha)

- **Ancho exacto igualado entre paso a paso y telemetria (`#turnByTurnHudCard` y `.telemetry-bar` en `index.html`)**:
  - Ambas tarjetas comparten ahora exactamente el mismo ancho compacto (`clamp(220px, 31vw, 276px)`, `left: 108px`, `box-sizing: border-box`) para dejar la maxima superficie de mapa libre a la derecha.
- **Telemetria compacta con iconos y 100% contenida en su caja (`index.html`)**:
  - Sustituidas las etiquetas de texto (`km/h`, `km`, `desnivel`, `tiempo`) en vista horizontal por los iconos de montana, reloj, velocimetro y pin de ubicacion en cuadricula 2x2 sin desbordes.
- **Botones superiores derechos (`3D/Rumbo`, `NORMAL/Capas`, `BLOQ`) integrados en el marco izquierdo (`@media (orientation: landscape)`)**:
  - Movidos al raíl vertical izquierdo (`102px` en dos columnas ordenadas junto a pantalla completa, legalidad, centrar, STOP y menu) dejando la esquina superior derecha del mapa completamente limpia.
- **Botones de zoom (`+` / `-`) en la esquina inferior derecha (`right: 10px; bottom: 10px`)**:
  - Fijados abajo a la derecha con facil alcance pulgar.
- **Versionado**: actualizada la version a `19.1.16` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-16`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.15 - Notas de version

## Cambios en v19.1.15 (rejilla de telemetria 2x2 en panel izquierdo, mayor inclinacion 58deg y estilo visual refinado en horizontal)

- **Telemetria 2x2 en el panel izquierdo (`@media (orientation: landscape)` en `index.html`)**:
  - Organizada la barra de telemetria en una cuadricula compacta de dos filas (velocidad, distancia, desnivel y tiempo) bajo la tarjeta giro a giro con acentos de color diferenciados para lectura rapida en ruta.
- **Mayor inclinacion 3D en horizontal (58deg, scale 1.44, perspective 760px)**:
  - Ajustada la perspectiva y ampliado el lienzo rotatorio a 400vmax con keepBuffer 18 para ofrecer mayor profundidad hacia el horizonte sin cortes de teselas.
- **Versionado**: actualizada la version a 19.1.15 en `index.html`, `manifest.json`, `sw.js` (trailsync-app-shell-v19-1-15), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.14 - Notas de version

## Cambios en v19.1.14 (diseno tipo Android Auto en horizontal con columna izquierda de controles y mapa 3D mas inclinado a la derecha)

- **Barra lateral izquierda tipo Android Auto (`@media (orientation: landscape)` en `index.html`)**:
  - Agrupados en una columna lateral izquierda (`54px`) el boton superior de pantalla completa/minimizar, los botones verticales de accion (`Legal`, `Centrar`, `STOP`) y el boton inferior circular de menu de 3 rayas.
- **Tarjetas de navegacion y telemetria en el panel izquierdo (`#turnByTurnHudCard` y `.telemetry-bar` en `index.html`)**:
  - Desplazadas a la izquierda junto a la barra de accesos (`left: 62px`, ancho adaptable `clamp(255px, 39vw, 370px)`), liberando por completo la mitad derecha de la pantalla para la visualizacion del mapa.
- **Perspectiva 3D tipo Android Auto mas inclinada y desplazada a la zona derecha (`applyMapOrientation`, `#map-container` y `#map-rotator` en `index.html`)**:
  - Aumentada la inclinacion en modo horizontal a `52deg` (`scale(1.38)`, `perspective: 840px`) con punto de mira desplazado al `66%` horizontal y `78%` vertical, ampliando `#map-rotator` a `360vmax` y `keepBuffer: 16` para mantener el horizonte cargado de teselas.
- **Versionado**: actualizada la version a `19.1.14` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-14`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.13 - Notas de version

## Cambios en v19.1.13 (boton de menu igualado al resto, ventana curva a curva siempre arriba y boton de minimizar sin quedar oculto)

- **Boton de menu de 3 rayas igualado al resto (`.btn-single-menu` en `index.html`)**:
  - Se unificaron tamano (`46px`), borde (`2px`), sombra y fondo oscuro translucido para que coincida con el resto de botones circulares del mapa.
- **Ventana de curva a curva (`#turnByTurnHudCard`) siempre pegada al borde superior**:
  - Se aplico `top: 0`, `border-top: none` y `border-radius: 0 0 18px 18px` en la regla base para mantenerse pegada arriba tanto en pantalla completa como fuera de ella.
- **Boton de minimizar encima de curva a curva con icono de minimizar**:
  - Se elevo el apilado de `.top-pills` (`z-index: 965`) por encima de `#turnByTurnHudCard` (`z-index: 945`) y se sustituyo el texto "Volver" por un icono de minimizar circular del mismo estilo que los demas botones.
- **Versionado**: actualizada la version a `19.1.13` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-13`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.12 - Notas de version

## Cambios en v19.1.12 (mayor inclinacion 3D del mapa en vista horizontal)

- **Mayor inclinacion del mapa en orientacion horizontal (`applyMapOrientation` y `@media (orientation: landscape)` en `index.html`)**:
  - Aumentada la inclinacion 3D en vista apaisada de `34deg` a `42deg` (`scale(1.26)`, `perspective: 1020px`, pivote en `calc(100% - 82px)`), manteniendo el lienzo ampliado a `320vmax` y `keepBuffer: 14` para conservar el horizonte cargado de teselas.
- **Versionado**: actualizada la version a `19.1.12` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-12`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.11 - Notas de version

## Cambios en v19.1.11 (boton de 3 rayas circular y disposicion de pantalla completa en todas las pantallas)

- **Boton de menu de 3 rayas circular garantizado (`.btn-single-menu` y `.left-menu-wrapper` en `index.html`)**:
  - Se fijaron `width: 44px`, `height: 44px`, `flex: 0 0 44px`, `align-items: center` y `border-radius: 50% !important` para mantener el boton perfectamente redondo y centrado con la telemetria.
- **Disposicion de pantalla completa en todas las pantallas (`#app.map-fullscreen` y `@media (orientation: landscape)` en `index.html`)**:
  - Se aplico la disposicion compacta pegada a los bordes superior e inferior tanto en modo pantalla completa (`#app.map-fullscreen`) en cualquier pantalla como en orientacion horizontal.
- **Versionado**: actualizada la version a `19.1.11` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-11`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.10 - Notas de version

## Cambios en v19.1.10 (alineacion vertical del boton de menu con la telemetria y aviso superior pegado al borde)

- **Centrado vertical del boton de 3 rayas con la barra de telemetria (`index.html`)**:
  - Igualada la altura y posicion inferior de `.left-menu-wrapper` (`height: 44px; bottom: 2px; justify-content: center;` en apaisado y `height: 46px; bottom: 4px;` en pantalla completa) junto a `.telemetry-bar` para que queden alineados en el mismo eje.
- **Aviso de indicaciones paso a paso pegado al borde superior (`#turnByTurnHudCard` en `index.html`)**:
  - Ajustado `top: 0` con `border-top: none` y `padding: 5px 14px` en modo horizontal y pantalla completa para que el aviso quede pegado al maximo al borde superior y deje mas espacio de mapa visible.
- **Versionado**: actualizada la version a `19.1.10` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-10`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.9 - Notas de version

## Cambios en v19.1.9 (cobertura completa de teselas en perspectiva 3D y HUD horizontal pegado a bordes superior e inferior)

- **Cobertura de teselas hacia el horizonte en modo rumbo 3D (`#map-rotator`, `applyMapOrientation` y `keepBuffer` en `index.html`)**:
  - Ampliado el lienzo de rotacion `#map-rotator` a `320vmax`, aumentado `keepBuffer` a `14` y calibrada la inclinacion 3D (`rotateX(34deg)`, `perspective: 1180px`, `scale(1.18)`) para que el mapa mantenga la vista inclinada hacia delante sin bandas grises ni teselas sin cargar en la parte superior.
- **Disposicion horizontal pegada a los bordes superior e inferior (`@media (orientation: landscape) and (max-height: 620px)` en `index.html`)**:
  - Pegado el aviso de direccion paso a paso (`#turnByTurnHudCard`) al borde superior (`top: 2px`) entre el boton circular de volver (izquierda) y `RUMBO` (derecha).
  - Pegada la barra inferior de telemetria y el boton de menu circular al borde inferior (`bottom: 2px`), maximizando el area central libre de mapa.
- **Versionado**: actualizada la version a `19.1.9` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-9`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.8 - Notas de version

## Cambios en v19.1.8 (mayor inclinacion 3D en sentido de marcha y HUD horizontal despejado)

- **Mayor inclinacion del mapa en sentido de la marcha (`applyMapOrientation` y `#map-container` en `index.html`)**:
  - Aumentada la inclinacion 3D en modo rumbo (`rotateX(40deg)`, `perspective: 860px` y punto de pivote adelantado hacia la parte inferior) para ampliar el horizonte visible por delante de la moto.
- **Modo horizontal despejado estilo manillar (`@media (orientation: landscape)` en `index.html`)**:
  - Oculta la barra superior en apaisado para maximizar el area de mapa visible sin necesidad de pulsar pantalla completa.
  - Compacta y alinea la tarjeta superior de navegacion paso a paso (`#turnByTurnHudCard`), los controles laterales (`Rumbo`, `Normal`, `Bloq`, `+`/`-` y acciones rapidas) y la barra inferior de telemetria (`km/h`, `km`, `desnivel`, `tiempo`) junto al boton de menu.
- **Versionado**: actualizada la version a `19.1.8` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-8`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.7 - Notas de version

## Cambios en v19.1.7 (analisis automatico de ruta por perfil, ubicacion en km de curvas, cuestas y desniveles)

- **Apertura automatica del resumen tras calcular la ruta (`calculateBrouterRoute` y `openRouteSummaryModal` en `index.html`)**:
  - Al generar una ruta con el perfil elegido (`Carretera` u `Off-Road`), se muestra automaticamente el modal de resumen para revisar si el trazado convence antes de iniciar la marcha.
- **Analizador mejorado de curvas, pendientes, cuestas y ubicacion kilométrica (`analyzeRouteCurvesDetailed`, `computeElevationAndSlopeMetrics` y `buildRouteLocationReportHtml`)**:
  - Agrupa cambios de rumbo acumulados para detectar curvas y horquillas/paellas filtrando micro-giros y localizando su punto kilométrico (`Km`).
  - Amplia el muestreo de altitud segun la longitud de la ruta y detecta tramos de subida y bajada pronunciados con su rango kilométrico (`Km inicio-fin`), desnivel y pendiente máxima (`%`).
  - Adapta la presentacion del resumen al perfil seleccionado (`classifyRouteTypeByProfile`), priorizando rampas, desniveles y curvas en perfiles `trail_*` y curvas, horquillas y desniveles en perfiles `road_*`.
- **Versionado**: actualizada la version a `19.1.7` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-7`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.6 - Notas de version

## Cambios en v19.1.6 (navegacion paso a paso Turn-by-Turn sobre track activo)

- **Motor de navegacion paso a paso (`buildTurnByTurnStepsFromCoords` y `updateTurnByTurnNavigation` en `index.html`)**:
  - Analiza automaticamente la polilinea activa (`plannedCoords`) tanto en rutas calculadas con BRouter como en tracks GPX importados o rutas guardadas, filtrando micro-ruido entre vertices y clasificando las maniobras en el catalogo vectorial: **Recto / Continuar**, **Curva suave (Izquierda / Derecha)**, **Giro pronunciado (Izquierda / Derecha)**, **Cambio de sentido / Horquilla (180°)**, **Bifurcacion**, **Waypoint / Hito** y **Meta**.
  - Proyecta de forma continua la posicion GPS sobre los segmentos del track para calcular los metros exactos hasta la siguiente maniobra, avanzar de paso automaticamente al superar cada giro y mostrar la siguiente accion encadenada.
- **Tarjeta HUD superior de alto contraste (`#turnByTurnHudCard`)**:
  - Muestra icono SVG vectorial del catalogo, distancia restante en metros/km, contador de paso, descripcion clara de la maniobra y vista previa del giro siguiente.
  - Se oculta automaticamente si se activa el aviso prioritario de desvio de ruta (`> 85 m`) o en modo espectador familiar para evitar solapamientos en pantalla.
- **Avisos por voz e interruptor en Ajustes (`#turnByTurnNavToggle`)**:
  - Emite indicaciones de voz en espanol mediante `speakAlert` a **150 m** (preaviso) y **40 m** (ejecucion) antes de giros relevantes o meta, con control independiente en Ajustes persistido en `localStorage`.
- **Versionado**: actualizada la version a `19.1.6` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-6`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.5 - Notas de version

## Cambios en v19.1.5 (proteccion contra borrado programatico de mapas offline y paquetes .tsmap)

- **Proteccion de `TrailSync/mapas` y `TrailSync/paquetes` en `clearOfflineMapCache()` (`index.html`)**: desactivado el borrado recursivo (`removeEntry('mapas', { recursive: true })` y `removeEntry('paquetes', { recursive: true })`) para que limpiar la cache en memoria o la cache de navegador nunca elimine los mapas descargados ni los paquetes `.tsmap` almacenados en disco.
- **Desactivacion del borrado de paquetes `.tsmap` en `deleteTsmapPackage()` (`index.html`)**: evitada la eliminacion programatica (`removeEntry(pkg.filename)`) de archivos `.tsmap` en `TrailSync/paquetes`, mostrando un aviso informativo de proteccion y manteniendo los paquetes montados intactos.
- **Versionado**: actualizada la version a `19.1.5` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-5`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.4 - Notas de version

## Cambios en v19.1.4 (correccion de ReferenceError al explorar o arrastrar el mapa)

- **Correccion de `ReferenceError: routeObj is not defined` en `registerManualMapExplore()` (`index.html`)**: sustituida la referencia inexistente `routeObj` por `activeSharedRoute` (o `null` si no hay ruta compartida activa) al sincronizar la nota de terreno durante la exploracion manual del mapa, eliminando la cascada de errores `WINDOW_ERR` al arrastrar o hacer zoom con un dedo.
- **Recuperacion limpia de la orientacion en sentido de la marcha (`index.html`)**: al evitar la excepcion no capturada al tocar/arrastrar el mapa, el desplazamiento manual con un dedo queda libre y la orientacion automatica en sentido de la marcha vuelve a activarse con normalidad al reanudar la marcha o pulsar recentrar.
- **Versionado**: actualizada la version a `19.1.4` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-4`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.3 - Notas de version

## Cambios en v19.1.3

- **Repostaje de grupo y gasolineras (`index.html`, `sw.js`)**:
  - Anadido en `#routePlannerModal` el bloque de repostaje del grupo con el distintivo `badge_fuel_stop.png` (registrado en `APP_ASSETS` de `sw.js`) y accesos rapidos de autonomia (`100`, `150`, `200`, `250` y `300 km`).
  - Calculo automatico de paradas cada `N` km en rutas rutables (`computeRouteRefuelStops`), vinculacion con gasolineras cercanas via Overpass y exportacion como waypoints `<wpt>` en el GPX.
  - Anadida la capa permanente `fuelStationsMapLayer` para mostrar estaciones de servicio (`amenity=fuel`) continuamente en el mapa.
- **Versionado**: actualizada la version a `19.1.3` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-3`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.1 - Notas de version

## Cambios en v19.1.1

- **Interfaz del mapa**: retirado el boton flotante del microfono (`#btnVoice` / `#voiceControlWrap`) de la barra de controles del mapa, conservando el contenedor oculto de audio (`#remoteAudioContainer`) y la logica JavaScript existente sin alteraciones.
- **Versionado**: actualizada la version a `19.1.1` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-1`), `README.md` y `LÉAME.md`.

---

# TrailSync v19.1.0 - Notas de version

## Cambios en v19.1.0

- **Versionado**: actualizada la version a `19.1.0` a partir de la base `18.2.11` en `index.html`, `manifest.json`, `sw.js` (`trailsync-app-shell-v19-1-0`), `README.md` y `LÉAME.md`.
- **Integridad funcional y de recursos**: conservada integramente la arquitectura y comportamiento de `v18.2.11` sin incluir ni modificar iconos.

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
