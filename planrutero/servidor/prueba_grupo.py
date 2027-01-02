"""Prueba el grupo sin móvil ni mapas, con salidas inventadas y un reloj de mentira. Uso: TZ=Europe/Madrid python3 prueba_grupo.py <carpeta del servidor montado> [base donde dejar el ejemplo]"""
import json, math, random, re, sys, time
from datetime import datetime
from pathlib import Path
sys.path.insert(0, sys.argv[1])
import planrutero_servidor as srv, grupo, retos, tiempo, cuentas as C
tiempo.Tiempo.pausa = 0      # aquí la previsión es de mentira: no hay que esperar a nadie
f = Path(sys.argv[2] if len(sys.argv) > 2 else ":memory:")
if f.exists(): f.unlink()
base, reloj = srv.Base(f), [datetime(2027, 1, 13, 9).timestamp()]
G = grupo.Grupo(base, lambda: reloj[0])
T = lambda *a: datetime(*a).timestamp()
CASTRO, BARA = (-3.22, 43.38), (-2.99, 43.297)
sitio = {p["id"]: p["p"] for p in G.lugares}
for i, n in (("pablo111", "Pablo"), ("ana22222", "Ana"), ("beto3333", "Beto"), ("dani4444", "Dani")): base.sql("INSERT INTO moteros VALUES(?,?,?)", (i, n, 1))

def linea(P, t, off=(), v=14, alto=None):
    """Recorrido cada 50 m por esos puntos. off: tramos que van por pista. v en m/s, con una parada de 20 min cada 90."""
    z, s, t0 = [], 0, t
    for k, (a, b) in enumerate(zip(P, P[1:])):
        n = max(1, round(C.metros(a, b) / 50))
        for j in range(n):
            p = [a[0] + (b[0] - a[0]) * j / n, a[1] + (b[1] - a[1]) * j / n + .002 * math.sin(s / 40)]
            e = 50 + (alto or 300) * math.sin(math.pi * s * 50 / max(1, sum(C.metros(x, y) for x, y in zip(P, P[1:])))) ** 2
            z.append([round(p[0], 5), round(p[1], 5), round(t), "o" if k in off else "a", round(e)]); s += 1; t += 50 / v
            if t - t0 > 5400: t, t0 = t + 1200, t + 1200
    return z

def salida(by, n, t, P, off=(), flow=78, dentro=96, visto=None, puertos=(), **k):
    z = linea(P, t, off, **k); km = len(z) * .05; o = sum(p[3] == "o" for p in z) * .05; rnd = random.Random(n)
    d = {"id": f"r{round(t)}-{by[:6]}", "name": n, "ts": t, "km": km, "flow": flow, "by": by, "who": G.nombre(by) if G.estado else by, "med": [1, 0, 2], "saved": 1,
         "sec": [{"name": "Curvas de Sopuerta", "a": z[40][:2], "m": z[60][:2], "b": z[80][:2], "len": 2000, "flow": flow, "e": {"flow": flow, "suave": flow, "traz": flow - 3, "reg": 88}, "closed": False}] if len(z) > 200 else [],
         "bot": {"v": 2, "app": "trailsync", "fin": z[-1][2], "h": (z[-1][2] - t) / 3600, "suave": flow, "reg": 88, "traz": flow - 3, "hard": 1, "curvas": round(km * 2.2), "l": 34, "r": 36, "puertos": list(puertos), "asf": round(km - o, 1), "off": round(o, 1), "offno": 0,
                 "top": max(p[4] for p in z), "up": max(p[4] for p in z) - 50, "dentro": dentro, "med": [], "tramos": [{"n": "Curvas de Sopuerta", "flow": flow, "prev": None, "med": []}], "x": {"ca": round((km - o) * 2), "co": round(o * 3), "horq": 4, "eses": 12, "seg": 8, "lim": 20, "limo": 6, "sf": 22, "sfo": 5, "fa": flow, "fo": None}}}
    base.guarda("rides", d["id"], json.dumps(d)); G.nueva(d, z, visto or z[-1][2] + 600); return d["id"]
