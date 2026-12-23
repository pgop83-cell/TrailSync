#!/usr/bin/env python3
"""Une lo descargado por descarga.py en un solo mapa de teselas vectoriales (legal-es.pmtiles).
Capas: zona (r = comunidad, b = 1 forestal + 2 monte público + 4 espacio protegido + 8 Red Natura),
nombre (montes y espacios con su nombre, para la ficha) y pecuaria (eje, con h = mitad de la anchura legal).
Uso: mapa.py CARPETA SALIDA.pmtiles"""
import concurrent.futures as cf, gzip, json, multiprocessing, os, subprocess, sys
import numpy as np, rasterio.features as rf
from pyproj import Transformer
from rasterio.transform import from_origin
from PIL import Image
from shapely import STRtree, simplify, to_geojson, transform
from shapely.geometry import box, shape

SRC, OUT = sys.argv[1], sys.argv[2]
PX, TILE = 20, 2048
SIDE = PX * TILE
ZONES = {"pen": (25830, -30000, 3850000, 29, 25), "can": (32628, 180000, 3040000, 13, 6)}
ONLY = set(filter(None, os.environ.get("SOLO", "").split(",")))  # para probar con unas pocas celdas
DEG_12M = 0.00012
LEVELS = ((1, 9, 12), (8, 7, 8), (32, 5, 6))  # de lejos, una versión gruesa (160 y 640 m) para que se dibuje deprisa
MIN_PX = 12  # manchas de menos de media hectárea: se funden con lo que las rodea


def warp(src, dst):
    t = Transformer.from_crs(src, dst, always_xy=True)
    return lambda xy: np.column_stack(t.transform(xy[:, 0], xy[:, 1]))


def geojson(g):
    """Geometría en grados con 5 decimales (1 m)."""
    return to_geojson(transform(g, lambda xy: np.round(xy, 5)))


def feature(layer, props, g, minzoom=None, maxzoom=None):
    tip = {"layer": layer, **({"minzoom": minzoom} if minzoom else {}), **({"maxzoom": maxzoom} if maxzoom else {})}
    return f'{{"type":"Feature","tippecanoe":{json.dumps(tip)},"properties":{json.dumps(props, ensure_ascii=False)},"geometry":{geojson(g)}}}'


def is_public(p):
    return "utilidad p" in (p.get("nombre_afeccion") or "").lower() or "blicos" in (p.get("ds_titular1") or "").lower()


def load():
    """(geometría en grados, bit, nombre) de montes públicos, espacios protegidos y Red Natura."""
    out = []
    for name, bit in (("montes", 2), ("enp", 4), ("natura", 8)):
        for f in json.load(gzip.open(f"{SRC}/{name}.json.gz")):
            p = f["properties"]
            if not f["geometry"] or (bit == 2 and not is_public(p)):
                continue
            if bit == 2:
                mup = "utilidad p" in (p.get("nombre_afeccion") or "").lower()
                n = ("Monte de Utilidad Pública" if mup else "Monte público") + (": " + p["monte"].strip() if (p.get("monte") or "").strip() else "")
            elif bit == 4:
                n = ": ".join(x.strip() for x in (p.get("designacion"), p.get("nombre")) if x and x.strip()) or "Espacio protegido"
            else:
                n = "Red Natura 2000: " + (p.get("nombre") or "").strip()
            g = simplify(shape(f["geometry"]), DEG_12M, preserve_topology=False)  # la imagen es de 20 m: más detalle no se nota
            if not g.is_empty:
                out.append((g, bit, n))
    return out


