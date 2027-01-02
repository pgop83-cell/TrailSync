"""Prueba las incidencias sin mapas ni bot, con salidas inventadas. Uso: TZ=Europe/Madrid python3 prueba_incidencias.py <carpeta del servidor montado>"""
import json, re, sys, time
from pathlib import Path
sys.path.insert(0, sys.argv[1])
import planrutero_servidor as srv, grupo, incidencias as I, cuentas as C
reloj, base = [1_800_000_000], srv.Base(":memory:"); DIA = 86400
G = grupo.Grupo(base, lambda: reloj[0]); N = G.incid
for i, n in (("pablo111", "Pablo"), ("ana22222", "Ana"), ("beto3333", "Beto"), ("dani4444", "Dani")): base.sql("INSERT INTO moteros VALUES(?,?,?)", (i, n, 1))
CASA, LEJOS = (-3.22, 43.38), (-3.22, 43.20)
pide = lambda m, yo, p="", d=None: G.pide(m, ["incidencias"] + ([p] if p else []), {"yo": yo}, d)
ve = lambda yo: pide("GET", yo)[1]

def sal(n, by, t, P, gpx=None):
    """Una salida ya analizada; con gpx, entran también sus marcas."""
    z = []
    for a, b in zip(P, P[1:]):
        m = max(1, round(C.metros(a, b) / 50))
        for j in range(m): t += 4; z.append([round(a[0] + (b[0] - a[0]) * j / m, 5), round(a[1] + (b[1] - a[1]) * j / m, 5), t, "a", 100])
    km = len(z) * .05
    d = {"id": n, "name": n, "ts": z[0][2], "km": km, "flow": 80, "by": by, "who": by, "med": [0, 0, 0], "saved": 1, "sec": [], "bot": {"v": 2, "app": "trailsync", "fin": z[-1][2], "h": 1, "suave": 80, "reg": 80, "traz": 80, "hard": 0, "curvas": 40, "l": 30, "r": 30, "puertos": [], "asf": km, "off": 0, "offno": 0, "top": 100, "up": 0, "dentro": 96, "med": [], "tramos": [], "x": {}}}
    base.guarda("rides", n, json.dumps(d)); base.sql("INSERT OR IGNORE INTO salidas(id, by, name, montado, t, estado, intentos) VALUES(?,?,?,1,?,'nueva',0)", (n, by, n, t)); base.sql("UPDATE salidas SET estado='lista', ride=? WHERE id=?", (n, n)); G.nueva(d, z, reloj[0]); G.repasa()
iso = lambda t: time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(t))
wpt = lambda p, t, x="", tipo="incidencia": f'<wpt lat="{p[1]}" lon="{p[0]}"><time>{iso(t)}</time><name>Incidencia</name><type>{tipo}</type>{x}</wpt>'
def gpx(*w): return ('<?xml version="1.0"?><gpx xmlns:moto="urn:moto-telemetry:1">' + "".join(w) + '<trk><trkseg><trkpt lat="43.3" lon="-3.2"/></trkseg></trk>' + wpt((-3, 43), 1) + "</gpx>").encode()

# ---------- lo que se lee del GPX ----------
T0 = reloj[0] - 7200; MEDIO, CERCA = (-3.22, 43.29), (-3.22, 43.376)
g = gpx(wpt(MEDIO, T0), wpt((-3.22, 43.27), T0 + 600, '<extensions><moto:incident kind="cortado"/></extensions>'), wpt((-3.2, 43.3), T0, tipo="bar"), '<wpt lat="x" lon="1"><type>incidencia</type></wpt>', wpt(CERCA, T0 + 900))
assert I.marcas(g) == [(1, -3.22, 43.29, T0, None), (2, -3.22, 43.27, T0 + 600, "cortado"), (3, -3.22, 43.376, T0 + 900, None)], I.marcas(g)
assert I.marcas(b"<gpx><trk/></gpx>") == [] and len(I.marcas(gpx(*[wpt(MEDIO, T0)] * 200))) == I.MAX
# la aplicación y el servidor tienen los mismos tipos con los mismos días
js = Path(__file__).resolve().parent.parent / "web" / "incidencias.js"
if js.exists(): assert {k: int(v) for k, v in re.findall(r"^ (\w+):\['[^']+',(\d+),", js.read_text(encoding="utf-8"), re.M)} == I.DIAS

# ---------- sin contestar, solo lo ve quien lo marcó ----------
S = "salida-de-pablo"
base.sql("INSERT INTO salidas(id, by, name, montado, t, estado, intentos) VALUES(?,?,?,1,?,'nueva',0)", (S, "pablo111", "x", T0)); N.nueva(S, "pablo111", g); N.nueva(S, "pablo111", g)
v = ve("pablo111"); assert [p["clave"] for p in v["pend"]] == [S + "-1", S + "-2", S + "-3"] and v["pend"][1]["pista"] == "cortado" and not v["l"]
assert ve("ana22222") == {"l": [], "pend": [], "pasa": []}
assert pide("PUT", "ana22222", S + "-1", {"tipo": "arbol"})[0] == 403 and pide("PUT", "pablo111", S + "-1", {"tipo": "ovni"})[0] == 400 and pide("PUT", "pablo111", S + "-1", {"tipo": "otra"})[0] == 400 and pide("GET", "nadie")[0] == 403