vuelta = lambda c, *q: [c, *[sitio[x] if isinstance(x, str) else x for x in q], c]

# antes de que existiera el grupo
a = salida("pablo111", "Vuelta por Lunada", T(2026, 10, 10, 9), vuelta(CASTRO, "puerto-de-las-munecas", "portillo-de-lunada"), alto=1270, puertos=["Portillo de Lunada", "Las Muñecas"])
salida("pablo111", "Pistas de Mena", T(2026, 12, 6, 10), vuelta(CASTRO, (-3.28, 43.1), (-3.2, 43.05), (-3.3, 43.12)), off=(1, 2), flow=71)
salida("ana22222", "Tarde de curvas", T(2026, 12, 20, 16), vuelta(BARA, "alto-de-sollube"), flow=84)
e = G.para("pablo111"); assert [m["tipo"] for m in e["muro"]] == ["bot", "bot"], [m["tipo"] for m in e["muro"]]
g = {x["n"]: x for x in e["gente"]}; print({n: (x["tot"], x["niv"]["n"], len(x["med"])) for n, x in g.items()})
assert g["Pablo"]["tot"]["off"] > 0 and g["Pablo"]["tot"]["n"] > g["Ana"]["tot"]["n"] > 0 and g["Dani"]["tot"]["n"] == 0
assert "puerto-de-las-munecas" not in str(g["Pablo"]["med"]) and "alto-lunada" in g["Pablo"]["med"], g["Pablo"]["med"].keys()
assert len(e["bot"]["sem"]["l"]) == 5 and len(e["bot"]["mes"]["l"]) == 10 and all(q["v"] == 0 for q in e["bot"]["sem"]["l"] + e["bot"]["mes"]["l"])
# nadie ve dónde vive nadie
s = json.dumps(e); m = G.mapa(); assert "ini" not in e["gente"][0] and str(CASTRO[0]) not in s and '"cuad": [' not in s; casa = C.tesela(CASTRO)
z = G.traza(a); assert not any(C.metros(p, z[0]) > 300 and C.metros(p, z[-1]) > 300 for p in z if C.tesela(p) == casa) or casa in m["pablo111"]

# el GPX para los demás: nada a menos de 300 m de casa, tampoco al pasar a mitad, y sin recta que cruce el hueco
za = [p[:2] for p in z]; paso = za + za[::-1] + [[p[0] + .2, p[1]] for p in za]; H = G.calor.casas(a); assert H and G.calor.casas("no-existe") is None
gpx = "<gpx><metadata><bounds minlat='1' minlon='1'/></metadata><wpt lat='1' lon='1'></wpt><trk><trkseg>" + "".join(f'<trkpt lat="{p[1]}" lon="{p[0]}"><time>x</time></trkpt>' for p in paso) + "</trkseg></trk></gpx>"
fuera = srv.recorta(gpx.encode(), H).decode(); trozos = [[(float(x), float(y)) for y, x in re.findall(r'lat="([-\d.]+)" lon="([-\d.]+)"', t)] for t in fuera.split("<trkseg>")[1:]]
assert len(trozos) >= 2 and sum(map(len, trozos)) > 30 and min(C.metros(p, za[0]) for t in trozos for p in t) > 300 and "bounds" not in fuera and "<wpt" not in fuera
import xml.dom.minidom; xml.dom.minidom.parseString(fuera); assert srv.recorta(gpx.encode(), [za[0]], 9e6) is None
pre = re.sub(r"<(/?)(?=\w)", r"<\1g:", gpx).replace("<g:gpx>", "<g:gpx xmlns:g='u'>"); otro = srv.recorta(srv.abre_gpx(pre.encode()), H).decode(); xml.dom.minidom.parseString(otro); assert otro.count("<g:trkpt") == fuera.count("<trkpt") and "<g:wpt" not in otro

