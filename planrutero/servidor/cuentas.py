"""Las cuentas del grupo: qué tiene cada salida, cuánto puntúa y qué medallas y retos cumple. No toca la base ni la red.

Normas que mandan sobre todo lo demás:
- Nada premia la velocidad. El tiempo en un tramo tiene su clasificación (tramos.py), pero no da puntos ni medallas de estas.
- El off solo cuenta donde consta que se puede ir en moto (lo decide bot/analisis.js, código «o» del recorrido).
- Una salida con menos del 80 % dentro del límite genérico no suma kilómetros, medallas ni retos.
- Como mucho 400 km y 8 horas al día, y nada entre las 0:00 y las 6:00.
- En más de 150 km hay que parar 15 minutos cada 2 horas para las medallas de distancia.
"""
import bisect, math, time
from datetime import date, timedelta

DIA_KM, DIA_H = 400, 8
NOVATO = 5          # en las primeras salidas todo es nuevo: las medallas de estrenar mapa y de juntar muchas en un día empiezan después
CCAA = {p: c for c, ps in {"AN": "AL CA CO GR H J MA SE", "AR": "HU TE Z", "AS": "O", "IB": "PM", "CN": "GC TF", "CB": "S", "CL": "AV BU LE P SA SG SO VA ZA", "CM": "AB CR CU GU TO", "CT": "B GI L T",
                           "EX": "BA CC", "GA": "C LU OU PO", "MD": "M", "MC": "MU", "NC": "NA", "PV": "BI SS VI", "RI": "LO", "VC": "A CS V"}.items() for p in ps.split()}


def metros(a, b):
    return math.hypot((a[0] - b[0]) * math.cos(math.radians((a[1] + b[1]) / 2)), a[1] - b[1]) * 111195


def lunes(d):
    return d - timedelta(d.weekday())


def tesela(p):
    n = 1 << 14
    return int((p[0] + 180) / 360 * n) * n + int((1 - math.asinh(math.tan(math.radians(p[1]))) / math.pi) / 2 * n)


