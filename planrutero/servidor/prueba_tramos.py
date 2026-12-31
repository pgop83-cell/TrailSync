"""Prueba los tramos y el mapa de calor sin mapas ni bot, con salidas inventadas. Uso: TZ=Europe/Madrid python3 prueba_tramos.py <carpeta del servidor montado>"""
import base64, json, math, random, sys
from pathlib import Path
sys.path.insert(0, sys.argv[1])
import planrutero_servidor as srv, grupo, cuentas as C
reloj, base = [1_800_000_000], srv.Base(":memory:")
G = grupo.Grupo(base, lambda: reloj[0]); T, K = G.tramos, G.calor
for i, n in (("pablo111", "Pablo"), ("ana22222", "Ana"), ("beto3333", "Beto")): base.sql("INSERT INTO moteros VALUES(?,?,?)", (i, n, 1))
CASA, LEJOS = (-3.22, 43.38), (-3.22, 43.20)
azar = random.Random(7)

def salida(n, by, dia, P, sec=(), tipo="a", vale=96, prohibido=()):
    """sec: [(metro inicial, metro final, flow)] a lo largo del recorrido."""
    z, t = [], reloj[0] - 90 * 86400 + dia * 86400
    for a, b in zip(P, P[1:]):
        m = max(1, round(C.metros(a, b) / 50))
        for j in range(m):
            t += 4; z.append([round(a[0] + (b[0] - a[0]) * j / m, 5), round(a[1] + (b[1] - a[1]) * j / m, 5), t, tipo, 100])
    for i in range(len(z)):
        if any(a <= i * 50 <= b for a, b in prohibido): z[i][3] = "x"
    S = [{"name": "Curvas", "a": z[a // 50][:2], "m": z[(a + b) // 100][:2], "b": z[b // 50][:2], "len": b - a, "flow": f, "e": {"flow": f}, "closed": False} for a, b, f in sec]
    km = len(z) * .05
    d = {"id": n, "name": n, "ts": z[0][2], "km": km, "flow": 80, "by": by, "who": by, "med": [0, 0, 0], "saved": 1, "sec": S, "bot": {"v": 2, "app": "trailsync", "fin": z[-1][2], "h": 1, "suave": 80, "reg": 80, "traz": 80, "hard": 0, "curvas": 40, "l": 30, "r": 30, "puertos": [], "asf": km, "off": 0, "offno": 0, "top": 100, "up": 0, "dentro": vale, "med": [], "tramos": [], "x": {}}}
    base.guarda("rides", n, json.dumps(d)); base.sql("INSERT INTO salidas(id, by, name, montado, t, estado, intentos, ride) VALUES(?,?,?,1,?,'lista',0,?)", (n, by, n, z[0][2], n)); G.nueva(d, z, max(z[-1][2], reloj[0])); return z

class No:       # como si no estuviera el GPX: vale lo que se apunta a mano
    def exists(self): return True
def mide(M={}):
    """Hace de bot: M es {salida: {tramo: marca}}."""
    while p := T.pendiente(lambda i: No()):
        T.apunta(p, {"marcas": [{"id": t["id"], "t0": 0, "flow": 70, "t": 200, "raw": 200, "tope": 100, "dentro": 100, "no": 0, "casa": False, "l": 20, "r": 20, **M.get(p["ride"], {}).get(t["id"], {})} for t in p["tramos"] if M.get(p["ride"], {}).get(t["id"], 1)], "fichas": {str(t["id"]): {"niv": [0, 100, 0, 0, 0, 0, 0], "media": 8, "max": 9} for t in p["tramos"]}})
    G.estado = None; G.repasa()

# ---------- qué tramos nacen ----------
IDA = [CASA, LEJOS]
salida("r1", "pablo111", 1, IDA, [(200, 2200, 80), (8000, 10000, 80), (17600, 19600, 80)]); mide()
assert [t["n"] for t in T.T.values()] == ["Curvas"], "los tramos pegados a donde se sale o se llega no nacen"
assert abs(C.metros(T.T[1]["a"], CASA) - 8000) < 60
salida("r2", "ana22222", 2, [(-3.22, 43.381), LEJOS], [(8100, 10100, 90)]); mide({"r2": {1: {"flow": 90, "t": 190, "raw": 190}}}); assert len(T.T) == 1, "el mismo sitio es el mismo tramo"
salida("r3", "beto3333", 3, IDA[::-1], [(10000, 12000, 60)]); mide(); assert [t["n"] for t in T.T.values()] == ["Curvas", "Curvas, de vuelta"]
salida("r4", "beto3333", 4, [(-3.5, 43.38), (-3.5, 43.2)], [(8000, 10000, 60)], prohibido=[(8000, 9000)]); mide(); assert len(T.T) == 2, "por donde está prohibido no nacen"

# ---------- clasificaciones ----------
quien = lambda i, k: [(x["by"][:3], x["v"], x["pos"]) for x in T.corto(i, "pablo111")[k]]
assert quien(1, "f") == [("ana", 90, 1), ("pab", 70, 2)] and quien(1, "t") == [("ana", 190, 1), ("pab", 200, 2)]
S = {r["id"]: r for rs in G.estado["S"].values() for r in rs}
assert sorted(S["r2"]["tra"]) == [[1, "f", "grupo", 1], [1, "t", "grupo", 1]] and not S["r1"]["tra"], "sin nadie a quien ganar no hay puesto"
valores = lambda o: [v for x in (o.values() if isinstance(o, dict) else o) for v in (valores(x) if isinstance(x, (dict, list)) else [x])]
# a tope: más del 20 % por encima no cuenta ni con el mejor tiempo del mundo; el tiempo real de una vía abierta no se enseña
salida("r5", "beto3333", 5, IDA, vale=40); mide({"r5": {1: {"flow": 99, "t": 101, "raw": 60, "dentro": 30}}})
assert all("bet" not in str(quien(1, k)) for k in "ft") and T.uno(1, "beto3333")["mias"][0]["no"] == "limite" and 60 not in valores(T.uno(1, "beto3333"))
# un pique de más dentro de una pasada buena cuenta como ir al límite, con aviso de que no se puede bajar más
salida("r6", "beto3333", 6, IDA); mide({"r6": {1: {"flow": 75, "t": 100, "raw": 92, "dentro": 88}}})
assert quien(1, "t")[0] == ("bet", 100, 1) and T.corto(1, "x")["t"][0]["tope"] == 1 and 92 not in valores(T.uno(1, "ana22222")) and "raw" not in json.dumps(T.uno(1, "beto3333"))
# cerrado al tráfico: el tiempo entero. Al quitarlo, vuelve a como estaba
T.cierra(1, "ana22222", True); G.repasa(); assert quien(1, "t")[0] == ("bet", 60, 1) and T.uno(1, "x")["quien"] == "ana22222"
T.cierra(1, "ana22222", False); G.repasa(); assert quien(1, "t")[0] == ("bet", 100, 1)
# por un trozo que no consta abierto, y cerca de donde alguien sale: ni cuenta ni lo ven los demás
salida("r7", "beto3333", 7, IDA); mide({"r7": {1: {"flow": 100, "t": 100, "no": 40}}}); assert quien(1, "f")[0][0] == "ana" and T.uno(1, "beto3333")["mias"][0]["no"] == "off"
a = T.corto(1, "x"); salida("r8", "beto3333", 8, IDA); mide({"r8": {1: {"flow": 100, "t": 100, "casa": True}}}); b = T.corto(1, "x"); assert a == b and T.uno(1, "beto3333")["mias"][0]["no"] == "casa"
# el tiempo no da puntos ni avisos; perder el mejor flow sí avisa
n = len(G.avisos("ana22222", 0)["l"]); reloj[0] += 100
salida("r9", "pablo111", 89, IDA); mide({"r9": {1: {"flow": 97, "t": 150, "raw": 150}}})
L = [x["tit"] for x in G.avisos("ana22222", 0)["l"][n:]]; assert any("te ha quitado un tramo" in x for x in L), L
L = [x["tit"] for x in G.avisos("beto3333", 0)["l"]]; assert not any("tramo" in x for x in L), L
m = next(m for m in G.para("pablo111")["muro"] if m.get("ride") == "r9"); assert [1, "f", "grupo", 1, "Curvas"] in m["tra"] and set(m["p"]) <= {"salidas", "off", "km", "flow", "dif", "retos"}, m
# borrar una salida quita sus marcas
base.sql("DELETE FROM docs WHERE id='r9'"); G.quita("r9"); G.repasa(); assert quien(1, "f")[0] == ("ana", 90, 1)

# ---------- mapa de calor ----------
def celdas(by=""):
    o, d = {}, K.pide(by)
    for k, b in d["t"].items():
        X, Y = map(int, k.split("/")); s = base64.b64decode(b)
        for j in range(0, len(s), 3):
            x, y = X * 128 + s[j] + .5, Y * 128 + s[j + 1] + .5; o[x / 2 ** 19 * 360 - 180, math.degrees(math.atan(math.sinh(math.pi * (1 - 2 * y / 2 ** 19))))] = s[j + 2]
    return o
z0 = set(K.zonas())
for i in range(60):     # sesenta salidas desde casa, con el baile del GPS, hacia todos lados
    q = (CASA[0] + azar.gauss(0, 25) / 81000, CASA[1] + azar.gauss(0, 25) / 111000); r = azar.uniform(0, 6.28)
    salida(f"c{i}", "pablo111", 20 + i, [q, (q[0] + .06 * math.cos(r), q[1] + .05 * math.sin(r)), q])
O = celdas(); m = min(C.metros(p, CASA) for p in O); assert m > 500, m
assert max(v for p, v in O.items() if C.metros(p, CASA) < 1950) == 1, "lo más pisado cerca de casa no se distingue"
H = [z for z in K.zonas() if C.metros(z, CASA) < 700]; assert 1 <= len(H) <= 3 and all(C.metros(z, CASA) > 150 for z in H) and z0 <= set(K.zonas()), H
assert celdas() == O and set(K.zonas()) == set(K.zonas()), "lo tapado no se mueve"
base.sql("INSERT INTO moteros VALUES('zoe55555','Zoe',1)"); salida("p1", "zoe55555", 85, [(-3.35, 43.38), (-3.05, 43.38)]); O = celdas("zoe55555")
assert O and min(C.metros(p, CASA) for p in O) > 500, "tampoco lo enseña quien solo pasa por allí"
salida("x1", "zoe55555", 86, [(-4, 43.38), (-3.6, 43.38)], prohibido=[(10000, 15000)]); O = celdas("zoe55555"); assert not any(-3.875 < p[0] < -3.822 and abs(p[1] - 43.38) < .001 for p in O) and any(-3.80 < p[0] < -3.70 for p in O)
d = json.dumps(K.pide()); assert not any(x in d for x in ("pablo", "c17", "zoe")), "ni quién ni cuándo"
v = K.pide()["v"]; G.quita("x1"); assert K.pide()["v"] != v
print("celda más cercana a casa,", round(m), "m\ntodo bien")