# una salida nueva que cumple un reto del bot: llega sola al muro, con puntos, medallas y aviso para los demás
u0 = G.avisos("ana22222", None)["u"]; q = next(q for q in e["bot"]["sem"]["l"] if q.get("lugar"))
reloj[0] = T(2027, 1, 14, 15); r = salida("pablo111", "A por el reto", T(2027, 1, 14, 10), vuelta(CASTRO, tuple(q["p"])), flow=81)
G.repasa(); e = G.para("ana22222"); m = e["muro"][0]; assert m["tipo"] == "salida" and m["ride"] == r and m["bot"] and m["med"] and m["p"]["salidas"] == 10, m
q2 = next(x for x in e["bot"]["sem"]["l"] if x["id"] == q["id"]); assert q2["hecho"] == ["pablo111"]
A = G.avisos("ana22222", u0)["l"]; assert any("Pablo ha salido" in x["tit"] for x in A) and not any("ha salido" in x["tit"] for x in G.avisos("pablo111", u0)["l"]), A
n = len(G.avisos("ana22222", 0)["l"]); G.repasa(); G.repasa(); assert len(G.avisos("ana22222", 0)["l"]) == n and len(G.para("ana22222")["muro"]) == len(e["muro"])
# reacciones y comentarios
pide = lambda yo, m, p, d=None: G.pide(m, p.split("/"), {"yo": yo}, d)
s, e = pide("ana22222", "PUT", f"reac/{m['id']}", {"e": "🔥"}); assert s == 200 and e["muro"][0]["reac"] == {"🔥": ["ana22222"]}
assert pide("ana22222", "PUT", f"reac/{m['id']}", {"e": "x"})[1]["muro"][0]["reac"] == {}; pide("ana22222", "PUT", f"reac/{m['id']}", {"e": "👏"})
s, e = pide("ana22222", "PUT", f"coment/{m['id']}", {"tx": " Ya te vale "}); c = e["muro"][0]["com"][0]; assert c["tx"] == "Ya te vale"
assert pide("beto3333", "DELETE", f"coment/{c['c']}")[0] == 403 and pide("beto3333", "PUT", "coment/9999", {"tx": "a"})[0] == 404 and pide("nadie123", "PUT", "muro", {"tx": "a"})[0] == 403 and pide("beto3333", "PUT", "muro", {"tx": " "})[0] == 400
s, e = pide("beto3333", "PUT", "muro", {"tx": "¿Quién sale el sábado?"}); x = e["muro"][0]; assert x["tipo"] == "dice"; assert pide("ana22222", "DELETE", f"muro/{x['id']}")[0] == 403
# piques
P = dict(id="pique-1", para=["ana22222", "beto3333"], tipo="off", meta=20, frase="A que no hay narices", dias=10)
assert pide("pablo111", "PUT", "pique", {**P, "frase": "a 140 km/h"})[1]["error"] == "correr" and pide("pablo111", "PUT", "pique", {**P, "meta": 9000})[0] == 400 and pide("pablo111", "PUT", "pique", {**P, "para": ["pablo111"]})[0] == 400
u0 = G.avisos("ana22222", None)["u"]; assert pide("pablo111", "PUT", "pique", P)[0] == 200 and pide("pablo111", "PUT", "pique", P)[0] == 200; assert [x["tit"] for x in G.avisos("ana22222", u0)["l"]] == ["Pablo te reta"]
pide("beto3333", "PUT", "pique/pique-1", {"e": "raja"}); s, e = pide("ana22222", "PUT", "pique/pique-1", {"e": "acepta"}); assert e["piques"][0]["e"] == {"pablo111": "acepta", "ana22222": "acepta", "beto3333": "raja"}
assert pide("ana22222", "PUT", "pique/pique-1", {"e": "hecho"})[0] == 400
reloj[0] = T(2027, 1, 16, 15); salida("ana22222", "Barro en Mena", T(2027, 1, 16, 9, 30), vuelta(BARA, (-3.2, 43.1), (-3.35, 43.05), (-3.2, 43.12)), off=(1, 2), flow=74); salida("beto3333", "Con Ana", T(2027, 1, 16, 9, 30), vuelta(BARA, (-3.2, 43.1), (-3.35, 43.05), (-3.2, 43.12)), off=(1, 2), flow=69)
G.repasa(); e = G.para("ana22222"); assert e["piques"][0]["e"]["ana22222"] == "hecho" and e["piques"][0]["v"]["ana22222"] >= 20, e["piques"]
x = next(x for x in e["muro"] if x["tipo"] == "salida" and x["by"] == "ana22222"); assert x["con"] == ["beto3333"], x
assert e["finde"]["dias"] == ["2027-01-16", "2027-01-17"] and len(e["finde"]["l"]) >= 4
# correr no suma; de noche tampoco
reloj[0] = T(2027, 1, 17, 19); r1 = salida("dani4444", "Con prisa", T(2027, 1, 17, 10), vuelta(CASTRO, "pena-cabarga"), dentro=60, flow=90); G.repasa(); e = G.para("dani4444"); d = next(g for g in e["gente"] if g["n"] == "Dani"); assert d["tot"]["n"] == 10 and not d["med"], d
# otra vez la misma salida, analizada de nuevo: no se repite nada
n = len(e["muro"]); base.sql("SELECT 1"); G.nueva(json.loads(base.sql("SELECT json FROM docs WHERE id=?", (r,))[0][0]), G.traza(r)); G.repasa(); assert len(G.para("dani4444")["muro"]) == n
# domingo por la noche, y campeón del mes
reloj[0] = T(2027, 1, 17, 20, 30); G.repasa(); e = G.para("pablo111"); m = e["muro"][0]; assert m["tipo"] == "resumen" and m["sal"] == 4 and m["pts"], m
reloj[0] = T(2027, 2, 4, 10); G.repasa(); e = G.para("pablo111"); assert e["camp"][0]["mes"] == "2027-01" and any(m["tipo"] == "campeon" for m in e["muro"]) and all(g["mes"]["n"] == 0 for g in e["gente"]), e["camp"]
# borrar una salida la quita de todas partes, pero las medallas ganadas se quedan
a0 = len(next(g for g in e["gente"] if g["n"] == "Pablo")["med"]); base.sql("DELETE FROM docs WHERE id=?", (r,)); G.quita(r); G.repasa(); e = G.para("pablo111"); assert not any(m.get("ride") == r for m in e["muro"]) and len(next(g for g in e["gente"] if g["n"] == "Pablo")["med"]) == a0
# quitar un oro
v = lambda q: {"id": "rA-ana", "by": "ana22222", "sec": [{"name": "X", "m": [-3, 43], "e": {"flow": 80}}], "bot": {"v": 2, "tramos": [{"n": "X", "med": [[q, "traz", "grupo"]]}]}}
base.guarda("rides", "rB", json.dumps({"id": "rB", "by": "beto3333", "sec": [{"m": [-3, 43], "e": {"flow": 88, "traz": 88}}]})); G.oro(v(1), v(2)); assert G.avisos("ana22222", 0)["l"][-1]["tit"] == "Beto te ha quitado un oro"; base.sql("DELETE FROM docs WHERE id='rB'")
assert C.racha({datetime(2027, 1, 4).date(), datetime(2027, 1, 18).date(), datetime(2027, 1, 25).date()}) == 3 and C.racha({datetime(2027, 1, 4).date(), datetime(2027, 1, 25).date()}) == 1
r2 = [T(2026, 12, 31, 18)]; G2 = grupo.Grupo(srv.Base(":memory:"), lambda: r2[0]); e = G2.para("x")["bot"]; assert e["mes"]["ini"] == T(2027, 1, 1) and e["sem"]["ini"] == T(2026, 12, 28), e
# al empezar la semana o el mes, antes del siguiente repaso, los retos nuevos ya están
for t in (T(2027, 1, 3, 23, 55), T(2027, 1, 31, 23, 55)):
    r4 = [t]; G4 = grupo.Grupo(srv.Base(":memory:"), lambda: r4[0]); G4.repasa(); r4[0] += 600; e = G4.para("x")["bot"]; assert e["sem"]["ini"] <= r4[0] < e["sem"]["fin"] and e["mes"]["ini"] <= r4[0] < e["mes"]["fin"], e