class Sitios:
    """Puntos por casillas, para saber deprisa si el recorrido pasa por alguno."""
    def __init__(self, puntos, radio):
        self.r, self.g = radio, {}
        for id_, x, y in puntos:
            for i in (-1, 0, 1):
                for j in (-1, 0, 1):
                    self.g.setdefault((int(x // .01) + i, int(y // .01) + j), []).append((id_, x, y))

    def en(self, p):
        return [q[0] for q in self.g.get((int(p[0] // .01), int(p[1] // .01)), ()) if metros(p, q[1:]) <= self.r]


class Provincias:
    def __init__(self, d):
        self.p = [(k, min(p[0] for p in r), min(p[1] for p in r), max(p[0] for p in r), max(p[1] for p in r), r) for k, v in d.items() for r in v]

    def en(self, p):
        x, y = p
        for k, a, b, c, d, r in self.p:
            if a <= x <= c and b <= y <= d:
                s, (u, v) = False, r[-1]
                for q, w in r:
                    if (w > y) != (v > y) and x < (u - q) * (y - w) / (v - w) + q:
                        s = not s
                    u, v = q, w
                if s:
                    return k
        return ""


def sol(t, p):
    """Horas en que sale y se pone el sol ese día en ese punto. Con un par de minutos de error sobra."""
    r, dias = math.radians, int(t / 86400 - 10957.5 + .5 + p[0] / 360)
    m = dias - p[0] / 360
    M = (357.5291 + .98560028 * m) % 360
    C = 1.9148 * math.sin(r(M)) + .02 * math.sin(r(2 * M))
    L = (M + C + 282.9372) % 360
    medio = m + .0053 * math.sin(r(M)) - .0069 * math.sin(r(2 * L))
    dec = math.asin(math.sin(r(L)) * math.sin(r(23.44)))
    c = (math.sin(r(-.833)) - math.sin(r(p[1])) * math.sin(dec)) / (math.cos(r(p[1])) * math.cos(dec))
    w = math.degrees(math.acos(max(-1, min(1, c)))) / 360
    return [(medio + s * w + 10957.5) * 86400 for s in (-1, 1)]


def celda(p, i=0, j=0):
    return (int(math.floor(p[1] * 1000)) + j) * 1000000 + int(math.floor(p[0] * 730)) + i


def subidas(E, ok=None):
    """(metros de subida, metros de bajada, mayor subida seguida). ok: solo en esos puntos."""
    up = down = mejor = 0
    b = t = E[0]
    base = alto = E[0]
    for k, v in enumerate(E):
        si = ok is None or ok[k]
        if v > b + 12:
            up += (v - b) if si else 0
            b = v
        elif v < b:
            b = v
        if v < t - 12:
            down += (t - v) if si else 0
            t = v
        elif v > t:
            t = v
        if not si:
            base = alto = v
        elif v > alto:
            alto = v
            mejor = max(mejor, alto - base)
        elif v < alto - 30 or v < base:
            base = alto = v
    return up, down, mejor


def rasgos(d, z, mundo, antes=None):
    """Lo que hace falta saber de una salida. d: el documento del bot; z: el recorrido cada 50 m [lon, lat, hora, tipo, altitud?]; antes: celda -> hora de la primera vez."""
    b, ts = d.get("bot") or {}, d["ts"]
    x = b.get("x") or {}
    fin = b.get("fin") or ts
    r = {"id": d["id"], "by": d["by"], "n": d.get("name") or "Salida", "ts": ts, "fin": fin, "km": round(d["km"], 1), "flow": d.get("flow"), "suave": b.get("suave"), "traz": b.get("traz"), "reg": b.get("reg"), "curvas": b.get("curvas") or 0,
         "dentro": b.get("dentro"), "top": b.get("top"), "up": b.get("up"), "puertos": b.get("puertos") or [], "app": b.get("app") or "", "asf": b.get("asf"), "off": b.get("off") or 0, "offno": b.get("offno") or 0, "h": b.get("h") or 0, "x": x,
         "lados": abs(b["l"] - b["r"]) if b.get("l") is not None and b.get("r") is not None else None,
         "tramos": [{"n": s["name"], "m": s["m"], "flow": s["flow"], "prev": t.get("prev"), "oro": sum(1 for m in t.get("med") or [] if m[0] == 1 and m[1] in ("flow", "traz") and m[2] == "grupo")} for s, t in zip(d.get("sec") or [], b.get("tramos") or [{}] * 99)],
         "descansa": d["km"] <= 150, "dia": 1, "cuad": [], "offcuad": [], "prov": {}, "offprov": {}, "lug": [], "paradas": []}
    if not z or len(z) < 2:
        return r
    n = len(z)
    de_dia = [time.localtime(p[2]).tm_hour >= 6 for p in z]
    off = [p[3] == "o" and c for p, c in zip(z, de_dia)]
    r["dia"] = round(sum(de_dia) / n, 3)
    r["off"] = round(r["off"] * (sum(off) / max(1, sum(p[3] == "o" for p in z))), 1)
    r["asf"] = round(sum(p[3] == "a" and c for p, c in zip(z, de_dia)) * .05, 1)
    r["ini"], r["meta"] = z[0][:2], z[-1][:2]
    P = r["paradas"] = [[z[i - 1][2], z[i][2] - z[i - 1][2]] for i in range(1, n) if z[i][2] - z[i - 1][2] >= 600 and metros(z[i - 1], z[i]) < 400]
    r["h"] = round((fin - ts - sum(z[i][2] - z[i - 1][2] for i in range(1, n) if z[i][2] - z[i - 1][2] >= 120)) / 3600, 2)
    ultimo, largo = z[0][2], 0
    for t, dt in P:
        if dt >= 900:
            largo, ultimo = max(largo, t - ultimo), t + dt
    r["descansa"] = d["km"] <= 150 or max(largo, z[-1][2] - ultimo) <= 7800      # 2 horas, con 10 minutos de margen para encontrar sitio
    r["comida"] = 0
    for t, dt in P:
        q = time.localtime(t)
        m = q.tm_hour * 60 + q.tm_min
        if min(m + dt / 60, 990) - max(m, 810) >= 60:
            r["comida"] = 1
    lejos = [metros(p, z[0]) > 300 and metros(p, z[-1]) > 300 for p in z]
    vale = [p[3] not in "xn" for p in z]      # lo que se haga por un camino prohibido, cerrado o sin permiso confirmado no cuenta para los retos
    r["cuad"] = sorted({tesela(p) for p, c, v in zip(z, lejos, vale) if c and v})
    r["offcuad"] = sorted({tesela(p) for p, c, o in zip(z, lejos, off) if c and o})
    for i in range(0, n, 10):
        k = mundo["prov"].en(z[i][:2])
        if k:
            r["prov"][k] = round(r["prov"].get(k, 0) + .5, 1)
            if off[i]:
                r["offprov"][k] = round(r["offprov"].get(k, 0) + .5, 1)
    r["lug"] = sorted({q for p in z if p[3] not in "xn" for q in mundo["lug"].en(p)})      # por un camino prohibido, cerrado o sin permiso confirmado no vale
    r["mir"] = sorted({q for p in z if p[3] in "ao" for q in mundo["mir"].en(p)})
    r["offmir"] = sorted({q for p in z if p[3] == "o" for q in mundo["mir"].en(p)})
    r["pueblos"] = sorted({q for p in z for q in mundo["pueblos"].en(p)})
    D = [metros(p, z[0]) for p in z]
    r["radio"] = round(max(D) / 1000, 1)
    r["rumbo"] = {"N": 0, "S": 0, "E": 0, "O": 0}
    for p, m in zip(z, D):
        a, c = (p[0] - z[0][0]) * math.cos(math.radians(z[0][1])), p[1] - z[0][1]
        k = ("E" if a > 0 else "O") if abs(a) > abs(c) else ("N" if c > 0 else "S")
        r["rumbo"][k] = max(r["rumbo"][k], round(m / 1000, 1))
    r["cruza"] = [k for k, i, v in (("lon 0", 0, 0), ("lat 40", 1, 40), ("lat 43", 1, 43)) if min(p[i] for p in z) < v < max(p[i] for p in z)]
    vistas, rep, nuevos, offn = {}, 0, 0, 0
    antes = antes or {}
    for i, p in enumerate(z):
        c = celda(p)
        ya = vistas.get(c)
        if ya is not None and i - ya > 20:
            rep += 1
        elif not any(antes.get(celda(p, u, v), 9e99) < ts for u in (-1, 0, 1) for v in (-1, 0, 1)):
            nuevos += vale[i]
            offn += off[i]
        vistas.setdefault(c, i)
    r["nuevo"], r["offnuevo"] = round(nuevos * .05, 1), round(offn * .05, 1)
    vuelve = metros(z[0], z[-1]) < 500 and d["km"] > 10
    r["circular"], r["idavuelta"] = int(vuelve and rep / n <= .2), int(vuelve and rep / n >= .4)
    seg = mejor = enl = 0
    for i, p in enumerate(z):
        seg = seg + 1 if off[i] else 0
        mejor = max(mejor, seg)
    tipo = ""
    for i in range(3, n):       # tres puntos seguidos, 150 m, para que un cruce mal casado no cuente
        t = z[i][3]
        if t in "ao" and all(q[3] == t for q in z[i - 2:i]) and t != tipo:
            enl += t == "o" and tipo == "a"
            tipo = t
    r["offseg"], r["enlaces"] = round(mejor * .05, 1), enl
    if all(len(p) > 4 for p in z):
        E = [p[4] for p in z]
        r["rango"], r["bajo"], r["seguida"] = max(E) - min(E), min(E), subidas(E)[2]
        r["topok"] = max((e for e, v in zip(E, vale) if v), default=0)
        if any(off):
            r["offup"], r["offdown"], r["offseguida"] = subidas(E, off)
            r["offalt"] = max(e for e, o in zip(E, off) if o)
        arriba, c = False, 0
        for e in E:
            if e > 1500 and not arriba:
                arriba, c = True, c + 1
            elif e < 1400:
                arriba = False
        r["cotas"] = c
    medio = z[n // 2]
    sale, pone = sol(ts, medio)
    r["sol"] = [k for k, h in (("sale", sale), ("se pone", pone)) if ts <= h <= fin]
    r["noche"] = round(sum(pone <= p[2] <= pone + 5400 for p in z) * .05, 1)
    r["luna"] = int(pone - 1800 <= fin <= pone + 5400 and abs((fin - 947182440) / 86400 % 29.530588 - 14.765) < 1)
    return r


def juntos(z, y):
    """Kilómetros en que dos salidas van a menos de 300 m a la misma hora: (todos, por off)."""
    T, km, off = [p[2] for p in y], 0, 0
    for p in z[::4]:
        i = bisect.bisect(T, p[2])
        if 0 < i < len(y) and metros(p, y[i]) < 300 and (T[i] - T[i - 1] < 120 or metros(y[i - 1], y[i]) < 300):
            km += .2
            off += .2 * (p[3] == "o")
    return round(km, 1), round(off, 1)


# ---------- preparar las salidas de una persona ----------
def prepara(rs, con, fino=80):
    """Ordena, aplica los topes del día y deja a mano lo que se repite. con: salida -> {persona: (km, off)}."""
    por_dia, vistos, offvistos, o = {}, set(), set(), []
    for r in sorted(rs, key=lambda r: r["ts"]):
        r = dict(r)
        t = time.localtime(r["ts"])
        r["d"], r["hora"] = date(t.tm_year, t.tm_mon, t.tm_mday), t.tm_hour + t.tm_min / 60
        r["vale"] = r["dentro"] is None or r["dentro"] >= fino
        k, h = por_dia.get(r["d"], (0, 0))
        r["f"] = r["dia"] * max(0, min(1, (DIA_KM - k) / max(r["km"], .1), (DIA_H - h) / max(r["h"], .01))) if r["vale"] else 0
        por_dia[r["d"]] = (k + r["km"], h + r["h"])
        r["kmv"], r["offv"], r["asfv"] = r["km"] * r["f"], r["off"] * min(1, r["f"] / max(r["dia"], .01)), (r["asf"] or 0) * min(1, r["f"] / max(r["dia"], .01))
        r["dist"], r["i"] = 1 if r["descansa"] else 0, len(o)
        c = set(r["cuad"]) - vistos
        r["cuadn"] = len(c) if r["vale"] else 0
        if r["vale"]:
            vistos |= c
        r["con"] = {q: v for q, v in con.get(r["id"], {}).items() if v[0] >= 5}
        o.append(r)
    return o


def puntos(rs):
    """Puntos de cada salida, con su porqué. El off vale cinco veces lo que el asfalto."""
    dias, o = set(), []
    for r in rs:
        p = {"salidas": 0, "km": 0, "off": 0, "flow": 0, "dif": 0}
        if r["km"] >= 10 and r["d"] not in dias:
            p["salidas"] = 10
            dias.add(r["d"])
        if r["vale"] and r["f"]:
            x = r["x"]
            p["km"] = r["asfv"] / 5 if r["asf"] is not None else (r["kmv"]) / 5
            p["off"] = r["offv"]
            p["flow"] = max(0, min(25, ((r["flow"] or 0) - 50) * .5)) * min(1, r["km"] / 30)
            p["dif"] = min(15, 3 * len(r["puertos"])) + min(15, (r["up"] or 0) / 200) + min(10, r["curvas"] / 25)
        o.append({k: round(v) for k, v in p.items()})
    return o


NIVELES = [(0, "Rodaje"), (100, "Dominguero"), (300, "Rutero"), (700, "Pistero"), (1500, "Trotamontes"), (3000, "Devorapuertos"), (6000, "Lobo de monte"), (12000, "Leyenda")]


def nivel(p):
    i = max(i for i, (m, _) in enumerate(NIVELES) if p >= m)
    return {"i": i, "n": NIVELES[i][1], "de": NIVELES[i][0], "a": NIVELES[i + 1][0] if i + 1 < len(NIVELES) else None}


def racha(semanas, hoy=None):
    """Semanas seguidas con salida hasta la última. Una parada al mes no la rompe; la semana en curso, tampoco."""
    if not semanas:
        return 0
    n, falta, s, fin = 0, set(), min(semanas), max(max(semanas), lunes(hoy) - timedelta(7) if hoy else date.min)
    while s <= fin:
        if s in semanas:
            n += 1
        elif (s.year, s.month) in falta:
            n = 0
        else:
            falta.add((s.year, s.month))
        s += timedelta(7)
    return n


# ---------- reglas de medallas y retos ----------
def medio_off(r):
    return r["off"] > r["km"] / 2


def pct(a, b):
    return 100 * a / b if b else 0


def grupo_flow(r):
    return min([r["flow"] or 0] + [r["flows"].get(q, 0) for q in r["con"]]) if len(r["con"]) >= 2 else 0


SUMA = {
    "km": lambda r: r["kmv"] * r["dist"], "road_km": lambda r: r["asfv"] * r["dist"], "off_km": lambda r: r["offv"] * r["dist"], "salidas": lambda r: 1, "curvas": lambda r: r["curvas"], "road_curvas": lambda r: r["x"].get("ca", 0),
    "off_curvas": lambda r: r["x"].get("co", 0), "horquillas": lambda r: r["x"].get("horq", 0), "eses": lambda r: r["x"].get("eses", 0), "puertos": lambda r: len(r["puertos"]), "subida": lambda r: r["up"] or 0,
    "off_subida": lambda r: r.get("offup", 0), "off_bajada": lambda r: r.get("offdown", 0), "off_salidas": lambda r: medio_off(r), "off_nuevo": lambda r: r.get("offnuevo", 0), "km_nuevos": lambda r: r.get("nuevo", 0),
    "enlaces": lambda r: r.get("enlaces", 0), "circular": lambda r: r.get("circular", 0), "ida_vuelta": lambda r: r.get("idavuelta", 0), "cuadros_nuevos": lambda r: r["cuadn"], "mixta": lambda r: (r["asf"] or 0) >= 30 and r["off"] >= 30,
    "limite_salidas": lambda r: r["dentro"] is not None and r["dentro"] >= 95 and r["km"] >= 10, "lados": lambda r: r["lados"] is not None and r["lados"] <= 3, "comida": lambda r: r.get("comida", 0), "paradas": lambda r: len(r["paradas"]),
    "parada_larga": lambda r: any(p[1] >= 2700 for p in r["paradas"]), "paradas_buenas": lambda r: r["km"] > 150 and r["descansa"], "noche_km": lambda r: r.get("noche", 0), "luna": lambda r: r.get("luna", 0),
    "tramo_mejoras": lambda r: sum(t["prev"] is not None and t["flow"] > t["prev"] for t in r["tramos"]), "tramo_oros": lambda r: sum(t["oro"] for t in r["tramos"]),
    "tramo_podio": lambda r: r.get("tpo", 0), "tramo_reconquista": lambda r: r.get("tre", 0), "tramo_primero": lambda r: r.get("tpr", 0),
    "grupo_salidas": lambda r: bool(r["con"]), "grupo_km": lambda r: max([v[0] for v in r["con"].values()] or [0]),
}
MEJOR = {
    "flow": lambda r: r["flow"], "suave": lambda r: r["suave"], "traz": lambda r: r["traz"], "reg": lambda r: r["reg"], "nota_min": lambda r: min(r["suave"] or 0, r["traz"] or 0, r["reg"] or 0), "road_flow": lambda r: r["x"].get("fa"),
    "off_flow": lambda r: r["x"].get("fo"), "off_seguido": lambda r: r.get("offseg"), "off_pct": lambda r: pct(r["off"], r["km"]), "off_alt": lambda r: r.get("offalt"), "alt_max": lambda r: r.get("topok", r["top"]), "alt_rango": lambda r: r.get("rango"),
    "subida_seguida": lambda r: r.get("seguida"), "off_subida_seguida": lambda r: r.get("offseguida"), "cotas": lambda r: r.get("cotas"), "sin_frenazo": lambda r: r["x"].get("sf"), "off_sin_frenazo": lambda r: r["x"].get("sfo"),
    "curvas_seguidas": lambda r: r["x"].get("seg"), "curvas_limpias": lambda r: r["x"].get("lim"), "off_limpias": lambda r: r["x"].get("limo"), "curvas_km": lambda r: r["x"].get("ca", 0) / r["asf"] if (r["asf"] or 0) >= 30 else 0,
    "radio": lambda r: r.get("radio"), "pct_nuevo": lambda r: pct(r.get("nuevo", 0), r["km"]) if r["km"] >= 50 else 0, "tramo_flow": lambda r: max([t["flow"] for t in r["tramos"]] or [0]), "grupo_gente": lambda r: len(r["con"]) + 1 if r["con"] else 0,
    "grupo_flow": grupo_flow, "dentro": lambda r: r["dentro"],
}
VARIOS = {
    "dias": lambda r: [r["d"]], "meses_dist": lambda r: [r["d"].month], "estaciones": lambda r: [r["d"].month % 12 // 3], "semanas_ano": lambda r: [lunes(r["d"])], "dias_semana": lambda r: [r["d"].weekday()], "puertos_dist": lambda r: r["puertos"],
    "cuadros": lambda r: r["cuad"], "off_cuadros": lambda r: r["offcuad"], "tramos_dist": lambda r: [t["k"] for t in r["tramos"]], "tramos_finos": lambda r: [t["k"] for t in r["tramos"] if t["flow"] >= 80], "grupo_dist": lambda r: r["con"],
    "apps": lambda r: [r["app"]] if r["app"] else [], "alt_dias": lambda r: [r["d"]] if (r["top"] or 0) >= 1500 else [], "off_dias": lambda r: [r["d"]] if r["off"] >= 10 else [], "miradores": lambda r: r.get("mir", []),
    "tramos_seda": lambda r: r.get("tse", []), "tramos_seda_off": lambda r: r.get("tof", []), "tramos_seda_cuesta": lambda r: r.get("tcu", []),
    "off_miradores": lambda r: r.get("offmir", []), "pueblos": lambda r: r.get("pueblos", []),
}
PLAZO = {"salida": lambda r: r["id"], "dia": lambda r: r["d"], "semana": lambda r: lunes(r["d"]), "mes": lambda r: (r["d"].year, r["d"].month), "ano": lambda r: r["d"].year, "total": lambda r: 0}


def fecha(q, r, primera):
    """¿Cae la salida en ese día? 19/3, 1-7/9, 2.º domingo/8, 13 o aniversario."""
    d = r["d"]
    if q == "aniversario":
        return (d.month, d.day) == (primera.month, primera.day) and d.year > primera.year
    if isinstance(q, int):
        return d.day == q
    a, m = q.split("/")
    if d.month != int(m):
        return False
    if "domingo" in a:
        return d.weekday() == 6 and (d.day - 1) // 7 + 1 == int(a[0])
    x = a.split("-")
    return int(x[0]) <= d.day <= int(x[-1])


COND = {
    "mes": lambda v, r: r["d"].month in v, "dow": lambda v, r: r["d"].isoweekday() in v, "desde": lambda v, r: r["hora"] >= v, "antes": lambda v, r: r["hora"] < v, "km_min": lambda v, r: r["km"] >= v, "km_max": lambda v, r: r["km"] <= v,
    "flow_min": lambda v, r: (r["flow"] or 0) >= v, "curvas_min": lambda v, r: r["curvas"] >= v, "off_min": lambda v, r: r["off"] >= v, "road_min": lambda v, r: (r["asf"] or 0) >= v, "alt_min": lambda v, r: (r["top"] or 0) >= v,
    "alt_max": lambda v, r: r.get("bajo") is not None and r["bajo"] <= v, "reg_min": lambda v, r: (r["reg"] or 0) >= v, "grupo": lambda v, r: len(r["con"]) >= v,
}
LIBRES = {"prov", "ccaa", "rumbo", "punto", "lugar", "lista", "valor", "igual", "linea", "sol", "lado", "dia", "sitio"}       # las mira cada dato


def cumple(si, r, primera):
    return all(COND[k](v, r) for k, v in si.items() if k in COND) and ("dia" not in si or fecha(si["dia"], r, primera))


def periodo(rs, val, plazo, tipo):
    """Va dando (salida, valor) con lo que lleva sumado en su periodo."""
    ac = {}
    for r in rs:
        k, v = plazo(r), val(r)
        if tipo == "varios":
            s = ac.setdefault(k, set())
            s.update(v)
            yield r, len(s)
        elif tipo == "suma":
            ac[k] = ac.get(k, 0) + (v or 0)
            yield r, ac[k]
        else:
            yield r, v or 0


def viajes(rs):
    """Días seguidos con salida, cada una a menos de 5 km de donde acabó la anterior."""
    o, v = [], []
    for r in rs:
        if not r.get("ini"):
            continue
        sigue = v and (r["d"] - v[-1]["d"]).days <= 1 and metros(v[-1]["meta"], r["ini"]) < 5000
        fuera = v and metros(v[0]["ini"], r["ini"]) > 20000       # dormir en casa no es un viaje
        if sigue and (fuera or r["d"] == v[-1]["d"]):
            v.append(r)
        else:
            v = [r]
            o.append(v)
    return [v for v in o if len({r["d"] for r in v}) > 1]


ESPECIAL = {}


def especial(n):
    def f(g):
        ESPECIAL[n] = g
        return g
    return f


@especial("lugar")
@especial("extremo")
def _(R, rs, P):
    n = 0
    for r in rs:
        n += R["si"].get("sitio", "m:" + R.get("id", "")) in r["lug"]
        yield r, n


@especial("lugar_dist")
def _(R, rs, P):
    L, s = R["si"]["lista"], set()
    L = {"m:" + x for x in (P["listas"][L] if isinstance(L, str) else L)}
    for r in rs:
        s |= L & set(r["lug"])
        yield r, len(s)


def provs(R, P):
    q = R["si"].get("prov")
    return set(q) if q else {p for p, c in CCAA.items() if c in R["si"]["ccaa"]} if "ccaa" in R["si"] else None


@especial("prov_km")
def _(R, rs, P):
    q, n = provs(R, P) or {P["casa"]}, 0
    for r in rs:
        n += sum(v for k, v in r["prov"].items() if k in q) * min(1, r["f"]) * r["dist"]
        yield r, n


def _prov(R, rs, P, campo="prov", a=lambda k: k):
    ac, q = {}, provs(R, P)
    for r in rs:
        s = ac.setdefault(PLAZO[R["ambito"]](r), {})
        for k, v in r[campo].items():
            if q is None or k in q:
                s[a(k)] = s.get(a(k), 0) + v
        yield r, sum(v >= 10 for v in s.values())


ESPECIAL["provincias"] = _prov
ESPECIAL["off_prov"] = lambda R, rs, P: _prov(R, rs, P, "offprov")
ESPECIAL["comunidades"] = lambda R, rs, P: _prov(R, rs, P, a=lambda k: CCAA.get(k, k))
ESPECIAL["rumbo"] = lambda R, rs, P: ((r, r.get("rumbo", {}).get(R["si"]["rumbo"], 0)) for r in rs)
ESPECIAL["latitud"] = lambda R, rs, P: periodo(rs, lambda r: R["si"]["linea"] in r.get("cruza", ()), PLAZO["total"], "suma")
ESPECIAL["hora_sol"] = lambda R, rs, P: periodo(rs, lambda r: R["si"]["sol"] in r.get("sol", ()), PLAZO["total"], "suma")


@especial("cifra")
def _(R, rs, P):
    si, ant = R["si"], None
    for r in rs:
        k = round(r["km"])
        if si.get("valor") == "capicúa":
            v = 100 < k < 1000 and str(k) == str(k)[::-1]
        elif "igual" in si:
            v, ant = r["flow"] is not None and r["flow"] == ant, r["flow"]
        elif "grupo" in si:
            v = any(r["flows"].get(q) == r["flow"] for q in r["con"])
        else:
            q = si["valor"][0]
            v = r["flow"] == 77 if q == 77 else 100 in (r["suave"], r["traz"], r["reg"]) if q == 100 else abs(r["km"] - q) <= (.5 if q == 200 else .05)
        yield r, int(bool(v))


@especial("semanas_racha")
def _(R, rs, P):
    s = set()
    for r in rs:
        s.add(lunes(r["d"]))
        yield r, racha(s)


@especial("off_racha")
def _(R, rs, P):
    s, km = set(), {}
    for r in rs:
        k = lunes(r["d"])
        km[k] = km.get(k, 0) + r["offv"]
        if km[k] >= 10:
            s.add(k)
        yield r, racha(s)


@especial("meses_racha")
def _(R, rs, P):
    m, ult, n, off = R["si"].get("off_min", 0), None, 0, {}
    for r in rs:
        k = r["d"].year * 12 + r["d"].month
        off[k] = off.get(k, 0) + r["offv"]
        if off[k] >= m and k != ult:
            n, ult = n + 1 if ult == k - 1 else 1, k
        yield r, n


def _seguidas(ok):
    def f(R, rs, P):
        n, ant = 0, None
        for r in rs:
            if r["km"] < 10:
                continue
            n = n + 1 if ok(R, r, ant) else 0
            ant = r
            yield r, n
    return f


ESPECIAL["racha_flow"] = _seguidas(lambda R, r, a: (r["flow"] or 0) >= R["si"]["flow_min"])
ESPECIAL["racha_mejora"] = _seguidas(lambda R, r, a: a and (r["flow"] or 0) > (a["flow"] or 0))
_limpias = _seguidas(lambda R, r, a: r["dentro"] is not None and r["dentro"] >= 95)


@especial("vuelta")
def _(R, rs, P):
    a = None
    for r in rs:
        yield r, (r["d"] - a["d"]).days if a else 0
        a = r


@especial("anos")
def _(R, rs, P):
    s = set()
    for r in rs:
        s.add(r["d"].year)
        a, n = (r["d"] - P["primera"]).days // 365, 0
        while n < a and all(P["primera"].year + i in s for i in range(1, n + 2)):
            n += 1
        yield r, n


def _repite(saca, val=lambda v: len(v)):
    """El mejor recuento de una misma cosa: un puerto, un tramo, una ruta."""
    def f(R, rs, P):
        ac, m = {}, 0
        for r in rs:
            for k, v in saca(r):
                ac.setdefault(k, []).append((r, v))
                m = max(m, val(ac[k]))
            yield r, m
    return f


ESPECIAL["puerto_rep"] = _repite(lambda r: [(p, 1) for p in r["puertos"]])
ESPECIAL["puerto_meses"] = _repite(lambda r: [(p, 1) for p in r["puertos"]], lambda v: len({x[0]["d"].month for x in v}))
_tr = lambda r: [(t["k"], t["flow"]) for t in {t["k"]: t for t in r["tramos"]}.values()]
ESPECIAL["pasadas"] = _repite(_tr)
ESPECIAL["ruta_rep"] = _repite(lambda r: [(r["ruta"], 1)] if r.get("ruta") else [])
ESPECIAL["tramo_mejora"] = _repite(_tr, lambda v: v[-1][1] - v[0][1])
ESPECIAL["tramo_vuelta"] = _repite(_tr, lambda v: (v[-1][0]["d"] - v[-2][0]["d"]).days if len(v) > 1 else 0)


@especial("rutas_dist")
def _(R, rs, P):
    s = set()
    for r in rs:
        s.add(r.get("ruta") or r["id"])
        yield r, len(s)


@especial("tramo_igual")
def _(R, rs, P):
    ac, m = {}, 0
    for r in rs:
        for k, v in _tr(r):
            a = ac.get(k)
            ac[k] = (v, a[1] + 1 if a and abs(a[0] - v) <= 3 else 1)
            m = max(m, ac[k][1])
        yield r, m


@especial("mejora_mes")
def _(R, rs, P):
    f = {}
    for r in rs:
        k = r["d"].year * 12 + r["d"].month
        f.setdefault(k, []).append(r["flow"] or 0)
        a, b = f.get(k - 1, []), f[k]
        yield r, sum(b) / len(b) - sum(a) / len(a) if len(a) > 2 and len(b) > 2 else 0


@especial("fieles")
def _(R, rs, P):
    for r in rs:
        m = 0
        for k, _ in _tr(r):
            c = {}
            for q, v in P["tramos"].get(k, []):
                if 0 <= (r["ts"] - v) <= 90 * 86400:
                    c[q] = c.get(q, 0) + 1
            n = c.pop(r["by"], 0)
            if n > max(c.values(), default=0):
                m = max(m, n)
        yield r, m


@especial("planes_hechos")
def _(R, rs, P):
    s = set()
    for r in rs:
        s |= {p for p in r.get("planes", []) if P["planes"].get(p, {}).get("by") == r["by"]}
        yield r, len(s)


@especial("plan_otro")
def _(R, rs, P):
    s = set()
    for r in rs:
        s |= {p for p in r.get("planes", []) if P["planes"].get(p, {}).get("by") not in (None, "", r["by"])}
        yield r, len(s)


@especial("plan_viejo")
def _(R, rs, P):
    for r in rs:
        yield r, max([(r["ts"] - P["planes"][p]["t"]) / 86400 for p in r.get("planes", []) if p in P["planes"] and P["planes"][p]["by"] == r["by"]] or [0])


def _viaje(val):
    def f(R, rs, P):
        for v in viajes(rs):
            for i in range(2, len(v) + 1):
                L = v[:i]
                if "grupo" in R["si"] and not set.intersection(*[set(r["con"]) for r in L]) or sum(r["flow"] or 0 for r in L) / i < R["si"].get("flow_min", 0):
                    continue
                yield v[i - 1], val(L)
    return f


ESPECIAL["viaje_dias"] = _viaje(lambda L: len({r["d"] for r in L}))
ESPECIAL["viaje_km"] = _viaje(lambda L: sum(r["kmv"] for r in L))
ESPECIAL["viaje_off"] = _viaje(lambda L: sum(r["offv"] for r in L))
ESPECIAL["viaje_puertos"] = _viaje(lambda L: len({p for r in L for p in r["puertos"]}))
ESPECIAL["viaje_prov"] = _viaje(lambda L: len({p for r in L for p, v in r["prov"].items() if v >= 10}))


@especial("viajes")
def _(R, rs, P):
    for i, v in enumerate(viajes(rs), 1):
        yield v[-1], i


@especial("cuadrado")
def _(R, rs, P):
    """El mayor cuadrado completo de cuadros. Solo se mira al final: es caro."""
    N, s, m, t = 1 << 14, sorted({c for r in rs for c in r["cuad"]}), 0, {}
    for c in s:
        t[c] = 1 + min(t.get(c - 1, 0), t.get(c - N, 0), t.get(c - N - 1, 0))
        m = max(m, t[c])
    if rs:
        yield rs[-1], m


@especial("mancha")
def _(R, rs, P):
    N, s, m = 1 << 14, {c for r in rs for c in r["cuad"]}, 0
    while s:
        q, n = [s.pop()], 0
        while q:
            c = q.pop()
            n += 1
            for v in (c - 1, c + 1, c - N, c + N):
                if v in s:
                    s.discard(v)
                    q.append(v)
        m = max(m, n)
    if rs:
        yield rs[-1], m


# medallas que no salen de las salidas: las cuenta grupo.py
CUENTAS = {"retos", "retos_creados", "retos_ganados", "retos_gente", "planes", "plan_mio_otro", "medallas", "oros", "medallas_medio", "medallas_dia", "categorias", "bot_semana", "bot_mes", "bot_todos", "pique", "muro_dadas", "muro_coment", "muro_recibidas"}
DE_GRUPO = {"grupo_total", "grupo_kmtot", "grupo_cuadros", "grupo_activos"}


def puede(m):
    """¿Sabe el servidor calcular esta medalla?"""
    R = m["regla"]
    d, si = R["dato"], R.get("si") or {}
    if m.get("retirada") or any(k not in COND and k not in LIBRES for k in si) or R["ambito"] == "90 dias" and d != "fieles":
        return False
    if d in ("lugar", "extremo"):
        return "punto" in si
    if d == "lugar_dist":
        return si["lista"] != "cantabria" and not any(str(x).startswith("alto-") for x in si["lista"])
    if d == "cifra" and si.get("valor") == [100] or d in ESPECIAL or d in CUENTAS or d in DE_GRUPO:
        return True
    return (d in SUMA or d in MEJOR or d in VARIOS) and (R["ambito"] in PLAZO or d == "limite_salidas")


def serie(R, rs, P):
    """(salida, valor) según avanza el tiempo, para una regla {dato, ambito, si}. Solo con salidas que valen."""
    R = {"si": {}, "ambito": "total", **R}
    si, d = R["si"], R["dato"]
    propias = {"off_min"} if d == "meses_racha" else {"flow_min", "grupo"} if d.startswith("viaje") else {"flow_min"} if d == "racha_flow" else set()
    L = [r for r in rs if r["vale"] and cumple({k: v for k, v in si.items() if k not in propias}, r, P["primera"])]
    if "id" in R and (d in ("cuadros_nuevos", "pct_nuevo") or d in ("km_nuevos", "off_nuevo") and R["ambito"] == "salida"):
        L = [r for r in L if r["i"] >= NOVATO]
    if d == "limite_salidas" and R["ambito"] == "racha":
        return _limpias(R, rs, P)
    if d in ESPECIAL:
        return ESPECIAL[d](R, L, P)
    if ("prov" in si or "ccaa" in si) and d in ("salidas", "off_km"):
        q, f = provs(R, P), SUMA[d]
        val = (lambda r: sum(v for k, v in r["offprov"].items() if k in q) * r["dist"]) if d == "off_km" else (lambda r: any(r["prov"].get(k, 0) >= 5 for k in q))
        return periodo(L, val, PLAZO[R["ambito"]], "suma")
    f, t = (SUMA[d], "suma") if d in SUMA else (MEJOR[d], "mejor") if d in MEJOR else (VARIOS[d], "varios")
    return periodo(L, f, PLAZO[R["ambito"]], t)