# ---------- contestadas: sin recorrido conocido no se enseñan; con él, sí, salvo cerca de donde se sale ----------
for k, t in ((1, "arbol"), (2, "barro"), (3, "piso")): assert pide("PUT", "pablo111", f"{S}-{k}", {"tipo": t})[0] == 200
assert not ve("ana22222")["l"] and len(ve("pablo111")["l"]) == 3 and not ve("pablo111")["pend"]
sal(S, "pablo111", T0 - 900, [CASA, LEJOS])
v = ve("ana22222"); assert sorted(x["tipo"] for x in v["l"]) == ["arbol", "barro"], v
j = json.dumps(v); assert "pablo" not in j.lower() and "salida" not in j and "clave" not in j and '"t"' not in j, "ni quién ni de qué salida"
assert {x["tipo"]: x["sola"] for x in ve("pablo111")["l"]} == {"arbol": False, "barro": False, "piso": True}
num = {x["tipo"]: x["n"] for x in ve("pablo111")["l"]}
assert pide("PUT", "ana22222", str(num["piso"]), {"e": "no"})[0] == 404, "lo que no se ve no se puede tocar"

# ---------- quien pasa después dice si sigue ----------
assert not ve("ana22222")["pasa"]
reloj[0] += 10 * DIA; sal("ana-pasa", "ana22222", reloj[0] - 7200, [(-3.3, 43.285), (-3.22, 43.285), (-3.22, 43.20)])
sal("beto-lejos", "beto3333", reloj[0] - 7200, [(-3.3, 43.2906), (-3.221, 43.2906), (-3.221, 43.2)])      # por otro camino, a 80 m
v = ve("ana22222"); assert [x["n"] for x in v["pasa"]] == [num["barro"]] and len(v["pasa"][0]["l"]) > 5 and not ve("beto3333")["pasa"] and not ve("pablo111")["pasa"], v
r = pide("PUT", "ana22222", str(num["barro"]), {"e": "si"}); b = next(x for x in r[1]["l"] if x["n"] == num["barro"]); assert r[0] == 200 and not r[1]["pasa"] and b["si"] == 1
reloj[0] += 10 * DIA; assert "barro" in [x["tipo"] for x in ve("beto3333")["l"]], "con un «sigue ahí» vuelve a contar el plazo"
reloj[0] += 5 * DIA; assert [x["tipo"] for x in ve("beto3333")["l"]] == ["arbol"], "y a los 14 días caduca"
assert pide("PUT", "beto3333", str(num["arbol"]), {"e": "no"})[0] == 200 and not ve("ana22222")["l"], "ya no está"

# ---------- desde el móvil antes que el GPX, dos avisos del mismo sitio, cambiar y borrar ----------
t = reloj[0] - 3600; d = {"tipo": "cortado", "p": [-3.3, 43.2], "t": t}
assert pide("PUT", "beto3333", "salida-beto-1", {"tipo": "cortado"})[0] == 400 and pide("PUT", "beto3333", "salida-beto-1", d)[0] == 200
N.nueva("salida-beto", "beto3333", gpx(wpt((-3.3, 43.2), t))); assert not ve("beto3333")["pend"] and ve("beto3333")["l"][0]["sola"]
sal("salida-beto", "beto3333", t - 600, [(-3.5, 43.2), (-3.1, 43.2)]); assert len(ve("ana22222")["l"]) == 1
N.nueva("salida-beto-rody", "beto3333", gpx(wpt((-3.3002, 43.2), t + 3))); assert not ve("beto3333")["pend"], "grabada con dos aplicaciones"
sal("salida-ana", "ana22222", t, [(-3.3, 43.28), (-3.3, 43.12)]); pide("PUT", "ana22222", "salida-ana-1", {"tipo": "cortado", "p": [-3.3003, 43.2], "t": t + 1800})
v = ve("dani4444")["l"]; assert len(v) == 1 and v[0]["si"] == 1, "dos avisos iguales en el mismo sitio son uno"
pide("PUT", "ana22222", "salida-ana-1", {"tipo": "vado"}); assert sorted(x["tipo"] for x in ve("dani4444")["l"]) == ["cortado", "vado"]
pide("PUT", "ana22222", "salida-ana-1", {"tipo": "nada"}); assert [x["tipo"] for x in ve("dani4444")["l"]] == ["cortado"] and not ve("ana22222")["pend"]
pide("PUT", "ana22222", "salida-ana-1", {"tipo": "otra", "nota": " <b>Perro</b>\n suelto " + "x" * 300}); x = next(x for x in ve("dani4444")["l"] if x["tipo"] == "otra"); assert x["nota"].startswith("<b>Perro</b> suelto x") and len(x["nota"]) == 120
N.quita("salida-beto"); assert [x["tipo"] for x in ve("dani4444")["l"]] == ["otra"]
print("todo bien")
