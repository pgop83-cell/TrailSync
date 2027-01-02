# PlanRutero para Android

La aplicación es la web de la previa dentro de un WebView, con un motor de rutas propio en el móvil.

- `web/movil.js`: une la web con el móvil (rutas, zonas, sitios, mapa en directo, tiempo, fotos, guardado, GPX).
- `web/portada.js` y `portada.css`: lo primero que se ve. Perfil, rutas hechas y sin hacer, retos, medallas, garaje y los botones de abajo. Va encima del planificador, en su propio shadow, y usa `PRN.k` de `movil.js`. `mantenimiento.json` son los intervalos y manuales de cada moto.
- `web/grupo.js`: la pestaña Grupo (muro, retos, ranking, medallas y mapa conquistado) y Navegar. Dibuja con las piezas de `portada.js` (`PRN.casa`) lo que calcula el servidor. `medallas.json` es el catálogo, el mismo para la aplicación y el servidor.
- `web/tramos.js`: la pestaña Tramos, la ficha de cada tramo, las chapas (Seda, mejor flow; Rayo, mejor tiempo; Pleno, los dos) y el mapa de calor, en Grupo y como capa del planificador.
- `web/incidencias.js`: la pregunta «¿Qué pasó aquí?» por cada punto marcado en marcha, la capa de incidencias del planificador, el aviso si la ruta pasa por alguna y el botón de rodearla.
- `web/cerca.js`: ideas para salir cerca del GPS, en Yo, en el muro y en «Salidas del grupo». Solo salen si el grupo tiene menos de cuatro salidas en los últimos 30 días, y siempre como propuestas. Usa la última posición conocida; nunca pide el permiso sin que se pulse. Las imágenes son `datos/vistas`, hechas con `datos/herramientas/vistas.js`; una ruta sin imagen no se propone.
- `web/planificador.js`: no es un archivo suelto de la web. `adaptar.py` lo mete dentro de `app.js`, en el sitio de la antigua `loop()`. Lleva los colores de la línea, el nuevo inicio, los sitios conocidos y la ruta de un día.
- «Visitar» (`PRN.visitar` y `PRN.google`, en `movil.js`): abre el sitio en Google Maps buscándolo por nombre y pueblo, sin clave. En un alojamiento abre su página de Booking si la trae en la web (434 la traen); en los demás, «Buscar en Booking» busca por el nombre y puede no salir.
- `web/cielo.js`: el tiempo del día de la ruta. También va dentro de `app.js`. Pregunta qué día se hace, dice por dónde y a qué hora habrá lluvia, nieve, hielo, viento o niebla, y lo pinta en el mapa. Los umbrales están al principio del archivo. La previsión es de MET Norway, en una malla de unos 10 km en las rutas cortas; la baja `tiempo()` en `movil.js`, que solo manda puntos redondeados de la ruta. Llega a unos nueve días, y desde el tercero va de seis en seis horas.
- `web/importar.js`: abre un GPX como ruta. También va dentro de `app.js`. Si trae varias rutas o tramos sueltos, no los une: los dibuja aparte y deja elegir cuál editar.
- `web/pistas.js`: la base de pistas de toda España. La dibuja al acercar el mapa, dice la norma de cada pista al tocarla, cuenta los km legales y dudosos de las rutas y las salidas, y rodea las prohibidas cuando hay otro camino. Solo carga las celdas de un grado que hacen falta y guarda en memoria las 16 últimas.
- `adaptar.py`: monta la web final a partir de la previa. Si la previa cambia y un enganche no encaja, falla y dice cuál.
- `motor/`: BRouter 1.6.1 (licencia MIT, https://brouter.de), `Moto.java` y los perfiles de moto (`perfiles.py`). Los caminos (`.rd5`) se descargan en la aplicación por zonas.
- `datos/`: `descargar.py` y `sitios.py` sacan pueblos y sitios de Overture Maps; `es.json` es la máscara de España para la ortofoto.
- `datos/lugares.json.gz`: 88.000 picos, miradores, puertos, embalses, cascadas y ermitas de España, sacados con `lugares.py`. Cada fila de `L` es `[tipo, lon, lat, nombre, altura, zoom, id]`: tipo `m` pico, `v` mirador, `p` puerto, `l` embalse, `w` cascada y `x` ermita; `zoom` es desde cuándo se ve y `id` es el de OpenStreetMap, que no cambia al regenerar. En la aplicación, `await PRN.lug.carga()` devuelve la lista.
- `datos/pistas/`: 308.034 tramos (276.658 km) en celdas de un grado, 10 MB. Se hacen con `python3 -I datos/pistas.py <carpeta pistas-v2>`, que explica el formato. Solo salen de OpenStreetMap. Una confirmación debe guardar `{id, lon, lat}`: `PRN.pis.tramo()` busca primero el id y, si ya no está, la pista que pasa por ese sitio. Todavía no hay confirmaciones guardadas. Al cambiar la base, repasa también el pasillo con `node datos/herramientas/base.js <router.js> <graph.bin>`, que lo apunta en `niveles.bin.gz`.
- `datos/niveles.bin.gz` y `datos/rutas-niveles.json`: nivel de cada camino del grafo y de cada ruta de moteros. Se rehacen con `datos/herramientas/` (`pts.js` o `rutas.py`, después `Niveles.java` y `junta.py`).
- `datos/rutas-nuestras/`: rutas trazadas por nosotros que van en el repositorio, con el mismo formato que el `indice.json` de las rutas de moteros. `adaptar.py` las suma al catálogo. Necesitan sus niveles en `rutas-niveles.json` y, para salir en las ideas, su vista. Las de `cid/` son las del Camino del Cid, tal como las publica el Consorcio: llevan `atribucion`, que tiene que verse en la lista y en la ficha. Sin ese campo, `adaptar.py` no mete ningún GPX descargado de otros.
- `servidor/`: Python con SQLite, sin nada más. `planrutero_servidor.py` guarda y analiza; `grupo.py` lleva el grupo, con las cuentas en `cuentas.py` y los retos del bot en `retos.py`. `sitios.py` es el bot de las paradas. `archivos.sha256` dice qué archivos van al PC: hay que rehacerlo si cambia alguno.
- `android/`: proyecto Gradle.

## Compilar
`PLANRUTERO_KEYSTORE=… PLANRUTERO_KEYSTORE_PASSWORD=… ANDROID_HOME=… ./montar.sh <site de la previa> <datos-site> <salida de sitios.py> <rutas-gpx>`

La clave de firma **no** está en el repositorio, que es público. Sin ella no se pueden publicar actualizaciones que se instalen encima.

Con `PLANRUTERO_SERVIDOR` (dirección https) y `PLANRUTERO_CLAVE` la APK sale ya conectada al servidor del grupo, con los dos datos cifrados. No se guardan en el repositorio. Quien tenga la APK podría sacarlos: si se filtran, hay que cambiar `clave.txt` en el servidor y repartir otra versión.

## Niveles
0 autovía, 1 carretera, 2 off fácil (grade1 y grade2, o grava), 3 off medio (grade3 y grade4), 4 off difícil (grade5, muy mal piso, o piedra, barro y arena), 5 sendero y 6 pista sin datos. Los calcula `nivel()` en `Moto.java` y los colores están en `NIV`, en `planificador.js`. Casi la mitad de las pistas no tienen dificultad en OpenStreetMap: van en amarillo, como «sin saber», y no se inventa el nivel.
Las opciones del perfil (sin restringidos, sin autovías) no se le pueden pasar a BRouter 1.6.1: `Moto.perfil()` escribe una copia del perfil con ellas en `perfiles/op/`. Hasta la 0.5.0 se ignoraban en el móvil.
Si se llega a un pico o a un sitio conocido, la ruta no usa accesos restringidos y para en el punto permitido más cercano.

## Carpeta de mapas
Con permiso de acceso a todos los archivos, los caminos van a `MapasMoto/rd5` en el almacenamiento del móvil, con el nombre original de BRouter (`W5_N40.rd5`). La carpeta es común con Rodybook. Cada aplicación baja en `<zona>.rd5.<aplicación>.parte` y renombra al acabar. Sin permiso, se usa la carpeta privada.

## Servidor
`python3 planrutero_servidor.py` crea la base y la clave del grupo y escucha en el puerto 8765. Para usarlo fuera de casa, ponlo detrás de un túnel o proxy con https y arráncalo con `--solo-local`.

### Salidas y bot
`PUT /api/salidas/<id>?yo=&quien=&app=&montado=&nombre=` recibe el GPX (mejor con gzip) y `bot/bot.js` lo analiza con las mismas cuentas que la aplicación. El resultado va a la colección `rides`. Si alguien pasa por los mismos tramos, se repasan las medallas de los demás. `datos/config.json` indica dónde están Node, Java, los `.rd5` y la clave de los mapas de TrailSync, que solo vale para mandar salidas y ver los nombres del grupo.

### Salidas analizadas en el móvil

- TrailSync (y Rodybook, cuando lo haga) deja una copia de la salida en `Documentos/RutasMoto` y se la entrega a PlanRutero por `content://com.planrutero.app.salidas` (`Entrada.java`, que solo atiende a esos dos paquetes). Si PlanRutero no está o no contesta `ok`, la sube al servidor como siempre.
- `Salidas.java` guarda la cola, analiza en segundo plano con un navegador sin pantalla que abre `www/analisis` (lo monta `analisis.py` con `bot/flow.js`, `bot/analisis.js` y sus datos, sin cambiar nada) y usa los mapas del móvil. Se ve en la aplicación al momento, también sin conexión.
- Con conexión manda `PUT /api/salidas/<id>/analisis` y después el GPX. El servidor da por bueno el análisis si su huella es la misma que la de sus archivos del bot y el móvil tenía los mapas de la zona; si no, analiza él. Si el móvil no conocía alguna salida que pasa por el mismo sitio, la repasa. Los puntos, los retos, los tramos, el calor y las salidas repetidas los sigue llevando el servidor.
- Al cambiar `bot/analisis.js`, `bot/flow.js` o sus datos hay que publicar a la vez la aplicación y el servidor; mientras no coincidan, analiza el servidor.
- `servidor/prueba.py` prueba la parte del servidor y `pruebas/actualiza.mjs` el camino entero en un emulador.
`motor/btools` se compila en `bot/moto.jar` (`javac --release 11`). `servidor/prueba.py` prueba todo el recorrido. `servidor/archivos.sha256` lista lo que baja `servidor/instalar.ps1`: hay que rehacerlo si cambia algún archivo.

### Rutas calculadas en el servidor

- `servidor/rutas.py` contesta `POST /api/ruta` con el motor, los perfiles y las opciones del móvil (`motor/btools/router/Rutas.java`): el mismo tramo sale idéntico. Usa el Java y los `.rd5` del bot, se enciende con la primera ruta y se apaga a los diez minutos sin ninguna. Abandona a los 17 segundos de llegar la petición, contando la espera en la cola, porque el móvil deja de esperar a los 20. No guarda ni apunta los puntos. Con `"rutas": false` en `config.json` no lo hace.
- `legNat` en `web/movil.js` decide. Cada semana, los primeros tramos los calculan los dos: se usa el que llega antes y se compara. Después, el servidor solo se usa si es más rápido que ese móvil, o si al móvil le falta la zona. Si falla, calcula el móvil y no se vuelve a probar en cinco minutos; si tarda, el móvil empieza también y vale el primero. El resultado de la comparación sale en «Tu servidor».
- La posición va al servidor del grupo y a ningún otro. No uses brouter.de.
- Si cambia un perfil o `Moto.java`, hay que poner al día el servidor a la vez que la aplicación (`bot/moto.jar` y `archivos.sha256`), o los dos darán rutas distintas.

### Solo por donde se puede ir

Ninguna ruta, ni pedida ni propuesta, pasa a propósito por una vía prohibida, privada, restringida o de «solo residentes», por un sendero, por un parque nacional, por una pista cerrada por incendios en los días del plan ni por una pista para la que haga falta un permiso que no consta. Lo último se puede aceptar en «¿Es legal?» (`P.dud`); lo demás, no.

- `datos/normas.py` hace `motor/perfiles/normas.bin`, un mapa en cuadros de 0,002° con las normas de cada sitio: 1 parque nacional, 2 parque natural, 4 comunidad donde solo valen las pistas autorizadas, 8 y 16 cierres de Cantabria, 32 cierre de Andalucía. Las fechas están en `CIERRES`, en `web/normas.js`: **hay que repasarlas cada año** con el plan de incendios de cada comunidad. Los parques que faltaban en los datos están en `APROX`, como rectángulos.
- `NORMAS.ley(fechas, dud)` da el número que va con cada petición (`ley`). En el móvil y en el servidor lo aplica `motor/btools/router/Ley.java`, dentro de BRouter; en el pasillo Santander-Barcelona, `cost()` de `router.js`. Las pistas asfaltadas cuentan como carretera, salvo en los parques nacionales. Lo restringido lo mira el perfil.
- Con normas, `Moto.llega` lleva cada punto al camino abierto más cercano que esté unido a la red, hasta unos 6 km. Si queda lejos de donde se pidió, la aplicación lo dice (`aviLejos`); si no hay nada, da error en vez de pasar por donde no se puede.
- Después `T.leg`, en `web/pistas.js`, lo repasa con la base de pistas, y `legX` rodea lo que no toque. Un servidor sin normas no vale: su respuesta no trae `ley` y calcula el móvil.
- Del catálogo no se sugieren las rutas con tramos sin permiso conocido (`du`) ni las que estén en época de cierre (`cl`). Al abrirlas en el planificador se busca otro paso.
- Lo que no se sabe: montes públicos con límites propios, vías pecuarias, Red Natura, grupos numerosos que necesitan autorización, cortes del día y señales que no estén en OpenStreetMap. La aplicación lo avisa.

### La ruta en segundo plano

- Nada espera a la ruta. `plan()` y `reroute()` (`corre`, en `web/planificador.js`) tiran el cálculo anterior, repintan lo elegido y trazan aparte. `SL` guarda las paradas de la ruta que se ve; `P.pend` avisa de que falta la propuesta entera, también al deshacer o al volver a abrir.
- Cada tramo lleva su turno (`X.gen`). Al cambiar algo, los que esperaban en la cola de `web/movil.js` no se calculan y `routeStop` corta los del móvil.
- El resultado se pinta con `refresca()`, que espera si alguien está escribiendo o pulsando. No llames a `render()` al acabar un cálculo.
- La pregunta «¿Dónde vais a comer?» (`COMIDA`) propone sitios cerca de la parada de comer de cada día: los moteros del servidor y los del mapa.

### Otra ruta

La barra `#otra` (`web/planificador.js`) pide otra propuesta con las mismas opciones y deja volver a las anteriores. `repite` mide cuánto pisa una ruta a las ya vistas, en celdas de 200 m: se admite hasta el 60 % en circulares y el 80 % en lo demás. Si no encuentra ninguna, lo dice. No sale en rutas importadas ni de moteros (`P.fija`).

El coste de cada estilo (`N` en `motor/perfiles.py`) lleva cuatro valores: off fácil, medio, difícil y sin saber. En `adaptar.py` va la misma tabla para el motor del corredor: hay que cambiar las dos.
La identidad es un id por persona sin contraseña: sirve para un grupo de confianza, no para protegerse de alguien del grupo.

### Paradas
`servidor/sitios.py` amplía cada noche a las 3 (o al encender el PC, si estaba apagado) una base propia, `datos/sitios.db`, con lugares que ver y bares y restaurantes moteros. Cada noche baja de Geofabrik el mapa de una comunidad (tres la primera), lo lee con `osm_pbf.py` y completa 14 trozos de un grado (30 la primera) con Wikidata, Wikipedia y Commons. Al mes vuelve a empezar. Con `"sitios": false` en `config.json` no lo hace.
Parte de `sitios_semilla.json`, los elegidos a mano, cada uno con la página que lo recomienda. Para añadir uno basta con ponerlo ahí: `m` es 1 si lo recomiendan en un foro o una web de motos y 2 si es motero. No se pone ninguno sin fuente.
`GET /api/sitios?desde=<rev>` da lo que ha cambiado y `/api/sitios/<id>/foto` la foto. `web/sitios.js` guarda la base entera en el móvil y busca allí lo que cae cerca: el servidor no recibe la posición ni la ruta.
Cada parada lleva su municipio (`mu`) y su provincia (`pv`), sacados de `municipios.json.gz`, que se hace con `datos/municipios.py`. `falta` son las provincias que el bot no ha terminado. El buscador de la aplicación mira tipo, nombre, municipio y provincia en todo lo guardado.
No uses Overpass para esto: no admite aplicaciones y bloquea la dirección. `servidor/prueba_sitios.py` lo prueba sin red.

## Datos y licencias
Caminos: © colaboradores de OpenStreetMap (ODbL). Sitios: Overture Maps; los picos, miradores y demás lugares conocidos vienen de OpenStreetMap a través de Overture (ODbL). Las direcciones se buscan en Nominatim, solo al pulsar buscar. Ortofoto: PNOA CC-BY 4.0 scne.es y Esri World Imagery. Tiempo: MET Norway. Las rutas de MotoRuta no se incluyen: hace falta permiso de sus autores. Paradas: OpenStreetMap (ODbL, mapas de Geofabrik), Wikidata (CC0), descripciones de Wikipedia (CC BY-SA) y fotos de Wikimedia Commons, cada una con su autor y licencia. Municipios: es-atlas (MIT), con datos del IGN.

### Fotos de las motos
Se dejan en `fotos-motos`, junto al servidor, sueltas o en un zip, y no hay que reiniciar nada. Cada archivo se une a su modelo de `motos.json` por el nombre, solo si no hay duda; los demás salen en `sin_casar` y se apuntan en `fotos-motos/nombres.json` (`{"archivo.png": "id"}`). Con la clave del grupo: `GET /api/motos` (lista), `/api/motos/<id>` (JSON con la foto en base64, lo que usa la aplicación) y `/api/motos/<id>.png` (la foto tal cual).

### Tramos y mapa de calor
- `servidor/tramos.py`: un tramo nace de las curvas de una salida analizada y ya no se mueve. `bot/tramos.js` mide en él todas las salidas que pasan, también las de antes, y saca la ficha (distancia, inclinación con las alturas de los `.rd5`, terreno y curvas). Las clasificaciones se calculan cada vez con las marcas.
- El tiempo no mejora por pasar del límite y no cuenta si más del 20 % de la pasada va por encima. No da puntos ni avisos. Solo en un tramo marcado como cerrado al tráfico cuenta entero.
- `servidor/calor.py`: cuadros de unos 55 m con cuántas salidas han pasado, sin decir quién ni cuándo. Se tapa 1 km alrededor de donde empieza o acaba cualquier salida, con el centro corrido al azar una sola vez; hasta 2,5 km todo vale una pasada.
- `GET /api/grupo/tramos`, `GET /api/grupo/tramos/<id>`, `PUT /api/grupo/tramos/<id>` (`{"cerrado": true}`) y `GET /api/grupo/calor` (`&de=yo`, solo lo propio).
- `servidor/prueba_tramos.py` prueba las normas y que no se pueda sacar dónde vive nadie.

## Incidencias en la ruta

En marcha solo se guarda el sitio y la hora, con un toque. Cada marca va en el GPX, antes de `<trk>`, para cualquier aplicación que grabe:

```xml
<wpt lat="42.773950" lon="-0.879350"><time>2026-05-01T08:00:05Z</time><name>Incidencia</name><type>incidencia</type></wpt>
```

Si ya se sabe qué es, se añade dentro `<extensions><moto:incident kind="cortado"/></extensions>` (`xmlns:moto="urn:moto-telemetry:1"`). Como mucho, 60 por salida.

- `servidor/incidencias.py` guarda las marcas y decide quién ve cada una. Sin contestar, solo quien la marcó. Contestada, todo el grupo, sin decir quién avisó. Lo que está a menos de 1 km de donde empieza o acaba una salida solo lo ve quien lo marcó.
- Cada tipo caduca a los días que dice `DIAS`, que son los mismos que en `TIPOS` de `web/incidencias.js`. A quien pasa después se le pregunta si sigue: «sí» vuelve a contar el plazo y «ya no está» la quita.
- `GET /api/grupo/incidencias`, `PUT /api/grupo/incidencias/<salida>-<n>` con `{tipo, nota, p, t}` de quien la marcó, y `PUT /api/grupo/incidencias/<número>` con `{e: si|no|nose}` de quien ha pasado.
- Rodearla añade un corte de 60 m a los del plan (`P.inc`), que ya usan los dos motores. Deja de contar al caducar.
- También se apuntan después, sin haberlas marcado: en la ficha de la salida se toca en el mapa dónde fue. Llevan un número del 31 al 60, para no chocar con las del botón.
- Sin conexión se contesta igual: las marcas se leen de la salida guardada en el móvil y las respuestas esperan allí.
- En un grupo en vivo de TrailSync, la marca llega al momento a los demás por el canal cifrado del grupo: un `WAYPOINT` con `"incident": true`. Las propias de la última hora van también en cada `POS`, en `incidents`, para quien estaba sin cobertura. Cada móvil avisa al recibirla y otra vez a 500 m (`Incidents.kt`).
- `servidor/prueba_incidencias.py` prueba las normas y la privacidad.

### Actualizaciones y página de descarga
Las APK publicadas están en `apps`, junto al servidor, con `apps.json`. `servidor/publicar.py` prepara la carpeta y comprueba las firmas. Se copian primero las APK y al final `apps.json`; no hay que reiniciar nada, y una APK a medio copiar no se ofrece.
- `GET /api/apps` y `/api/apps/<id>.apk`, solo con la clave del grupo. PlanRutero lo mira cada vez que se abre o se vuelve a ella, y `Avisos.java` cada cuarto de hora, con una sola notificación por versión. Mientras no se instala, Yo enseña las novedades (`novedades`, escritas para el grupo: `publicar.py` las exige) y su pestaña lleva una señal. Baja la APK, comprueba SHA-256, paquete y versión, y abre el instalador de Android. La clave de los mapas de TrailSync no vale aquí: la APK de TrailSync está en las releases públicas, y la de PlanRutero lleva dentro la clave del grupo.
- `/d/<datos/enlace.txt>` es la página para repartir PlanRutero al grupo. Si se filtra, se borra `enlace.txt` y se reinicia el servidor: sale otro enlace.
- Esa página es `servidor/pagina/index.html`, con sus imágenes al lado. Se lee en cada visita: se cambia sin reiniciar. Lo que va entre `<!--desde 0.8.0-->` y `<!--/desde-->` solo sale cuando la versión publicada es esa o posterior. Las capturas llevan personas y salidas inventadas. Nunca claves ni el enlace.
- TrailSync se actualiza por su cuenta con `actualizaciones/estado.json` del servidor de mapas (`Updates.kt`). Al publicar una versión, la APK va a los dos sitios.
- `pruebas/actualiza.mjs` prueba una actualización completa en un emulador (`planrutero-actualiza.yml`).

### Portada
- Una ruta está hecha cuando mis salidas pasan por el 85 % de su trazado (`linea`, que se guarda con cada plan). Los planes de antes no lo llevan: se comparan por el nombre hasta que se abren una vez.
- El recorrido de cada salida se baja del servidor una vez y se queda en el móvil. Con datos móviles solo se bajan los que hacen falta.
- Retos: colección `retos`. Un documento por reto y otro por persona con su mejor nota, `res-<reto>-<persona>`, que calcula cada móvil con sus salidas. Borrar un reto es marcarlo con `borrado`.
- Consumibles (`CONS` en `portada.js`): se ven siempre, aunque no haya plan ni km. El plazo sale, por este orden, de lo que ponga la persona, del fabricante si manda cambiarlo, o de la estimación general de `est` en `mantenimiento.json`. En `log`, `c:1` es una pieza nueva y `m` su marca; sin `c` son apuntes de la 0.5.0.
- Garaje: se queda en el móvil (`planrutero-portada`). Los km suben con las salidas hechas después de apuntarlos.
- Para abrir TrailSync o Rodybook se usa `openIn` en `Puente.java`, que manda también el nick y el id de la persona. Los paquetes están en `PAQ` (`movil.js`) y en `<queries>` del manifiesto; si falta en `<queries>`, Android dice que la aplicación no está aunque esté.

## El grupo
- `GET /api/grupo?yo=<id>` devuelve todo calculado; `/api/grupo/mapa`, los cuadros pisados; `/api/grupo/avisos?yo=&desde=`, lo nuevo. Con `PUT` y `DELETE` se escribe en `muro`, `reac`, `coment` y `pique`. Solo con la clave del grupo.
- Puntos: 10 por día de moto, 1 por km de off permitido, 1 por cada 5 km de asfalto, hasta 25 por flow y hasta 40 por dificultad (puertos, subida y curvas). Retos: 20, 30, 60 o 100; piques, 25 y cuatro al mes como mucho.
- Nada premia correr. Una salida con menos del 80 % dentro del límite genérico (en pista, 30 km/h) solo suma los 10 de salir. No cuenta lo que pase de 400 km u 8 horas al día ni lo de 0:00 a 6:00.
- Off permitido (`permiso` en `bot/analisis.js`): pistas marcadas como abiertas a motos en cualquier sitio, y las demás solo en las comunidades de `legal.json.gz` donde se puede, fuera de parques y del biotopo de la Zona Minera. Cantabria no cuenta en época de incendios. Es una ayuda, no una garantía: manda la señal.
- El recorrido de cada salida (`trazos`) no sale del servidor. Los cuadros del mapa quitan los 300 m de la salida y la llegada. El GPX de una salida ajena va sin 1 km alrededor de cada sitio donde esa persona empieza o acaba alguna salida, también a mitad del recorrido, con los centros corridos de `calor.py`; si no se sabe qué tapar, no se entrega.
- `servidor/lugares.json`: sitios de los retos, comprobados con el motor de rutas desde Castro Urdiales y Barakaldo por vía abierta. `meses` es cuándo se proponen los altos que se cierran con nieve. `pista` son los km de pista permitida del final; `cierre`, que son pistas de Cantabria y no se proponen mientras están cerradas (`abierto` en `retos.py`); `antes`, que sale el primero; `d`, la descripción de un sitio que merece la visita. En esos, `p` es donde para la moto, a menos de 500 m del sitio. El Salto del Nervión no está: a su aparcamiento solo se llega por unos 2 km de pista sin permiso confirmado, junto a un espacio protegido. Un sitio se propone solo si está abierto todos los días del reto, y ninguno cuenta llegando por un camino prohibido, cerrado o sin permiso confirmado. Una semana no se alarga si se mete en un cierre. Que las carreteras y pistas entre sitios sean legales es cosa del planificador.
- Retos del bot: cada semana, dos sitios por pista, km de off, uno de carretera y uno variado. Cada mes, cuatro sitios por pista, un puerto de carretera o un sitio con descripción, km de off, altura y uno de equipo.
- Los retos del bot caben casi todos en una sola salida: `retos.py` busca una vuelta que pase por los sitios y los km los pone según ella (`junto`, y `vuelta` en el primero). La aplicación la dibuja con «Planificar esa salida».
- `servidor/tiempo.py` mira la previsión de MET Norway en cuadros de unos 20 km alrededor de los sitios de los retos, nunca la posición de nadie. Si la semana pinta mal, pide menos km, y si el sábado y el domingo salieron malos, los retos siguen la semana siguiente (tres semanas como mucho). Se quita con `"tiempo": false` en `config.json`.
- Provincias: es-atlas (MIT, Martín González), con datos del INE y el IGN.
- Medallas: las que piden datos que aún no hay no se enseñan (`puede` en `cuentas.py`).
- Avisos: el móvil pregunta cada 15 minutos (`Avisos.java`), de 8:00 a 22:00, sin servicios de Google.
- Pruebas: `servidor/prueba.py` con el bot de verdad, y `TZ=Europe/Madrid servidor/prueba_grupo.py` con salidas inventadas.
