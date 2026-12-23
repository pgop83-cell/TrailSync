#!/usr/bin/env python3
"""Descarga las capas del MITECO que usa el mapa legal: terreno forestal con su comunidad (imagen de 20 m)
y vías pecuarias, montes, espacios protegidos y Red Natura (GeoJSON). Se puede cortar y repetir: no baja dos veces lo mismo.
Uso: descarga.py CARPETA"""
import concurrent.futures as cf, gzip, io, json, os, sys, time, urllib.parse, urllib.request
from PIL import Image

BASE = "https://iepnb.gob.es/geoserver"
OUT = sys.argv[1]
PX, TILE = 20, 2048
SIDE = PX * TILE
# zona: (sistema, xmin, ymin, columnas, filas)
ZONES = {"pen": (25830, -30000, 3850000, 29, 25), "can": (32628, 180000, 3040000, 13, 6)}
LAYERS = {
    "pecuarias": ("vias_pecuarias:rgvp_2024", "geom,nb_via,nb_tipo_vp"),
    "montes": ("propiedad_montes:propiedad_montes_2025", "geom,monte,ds_titular1,nombre_afeccion"),
    "enp": ("ENP:enp", "geom,nombre,designacion"),
    "natura": ("RN2000:rn2000_2024", "geom,nombre"),
}
NUTS = [11, 12, 13, 21, 22, 23, 24, 30, 41, 42, 43, 51, 52, 53, 61, 62, 63, 64, 70]


def sld():
    """Color de cada píxel: rojo = código de comunidad; verde = 255 si es terreno forestal."""
    rules = []
    for n in NUTS:
        for forest in (False, True):
            like = '<ogc:PropertyIsLike wildCard="*" singleChar="." escape="!"><ogc:PropertyName>agrupacion_clamfe</ogc:PropertyName><ogc:Literal>Forestal*</ogc:Literal></ogc:PropertyIsLike>'
            f = f"<ogc:And><ogc:PropertyIsEqualTo><ogc:PropertyName>cd_nuts2</ogc:PropertyName><ogc:Literal>{n}</ogc:Literal></ogc:PropertyIsEqualTo>{like if forest else '<ogc:Not>' + like + '</ogc:Not>'}</ogc:And>"
            rules.append(f'<Rule><ogc:Filter>{f}</ogc:Filter><PolygonSymbolizer><Fill><CssParameter name="fill">#{n:02X}{"FF" if forest else "00"}00</CssParameter></Fill></PolygonSymbolizer></Rule>')
    return ('<StyledLayerDescriptor version="1.0.0" xmlns="http://www.opengis.net/sld" xmlns:ogc="http://www.opengis.net/ogc"><NamedLayer><Name>mfe25:mfe25_uso</Name>'
            "<UserStyle><FeatureTypeStyle>" + "".join(rules) + "</FeatureTypeStyle></UserStyle></NamedLayer></StyledLayerDescriptor>")


def post(url, params, timeout=240):
    for attempt in range(5):
        try:
            req = urllib.request.Request(url, urllib.parse.urlencode(params).encode(), {"User-Agent": "TrailSync-legal", "Accept-Encoding": "gzip"})
            with urllib.request.urlopen(req, timeout=timeout) as r:
                b = r.read()
                return gzip.decompress(b) if r.headers.get("Content-Encoding") == "gzip" else b
        except Exception as e:
            print("reintento", params.get("typeNames") or params.get("bbox"), e, flush=True)
            err = e
            time.sleep(5 * (attempt + 1))
    raise RuntimeError(f"{url}: {err}")


def tile(zone, c, r, style):
    path = f"{OUT}/mfe/{zone}_{c}_{r}.png"
    if os.path.exists(path):
        return
    srs, x0, y0, _, _ = ZONES[zone]
    x, y = x0 + c * SIDE, y0 + r * SIDE
    b = post(BASE + "/wms", dict(service="WMS", version="1.1.1", request="GetMap", layers="mfe25:mfe25_uso", styles="", srs=f"EPSG:{srs}",
             bbox=f"{x},{y},{x + SIDE},{y + SIDE}", width=TILE, height=TILE, format="image/png", transparent="true", format_options="antialias:none", SLD_BODY=style))
    im = Image.open(io.BytesIO(b))  # un error del servidor llega como XML y falla aquí
    assert im.size == (TILE, TILE)
    with open(path + ".tmp", "wb") as f:
        f.write(b)
    os.rename(path + ".tmp", path)


def layer(name):  # si falta o se repite un elemento, falla en vez de dejar un hueco
    path = f"{OUT}/{name}.json.gz"
    if os.path.exists(path):
        return
    typ, props = LAYERS[name]
    feats, total, step = [], None, {"montes": 500, "pecuarias": 500, "natura": 100}.get(name, 5000)  # los espacios protegidos, de una vez: por páginas se pierde alguno
    while total is None or len(feats) < total:
        d = json.loads(post(BASE + "/ows", dict(service="WFS", version="2.0.0", request="GetFeature", typeNames=typ, outputFormat="application/json",
                       srsName="EPSG:4326", count=step, startIndex=len(feats), propertyName=props)))
        total = d["numberMatched"]
        if not d["features"] and total - len(feats) <= 2:  # el servidor cuenta un espacio protegido que luego no entrega
            print("AVISO", name, "faltan", total - len(feats), flush=True)
            total = len(feats)
        assert d["features"] or total == len(feats), f"{name}: página vacía en {len(feats)} de {total}"
        feats += d["features"]
    assert len({f["id"] for f in feats}) == total, f"{name}: elementos repetidos"
    with gzip.open(path + ".tmp", "wt") as f:
        json.dump(feats, f)
    os.rename(path + ".tmp", path)
    print(name, total, flush=True)


def main():
    os.makedirs(f"{OUT}/mfe", exist_ok=True)
    style = sld()
    with cf.ThreadPoolExecutor(4) as ex:
        jobs = [ex.submit(layer, n) for n in LAYERS]
        jobs += [ex.submit(tile, z, c, r, style) for z, (_, _, _, cs, rs) in ZONES.items() for c in range(cs) for r in range(rs)]
        for i, j in enumerate(cf.as_completed(jobs)):
            j.result()
            if i % 50 == 0:
                print(i, "de", len(jobs), flush=True)
    print("COMPLETO", flush=True)


main()
