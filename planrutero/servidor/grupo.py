"""El grupo: muro, puntos, niveles, medallas, retos del bot, piques, mapa conquistado y avisos.

Se engancha a planrutero_servidor.py: el bot llama a nueva() con cada salida analizada y quita() cuando se borra; el servidor pasa aquí
todo lo que llega a /api/grupo. El móvil pide GET /api/grupo?yo=<id> y recibe el estado entero ya calculado. Las cuentas están en cuentas.py.

Nadie ve por dónde empieza o acaba una salida: el recorrido se queda en la base y los cuadros del mapa no incluyen esos 300 m.
"""
import gzip, json, re, secrets, threading, time, traceback
from datetime import date, datetime, timedelta
from pathlib import Path

import cuentas as C
import retos as BOT
import tiempo as TI
from calor import Calor
from incidencias import Incidencias
from tramos import Tramos

AQUI = Path(__file__).resolve().parent
CARAS = ["👏", "🔥", "💪", "😂", "🤘", "🏔️"]
GRACIA = 3          # días que se esperan las salidas que se suben tarde antes de cerrar un reto o un mes
PIQUES = {          # lo que se puede retar: dato, ámbito, tope y cómo se dice
    "off": ("off_km", "total", 600, "{} km de off"), "km": ("km", "total", 3000, "{} km"), "dia": ("off_km", "salida", 200, "{} km de off en una salida"), "flow": ("flow", "salida", 95, "Flow de {} o más en 30 km"),
    "curvas": ("curvas", "total", 5000, "{} curvas"), "puertos": ("puertos_dist", "total", 40, "{} puertos distintos"), "alt": ("alt_max", "salida", 2500, "Subir a {} m con la moto"), "cuadros": ("cuadros_nuevos", "total", 300, "{} cuadros nuevos del mapa"),
    "lugar": ("lugar", "total", 1, "Llegar {}"), "libre": (None, "", 1, "{}")}
CORRER = re.compile(r"\d\s*(km\s*/?\s*h|kmh|por hora)|a fondo|a tope|velocidad|más r[aá]pido|mas rapido|caballito|sin casco|picar(se|nos) en carretera", re.I)


def ts(d, h=0):
    return time.mktime((d.year, d.month, d.day, h, 0, 0, 0, 0, -1))


def corto(v):
    return f"{round(v):,}".replace(",", ".")


