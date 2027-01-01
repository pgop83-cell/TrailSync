"""Hace servidor/municipios.json.gz con los límites de los municipios. Uso: municipios.py <municipalities.json de es-atlas 0.6.0, de npm>
Es el mismo TopoJSON sin lo que no hace falta: {transform, arcs, m: [[código INE, nombre, arcos], …]}. Los terrenos de varios pueblos van sin nombre."""
import gzip, json, sys
from pathlib import Path
d = json.load(open(sys.argv[1], encoding="utf-8"))
m = [[g["id"], "" if g["id"] > "53" else g["properties"]["name"], g["arcs"] if g["type"] == "MultiPolygon" else [g["arcs"]]] for g in d["objects"]["municipalities"]["geometries"]]
b = json.dumps({"fuente": "es-atlas 0.6.0 (MIT, Martín González), con datos del IGN", "transform": d["transform"], "arcs": d["arcs"], "m": m}, ensure_ascii=False, separators=(",", ":")).encode()
(Path(__file__).resolve().parents[1] / "servidor/municipios.json.gz").write_bytes(gzip.compress(b, 9, mtime=0))
print(len(m), "municipios;", sorted({x[0][:2] + " sin nombre" for x in m if not x[1]}), [x[1] for x in m if len(x[1]) > 40])
