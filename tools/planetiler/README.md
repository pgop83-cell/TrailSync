# Teselas de pistas con nivel de dificultad (Planetiler)

`trails.yml` genera una capa **overlay** (`trails`) con pistas y senderos de OSM y los
atributos que OpenFreeMap no incluye: `tracktype`, `surface`, `smoothness`, `sac_scale`,
`mtb_scale`, `access`, `name`. Se superpone al mapa base; el estilo de TrailSync ya lee
`tracktype` y `sac_scale` para colorear (grado 1 verde claro, 2 marrón, 3 naranja, 4-5 rojo).

## Requisitos
- Java 21+ (Planetiler reciente) — en este equipo solo hay Java 15 / JRE 8, hay que instalarlo.
- `planetiler.jar` de https://github.com/onthegomap/planetiler/releases
- Espacio: España ≈ varios GB temporales; RAM recomendada ≥ 8 GB.

## Generar un país
```
java -Xmx8g -jar planetiler.jar generate-custom --schema=trails.yml --area=spain --output=spain-trails.pmtiles --download
```
Otros países: `--area=portugal`, `--area=france`, `--area=andorra` (nombres de Geofabrik).

## Validar
```
java -jar planetiler.jar verify trails.yml
```

## Pendiente (no hecho aún)
- Cargar `<pais>-trails.pmtiles` como segunda fuente en el estilo (`buildTrailSyncOpenMapTilesStyle`)
  y que las capas `track`/`path` lean de ella (`source-layer: trails`; ojo: aquí el atributo es
  `mtb_scale` y la clase es `highway`, no `class`).
- Integrarlo en el flujo de descarga offline (un `.pmtiles` de pistas por país).
- No lo he ejecutado: sintaxis tomada de la documentación de planetiler-custommap; falta probarlo con el jar.