r2[0] = T(2027, 1, 30, 9); G2.repasa(); assert G2.para("x")["bot"]["mes"]["ini"] == T(2027, 1, 1); r2[0] = T(2027, 2, 1, 9); G2.repasa(); assert G2.para("x")["bot"]["mes"]["ini"] == T(2027, 2, 1)
# los retos son sobre todo de trail, y ninguno manda a una pista cerrada
from datetime import date, timedelta
D, us = {p["id"]: p for p in G.lugares}, {}
for k in range(60):
    d = date(2026, 12, 28) + timedelta(7 * k); R = retos.semana(d, G.lugares, us, 2); P = [D[q["lugar"]] for q in R if "lugar" in q]; us.update({p["id"]: k + 1 for p in P})
    assert len({q["n"] for q in R}) == 5 and sum("pista" in p for p in P) == 2 and len(P) == 3 and set(R[0]["vuelta"]["l"]) == {p["id"] for p in P} and R[0]["vuelta"]["km"] <= 205 and all(q["junto"] for q in R) and R[2]["dato"] == "off_km" and not any(p.get("cierre") and (retos.cierra(d) or retos.cierra(d + timedelta(6))) for p in P), (d, R)
for k in range(12):
    d, f = date(2027, k + 1, 1), (date(2027, k + 1, 1) + timedelta(32)).replace(day=1) - timedelta(1); R = retos.mes(d, f, G.lugares, us, 2); P = [D[q["lugar"]] for q in R if "lugar" in q]
    assert len({q["n"] for q in R}) == 10 and sum("pista" in p for p in P) == 4 and len(P) == 5 and R[0]["vuelta"]["km"] <= 295 and sum(bool(q.get("junto")) for q in R) == 9 and not any(p.get("cierre") and (retos.cierra(d) or retos.cierra(f)) for p in P), (d, R)
