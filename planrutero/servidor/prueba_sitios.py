"""Prueba el bot de sitios sin red, con un mapa y unas respuestas inventadas. Uso: TZ=Europe/Madrid prueba_sitios.py"""
import json, struct, tempfile, time, urllib.parse, zlib
from datetime import datetime
from pathlib import Path
import osm_pbf
import sitios as S

h = lambda *a: datetime(*a).timestamp()
# cada noche a las 3; si el PC estaba apagado, al encenderse; y una sola vez por noche
assert S.toca(h(2027, 1, 2, 3, 1), h(2027, 1, 1, 3, 5)) and not S.toca(h(2027, 1, 2, 2, 59), h(2027, 1, 1, 3, 5))
assert S.toca(h(2027, 1, 2, 19, 0), h(2027, 1, 1, 3, 5)) and not S.toca(h(2027, 1, 2, 23, 0), h(2027, 1, 2, 19, 0)) and S.toca(h(2027, 1, 3, 9, 0), h(2027, 1, 2, 19, 0)) and S.toca(h(2027, 1, 2), 0)
M = S.Municipios(); en = lambda x, y: M.en((x, y))
assert en(-3.2204, 43.3838) == ("Castro-Urdiales", "S") and en(-3.7013, 42.3409) == ("Burgos", "BU") and en(-3.2945, 42.7625) == ("Frías", "BU") and en(-16.2546, 28.4682) == ("Santa Cruz de Tenerife", "TF") and en(-3.2162, 43.3853)[1] == "S" and en(-8, 46) == en(-5.353, 36.14) == ("", "")
assert all(M.en(R[len(R) // 2])[1] for q in M.q.values() for c, R, n, k, i in q if i == '53')      # los terrenos de varios pueblos, también
# lo que se tarda en acabar no cuenta: se apunta la hora de empezar, aunque pase de las 3
assert S.tipo({"amenity": "bar"}) == "bar" and S.tipo({"tourism": "viewpoint", "access": "private"}) is None and S.tipo({"disused:amenity": "bar", "name": "x"}) is None and S.tipo({"historic": "memorial", "name": "A los motoristas"}) == "monumento"
assert S.es_motero({"name": "Bar El Motero"}) and not S.es_motero({"name": "Bar Motel"}) and not S.es_motero({"name": "Casa Motería"}) and S.es_motero({"name": "x", "motorcycle:friendly": "yes"}) and not S.es_motero({"name": "x", "motorcycle:friendly": "no"})
assert S.enlace("javascript:alert(1)") == "" and S.enlace('https://a.es/"onx') == "" and S.telefono({"phone": "+34 942 00 00 00;+34 1"}) == "+34 942 00 00 00" and S.sin_html('<a href="x">Ana &amp; Co</a>') == "Ana & Co"
assert S.corta('Un puerto.\u200b') == 'Un puerto.'
x = S.corta("El castillo es del siglo XV. Lo mandó hacer J. Pérez en 1450. " + "Tiene torres y muros. " * 40, 90)
assert x == "El castillo es del siglo XV. Lo mandó hacer J. Pérez en 1450. Tiene torres y muros.", x

# un mapa pequeño escrito en el formato de verdad: nodos, una vía, una relación, y los nodos de la vía en otro bloque
def vr(n):
    b = b""
    while n > 127: b += bytes([n & 127 | 128]); n >>= 7
    return b + bytes([n])
def c(k, v): return vr(k << 3) + vr(v) if isinstance(v, int) else vr(k << 3 | 2) + vr(len(v)) + v
zz = lambda n: n << 1 if n >= 0 else (-n << 1) - 1
def dif(L): return b"".join(vr(zz(b - a)) for a, b in zip([0] + L, L))
def hoja(tipo, b):
    b = c(2, len(b)) + c(3, zlib.compress(b)); h = c(1, tipo) + c(3, len(b))
    return struct.pack(">I", len(h)) + h + b
def bloque(nodos=(), vias=(), rels=()):
    T = [""]
    def ix(x):
        if x not in T: T.append(x)
        return T.index(x)
    def kv(t): return [x for k, v in t.items() for x in (ix(k), ix(v))]
    g = b""
    if nodos:
        g += c(1, c(2, c(1, dif([i for i, *_ in nodos])) + c(8, dif([round(y * 1e7) for _, _, y, _ in nodos])) + c(9, dif([round(x * 1e7) for _, x, _, _ in nodos])) + c(10, b"".join(vr(v) for _, _, _, t in nodos for v in kv(t) + [0]))))
    for k, L in ((3, vias), (4, rels)):
        for i, refs, t in L:
            q = kv(t); e = c(1, i) + c(2, b"".join(map(vr, q[::2]))) + c(3, b"".join(map(vr, q[1::2])))
            g += c(1 if k == 3 else 1, c(k, e + (c(8, dif(refs)) if k == 3 else c(8, vr(0) * len(refs)) + c(9, dif([m for _, m in refs])) + c(10, b"".join(vr(x) for x, _ in refs)))))
    return hoja(b"OSMData", c(1, b"".join(c(1, t.encode()) for t in T)) + b"".join(c(2, x[len(vr(1 << 3 | 2)):][len(vr(len(y))):]) for x, y in [(c(1, z), z) for z in trozos_de(g)]))
def trozos_de(g):
    return [v for _, v in osm_pbf.campos(g)]
n = lambda i, x, y, **t: (i, x, y, {k.replace("__", ":"): v for k, v in t.items()})
OSM = [n(1, -3.5, 43.2, mountain_pass="yes", name="Puerto Uno", wikidata="Q1", ele="920"), n(2, -3.5005, 43.2005, amenity="bar", name="Bar del Alto"), n(3, -3.3, 43.1, amenity="bar", name="La Peña Motera", phone="+34 600 000 000"),
       n(4, -3.3, 43.15, amenity="bar", name="Bar Cualquiera"), n(5, -3.6, 43.1, tourism="viewpoint", name="Mirador Dos", wikidata="Q2"), n(6, -3.61, 43.1, tourism="viewpoint", name="Mirador sin foto", wikidata="Q3"),
       n(7, -3.4, 43.3, historic="castle", name="Castillo Semilla", wikidata="Q9"), n(8, -3.2, 43.3, amenity="restaurant", name="Casa Mano", phone="+34 942 11 11 11")]
SUELTOS = [n(100, -3.70, 43.30), n(101, -3.72, 43.32), n(200, -3.10, 43.2), n(201, -3.12, 43.22)]
def mapa(nodos):
    return hoja(b"OSMHeader", b"") + bloque(nodos) + bloque(SUELTOS) + bloque(vias=[(50, [100, 101], {"historic": "castle", "name": "Castillo NC", "wikidata": "Q4"}), (51, [200, 201], {"highway": "track"})]) + bloque(rels=[(60, [(1, 51)], {"amenity": "cafe", "name": "Café Motero"})])
d = Path(tempfile.mkdtemp())
(d / "m.pbf").write_bytes(mapa(OSM)); m = {e[0]: e for e in osm_pbf.saca(d / "m.pbf", ["n8"])}
assert set(m) == {"n1", "n2", "n3", "n5", "n6", "n7", "n8", "w50", "r60"} and m["w50"][1:3] == [-3.71, 43.31] and m["r60"][1:3] == [-3.11, 43.21] and m["n2"][3]["_puerto"] == "Puerto Uno" and m["n1"][1:3] == [-3.5, 43.2], m

ENT = {"Q1": ("Uno.jpg", "Puerto Uno", 3), "Q2": ("Dos.jpg", "", 4), "Q3": ("", "Mirador sin foto", 1), "Q4": ("Nc.jpg", "Castillo NC", 5), "Q9": ("Nueve.jpg", "", 2)}
JPG = b"\xff\xd8\xff" + b"foto" * 50


class Falsa:
    def __init__(self):
        self.osm, self.cae, self.pedido = OSM, False, []

    def pide(self, u, *a, **k):
        self.pedido.append(u)
        return JPG

    def archivo(self, u, f):
        self.pedido.append(u)
        if self.cae:
            raise S.Ocupado("geofabrik")
        f.write_bytes(mapa(self.osm))

    def wiki(self, sitio, **q):
        self.pedido.append(sitio)
        if self.cae:
            raise S.Ocupado(sitio)
        if q["action"] == "wbgetentities":
            return {"entities": {i: {"claims": {"P18": [{"mainsnak": {"datavalue": {"value": ENT[i][0]}}}]} if ENT[i][0] else {}, "labels": {}, "sitelinks": {**{f"x{j}wiki": {"title": "x"} for j in range(ENT[i][2])}, **({"eswiki": {"title": ENT[i][1]}} if ENT[i][1] else {})}} for i in q["ids"].split("|")}}
        if "extracts" in q["prop"]:
            return {"query": {"pages": [{"title": t, "extract": t + " es un sitio de mentira que sirve para la prueba."} for t in q["titles"].split("|")]}}
        return {"query": {"pages": [{"title": t, "imageinfo": [{"mime": "image/jpeg", "thumburl": "https://thumb.wikimedia.org/" + t + "?utm_source=x", "descriptionurl": "https://commons.wikimedia.org/" + t,
                "extmetadata": {"Artist": {"value": "<b>Ana</b>"}, "LicenseShortName": {"value": "CC BY-NC 4.0" if "Nc" in t else "CC BY-SA 4.0"}}}]} for t in q["titles"].split("|")]}}


sem = [{"id": "s-casa", "g": "comer", "t": "restaurante", "n": "Casa Mano", "p": [-3.2, 43.3], "m": 1, "para": ["comer"], "tx": "A mano.", "f": {"n": "foro", "u": "https://x.es"}, "osm": "n8"},
       {"id": "l-cas", "g": "ver", "t": "castillo", "n": "Castillo Semilla", "p": [-3.4, 43.3], "w": 30, "tx": "Descripción nuestra.", "f": {"n": "web", "u": "https://x.es"}, "wd": "Q9"}]
(d / "semilla.json").write_text(json.dumps(sem))
reloj, red = [h(2027, 1, 2, 4, 0)], Falsa()
B = S.Sitios(d, ahora=lambda: reloj[0], red=red, semilla=d / "semilla.json")
r = B.lista()
assert {s["id"] for s in r["s"]} == {"s-casa", "l-cas"} and r["hechas"] == 0 and r["zonas"] == 19 and len(r["falta"]) == 52 and "osm" not in r["s"][0] and "wd" not in r["s"][0], r
B.region = lambda p: "cantabria"; B.sql("DELETE FROM mapas WHERE r!='cantabria'")
assert B.noche() == 2 and not list(d.glob("sitios-mapa*")) and "cantabria-latest" in red.pedido[0]      # un mapa y su único trozo
r = B.lista(r["rev"]); s = {x["id"]: x for x in r["s"]}; assert r["hechas"] == 1 and r["falta"] == [] and s["n1"]["pv"] == "S" and s["n1"]["mu"]
assert set(s) == {"n1", "n2", "n3", "n5", "w50", "r60", "s-casa", "l-cas"}, set(s)      # ni el bar cualquiera, ni el mirador que nadie conoce, ni repetidos de la semilla
assert s["n1"]["tx"].startswith("Puerto Uno es") and "CC BY-SA" in s["n1"]["f"]["n"] and s["n1"]["alt"] == 920 and s["n1"]["foto"]["a"] == "Ana" and "url" not in s["n1"]["foto"]
assert s["n3"]["m"] == 2 and s["n3"]["tel"] and "moteros" in s["n3"]["tx"] and s["n2"]["m"] == 0 and "Puerto Uno" in s["n2"]["tx"] and "no nos consta" in s["n2"]["tx"]
assert "foto" not in s["w50"], "licencia no libre"
assert s["l-cas"]["tx"] == "Descripción nuestra." and s["l-cas"]["foto"] and s["s-casa"]["tel"] == "+34 942 11 11 11" and s["s-casa"]["m"] == 1
assert B.foto("n1") == ("image/jpeg", JPG) and B.foto("n2") is None and B.foto("../x") is None
k = len(red.pedido); assert B.noche() == 1 and len(red.pedido) == k and B.lista(r["rev"])["s"] == [], "lo recién mirado no se repite"
# una base de antes, sin provincias: se completa al abrirla y el móvil lo recibe; lo que quedaba a medias consta como pendiente
import sqlite3
v = Path(tempfile.mkdtemp()); k = sqlite3.connect(v / "sitios.db")
k.executescript("CREATE TABLE sitios(id TEXT PRIMARY KEY, rev INTEGER NOT NULL, baja INTEGER DEFAULT 0, mano INTEGER DEFAULT 0, trozo TEXT, osm TEXT, wd TEXT, json TEXT NOT NULL); CREATE TABLE mapas(r TEXT PRIMARY KEY, t REAL DEFAULT 0, intento REAL DEFAULT 0); CREATE TABLE osm(id TEXT PRIMARY KEY, trozo TEXT, lon REAL, lat REAL, tags TEXT); CREATE TABLE trozos(z TEXT PRIMARY KEY, t REAL DEFAULT 0, intento REAL DEFAULT 0, h TEXT DEFAULT '')")
k.executemany("INSERT INTO mapas VALUES(?,1,1)", [(c,) for c in S.REGIONES]); k.execute("INSERT INTO trozos(z) VALUES('castilla-y-leon|-4,42')"); k.execute("INSERT INTO osm VALUES('n1','castilla-y-leon|-4,42',-3.7013,42.3409,'{}')")
k.execute("INSERT INTO sitios VALUES('w9',7,0,0,'z','w9','','{\"n\":\"Castillo de Frías\",\"p\":[-3.2945,42.7625]}')"); k.commit(); k.close()
V = S.Sitios(v, red=red, semilla=v / "no"); q = V.lista(7); assert q["s"] == [{"id": "w9", "n": "Castillo de Frías", "p": [-3.2945, 42.7625], "mu": "Frías", "pv": "BU"}] and q["falta"] == ["BU"] and S.Sitios(v, red=red, semilla=v / "no").lista(q["rev"])["s"] == [], q
# al mes: la red falla y no se pierde nada; luego cierra un bar de la semilla y desaparece otro del mapa
reloj[0] += 32 * 86400; red.cae = True; assert B.noche() == 0 and B.lista(r["rev"]) | {} == {**B.lista(r["rev"]), "s": [], "fuera": []}
red.cae = False; red.osm = [e for e in OSM if e[0] not in (3, 8)]; assert B.noche() == 2
x = B.lista(r["rev"]); assert set(x["fuera"]) == {"n3", "s-casa"} and not x["s"], x
assert B.lista(x["rev"])["s"] == [] and B.lista(x["rev"])["fuera"] == [] and B.lista(0, 2)["mas"]
# la semilla cambia: lo nuevo entra, lo quitado sale y la foto se conserva
(d / "semilla.json").write_text(json.dumps([{**sem[1], "tx": "Otra."}])); B.siembra(d / "semilla.json"); y = B.lista(x["rev"]); assert [(s["tx"], bool(s["foto"])) for s in y["s"]] == [("Otra.", True)], y
assert not any("yo=" in str(p) for p in red.pedido)
# la semilla de verdad está bien escrita
C = S.Sitios(tempfile.mkdtemp(), red=red); L = json.loads((S.AQUI / "sitios_semilla.json").read_text(encoding="utf-8")); assert len({s["id"] for s in L}) == len(L) > 60
for s in L:
    assert s["g"] in ("ver", "comer") and s["t"] in S.TIPOS and C.region(s["p"]) and 20 < len(s["tx"]) < 300 and S.enlace(s["f"]["u"]) and (s["g"] == "ver" or s["m"] in (1, 2) and s["para"]), s
# la espera que pide la web se respeta
esp = []; R = S.Red(0, esp.append); import io, urllib.error, urllib.request
def falla(*a, **k): raise urllib.error.HTTPError("https://x.es", 429, "", {"Retry-After": "77"}, io.BytesIO())
ur, urllib.request.urlopen = urllib.request.urlopen, falla
try: R.pide("https://x.es/a", veces=2); raise SystemExit("tenía que fallar")
except S.Ocupado: assert 77 in esp
urllib.request.urlopen = ur
print("todo bien")