class Grupo:
    def __init__(self, base, ahora=time.time, cielo=None):
        """cielo: con qué se pide la previsión (tiempo.pide). Sin él, los retos no miran el tiempo."""
        self.base, self.ahora, self.lock, self.estado, self.mem = base, ahora, threading.RLock(), None, {}
        for q in ("trazos(ride TEXT PRIMARY KEY, z BLOB)", "rasgos(ride TEXT PRIMARY KEY, by TEXT, ts REAL, visto REAL, json TEXT)", "celdas(by TEXT, c INTEGER, ts REAL, ride TEXT, PRIMARY KEY(by, c))",
                  "juntos(a TEXT, b TEXT, km REAL, off REAL, PRIMARY KEY(a, b))", "logros(quien TEXT, clave TEXT, niv INTEGER, t REAL, ride TEXT, PRIMARY KEY(quien, clave, niv))",
                  "muro(n INTEGER PRIMARY KEY AUTOINCREMENT, t REAL, tipo TEXT, by TEXT, clave TEXT UNIQUE, json TEXT)", "reac(n INTEGER, by TEXT, e TEXT, t REAL, PRIMARY KEY(n, by))",
                  "coment(c INTEGER PRIMARY KEY AUTOINCREMENT, n INTEGER, by TEXT, t REAL, tx TEXT)", "piques(id TEXT PRIMARY KEY, de TEXT, t REAL, fin REAL, json TEXT)", "picados(id TEXT, quien TEXT, e TEXT, t REAL, PRIMARY KEY(id, quien))",
                  "botretos(id TEXT PRIMARY KEY, per TEXT, ini REAL, fin REAL, json TEXT)", "avisos(n INTEGER PRIMARY KEY AUTOINCREMENT, para TEXT, no TEXT, t REAL, tit TEXT, tx TEXT, ir TEXT, clave TEXT UNIQUE)", "meta(k TEXT PRIMARY KEY, v TEXT)"):
            base.sql("CREATE TABLE IF NOT EXISTS " + q)
        L = lambda n: json.loads((AQUI / n).read_text(encoding="utf-8"))
        self.lugares = L("lugares.json")
        m = L("medallas.json")
        self.med = {x["id"]: {**x, "regla": {"si": {}, **x["regla"], "id": x["id"]}} for x in m["medallas"] if C.puede(x)}
        self.listas = m["listas"]
        s = json.loads(gzip.decompress((AQUI / "bot" / "datos" / "lugares.json.gz").read_bytes()))
        P = [(f"m:{i}", x["regla"]["si"]["punto"]["lon"], x["regla"]["si"]["punto"]["lat"]) for i, x in self.med.items() if "punto" in x["regla"]["si"]] + [("l:" + p["id"], *p["p"]) for p in self.lugares]
        self.mundo = {"prov": C.Provincias(json.loads(gzip.decompress((AQUI / "provincias.json.gz").read_bytes()))["prov"]), "lug": C.Sitios(P, 350), "mir": C.Sitios([(f"{p[1]:.4f},{p[2]:.4f}", p[1], p[2]) for p in s["sitios"] if p[0] == "v"], 100),
                      "pueblos": C.Sitios([(f"{x:.3f},{y:.3f}", x, y) for _, x, y in s["towns"]], 400)}
        self.cielo = TI.Tiempo(self.meta, self.lugares, ahora, cielo) if cielo else None
        self.nombres = {}      # hasta el primer repaso
        self.calor, self.tramos, self.incid = Calor(self), Tramos(self), Incidencias(self)
        self.abierto = float(self.meta("abierto", 0))
        if not self.abierto:
            self.abierto = self.ahora()
            self.meta("abierto", 0, self.abierto)
            # lo analizado antes de que hubiera grupo se analiza otra vez para sacar el off, el recorrido y lo demás
            for i, j in base.lista("rides"):
                if (json.loads(j).get("bot") or {}).get("v", 1) < 2:
                    base.sql("UPDATE salidas SET estado='repaso', intentos=0 WHERE ride=? AND estado='lista'", (i,))

    # ---------- base ----------
    def meta(self, k, d=None, pon=None):
        if pon is not None:
            self.base.sql("INSERT OR REPLACE INTO meta VALUES(?,?)", (k, str(pon)))
            return pon
        f = self.base.sql("SELECT v FROM meta WHERE k=?", (k,))
        return f[0][0] if f else d

    def cuelga(self, tipo, by, clave, d, t=None):
        """Pone algo en el muro, una sola vez. Devuelve su número, o None si ya estaba."""
        if self.base.sql("SELECT 1 FROM muro WHERE clave=?", (clave,)):
            return None
        self.base.sql("INSERT INTO muro(t, tipo, by, clave, json) VALUES(?,?,?,?,?)", (t or self.ahora(), tipo, by, clave, json.dumps(d, ensure_ascii=False)))
        return self.base.sql("SELECT n FROM muro WHERE clave=?", (clave,))[0][0]

    def avisa(self, para, tit, tx, ir, clave, no=""):
        self.base.sql("INSERT OR IGNORE INTO avisos(para, no, t, tit, tx, ir, clave) VALUES(?,?,?,?,?,?,?)", (para, no, self.ahora(), tit[:80], tx[:240], ir, clave))

    # ---------- salidas ----------
    def nueva(self, d, z=None, visto=None):
        """Una salida recién analizada, o analizada otra vez."""
        with self.lock:
            by, i, t = d["by"], d["id"], d["ts"]
            if z:
                self.base.sql("INSERT OR REPLACE INTO trazos VALUES(?,?)", (i, gzip.compress(json.dumps(z, separators=(",", ":")).encode())))
            else:
                z = self.traza(i)
            antes = dict(self.base.sql("SELECT c, ts FROM celdas WHERE by=? AND ride!=?", (by, i))) if z else {}
            r = C.rasgos(d, z, self.mundo, antes)
            if z:
                cel = {C.celda(p) for p in z}
                with self.base.lock, self.base.con:
                    self.base.con.execute("DELETE FROM celdas WHERE ride=?", (i,))
                    self.base.con.executemany("INSERT INTO celdas VALUES(?,?,?,?) ON CONFLICT(by, c) DO UPDATE SET ts=excluded.ts, ride=excluded.ride WHERE excluded.ts<ts", [(by, c, t, i) for c in cel])
                r["planes"] = self.planes_de(z, t)
                self.base.sql("DELETE FROM juntos WHERE a=? OR b=?", (i, i))
                for o, fin in self.base.sql("SELECT ride, json_extract(json, '$.fin') FROM rasgos WHERE by!=? AND ts<? AND ts>?", (by, r["fin"], t - 86400)):
                    y = self.traza(o) if fin > t else None
                    if y:
                        for a, b, v in ((i, o, C.juntos(z, y)), (o, i, C.juntos(y, z))):
                            if v[0]:
                                self.base.sql("INSERT OR REPLACE INTO juntos VALUES(?,?,?,?)", (a, b, *v))
            f = self.base.sql("SELECT visto FROM rasgos WHERE ride=?", (i,))
            self.base.sql("INSERT OR REPLACE INTO rasgos VALUES(?,?,?,?,?)", (i, by, t, f[0][0] if f else visto or t, json.dumps(r, ensure_ascii=False, separators=(",", ":"))))

    def traza(self, i):
        f = self.base.sql("SELECT z FROM trazos WHERE ride=?", (i,))
        return json.loads(gzip.decompress(f[0][0])) if f else None

    def quita(self, i):
        with self.lock:
            for q in ("trazos WHERE ride=?", "rasgos WHERE ride=?", "celdas WHERE ride=?", "juntos WHERE a=?", "juntos WHERE b=?"):
                self.base.sql("DELETE FROM " + q, (i,))
            for (n,) in self.base.sql("SELECT n FROM muro WHERE clave=?", ("r:" + i,)):
                self.borra_muro(n)
            self.tramos.quita(i)
            self.estado = None

    def planes_de(self, z, t):
        """Planes guardados antes de la salida que se han recorrido en un 85 %, con la misma cuenta que la aplicación."""
        q = .0025
        cel = {(int(p[0] * .75 // q) + i, int(p[1] // q) + j) for p in z for i in (-1, 0, 1) for j in (-1, 0, 1)}
        o = []
        for i, j in self.base.lista("plans"):
            p = json.loads(j)
            l, k = p.get("linea") or [], []
            if len(l) < 2 or (p.get("saved") or 0) / 1000 > t:
                continue
            for a, b in zip(l, l[1:]):
                n = max(1, int(max(abs(a[0] - b[0]) * .75, abs(a[1] - b[1])) / q + 1))
                k += [(int((a[0] + (b[0] - a[0]) * x / n) * .75 // q), int((a[1] + (b[1] - a[1]) * x / n) // q)) for x in range(n)]
            if sum(c in cel for c in k) >= .85 * len(k):
                o.append(i)
        return o

    def oro(self, viejo, nuevo):
        """Alguien ha pasado por sus tramos y le ha quitado un oro. El del flow lo da tramos.py. El tiempo no se cuenta: no está para picarse con eso."""
        if (viejo.get("bot") or {}).get("v", 1) < 2:
            return
        K = {"traz": "trazada", "suave": "suavidad", "reg": "frenada"}
        v = {t["n"]: {m[1] for m in t["med"] if m[0] == 1 and m[2] == "grupo"} for t in viejo["bot"]["tramos"]}
        for s, t in zip(nuevo["sec"], nuevo["bot"]["tramos"]):
            for k in v.get(t["n"], set()) & set(K) - {m[1] for m in t["med"] if m[0] == 1}:
                mejor, quien = s["e"].get(k) or 0, None
                for _, j in self.base.lista("rides"):
                    o = json.loads(j)
                    if o.get("by") != nuevo["by"]:
                        for x in o.get("sec") or []:
                            if (x["e"].get(k) or 0) > mejor and C.metros(x["m"], s["m"]) < 200:
                                mejor, quien = x["e"][k], o["by"]
                if quien:
                    c = f"oro:{nuevo['id']}:{t['n']}:{k}"
                    if self.cuelga("oro", quien, c, {"a": nuevo["by"], "tramo": t["n"], "k": K[k], "v": mejor}):
                        self.avisa(nuevo["by"], f"{self.nombre(quien)} te ha quitado un oro", f"El de {K[k]} en {t['n']}, con un {mejor}. Tocará volver.", "grupo", c)

    # ---------- cálculo ----------
    def nombre(self, q):
        return self.nombres.get(q, "Alguien")

    def lee(self):
        N = {}
        for _, j in reversed(self.base.lista("rides")):
            d = json.loads(j)
            if d.get("by") and d.get("who"):
                N[d["by"]] = d["who"]
        N.update(self.base.sql("SELECT id, name FROM moteros ORDER BY t"))
        self.nombres = N
        con, due = {}, {}
        F = self.base.sql("SELECT ride, by, json, visto FROM rasgos")
        for i, by, j, _ in F:
            due[i] = by
        for a, b, km, off in self.base.sql("SELECT a, b, km, off FROM juntos"):
            if due.get(b):
                v = con.setdefault(a, {}).get(due[b], (0, 0))
                con[a][due[b]] = (v[0] + km, v[1] + off)
        G = {}
        for i, by, j, visto in F:
            r = self.mem.get(j) or json.loads(j)
            self.mem[j] = r
            G.setdefault(by, []).append({**r, "visto": visto})
        self.mem = {j: self.mem[j] for _, _, j, _ in F}
        S = {by: C.prepara(rs, con) for by, rs in G.items()}
        porid = {r["id"]: r for rs in S.values() for r in rs}
        tramos, centros = {}, []
        for rs in S.values():
            rutas = []
            for r in rs:
                r["flows"] = {due[b]: porid[b]["flow"] or 0 for b in {b for b in porid if due[b] in r["con"] and porid[b]["ts"] < r["fin"] and porid[b]["fin"] > r["ts"]}} if r["con"] else {}
                for t in r["tramos"]:       # el mismo tramo: mismo sitio, venga de la salida que venga
                    k = next((i for i, m in enumerate(centros) if C.metros(m, t["m"]) < 250), None)
                    if k is None:
                        k = len(centros)
                        centros.append(t["m"])
                    t["k"] = k
                    tramos.setdefault(k, []).append((r["by"], r["ts"]))
                c = set(r["cuad"])
                k = next((q for q in rutas if c and .85 < r["km"] / q["km"] < 1.18 and len(c & q["c"]) >= .75 * len(c | q["c"])), None)
                if c and not k:
                    k = {"id": r["id"], "km": r["km"], "c": c}
                    rutas.append(k)
                r["ruta"] = k and k["id"]
        planes = {i: {"by": p.get("by"), "t": (p.get("saved") or 0) / 1000, "n": p.get("name")} for i, p in ((i, json.loads(j)) for i, j in self.base.lista("plans"))}
        return S, planes, tramos

    def periodos(self, hoy):
        s, m = C.lunes(hoy), hoy.replace(day=1)
        hay = lambda p: self.base.sql("SELECT 1 FROM botretos WHERE per=?", (p,))
        # con mal tiempo la semana se alarga: sigue siendo la misma hasta que acaba
        larga = self.base.sql("SELECT per, ini, fin FROM botretos WHERE per LIKE 's%' AND ini<? AND fin>? LIMIT 1", (ts(s), ts(s)))
        # el primer día, si a la semana o al mes ya no les queda casi nada, se empieza por los siguientes
        if hoy.weekday() > 5 and not larga and not hay(f"s{s}"):
            s += timedelta(7)
        if ((m + timedelta(32)).replace(day=1) - hoy).days < 4 and not hay(f"m{m:%Y-%m}"):
            m = (m + timedelta(32)).replace(day=1)
        sem = (larga[0][0], date.fromtimestamp(larga[0][1]), date.fromtimestamp(larga[0][2])) if larga else (f"s{s}", s, s + timedelta(7))
        return sem, (f"m{m:%Y-%m}", m, (m + timedelta(32)).replace(day=1))

    def alarga(self, hoy):
        """Si el fin de semana ha hecho malo, los retos de la semana que acaba siguen una más, hasta tres en total."""
        s = C.lunes(hoy)
        L = self.cielo and not self.base.sql("SELECT 1 FROM botretos WHERE per=?", (f"s{s}",)) and self.base.sql("SELECT per, ini FROM botretos WHERE per LIKE 's%' AND fin=? LIMIT 1", (ts(s),))
        if not L or date.fromtimestamp(L[0][1]) < s - timedelta(14) or not self.cielo.finde_malo(s - timedelta(2)):
            return
        # si en esa semana de más se cierra algún sitio, o Cantabria cierra sus pistas, no sigue: salen retos nuevos
        ini, fin = date.fromtimestamp(L[0][1]), s + timedelta(6)
        D = {p["id"]: p for p in self.lugares}
        Q = [json.loads(j).get("lugar") for j, in self.base.sql("SELECT json FROM botretos WHERE per=?", (L[0][0],))]
        if BOT.cierra(fin) and not BOT.cierra(ini) or any(i and (i not in D or not BOT.abierto(D[i], ini, fin)) for i in Q):
            return
        self.base.sql("UPDATE botretos SET fin=? WHERE per=?", (ts(s + timedelta(7)), L[0][0]))
        self.avisa("*", "Los retos siguen otra semana", "El fin de semana ha hecho malo, así que tenéis una semana más para los mismos retos.", "retos", f"sigue:{s}")

    def crea(self, hoy, activos):
        """Los retos de esta semana y de este mes, si aún no están."""
        if self.cielo:
            self.alarga(hoy)
        if int(self.meta("retos", 1)) < 3:      # 2, retos de trail; 3, para una sola salida. Los que están en marcha se cambian si nadie ha cumplido aún ninguno
            for p, ini, fin in self.periodos(hoy):
                if not self.base.sql("SELECT 1 FROM logros WHERE clave LIKE ? LIMIT 1", (f"bot:{p}-%",)):
                    self.base.sql("DELETE FROM botretos WHERE per=?", (p,))
                    for t in ("avisos", "muro"):
                        self.base.sql(f"DELETE FROM {t} WHERE clave=?" + (" AND n NOT IN (SELECT n FROM reac UNION SELECT n FROM coment)" if t == "muro" else ""), ("bot:" + p,))
            self.meta("retos", 1, 3)
        for p, ini, fin in self.periodos(hoy):
            if self.base.sql("SELECT 1 FROM botretos WHERE per=?", (p,)):
                continue
            usados = {}
            for t, j in self.base.sql("SELECT ini, json FROM botretos ORDER BY ini"):
                q = json.loads(j)
                if q.get("lugar"):
                    usados[q["lugar"]] = t
            if p[0] == "s" and self.cielo:
                self.cielo.mira(12 * 3600, 12)
            L = BOT.semana(ini, self.lugares, usados, activos, self.cielo and self.cielo.mejor, hoy) if p[0] == "s" else BOT.mes(ini, fin - timedelta(1), self.lugares, usados, activos)
            for i, q in enumerate(L):
                self.base.sql("INSERT INTO botretos VALUES(?,?,?,?,?)", (f"{p}-{i}", p, ts(ini), ts(fin), json.dumps(q, ensure_ascii=False)))
            tit = "Retos nuevos de la semana" if p[0] == "s" else "Los diez retos del mes"
            self.cuelga("bot", "", "bot:" + p, {"tit": tit, "l": [q["n"] for q in L]})
            self.avisa("*", tit, ". ".join(q["n"] for q in L[:4]) + (" y más." if len(L) > 4 else "."), "retos", "bot:" + p)

    def valor(self, q, rs, P):
        """(mejor valor, salida que lo cumple o None) de un reto."""
        m, r0 = 0, None
        for r, v in C.serie({"dato": q["dato"], "ambito": q.get("ambito", "total"), "si": q.get("si") or {}}, rs, P):
            m = max(m, float(v))
            if v >= q["meta"] and not r0:
                r0 = r
        return m, r0

    def repasa(self):
        """Lo calcula todo otra vez: con las salidas de un grupo de amigos tarda menos de un segundo."""
        with self.lock:
            ahora = self.ahora()
            hoy = date.fromtimestamp(ahora)
            faltan = self.base.sql("SELECT d.json FROM docs d LEFT JOIN rasgos r ON r.ride=d.id WHERE d.col='rides' AND r.ride IS NULL")
            for (j,) in faltan:
                d = json.loads(j)
                if d.get("by") and d.get("ts") and d.get("km") and d.get("id"):
                    self.nueva(d)
            for (i,) in self.base.sql("SELECT r.ride FROM rasgos r LEFT JOIN docs d ON d.col='rides' AND d.id=r.ride WHERE d.id IS NULL"):
                self.quita(i)
            S, planes, tramos = self.lee()
            self.tramos.calcula(S)
            activos = max(1, sum(1 for rs in S.values() if any(r["ts"] > ahora - 60 * 86400 for r in rs)))
            self.crea(hoy, activos)
            tengo = {}
            for q, c, n, t, r in self.base.sql("SELECT quien, clave, niv, t, ride FROM logros"):
                tengo.setdefault(q, {})[(c, n)] = (t, r)
            nuevos = []

            def gana(q, clave, niv, r=None, t=None):
                if (clave, niv) in tengo.setdefault(q, {}):
                    return False
                t = t or (r["fin"] if r else ahora)
                tengo[q][(clave, niv)] = (t, r and r["id"])
                self.base.sql("INSERT OR IGNORE INTO logros VALUES(?,?,?,?,?)", (q, clave, niv, t, r and r["id"]))
                nuevos.append((q, clave, niv, r))
                return True

            A = {}
            for q, rs in S.items():
                casa = {}
                for r in rs:
                    k = self.mundo["prov"].en(r["ini"]) if r.get("ini") else ""
                    casa[k] = casa.get(k, 0) + bool(k)
                A[q] = {"primera": rs[0]["d"], "listas": self.listas, "planes": planes, "tramos": tramos, "casa": max(casa, key=casa.get, default="") or "S"}

            # retos del bot
            res, equipo = {}, {}
            for i, per, ini, fin, j in self.base.sql("SELECT id, per, ini, fin, json FROM botretos WHERE fin>?", (ahora - 40 * 86400,)):
                q = {"id": i, "per": per, "ini": ini, "fin": fin, **json.loads(j)}
                dentro = {u: [r for r in rs if ini <= r["ts"] < fin and r["visto"] < fin + GRACIA * 86400] for u, rs in S.items()}
                q["v"] = {u: self.valor(q, rs, A[u])[0] for u, rs in dentro.items() if rs}
                if q.get("equipo"):
                    q["total"] = sum(q["v"].values())
                    if q["total"] >= q["meta"]:
                        ult = {u: rs[-1] for u, rs in dentro.items() if q["v"].get(u)}
                        t = max(r["fin"] for r in ult.values())
                        if [gana(u, "bot:" + i, 1, t=t) for u in ult].count(True) == len(ult):
                            self.cuelga("equipo", "", "equipo:" + i, {"n": q["n"], "l": sorted(ult, key=lambda u: -q["v"][u]), "pts": q["pts"]})
                            self.avisa("*", "¡Reto de equipo conseguido!", f"{q['n']}: {q['pts']} puntos para cada uno de los que habéis sumado.", "retos", "equipo:" + i)
                else:
                    for u, rs in dentro.items():
                        r = self.valor(q, rs, A[u])[1]
                        if r:
                            gana(u, "bot:" + i, 1, r)
                res[i] = q

            # piques entre vosotros
            for i, de, t, fin, j in self.base.sql("SELECT id, de, t, fin, json FROM piques"):
                q = json.loads(j)
                E = dict(self.base.sql("SELECT quien, e FROM picados WHERE id=?", (i,)))
                if q["dato"] and any(e in ("acepta", "hecho") for u, e in E.items() if u != de):
                    for u, e in E.items():
                        if e == "acepta" and u in S:
                            r = self.valor(q, [r for r in S[u] if t <= r["ts"] < fin and r["visto"] < fin + GRACIA * 86400], A[u])[1]
                            if r:
                                self.hecho(i, u, q, r)
                for u, e in self.base.sql("SELECT quien, t FROM picados WHERE id=? AND e='hecho'", (i,)):
                    gana(u, "pique:" + i, 1, t=e)

            self.medallas(S, A, tengo, gana, planes)
            # puntos
            pts, gente, det = {}, [], {}
            retos = {i: q["pts"] for i, q in ((i, json.loads(j)) for i, j in self.base.sql("SELECT id, json FROM botretos"))}
            for q in set(S) | set(self.nombres):
                rs = S.get(q, [])
                L = [(r["ts"], r["id"], p) for r, p in zip(rs, C.puntos(rs))]
                piq = {}
                for (c, n), (t, _) in sorted(tengo.get(q, {}).items(), key=lambda x: x[1][0]):
                    if c.startswith("bot:"):
                        L.append((t, c, {"retos": retos.get(c[4:], 0)}))
                    elif c.startswith("pique:"):
                        m = time.strftime("%Y-%m", time.localtime(t))
                        piq[m] = piq.get(m, 0) + 1
                        if piq[m] <= 4:      # para que nadie se haga rico a base de retarse
                            L.append((t, c, {"retos": 25}))
                pts[q] = L
            este = f"{hoy:%Y-%m}"

            def suma(L, f=lambda t: True):
                o = {"salidas": 0, "km": 0, "off": 0, "flow": 0, "dif": 0, "retos": 0}
                for t, _, p in L:
                    if f(t):
                        for k, v in p.items():
                            o[k] += v
                return {"n": sum(o.values()), **o}

            for q, L in pts.items():
                rs = S.get(q, [])
                sem = {C.lunes(r["d"]) for r in rs}
                R = C.racha(sem, hoy) if rs else 0
                tot, mes = suma(L), suma(L, lambda t: time.strftime("%Y-%m", time.localtime(t)) == este)
                m = {}
                for (c, n), (t, r) in tengo.get(q, {}).items():
                    if ":" not in c and n > m.get(c, (0,))[0]:
                        m[c] = (n, round(t), r)
                gente.append({"id": q, "n": self.nombre(q), "tot": tot, "mes": mes, "niv": C.nivel(tot["n"]), "racha": R, "sale": C.lunes(hoy) in sem, "sal": len(rs), "km": round(sum(r["km"] for r in rs)), "off": round(sum(r["off"] for r in rs)),
                              "alt": max([r["top"] or 0 for r in rs] or [0]), "ult": rs[-1]["ts"] if rs else None, "med": m, "cuad": len({c for r in rs for c in r["cuad"]}), "bot": sum(c.startswith("bot:") for c, _ in tengo.get(q, {}))})
                det[q] = [{"r": i, "t": round(t), "p": p} for t, i, p in sorted(L, reverse=True)[:25]]
            gente.sort(key=lambda g: (-g["tot"]["n"], g["n"]))
            self.publica(S, tengo, nuevos, gente, res, ahora)
            self.sedas(ahora)
            self.agenda(S, gente, pts, suma, ahora, hoy)
            self.estado = {"gente": gente, "det": det, "res": res, "S": S, "tengo": tengo, "pts": {i: p for L in pts.values() for _, i, p in L if i[0] == "r"}, "A": A, "t": ahora}
            return self.estado

    def medallas(self, S, A, tengo, gana, planes):
        RE = [json.loads(j) for _, j in self.base.lista("retos")]
        G = sorted((r for rs in S.values() for r in rs if r["vale"]), key=lambda r: r["ts"])
        self.cerca = {}
        self.muros = {}
        for q, sql in (("dadas", "SELECT r.by, count(*) FROM reac r JOIN muro m ON m.n=r.n WHERE m.tipo='salida' AND m.by!=r.by GROUP BY r.by"), ("coment", "SELECT by, count(*) FROM coment GROUP BY by"),
                       ("recibidas", "SELECT by, max(c) FROM (SELECT m.by AS by, count(*) AS c FROM reac r JOIN muro m ON m.n=r.n WHERE m.tipo='salida' AND m.by!=r.by GROUP BY m.n) GROUP BY by")):
            self.muros[q] = dict(self.base.sql(sql))
        # las de todo el grupo se las lleva quien haya sumado en ese periodo
        for i, m in self.med.items():
            R, d = m["regla"], m["regla"]["dato"]
            if d not in C.DE_GRUPO:
                continue
            ac = {}
            for r in G:
                k = C.PLAZO[R["ambito"]](r)
                a = ac.setdefault(k, [0, set(), set()])
                a[0] += r["offv"] if d == "grupo_total" else r["kmv"]
                a[1].add(r["by"])
                a[2].update(r["cuad"] if d == "grupo_cuadros" else ())
                v = a[0] if d in ("grupo_total", "grupo_kmtot") else len(a[2]) if d == "grupo_cuadros" else 100 * len(a[1]) / max(3, len(S))
                for n, meta in enumerate(R["niveles"], 1):
                    if v >= meta:
                        for q in a[1]:
                            gana(q, i, n, r if q == r["by"] else None, r["fin"])
        for q, rs in S.items():
            cerca = []
            for i, m in self.med.items():
                R, d, N = m["regla"], m["regla"]["dato"], m["regla"]["niveles"]
                if d in C.CUENTAS or d in C.DE_GRUPO or all((i, n) in tengo.get(q, {}) for n in range(1, len(N) + 1)):
                    continue
                mejor = 0
                for r, v in C.serie(R, rs, A[q]):
                    v = float(v)
                    mejor = max(mejor, v)
                    for n, meta in enumerate(N, 1):
                        if v >= meta:
                            gana(q, i, n, r)
                n = next((n for n, meta in enumerate(N, 1) if (i, n) not in tengo.get(q, {})), None)
                if n and mejor and m["cat"] != "raras":
                    cerca.append([round(mejor / N[n - 1], 3), i, n, round(mejor, 1), N[n - 1]])
            # las que se cuentan por otras cosas, y las de juntar medallas, al final
            for vuelta in range(2):
                T = tengo.get(q, {})
                for i, m in self.med.items():
                    R, d = m["regla"], m["regla"]["dato"]
                    if d not in C.CUENTAS:
                        continue
                    v, r = self.cuenta(R, d, q, T, RE, planes, S)
                    for n, meta in enumerate(R["niveles"], 1):
                        if v >= meta:
                            gana(q, i, n, r)
                        elif v and vuelta and n == next((k for k in range(1, 4) if (i, k) not in T), 0):
                            cerca.append([round(v / meta, 3), i, n, v, meta])
            self.cerca[q] = [c[1:] for c in sorted(cerca, reverse=True)[:12]]

    def cuenta(self, R, d, q, T, RE, planes, S):
        me = {}
        for (c, n) in T:
            if ":" not in c:
                me[c] = max(me.get(c, 0), n)
        me = {c: n for c, n in me.items() if c in self.med and self.med[c]["cat"] != "vitrina"}
        per = lambda pre: [(c, T[c, n][0]) for (c, n) in T if c.startswith(pre)]
        res = [x for x in RE if x.get("tipo") == "res"]
        mio = {x["id"]: x for x in RE if x.get("tipo") == "reto" and x.get("by") == q}
        if d == "medallas":
            return len(me), None
        if d == "oros":
            return sum(n == 3 for n in me.values()), None
        if d == "categorias":
            return len({self.med[c]["cat"] for c in me}), None
        if d == "medallas_medio":
            return min(sum(self.med[c]["medio"] == x for c in me) for x in ("monte", "carretera")), None
        if d == "medallas_dia":
            k, ya = {}, {x["id"] for x in S[q] if x["i"] >= C.NOVATO}
            for (c, n), (_, r) in T.items():
                if r in ya and ":" not in c and c in me and not any((c, m) in T and T[c, m][1] != r for m in range(1, n)):
                    k.setdefault(r, set()).add(c)
            r = max(k, key=lambda r: len(k[r]), default=None)
            return (len(k[r]), next((x for x in S[q] if x["id"] == r), None)) if r else (0, None)
        if d == "planes":
            return sum(p["by"] == q for p in planes.values()), None
        if d == "plan_mio_otro":
            return len({p for u, rs in S.items() if u != q for r in rs for p in r.get("planes", []) if planes.get(p, {}).get("by") == q}), None
        if d == "retos":
            t = [x.get("ts") or 0 for x in res if x.get("by") == q] + [t for _, t in per("bot:") + per("pique:")]
            if R["ambito"] == "mes":
                k = {}
                for x in t:
                    a = time.strftime("%Y-%m", time.localtime(x))
                    k[a] = k.get(a, 0) + 1
                return max(k.values(), default=0), None
            return len(t), None
        if d in ("retos_creados", "retos_gente"):
            k = {}
            for x in res:
                if x.get("reto") in mio and x.get("by") != q:
                    k.setdefault(x["reto"], set()).add(x["by"])
            return len(k) if d == "retos_creados" else max(map(len, k.values()), default=0), None
        if d == "retos_ganados":
            n = 0
            for x in RE:
                if x.get("tipo") == "reto" and (x.get("b") or 9e99) + 86400 < self.ahora():
                    v = {y["by"]: y.get("v") or 0 for y in res if y.get("reto") == x["id"]}
                    n += len(v) > 1 and v.get(q, 0) == max(v.values())
            return n, None
        if d == "bot_semana":
            return len(per("bot:s")), None
        if d in ("bot_mes", "bot_todos"):
            k = {}
            for c, _ in per("bot:m" if d == "bot_mes" else "bot:s"):
                a = c.rsplit("-", 1)[0]
                k[a] = k.get(a, 0) + 1
            return sum(v >= 5 for v in k.values()) if d == "bot_todos" else max(k.values(), default=0) if R["ambito"] == "mes" else sum(k.values()), None
        if d == "pique":
            if R["si"].get("lado") == "envias":
                return self.base.sql("SELECT count(*) FROM picados p JOIN piques q ON q.id=p.id WHERE q.de=? AND p.quien!=? AND p.e='hecho'", (q, q))[0][0], None
            return self.base.sql("SELECT count(*) FROM picados p JOIN piques q ON q.id=p.id WHERE q.de!=? AND p.quien=? AND p.e='hecho'", (q, q))[0][0], None
        return self.muros[d[5:]].get(q, 0), None

    def hecho(self, i, u, q, r=None):
        self.base.sql("UPDATE picados SET e='hecho', t=? WHERE id=? AND quien=?", (r["fin"] if r else self.ahora(), i, u))
        if self.cuelga("hecho", u, f"hecho:{i}:{u}", {"n": q["n"], "de": q["de"], "ride": r and r["id"]}):
            for (o,) in self.base.sql("SELECT quien FROM picados WHERE id=? AND quien!=? AND e!='raja'", (i, u)):
                self.avisa(o, f"{self.nombre(u)} lo ha hecho", f"«{q['n']}». Te toca a ti.", "retos", f"hecho:{i}:{u}:{o}")

    def publica(self, S, tengo, nuevos, gente, res, ahora):
        """Lleva al muro las salidas nuevas y los cambios de nivel."""
        for q, rs in S.items():
            for r in rs:
                if r["ts"] < self.abierto - 14 * 86400:
                    continue
                n = self.cuelga("salida", q, "r:" + r["id"], {"ride": r["id"]}, max(r["fin"], min(r["visto"], ahora)))
                if n and r["ts"] > ahora - 4 * 86400 and r["visto"] >= self.abierto:
                    k = sum(1 for u, c, _, x in nuevos if u == q and x and x["id"] == r["id"] and ":" not in c)
                    self.avisa("*", f"{self.nombre(q)} ha salido en moto", f"{r['n']}: {corto(r['km'])} km" + (f", {corto(r['off'])} de off" if r["off"] >= 1 else "") + f" y flow de {r['flow']}." + (f" {k} medallas nuevas." if k > 1 else " Una medalla nueva." if k else ""), "grupo", "r:" + r["id"], q)
        for g in gente:
            k = "nivel:" + g["id"]
            a = self.meta(k)
            if a is None or int(a) != g["niv"]["i"]:
                self.meta(k, 0, g["niv"]["i"])
                if a is not None and int(a) < g["niv"]["i"]:
                    if self.cuelga("nivel", g["id"], f"{k}:{g['niv']['i']}", {"n": g["niv"]["n"], "i": g["niv"]["i"]}):
                        self.avisa("*", f"{g['n']} sube de nivel", f"Ahora es {g['niv']['n']}.", "grupo", f"{k}:{g['niv']['i']}", g["id"])
                        self.avisa(g["id"], f"Has subido a {g['niv']['n']}", "Mira en Grupo de dónde salen tus puntos.", "grupo", f"{k}:{g['niv']['i']}:yo")

    def sedas(self, ahora):
        """Quién le ha quitado a quién el mejor flow de un tramo. Solo lo de estos días: al medir salidas viejas no se avisa a nadie."""
        for r, q, t, v in self.tramos.robos:
            if r["ts"] > ahora - 4 * 86400 and r["visto"] >= self.abierto:
                c = f"oro:{r['id']}:{t['id']}:{q}"
                if self.cuelga("oro", r["by"], c, {"a": q, "tramo": t["n"], "k": "flow", "v": v, "tid": t["id"]}):
                    self.avisa(q, f"{self.nombre(r['by'])} te ha quitado un tramo", f"Ahora tiene el mejor flow en {t['n']}, con un {v}. Tocará volver.", "tramos", c)

    def agenda(self, S, gente, pts, suma, ahora, hoy):
        """Lo que toca por calendario: resumen del domingo, plan del finde y campeón del mes."""
        t = datetime.fromtimestamp(ahora)
        s = C.lunes(hoy) if t.weekday() == 6 and t.hour >= 20 else C.lunes(hoy) - timedelta(7) if t.weekday() == 0 and t.hour < 14 else None
        if s and ts(s + timedelta(7)) > self.abierto:
            a, b = ts(s), ts(s + timedelta(7))
            L = {q: [r for r in rs if a <= r["ts"] < b] for q, rs in S.items()}
            L = {q: rs for q, rs in L.items() if rs}
            if L:
                top = lambda f: max(((round(f(rs), 1), q) for q, rs in L.items()), default=(0, ""))
                P = {q: suma(pts[q], lambda t: a <= t < b)["n"] for q in pts}
                d = {"de": str(s), "km": round(sum(r["km"] for rs in L.values() for r in rs)), "off": round(sum(r["off"] for rs in L.values() for r in rs)), "sal": sum(map(len, L.values())), "gente": len(L),
                     "maskm": top(lambda rs: sum(r["km"] for r in rs)), "masoff": top(lambda rs: sum(r["off"] for r in rs)), "flow": top(lambda rs: max(r["flow"] or 0 for r in rs)), "alt": top(lambda rs: max(r["top"] or 0 for r in rs)),
                     "pts": sorted(((v, q) for q, v in P.items() if v), reverse=True)[:3], "retos": self.base.sql("SELECT count(*) FROM logros WHERE clave LIKE 'bot:%' AND t>=? AND t<?", (a, b))[0][0]}
                if self.cuelga("resumen", "", f"resumen:{s}", d):
                    self.avisa("*", "Así ha ido la semana", f"{d['sal']} {'salida' if d['sal'] == 1 else 'salidas'}, {corto(d['km'])} km y {corto(d['off'])} de off. " + (f"Manda {self.nombre(d['pts'][0][1])} con {d['pts'][0][0]} puntos." if d["pts"] else ""), "grupo", f"resumen:{s}")
            elif len(S) and self.cuelga("resumen", "", f"resumen:{s}", {"de": str(s), "km": 0, "off": 0, "sal": 0, "gente": 0}):
                self.avisa("*", "Semana en blanco", "Nadie ha sacado la moto. La que viene, sí.", "grupo", f"resumen:{s}")
        if t.weekday() == 4 and t.hour >= 16:
            self.avisa("*", "Plan para el finde", "Mira el tiempo que hará y qué reto te queda por hacer.", "finde", f"finde:{hoy}")
        if 1 + GRACIA <= hoy.day <= 12:
            m = (hoy.replace(day=1) - timedelta(1)).replace(day=1)
            if ts(hoy.replace(day=1)) > self.abierto and self.meta(f"campeon:{m:%Y-%m}") is None:
                P = sorted(((suma(L, lambda t: time.strftime("%Y-%m", time.localtime(t)) == f"{m:%Y-%m}")["n"], q) for q, L in pts.items()), reverse=True)
                P = [p for p in P if p[0]]
                self.meta(f"campeon:{m:%Y-%m}", 0, json.dumps(P[:3]))
                if P:
                    self.cuelga("campeon", P[0][1], f"campeon:{m:%Y-%m}", {"mes": f"{m:%Y-%m}", "pts": P[:3]})
                    self.avisa("*", f"{self.nombre(P[0][1])} gana el mes", f"Con {P[0][0]} puntos. Este mes se empieza de cero.", "ranking", f"campeon:{m:%Y-%m}")

    def tic(self):
        """Cada diez minutos, y nada más arrancar."""
        try:
            if self.cielo:
                self.cielo.mira()
        except Exception:
            traceback.print_exc()
        try:
            self.repasa()
        except Exception:
            traceback.print_exc()

    # ---------- lo que ve cada uno ----------
    def para(self, yo):
        with self.lock:
            e = self.estado if self.estado and self.ahora() - self.estado["t"] < 900 else self.repasa()
            ahora, hoy = self.ahora(), date.fromtimestamp(self.ahora())
            if not {p for p, _, _ in self.periodos(hoy)} <= {q["per"] for q in e["res"].values()}:      # ha empezado la semana o el mes y aún no están sus retos
                e = self.repasa()
            T = {q: {c[4:] for (c, _) in t if c.startswith("bot:")} for q, t in e["tengo"].items()}
            bot = {}
            for per, _, _ in self.periodos(hoy):
                L = [q for q in e["res"].values() if q["per"] == per]
                bot["sem" if per[0] == "s" else "mes"] = {"ini": L[0]["ini"], "fin": L[0]["fin"], "l": [{**{k: q[k] for k in ("id", "n", "tx", "dif", "dato", "meta", "pts", "equipo", "lugar", "junto") if k in q}, "v": round(q["total"] if "total" in q else q["v"].get(yo, 0), 1), "yo": round(q["v"].get(yo, 0), 1),
                                                                                      "p": self.sitio(q), "hecho": [u for u in T if q["id"] in T[u]]} for q in L]}
                bot["sem" if per[0] == "s" else "mes"].update(self.salida(L, hoy))
            finde = None
            if hoy.weekday() >= 3:
                sab = hoy if hoy.weekday() == 6 else hoy + timedelta(5 - hoy.weekday())
                hechos, visto = T.get(yo, set()), {x[2:] for r in e["S"].get(yo, []) for x in r["lug"] if x[:2] == "l:"}
                R = {q["lugar"]: q["n"] for q in e["res"].values() if q.get("lugar") and q["id"] not in hechos and q["ini"] <= ahora < q["fin"]}
                L = [p for p in self.lugares if BOT.abierto(p, sab, sab if hoy.weekday() == 6 else sab + timedelta(1))]
                C2 = [{**p, "por": R[p["id"]]} for p in L if p["id"] in R] + [p for pista, n in ((True, 3), (False, 1)) for p in sorted((p for p in L if bool(p.get("pista")) == pista and p["id"] not in R and p["id"] not in visto and p["km"][1] < 130), key=lambda p: sum(map(ord, p["id"])) * sab.toordinal() % 997)[:n]]
                finde = {"dias": [str(sab)] if hoy.weekday() == 6 else [str(sab), str(sab + timedelta(1))], "l": [{k: p[k] for k in ("id", "n", "p", "km", "alt", "por") if k in p} for p in C2]}
            return {"yo": yo, "t": round(ahora), "gente": e["gente"], "det": e["det"], "bot": bot, "finde": finde, "piques": self.mis_piques(yo, e), "muro": self.mira_muro(e), "cerca": self.cerca.get(yo, []), "act": [i for i, m in self.med.items() if m["cat"] != "raras"],
                    "camp": [{"mes": k[8:], "l": json.loads(v)} for k, v in self.base.sql("SELECT k, v FROM meta WHERE k LIKE 'campeon:%' ORDER BY k DESC LIMIT 12")], "lugares": [{"id": p["id"], "n": p["n"], "km": p["km"], **({} if BOT.abierto(p, hoy) else {"no": 1})} for p in self.lugares], "caras": CARAS}

    def salida(self, L, hoy):
        """La vuelta con la que salen casi todos los retos de una tanda, y el mejor día para hacerla de los que quedan con previsión."""
        v = next((q["vuelta"] for q in L if q.get("vuelta")), None)
        P = [p for i in (v or {}).get("l", []) for p in self.lugares if p["id"] == i]
        if not P:
            return {}
        ini, fin = date.fromtimestamp(L[0]["ini"]), date.fromtimestamp(L[0]["fin"]) - timedelta(1)
        o = {"vuelta": {"km": v["km"], "n": sum(bool(q.get("junto")) for q in L), "l": [{"id": p["id"], "n": p["n"], "p": p["p"]} for p in P]}}
        m = self.cielo and self.cielo.mejor(P, max(ini, hoy), min(fin, hoy + timedelta(10)))
        if m:
            o["cielo"] = {"d": str(m[0]), **dict(zip(("agua", "viento", "min", "max", "nieve"), m[1])), "malo": TI.malo(m[1])}
        if (fin - ini).days > 7 and L[0]["per"][0] == "s":
            o["sigue"] = 1
        return o

    def sitio(self, q):
        return next((p["p"] for p in self.lugares if p["id"] == q.get("lugar")), None)

    def mis_piques(self, yo, e):
        o = []
        for i, de, t, fin, j in self.base.sql("SELECT id, de, t, fin, json FROM piques WHERE fin>? ORDER BY t DESC", (self.ahora() - 30 * 86400,)):
            q, E = json.loads(j), dict(self.base.sql("SELECT quien, e FROM picados WHERE id=?", (i,)))
            V = {}
            if q["dato"]:
                for u, x in E.items():
                    if x in ("acepta", "hecho") and u in e["S"]:
                        V[u] = round(self.valor(q, [r for r in e["S"][u] if t <= r["ts"] < fin], e["A"][u])[0], 1)
            o.append({"id": i, "de": de, "t": round(t), "fin": round(fin), "n": q["n"], "tx": q.get("frase", ""), "meta": q["meta"], "tipo": q["tipo"], "lugar": q.get("lugar"), "e": E, "v": V, "p": self.sitio(q)})
        return o

    def mira_muro(self, e, tope=60):
        S = {r["id"]: r for rs in e["S"].values() for r in rs}
        M = self.base.sql("SELECT n, t, tipo, by, json FROM muro ORDER BY t DESC LIMIT ?", (tope,))
        N = {m[0] for m in M}
        reac, com, gan = {}, {}, {}
        for n, by, c in self.base.sql("SELECT n, by, e FROM reac ORDER BY t"):
            if n in N:
                reac.setdefault(n, {}).setdefault(c, []).append(by)
        for c, n, by, t, tx in self.base.sql("SELECT c, n, by, t, tx FROM coment ORDER BY t"):
            if n in N:
                com.setdefault(n, []).append({"c": c, "by": by, "t": round(t), "tx": tx})
        for q, T in e["tengo"].items():
            for (c, n), (_, r) in T.items():
                if r:
                    g = gan.setdefault(r, {"m": {}, "b": []})
                    if c.startswith("bot:"):
                        g["b"].append(e["res"][c[4:]]["n"] if c[4:] in e["res"] else "")
                    elif ":" not in c:
                        g["m"][c] = max(n, g["m"].get(c, 0))
        o = []
        for n, t, tipo, by, j in M:
            d = json.loads(j)
            if tipo == "salida":
                r = S.get(d["ride"])
                if not r:
                    continue
                g = gan.get(r["id"], {"m": {}, "b": []})
                d.update({"n": r["n"], "km": round(r["km"]), "off": round(r["off"]), "flow": r["flow"], "h": r["h"], "top": r["top"], "ts": r["ts"], "p": e["pts"].get(r["id"]), "dentro": r["dentro"], "vale": r["vale"], "con": list(r["con"]), "med": sorted(g["m"].items(), key=lambda x: -x[1]), "bot": [b for b in g["b"] if b], "tra": [[i, k, q, p, self.tramos.T[i]["n"]] for i, k, q, p in r["tra"]]})
            o.append({"id": n, "t": round(t), "tipo": tipo, "by": by, **{k: v for k, v in d.items() if k not in ("id", "t", "tipo", "by")}, "reac": reac.get(n, {}), "com": com.get(n, [])})
        return o

    def mapa(self):
        with self.lock:
            e = self.estado or self.repasa()
            return {q: sorted({c for r in rs for c in r["cuad"]}) for q, rs in e["S"].items()}

    def borra_muro(self, n):
        for q in ("reac", "coment", "muro"):
            self.base.sql(f"DELETE FROM {q} WHERE n=?", (n,))

    # ---------- lo que se manda desde el móvil ----------
    def avisos(self, yo, desde):
        u = self.base.sql("SELECT max(n) FROM avisos")[0][0] or 0
        if desde is None:
            return {"u": u, "l": []}
        L = self.base.sql("SELECT n, t, tit, tx, ir FROM avisos WHERE n>? AND (para=? OR para='*' AND no!=?) AND t>? ORDER BY n DESC LIMIT 8", (desde, yo, yo, self.ahora() - 2 * 86400))
        return {"u": u, "l": [dict(zip(("n", "t", "tit", "tx", "ir"), x)) for x in reversed(L)]}

    def pide(self, m, p, q, d):
        """Atiende /api/grupo/<p...>. Devuelve (estado, respuesta)."""
        yo = q.get("yo", "")
        if not re.fullmatch(r"[A-Za-z0-9_.-]{1,120}", yo):
            return 400, {"error": "quien"}
        if yo not in self.nombres and self.base.sql("SELECT 1 FROM moteros WHERE id=?", (yo,)):      # acaba de darse de alta
            self.repasa()
        if p[:1] == ["incidencias"]:
            return self.incid.pide(m, p[1:], yo, d)
        if m == "GET":
            if not p:
                return 200, self.para(yo)
            if p == ["avisos"]:
                return 200, self.avisos(yo, int(q["desde"]) if q.get("desde", "").isdigit() else None)
            if p == ["mapa"]:
                return 200, self.mapa()
            if p == ["calor"]:
                return 200, {**self.calor.pide(yo if q.get("de") == "yo" else ""), "tramos": [{"id": i, "n": t["n"], "l": t["linea"]} for i, t in self.tramos.T.items()]}
            if p[0] == "tramos" and len(p) < 3:
                with self.lock:
                    e = self.estado or self.repasa()
                    if len(p) == 1:
                        return 200, self.tramos.lista(yo, e["S"])
                    if p[1].isdigit() and int(p[1]) in self.tramos.T:
                        return 200, self.tramos.uno(int(p[1]), yo)
            return 404, {"error": "no existe"}
        with self.lock:
            if not self.estado:
                self.repasa()
            if p[:1] == ["tramos"] and len(p) == 2 and p[1].isdigit() and m == "PUT":
                i = int(p[1])
                if i not in self.tramos.T or not isinstance((d or {}).get("cerrado"), bool):
                    return 404, {"error": "no existe"}
                if yo not in self.nombres:
                    return 403, {"error": "quien"}
                self.tramos.cierra(i, yo, d["cerrado"])
                self.repasa()
                return 200, self.tramos.uno(i, yo)
            err = self.cambia(m, p, yo, d or {})
            if err:
                return err
            self.repasa()
            return 200, self.para(yo)

    def cambia(self, m, p, yo, d):
        no, tx = (404, {"error": "no existe"}), str(d.get("tx") or "").strip()[:500]
        n = int(p[1]) if len(p) == 2 and p[1].isdigit() and len(p[1]) < 15 else None
        if yo not in self.nombres:
            return 403, {"error": "quien"}
        if p == ["muro"] and m == "PUT":
            if not tx:
                return 400, {"error": "vacio"}
            i = str(d.get("id") or secrets.token_hex(6))[:40]
            if self.cuelga("dice", yo, "dice:" + yo + i, {"tx": tx}):
                self.avisa("*", self.nombre(yo), tx, "grupo", "dice:" + yo + i, yo)
            return None
        if p[:1] == ["muro"] and m == "DELETE" and n is not None:
            f = self.base.sql("SELECT by, tipo FROM muro WHERE n=?", (n,))
            if not f or f[0] != (yo, "dice"):
                return 403, {"error": "no es tuyo"}
            self.borra_muro(n)
            return None
        if p[:1] in (["reac"], ["coment"]) and n is not None and m == "PUT":
            f = self.base.sql("SELECT by, tipo, json FROM muro WHERE n=?", (n,))
            if not f:
                return no
            due = f[0][0]
            if p[0] == "reac":
                e = d.get("e")
                self.base.sql("DELETE FROM reac WHERE n=? AND by=?", (n, yo))
                if e in CARAS:
                    self.base.sql("INSERT INTO reac VALUES(?,?,?,?)", (n, yo, e, self.ahora()))
                    if due and due != yo:
                        self.avisa(due, f"{self.nombre(yo)} {e}", "Le ha gustado lo tuyo del muro.", "grupo", f"reac:{n}:{yo}")
                return None
            if not tx:
                return 400, {"error": "vacio"}
            self.base.sql("INSERT INTO coment(n, by, t, tx) VALUES(?,?,?,?)", (n, yo, self.ahora(), tx))
            c = self.base.sql("SELECT max(c) FROM coment")[0][0]
            for o in {due} | {x[0] for x in self.base.sql("SELECT DISTINCT by FROM coment WHERE n=?", (n,))}:
                if o and o != yo:
                    self.avisa(o, f"{self.nombre(yo)} ha comentado", tx, "grupo", f"com:{c}:{o}")
            return None
        if p[:1] == ["coment"] and n is not None and m == "DELETE":
            if not self.base.sql("SELECT 1 FROM coment WHERE c=? AND by=?", (n, yo)):
                return 403, {"error": "no es tuyo"}
            self.base.sql("DELETE FROM coment WHERE c=?", (n,))
            return None
        if p == ["pique"] and m == "PUT":
            return self.reta(yo, d)
        if p[:1] == ["pique"] and len(p) == 2:
            f = self.base.sql("SELECT de, fin, json FROM piques WHERE id=?", (p[1],))
            if not f:
                return no
            de, fin, j = f[0]
            q = json.loads(j)
            if m == "DELETE":
                if de != yo:
                    return 403, {"error": "no es tuyo"}
                for t in ("piques", "picados"):
                    self.base.sql(f"DELETE FROM {t} WHERE id=?", (p[1],))
                for (k,) in self.base.sql("SELECT n FROM muro WHERE clave=?", ("pique:" + p[1],)):
                    self.borra_muro(k)
                return None
            e, a = d.get("e"), dict(self.base.sql("SELECT quien, e FROM picados WHERE id=?", (p[1],)))
            if yo not in a or a[yo] == "hecho" or fin < self.ahora() and e != "raja":
                return 409, {"error": "tarde"}
            if e in ("acepta", "raja") and yo != de:
                self.base.sql("UPDATE picados SET e=?, t=? WHERE id=? AND quien=?", (e, self.ahora(), p[1], yo))
                self.cuelga(e, yo, f"{e}:{p[1]}:{yo}", {"n": q["n"], "de": de})
                self.avisa(de, f"{self.nombre(yo)} {'acepta tu reto' if e == 'acepta' else 'se raja'}", f"«{q['n']}»." + (" Ahora te toca a ti cumplirlo también." if e == "acepta" else " Que conste en el muro."), "retos", f"{e}:{p[1]}:{yo}")
                return None
            if e == "hecho" and q["tipo"] == "libre" and a[yo] == "acepta":
                self.hecho(p[1], yo, q)
                return None
            return 400, {"error": "formato"}
        return no

    def reta(self, yo, d):
        tipo, para = d.get("tipo"), [x for x in dict.fromkeys(d.get("para") or []) if x in self.nombres and x != yo]
        frase, i = str(d.get("frase") or "").strip()[:200], str(d.get("id") or "")
        if tipo not in PIQUES or not para or not re.fullmatch(r"[A-Za-z0-9_-]{6,60}", i):
            return 400, {"error": "formato"}
        if self.base.sql("SELECT 1 FROM piques WHERE id=?", (i,)):
            return None
        dato, amb, tope, tit = PIQUES[tipo]
        q = {"tipo": tipo, "dato": dato, "ambito": amb, "de": yo, "frase": frase, "meta": 1, "si": {}}
        if tipo == "lugar":
            p = next((p for p in self.lugares if p["id"] == d.get("lugar")), None)
            if not p or not BOT.abierto(p, date.fromtimestamp(self.ahora())):
                return 400, {"error": "lugar"}
            q.update({"n": tit.format(BOT.al(p["n"])), "lugar": p["id"], "si": {"sitio": "l:" + p["id"]}})
        elif tipo == "libre":
            q["n"] = str(d.get("n") or "").strip()[:80]
            if not q["n"]:
                return 400, {"error": "vacio"}
        else:
            try:
                q["meta"] = round(float(d.get("meta")))
            except (TypeError, ValueError):
                q["meta"] = 0
            if not 1 <= q["meta"] <= tope:
                return 400, {"error": "meta", "tope": tope}
            q["n"] = tit.format(corto(q["meta"]))
            if tipo == "flow":
                q["si"] = {"km_min": 30}
        if CORRER.search(q["n"] + " " + frase):
            return 422, {"error": "correr"}
        dias = max(1, min(60, int(d["dias"]) if str(d.get("dias", "")).isdigit() else 14))
        hoy = date.fromtimestamp(self.ahora())
        if tipo == "lugar":     # si el sitio se cierra antes, el reto acaba la víspera
            dias = next((k for k in range(1, dias) if not BOT.abierto(p, hoy + timedelta(k))), dias)
        fin = ts(hoy + timedelta(dias))
        self.base.sql("INSERT INTO piques VALUES(?,?,?,?,?)", (i, yo, self.ahora(), fin, json.dumps(q, ensure_ascii=False)))
        for x in para:
            self.base.sql("INSERT INTO picados VALUES(?,?,'nuevo',?)", (i, x, self.ahora()))
            self.avisa(x, f"{self.nombre(yo)} te reta", f"{q['n']}." + (f" «{frase}»" if frase else " ¿Aceptas o te rajas?"), "retos", f"pique:{i}:{x}")
        self.base.sql("INSERT INTO picados VALUES(?,?,'acepta',?)", (i, yo, self.ahora()))
        self.cuelga("pique", yo, "pique:" + i, {"n": q["n"], "para": para, "frase": frase, "pique": i})
        return None
