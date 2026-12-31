"""Los tramos del grupo: quién va más fino y quién más rápido en cada uno, con todas las pasadas de todas las salidas.

Un tramo nace de una salida analizada (doc["sec"]) y ya no cambia de sitio. bot/tramos.js mide después en él todas las salidas que
pasan, también las de antes. Las clasificaciones y las medallas se calculan cada vez a partir de las marcas.

Normas:
- El tiempo no mejora por pasar del límite: lo que se corre de más cuenta como ir justo al límite (Flow.time). Si más del 20 % de la
  pasada va por encima, no hay marca de tiempo. Solo un tramo marcado como cerrado al tráfico cuenta el tiempo entero.
- El tiempo no da puntos ni avisos, y no se enseña el tiempo real de una vía abierta.
- Ni tramos ni marcas donde no consta que se pueda ir en moto.
- Ningún tramo nace cerca de donde empieza o acaba una salida, y una pasada que empiece o acabe ahí solo la ve quien la hizo.
"""
import json, re
from cuentas import metros

LEJOS = 550         # metros entre un tramo nuevo y cualquier principio o final conocido
FINO = 80           # % de la pasada dentro del límite para que valga el tiempo


class Tramos:
    def __init__(self, g):
        self.g, self.sql = g, g.base.sql
        for q in ("tramos(id INTEGER PRIMARY KEY AUTOINCREMENT, n TEXT, a TEXT, m TEXT, b TEXT, len REAL, linea TEXT, ficha TEXT, cerrado TEXT, t REAL)",
                  "marcas(tramo INTEGER, ride TEXT, k INTEGER, json TEXT, PRIMARY KEY(tramo, ride, k))", "medidas(ride TEXT PRIMARY KEY, hasta INTEGER, fallos INTEGER)"):
            self.sql("CREATE TABLE IF NOT EXISTS " + q)
        self.lee()

    def lee(self):
        self.T = {i: {"id": i, "n": n, "a": json.loads(a), "m": json.loads(m), "b": json.loads(b), "len": l, "linea": json.loads(li), "ficha": json.loads(f) if f else None, "cerrado": c}
                  for i, n, a, m, b, l, li, f, c in self.sql("SELECT id, n, a, m, b, len, linea, ficha, cerrado FROM tramos")}

    # ---------- qué tramos hay ----------
    def casa(self, s):
        """El tramo que es ese trozo de una salida: mismo sitio y mismo sentido."""
        return next((i for i, t in self.T.items() if abs(t["len"] - s["len"]) < .15 * t["len"] and metros(t["a"], s["a"]) < 100 and metros(t["b"], s["b"]) < 100 and metros(t["m"], s["m"]) < 150), None)

    def encima(self, L):
        """(tramo que ya cubre la mitad de esa línea, si va en el mismo sentido)."""
        for i, t in self.T.items():
            if metros(t["m"], L[len(L) // 2]) > t["len"] + 3000:
                continue
            P = [min((metros(p, q), j) for j, q in enumerate(t["linea"])) for p in L]
            P = [j for d, j in P if d < 40]
            if len(P) >= .5 * len(L):
                return i, P[-1] >= P[0]
        return None

    def alta(self, d, z):
        """Los tramos nuevos que trae una salida."""
        if not z or len(z) < 20:
            return
        fines = [z[0], z[-1]] + self.g.calor.sitios()
        for s in d.get("sec") or []:
            if not s.get("len") or self.casa(s) or any(metros(p, f) < LEJOS for p in (s["a"], s["b"]) for f in fines):
                continue
            n = int(s["len"] / 50)
            i = min(range(len(z)), key=lambda i: metros(z[i], s["a"]) + (metros(z[i + n], s["b"]) if i + n < len(z) else 1e9))
            j = min(range(i, min(len(z), i + int(n * 1.3) + 2)), key=lambda j: metros(z[j], s["b"]))
            V = z[i:j + 1]
            if len(V) < 5 or metros(z[i], s["a"]) > 100 or metros(z[j], s["b"]) > 100 or sum(p[3] in "nx-" for p in V) > .1 * len(V):
                continue
            L = [p[:2] for p in V]
            e = self.encima(L)
            if e and e[1]:
                continue
            nom = re.sub(r" \d+$", "", str(s.get("name") or "Tramo"))[:60]
            nom = self.T[e[0]]["n"] + ", de vuelta" if e else nom
            hay, k, n = {t["n"] for t in self.T.values()}, 2, nom
            while n in hay:
                n, k = f"{nom} {k}", k + 1
            j = lambda v: json.dumps(v, ensure_ascii=False, separators=(",", ":"))
            self.sql("INSERT INTO tramos(n, a, m, b, len, linea, cerrado, t) VALUES(?,?,?,?,?,?,?,?)", (n, j(s["a"]), j(s["m"]), j(s["b"]), s["len"], j(L), d["by"] if s.get("closed") else None, self.g.ahora()))
            self.lee()

    def cierres(self, rides):
        """Lo que vale es lo que dice el tramo: así, si alguien quita la marca de cerrado, deja de contar en el análisis de las salidas nuevas."""
        for d in rides:
            for s in d.get("sec") or []:
                i = self.casa(s) if s.get("len") else None
                if i:
                    s["closed"] = bool(self.T[i]["cerrado"])

    # ---------- medir las salidas ----------
    def pasa(self, z, t):
        q = lambda c, i: next((k for k in range(i, len(z)) if abs(z[k][1] - c[1]) < .001 and metros(z[k], c) < 90), None)
        i = q(t["a"], 0)
        return i is not None and q(t["b"], i) is not None

    def pendiente(self, archivo):
        """La siguiente salida que hay que medir, o None: {ride, hasta, tramos, gpx, montado}."""
        with self.g.lock:
            ult = lambda: self.sql("SELECT max(id) FROM tramos")[0][0] or 0
            doc = lambda i: json.loads((self.sql("SELECT json FROM docs WHERE col='rides' AND id=?", (i,)) or [("{}",)])[0][0])
            for (i,) in self.sql("SELECT r.ride FROM rasgos r LEFT JOIN medidas m ON m.ride=r.ride WHERE m.ride IS NULL ORDER BY r.ts"):
                self.alta(doc(i), self.g.traza(i))
                self.sql("INSERT INTO medidas VALUES(?,0,0)", (i,))
            u = ult()
            for i, h, fallos in self.sql("SELECT m.ride, m.hasta, m.fallos FROM medidas m JOIN rasgos r ON r.ride=m.ride WHERE m.hasta<? ORDER BY r.ts", (u,)):
                z, L = self.g.traza(i), [t for k, t in self.T.items() if k > h]
                s = self.sql("SELECT id, montado FROM salidas WHERE ride=? AND estado IN ('lista', 'repaso')", (i,))
                if z and s and fallos < 2 and archivo(s[0][0]).exists():
                    L = [t for t in L if self.pasa(z, t)]
                    if L:
                        return {"ride": i, "hasta": u, "gpx": str(archivo(s[0][0])), "montado": bool(s[0][1]), "tramos": [{k: t[k] for k in ("id", "a", "m", "b", "len")} for t in L]}
                    self.sql("UPDATE medidas SET hasta=? WHERE ride=?", (u, i))
                    continue
                # sin el GPX queda lo que ya se apuntó al analizarla
                M, ids = [], {t["id"] for t in L}
                for x in doc(i).get("sec") or []:
                    k = self.casa(x) if x.get("len") else None
                    if k in ids:
                        e = x.get("e") or {}
                        M.append({"id": k, "t0": 0, "flow": x["flow"], **{c: e.get(c) for c in ("suave", "traz", "reg", "t", "raw")}, "no": 0, "casa": bool(z) and any(metros(p, f) < 300 for p in (x["a"], x["b"]) for f in (z[0], z[-1]))})
                self.apunta({"ride": i, "hasta": u}, {"marcas": M, "fichas": {}})
            return None

    def apunta(self, p, r):
        with self.g.lock:
            if r is None:
                self.sql("UPDATE medidas SET fallos=fallos+1 WHERE ride=?", (p["ride"],))
                return
            if not self.sql("SELECT 1 FROM rasgos WHERE ride=?", (p["ride"],)):     # la han borrado mientras se medía
                return
            for k, m in enumerate(r["marcas"]):
                self.sql("INSERT OR REPLACE INTO marcas VALUES(?,?,?,?)", (m["id"], p["ride"], k, json.dumps(m, separators=(",", ":"))))
            for i, f in r["fichas"].items():
                if f:
                    self.sql("UPDATE tramos SET ficha=? WHERE id=? AND ficha IS NULL", (json.dumps(f, separators=(",", ":")), int(i)))
            self.sql("UPDATE medidas SET hasta=?, fallos=0 WHERE ride=?", (p["hasta"], p["ride"]))
            self.lee()

    def quita(self, ride):
        L = [i for (i,) in self.sql("SELECT DISTINCT tramo FROM marcas WHERE ride=?", (ride,))]
        for t in ("marcas", "medidas"):
            self.sql(f"DELETE FROM {t} WHERE ride=?", (ride,))
        for i in L:     # un tramo por el que ya no consta que haya pasado nadie se borra con la salida
            if not self.sql("SELECT 1 FROM marcas WHERE tramo=?", (i,)):
                self.sql("DELETE FROM tramos WHERE id=?", (i,))
        self.lee()

    # ---------- clasificaciones y medallas ----------
    def calcula(self, S):
        """Pasa las marcas por orden de fecha. Deja en self.tab cada tramo con sus clasificaciones y en cada salida lo que ganó en su día."""
        R = {r["id"]: r for rs in S.values() for r in rs}
        for r in R.values():
            r["tra"], r["tse"], r["tof"], r["tcu"], r["tpo"], r["tre"], r["tpr"] = [], [], [], [], 0, 0, 0
        u = max(self.T, default=0)
        self.listo = not self.sql("SELECT 1 FROM medidas WHERE hasta<? LIMIT 1", (u,)) and not self.sql("SELECT 1 FROM rasgos r LEFT JOIN medidas m ON m.ride=r.ride WHERE m.ride IS NULL LIMIT 1")
        M, self.tab, self.robos = {}, {}, []
        for i, ride, j in self.sql("SELECT tramo, ride, json FROM marcas"):
            if ride in R and i in self.T:
                M.setdefault(i, []).append({**json.loads(j), "ride": ride})
        for i, L in M.items():
            t = self.T[i]
            L.sort(key=lambda m: (R[m["ride"]]["ts"], m["t0"]))
            best, rey, fue, n, gan = {"f": {}, "t": {}}, set(), set(), {}, {}
            for m in L:
                r = R[m["ride"]]
                by = r["by"]
                m["by"], m["ts"] = by, r["ts"]
                m["v"] = {"f": m["flow"], "t": m.get("raw") if t["cerrado"] else m.get("t")}
                bien = r["vale"] if m.get("dentro") is None else m["dentro"] >= FINO      # manda la pasada; sin mapa, la salida entera
                sirve = {"f": m["no"] <= 10 and (bien or r["vale"] or bool(t["cerrado"])), "t": m["v"]["t"] is not None and m["no"] <= 10 and (bien or bool(t["cerrado"]))}
                m["sirve"] = sirve
                if m["casa"]:
                    continue
                if not n and sirve["f"]:
                    r["tpr"] += 1
                n[by] = n.get(by, 0) + 1
                for k in "ft":
                    if not sirve[k]:
                        continue
                    B, x = best[k], (-m["flow"],) if k == "f" else (m["v"]["t"], -m["flow"])
                    mio, otros = B.get(by), {q: b[0] for q, b in B.items() if q != by}
                    if mio and x >= mio[0]:
                        continue
                    B[by] = (x, m)
                    pos, todos = 1 + sum(o < x for o in otros.values()), set(otros.values()) | {x}
                    g = gan.setdefault(m["ride"], {})
                    if mio:
                        g[k, "yo"] = 1
                    if otros and pos <= min(3, len(otros)) and len(todos) > 1:
                        g[k, "grupo"] = min(pos, g.get((k, "grupo"), 9))
                    if k == "f":
                        ahora = {q for q, b in B.items() if b[0] == min(c[0] for c in B.values())} if len(B) > 1 else set()
                        if by in ahora and by not in rey:
                            r["tre"] += by in fue
                            if ahora == {by}:
                                self.robos += [(r, q, t, m["flow"]) for q in rey]
                        fue |= rey - ahora
                        rey = ahora
            for ride, g in gan.items():
                r = R[ride]
                r["tra"] += [[i, k, q, p] for (k, q), p in sorted(g.items(), key=lambda x: (x[0][1], x[1]))]
                p = g.get(("f", "grupo"))
                r["tpo"] += p is not None
                if p == 1:
                    r["tse"].append(i)
                    F = t["ficha"] or {}
                    if sum(F.get("niv", [0] * 7)[2:]) >= 60:
                        r["tof"].append(i)
                    if abs(F.get("media", 0)) >= 7:
                        r["tcu"].append(i)
            orden = lambda B: [{"by": q, "v": m["v"]["f" if B is best["f"] else "t"], "ts": m["ts"], "ride": m["ride"], "pos": 1 + sum(o[0] < x for o in B.values()), "flow": m["flow"],
                                **({"tope": 1} if B is best["t"] and not t["cerrado"] and m.get("tope") and m["v"]["t"] <= m["tope"] + 1 else {})} for q, (x, m) in sorted(B.items(), key=lambda b: b[1][0])]
            self.tab[i] = {"f": orden(best["f"]), "t": orden(best["t"]), "n": n, "L": L, "tope": min((m["tope"] for m in L if m.get("tope")), default=None)}
        if not self.listo:      # hasta que no esté todo medido no se sabe quién fue antes: que no se dé nada que haya que quitar
            for r in R.values():
                r["tra"], r["tse"], r["tof"], r["tcu"], r["tpo"], r["tre"], r["tpr"] = [], [], [], [], 0, 0, 0
            self.robos = []

    def corto(self, i, yo):
        t, x = self.T[i], self.tab.get(i, {"f": [], "t": [], "n": {}, "L": []})
        F = t["ficha"] or {}
        return {"id": i, "n": t["n"], "p": t["m"], "km": round(t["len"] / 1000, 1), "niv": F.get("niv"), "media": F.get("media"), "max": F.get("max"), "cerrado": bool(t["cerrado"]), "f": x["f"], "t": x["t"], "n_": x["n"],
                "yo": sum(m["by"] == yo for m in x["L"]), "ult": max((m["ts"] for m in x["L"] if not m["casa"] or m["by"] == yo), default=0)}

    def lista(self, yo, S):
        L = [self.corto(i, yo) for i in self.T]
        L = [t for t in L if t["n_"] or t["yo"]]
        return {"l": sorted(L, key=lambda t: -t["ult"]), "midiendo": not self.listo, "rides": {r["id"]: r["tra"] for rs in S.values() for r in rs if r["tra"]}, "por": self.por(yo)}

    def por(self, yo):
        """Por qué tramos pasó cada salida mía: {salida: [[tramo, flow, tiempo que cuenta]]}, con la mejor pasada."""
        o = {}
        for i, x in self.tab.items():
            for m in x["L"]:
                if m["by"] == yo and m["no"] <= 10:
                    q = o.setdefault(m["ride"], {}).get(i)
                    if not q or m["flow"] > q[1]:
                        o[m["ride"]][i] = [i, m["flow"], m["v"]["t"] if m["sirve"]["t"] else None]
        return {r: sorted(x.values()) for r, x in o.items()}

    def uno(self, i, yo):
        t, x = self.T[i], self.tab.get(i, {"L": [], "tope": None})
        P = [{"ts": m["ts"], "ride": m["ride"], "flow": m["flow"], "suave": m.get("suave"), "traz": m.get("traz"), "reg": m.get("reg"), "l": m.get("l"), "r": m.get("r"), "t": m["v"]["t"] if m["sirve"]["t"] else None,
              "no": "off" if m["no"] > 10 else "casa" if m["casa"] else "limite" if not m["sirve"]["f"] else "rapido" if m["v"]["t"] is not None and not m["sirve"]["t"] else ""} for m in x["L"] if m["by"] == yo]
        return {**self.corto(i, yo), "linea": t["linea"], "ficha": t["ficha"], "tope": x["tope"], "quien": t["cerrado"], "mias": P[::-1][:30]}

    def cierra(self, i, yo, si):
        """Circuito o tramo cortado al tráfico: cuenta el tiempo entero. Lo puede poner y quitar cualquiera del grupo, y se ve quién."""
        self.sql("UPDATE tramos SET cerrado=? WHERE id=?", (yo if si else None, i))
        self.lee()