def one(job):
    zone, c, r, geoms = job
    path = f"{SRC}/mfe/{zone}_{c}_{r}.png"
    im = np.array(Image.open(path).convert("RGBA"))
    region = np.where(im[..., 3] > 0, im[..., 0], 0).astype(np.uint8)
    if not region.any():
        return ""
    bits = (im[..., 1] > 127).astype(np.uint8)
    srs, x0, y0, _, _ = ZONES[zone]
    x, y = x0 + c * SIDE, y0 + r * SIDE
    t = from_origin(x, y + SIDE, PX, PX)
    for bit in (2, 4, 8):
        gs = [g for g, b in geoms if b == bit]
        if gs:
            bits |= rf.rasterize(gs, (TILE, TILE), transform=t, dtype=np.uint8, default_value=1) * bit
    code = np.where(region > 0, region.astype(np.uint16) * 16 + bits, 0).astype(np.int32)
    back = warp(srs, 4326)
    lines = []
    for step, zmin, zmax in LEVELS:
        im = rf.sieve(code[step // 2::step, step // 2::step].copy(), MIN_PX if step == 1 else 3)
        for g, v in rf.shapes(im, mask=(im > 0), transform=from_origin(x, y + SIDE, PX * step, PX * step)):
            v = int(v)
            lines.append(feature("zona", {"r": v // 16, "b": v % 16}, transform(simplify(shape(g), 0.75 * PX * step), back), zmin, zmax))
    return "\n".join(lines) + "\n"


def main():
    feats = load()
    print("superficies", len(feats), flush=True)
    jobs = []
    for zone, (srs, x0, y0, cs, rs) in ZONES.items():
        fwd = warp(4326, srs)
        lon = (-18.5, -13.0) if zone == "can" else (-10.0, 5.0)
        proj = [(transform(g, fwd), b) for g, b, _ in feats if lon[0] < g.bounds[0] < lon[1]]
        tree = STRtree([g for g, _ in proj])
        for c in range(cs):
            for r in range(rs):
                if ONLY and f"{zone}_{c}_{r}" not in ONLY:
                    continue
                b = box(x0 + c * SIDE, y0 + r * SIDE, x0 + (c + 1) * SIDE, y0 + (r + 1) * SIDE)
                jobs.append((zone, c, r, [proj[i] for i in tree.query(b)]))
    with cf.ProcessPoolExecutor(os.cpu_count(), mp_context=multiprocessing.get_context("fork")) as ex, open(f"{SRC}/zona.geojsonl", "w") as f:
        for i, s in enumerate(ex.map(one, jobs, chunksize=4)):
            f.write(s)
            if i % 100 == 0:
                print("celdas", i, "de", len(jobs), flush=True)
    with open(f"{SRC}/nombre.geojsonl", "w") as f:
        for g, b, n in feats:
            f.write(feature("nombre", {"b": b, "n": n}, g, 12) + "\n")
    with open(f"{SRC}/pecuaria.geojsonl", "w") as f:
        for x in json.load(gzip.open(f"{SRC}/pecuarias.json.gz")):
            if not x["geometry"]:
                continue
            p = x["properties"]
            n = (p.get("nb_via") or p.get("nb_tipo_vp") or "Vía pecuaria").strip()
            k = (p.get("nb_tipo_vp") or n).lower()
            h = 37.5 if "cañada" in k else 18.75 if "cordel" in k else 10  # Ley 3/1995, art. 4
            f.write(feature("pecuaria", {"n": n, "h": h}, simplify(shape(x["geometry"]), 0.00003), 9) + "\n")
    subprocess.check_call(["tippecanoe", "-f", "-o", OUT, "-Z5", "-z12", "--no-feature-limit", "--no-tile-size-limit", "--no-tiny-polygon-reduction-at-maximum-zoom",
        "--coalesce", "--reorder", "--no-simplification-of-shared-nodes", "--simplification=4", "--simplify-only-low-zooms", "-P", "-q",
        "-A", "MITECO · Banco de Datos de la Naturaleza y Mapa Forestal de España", "-n", "Mapa legal TrailSync",
        f"{SRC}/zona.geojsonl", f"{SRC}/nombre.geojsonl", f"{SRC}/pecuaria.geojsonl"])
    print("LISTO", os.path.getsize(OUT) // 1_000_000, "MB", flush=True)


if __name__ == "__main__":
    main()