# al cambiar a los de trail, los que ya estaban puestos se cambian una vez si nadie ha cumplido ninguno
G3 = grupo.Grupo(srv.Base(":memory:"), lambda: T(2027, 1, 1, 12)); G3.repasa(); G3.meta("retos", 1, 1); G3.base.sql("UPDATE botretos SET json=replace(json, '\"n\": \"', '\"n\": \"viejo ')"); G3.base.sql("INSERT INTO logros VALUES('a', 'bot:m2027-01-3', 1, 0, NULL)")
G3.repasa(); e = G3.para("x")["bot"]; assert not any("viejo" in q["n"] for q in e["sem"]["l"]) and all("viejo" in q["n"] for q in e["mes"]["l"]) and len(e["sem"]["l"]) == 5  and e["sem"]["vuelta"]["n"] == 5 and "cielo" not in e["sem"], e
# casi todo sale de una vez: una salida por los sitios de la semana, y otra por los del mes, los cumplen todos menos el que es de ir sumando
def de_una(k, lunes):
    global G, base
    viejo, base2 = (G, base), srv.Base(":memory:"); r5 = [lunes + 30 * 3600]; G = grupo.Grupo(base2, lambda: r5[0]); base = base2; base.sql("INSERT INTO moteros VALUES('solo1111', 'Solo', 1)"); e = G.para("solo1111")["bot"][k]
    P = [tuple(p["p"]) for p in e["vuelta"]["l"]]; r5[0] += 12 * 3600
    salida("solo1111", "De una", lunes + 32 * 3600, [CASTRO, *P, CASTRO], off=range(1, len(P) + (k == "mes")), flow=84, v=11, alto=1750); G.repasa(); e = G.para("solo1111")["bot"][k]; G, base = viejo
    return [q["n"] for q in e["l"] if not q["hecho"]]
for t in (T(2027, 1, 4), T(2027, 2, 1), T(2027, 5, 31), T(2027, 11, 1)):
    assert not de_una("sem", t), (t, de_una("sem", t)); assert set(de_una("mes", t)) <= {"Mes de barro", "Todos al monte", "A pintar el mapa"}, (t, de_una("mes", t))
# el tiempo: con una previsión de mentira, la semana va donde hace bueno, y si el fin de semana sale malo sigue otra más
import tiempo
def met(agua, viento=10, c=12, t0=None):
    def pide(lon, lat):
        L, a = [], t0()
        for h in range(-3, 228):
            x = a - a % 3600 + h * 3600; d = datetime.fromtimestamp(x); mm = agua(lon, lat, d)
            if h > 55 and d.astimezone().astimezone(__import__("datetime").timezone.utc).hour % 6: continue
            L.append({"time": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(x)), "data": {"instant": {"details": {"air_temperature": c, "wind_speed": viento / 3.6}}, ("next_1_hours" if h <= 55 else "next_6_hours"): {"summary": {"symbol_code": "rain" if mm else "clearsky_day"}, "details": {"precipitation_amount": mm * (1 if h <= 55 else 6)}}}})
        return {"geometry": {"coordinates": [lon, lat, 300]}, "properties": {"timeseries": L}}
    return pide
def con(agua, t, **k):
    r6 = [t]; return r6, grupo.Grupo(srv.Base(":memory:"), lambda: r6[0], met(agua, t0=lambda: r6[0], **k))
r6, G6 = con(lambda x, y, d: 2 if y > 43.3 else 0, T(2027, 5, 3, 0, 10)); e = G6.para("x")["bot"]["sem"]; assert all(p["p"][1] < 43.31 for p in e["vuelta"]["l"]) and e["cielo"]["agua"] == 0, e
r6, G6 = con(lambda x, y, d: 0 if d.day == 6 else 1, T(2027, 5, 3, 0, 10)); e = G6.para("x")["bot"]["sem"]; assert e["cielo"]["d"] == "2027-05-06" and e["cielo"]["agua"] == 0, e["cielo"]
r6, G6 = con(lambda x, y, d: 1, T(2027, 5, 3, 0, 10)); a = G6.para("x")["bot"]["sem"]; assert a["cielo"]["malo"] and a["cielo"]["agua"] == 10 and a["vuelta"]["km"] < 145, a
for k in range(1, 21):      # malo cada día: la misma semana sigue dos más, y a la tercera se cambia
    r6[0] = T(2027, 5, 3 + k, 0, 10); G6.cielo.probado = 0; G6.tic(); e = G6.para("x")["bot"]["sem"]; assert [q["id"] for q in e["l"]] == [q["id"] for q in a["l"]] and e["ini"] == a["ini"] and e["ini"] <= r6[0] < e["fin"] and bool(e.get("sigue")) == (k > 6), (k, e)
r6[0] = T(2027, 5, 24, 0, 10); G6.cielo.probado = 0; G6.tic(); e = G6.para("x")["bot"]["sem"]; assert e["ini"] == T(2027, 5, 24) and not e.get("sigue"); assert sum("otra semana" in x["tit"] for x in [dict(zip(("tit",), z)) for z in G6.base.sql("SELECT tit FROM avisos")]) == 2
r6, G6 = con(lambda x, y, d: 1 if d.weekday() != 6 else 0, T(2027, 5, 3, 0, 10))      # con un domingo bueno no se alarga
for k in range(9): r6[0] = T(2027, 5, 3 + k, 9); G6.cielo.probado = 0; G6.tic()
assert G6.para("x")["bot"]["sem"]["ini"] == T(2027, 5, 10)
def sinred(*a): raise OSError("sin red")
G6 = grupo.Grupo(srv.Base(":memory:"), lambda: T(2027, 5, 3, 9), sinred); G6.tic(); e = G6.para("x")["bot"]["sem"]; assert len(e["l"]) == 5 and "cielo" not in e, e
# lo legal: un sitio se mira todos los días, una semana alargada no se mete en un cierre y a un sitio cerrado no se reta
cer, oes = next(p for p in G.lugares if p.get("cierre") == 1 and not p.get("meses")), {"cierre": 2}
assert retos.abierto(cer, date(2027, 1, 4), date(2027, 1, 14)) and not retos.abierto(cer, date(2027, 1, 4), date(2027, 1, 15)) and not retos.abierto(cer, date(2027, 1, 10), date(2027, 5, 10)) and not retos.abierto(oes, date(2027, 7, 20), date(2027, 11, 1)) and retos.abierto(cer, date(2027, 5, 1), date(2027, 12, 31))
r6, G6 = con(lambda x, y, d: 1, T(2027, 1, 4, 0, 10)); G6.para("x")
for k in range(1, 9):
    r6[0] = T(2027, 1, 4 + k, 0, 10); G6.cielo.probado = 0; G6.tic()
e = G6.para("x")["bot"]["sem"]; assert e["ini"] == T(2027, 1, 11) and not e.get("sigue") and not any(D[q["lugar"]].get("cierre") for q in e["l"] if q.get("lugar")), e
def reta(t, dias):
    G7 = grupo.Grupo(srv.Base(":memory:"), lambda: t); G7.base.sql("INSERT INTO moteros VALUES('uno11111', 'Uno', 1)"); G7.base.sql("INSERT INTO moteros VALUES('dos22222', 'Dos', 1)"); G7.repasa()
    x = G7.reta("uno11111", {"id": "pique-7", "para": ["dos22222"], "tipo": "lugar", "lugar": cer["id"], "dias": dias}); return x, G7.base.sql("SELECT fin FROM piques")
assert reta(T(2027, 2, 10, 12), 10)[0] == (400, {"error": "lugar"}) and reta(T(2027, 1, 10, 12), 14) == (None, [(T(2027, 1, 15),)]) and reta(T(2027, 6, 1, 12), 14) == (None, [(T(2027, 6, 15),)])
# si MET frena a mitad (429), se sigue luego por donde iba, sin volver a pedir lo que ya se tiene
pedidas, cupo, bien = [], [9], met(lambda x, y, d: 0, t0=lambda: T(2027, 5, 3, 9))
def frena(lon, lat):
    if not cupo[0]: raise type("E", (OSError,), {"code": 429})()
    cupo[0] -= 1; pedidas.append((lon, lat)); return bien(lon, lat)
r6, d6 = [T(2027, 5, 3, 9)], {}
c6 = tiempo.Tiempo(lambda k, de=None, v=None: d6.update({k: v}) if v is not None else d6.get(k, de), G.lugares, lambda: r6[0], frena)
c6.mira(); assert len(pedidas) == 9 and "t" not in c6.c
cupo[0] = 99; r6[0] += 600; c6.mira(); assert len(pedidas) == len(set(pedidas)) == len(c6.celdas) == len(c6.c["c"]) and "cielo" in d6, len(pedidas)
assert tiempo.malo([0, 10, -2, 1, 0]) and tiempo.malo([0, 55, 9, 12, 0]) and tiempo.malo([1, 9, 0, 4, 1]) and not tiempo.malo([2, 30, 5, 9, 0])
t = time.time(); G.repasa(); print("repaso", round(time.time() - t, 2), "s; respuesta", len(json.dumps(G.para("pablo111"))) // 1024, "KB\ntodo bien")
