"""Incidencias en la ruta: barro, árboles caídos, tramos cortados y demás.

En marcha solo se marca el sitio con un botón. El GPX lo trae como <wpt> con <type>incidencia</type>, y quien lo marcó dice después en
PlanRutero qué pasó. Entonces la ve el grupo en el mapa hasta que caduca, hasta que alguien dice que ya no está, o más si alguien vuelve a
pasar y dice que sigue.

- Lo que está sin contestar solo lo ve quien lo marcó.
- Nunca se dice quién avisó, y el número que ven los demás no lleva a su salida.
- Como en el mapa de calor, lo que está a menos de 1 km de donde empieza o acaba una salida solo lo ve quien lo marcó. Tampoco se enseña
  mientras no se conozca el recorrido de la salida, porque no se sabe qué hay que tapar.
"""
import math, re, time
from calor import TAPA
from cuentas import metros

# días que dura cada una desde la última vez que alguien la vio. Los mismos tipos que TIPOS en web/incidencias.js
DIAS = {"hielo": 5, "vado": 7, "barro": 14, "gravilla": 14, "animales": 30, "otra": 30, "arbol": 60, "cortado": 90, "desprendimiento": 90, "piso": 90, "prohibido": 365}
JUNTAS = 80         # metros: dos avisos iguales más cerca que esto son el mismo
PASO = 40           # metros a los que se entiende que se ha pasado por ahí
PREGUNTA = 14       # días durante los que se pregunta a quien ha pasado
MAX = 60            # marcas por salida
DIA = 86400
CAMPOS = "n clave salida by lon lat t pista tipo nota visto fin cierra de".split()


def marcas(gpx):
    """Las incidencias de un GPX: [(número, lon, lat, hora, pista)]. Van antes del recorrido; los demás puntos no se tocan."""
    s = re.split(r"<(?:[\w-]+:)?trk\b", gpx.decode("utf-8", "replace"), maxsplit=1)[0]
    o = []
    for m in re.finditer(r"<(?:[\w-]+:)?wpt\b([^>]*)>(.*?)</(?:[\w-]+:)?wpt>", s, re.S):
        if not re.search(r"<(?:[\w-]+:)?type>\s*incidencia\s*<", m[2]):
            continue
        try:
            la, lo = (float(re.search(rf"\b{k}\s*=\s*[\"']\s*([-+\d.eE]+)", m[1])[1]) for k in ("lat", "lon"))
            h = re.search(r"<(?:[\w-]+:)?time>\s*(\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d)", m[2])[1]
            t = calendario(h)
        except (TypeError, ValueError, OverflowError):
            continue
        if not (abs(la) <= 90 and abs(lo) <= 180):
            continue
        k = re.search(r"<moto:incident\b[^>]*\bkind=\"(\w+)\"", m[2])
        o.append((len(o) + 1, round(lo, 6), round(la, 6), t, k[1] if k and k[1] in DIAS else None))
        if len(o) == MAX:
            break
    return o


def calendario(h):
    from calendar import timegm
    return timegm(time.strptime(h, "%Y-%m-%dT%H:%M:%S"))


class Incidencias:
    def __init__(self, g):
        self.g, self.sql, self.mem = g, g.base.sql, {}
        self.sql("CREATE TABLE IF NOT EXISTS incid(n INTEGER PRIMARY KEY AUTOINCREMENT, clave TEXT UNIQUE, salida TEXT, by TEXT, lon REAL, lat REAL, t REAL, pista TEXT, tipo TEXT, nota TEXT, visto REAL, fin REAL, cierra REAL, de INTEGER)")
        self.sql("CREATE TABLE IF NOT EXISTS incvisto(n INTEGER, by TEXT, e TEXT, t REAL, PRIMARY KEY(n, by))")

    def filas(self, si="1", a=()):
        return [dict(zip(CAMPOS, f)) for f in self.sql(f"SELECT {','.join(CAMPOS)} FROM incid WHERE {si} ORDER BY t", a)]

    # ---------- lo que llega con las salidas ----------
    def nueva(self, salida, by, gpx):
        with self.g.lock:
            for n, lon, lat, t, pista in marcas(gpx):
                # la misma salida grabada con TrailSync y con Rodybook a la vez
                if any(metros((f["lon"], f["lat"]), (lon, lat)) < 150 for f in self.filas("by=? AND salida!=? AND abs(t-?)<120", (by, salida, t))):
                    continue
                self.sql("INSERT OR IGNORE INTO incid(clave, salida, by, lon, lat, t, pista) VALUES(?,?,?,?,?,?,?)", (f"{salida}-{n}", salida, by, lon, lat, t, pista))

    def quita(self, salida):
        with self.g.lock:
            self.sql("DELETE FROM incvisto WHERE n IN (SELECT n FROM incid WHERE salida=?)", (salida,))
            self.sql("UPDATE incid SET de=NULL WHERE de IN (SELECT n FROM incid WHERE salida=?)", (salida,))
            self.sql("DELETE FROM incid WHERE salida=?", (salida,))

    # ---------- quién ve qué ----------
    def traza(self, salida):
        f = self.sql("SELECT ride FROM salidas WHERE id=? AND estado!='borrada'", (salida,))
        return self.g.traza(f[0][0]) if f and f[0][0] else None

    def hay(self, yo):
        """Las que están en marcha y puede ver esa persona."""
        L = self.filas("tipo IS NOT NULL AND tipo!='nada' AND cierra IS NULL AND de IS NULL AND fin>?", (self.g.ahora(),))
        zonas = self.g.calor.zonas() if L else []
        sabe = {i for (i,) in self.sql("SELECT s.id FROM salidas s JOIN trazos t ON t.ride=s.ride WHERE s.estado!='borrada'")}
        for f in L:
            f["sola"] = f["salida"] not in sabe or any(metros(z, (f["lon"], f["lat"])) <= TAPA for z in zonas)
        return [f for f in L if f["by"] == yo or not f["sola"]]

    def paso(self, ride, f):
        """Cuándo pasó una salida por una incidencia, o None."""
        k = (ride, f["n"])
        if k not in self.mem:
            if len(self.mem) > 20000:
                self.mem.clear()
            self.mem[k] = None
            p = (f["lon"], f["lat"])
            z, c = self.g.traza(ride) or [], math.cos(math.radians(p[1]))
            for a, b in zip(z, z[1:]):
                if abs(a[0] - p[0]) > .003 or abs(a[1] - p[1]) > .002 or a[3] == "-" or b[3] == "-" or metros(a, b) > 200:
                    continue
                u, v = (b[0] - a[0]) * c, b[1] - a[1]
                q = max(0, min(1, (((p[0] - a[0]) * c) * u + (p[1] - a[1]) * v) / (u * u + v * v or 1)))
                if metros((a[0] + (b[0] - a[0]) * q, a[1] + v * q), p) <= PASO:
                    self.mem[k] = b[2]
        return self.mem[k]

    def pasadas(self, yo, L):
        """{n: (hora, salida)} de las que esa persona ha pasado después de que alguien las viera, y aún no ha dicho si siguen."""
        o, ahora = {}, self.g.ahora()
        dicho = dict(self.sql("SELECT n, t FROM incvisto WHERE by=?", (yo,)))
        R = self.sql("SELECT ride, ts FROM rasgos WHERE by=? AND ts>? ORDER BY ts", (yo, ahora - (PREGUNTA + 1) * DIA))
        for f in L:
            for i, ts in R:
                t = self.paso(i, f) if ts > f["visto"] - 2 * DIA else None
                # media hora: el que avisa puede pasar dos veces, a la ida y a la vuelta
                if t and t > f["visto"] + 1800 and t > ahora - PREGUNTA * DIA and t > dicho.get(f["n"], 0):
                    o[f["n"]] = (t, i)
        return o

    def trozo(self, z, p):
        """El recorrido alrededor de un punto, para dibujarlo."""
        l = [q[:2] for q in z or [] if metros(q, p) < 450]
        return l[::math.ceil(len(l) / 60)] if l else []

    def lista(self, yo):
        with self.g.lock:
            dia = lambda t: time.strftime("%Y-%m-%d", time.localtime(t))
            L = self.hay(yo)
            P = self.pasadas(yo, L)
            V = dict(self.sql("SELECT n, count(*) FROM incvisto WHERE e='si' GROUP BY n"))
            T = {}
            pend = []
            for f in self.filas("by=? AND tipo IS NULL AND t>?", (yo, self.g.ahora() - 60 * DIA)):
                if f["salida"] not in T:
                    T[f["salida"]] = self.traza(f["salida"])
                pend.append({"clave": f["clave"], "salida": f["salida"], "p": [f["lon"], f["lat"]], "t": f["t"], "pista": f["pista"], "l": self.trozo(T[f["salida"]], (f["lon"], f["lat"]))})
            return {"l": [{"n": f["n"], "p": [f["lon"], f["lat"]], "tipo": f["tipo"], "nota": f["nota"] or "", "dia": dia(f["t"]), "visto": dia(f["visto"]), "fin": dia(f["fin"]), "si": V.get(f["n"], 0),
                           **({"clave": f["clave"], "salida": f["salida"], "t": f["t"], "sola": f["sola"]} if f["by"] == yo else {})} for f in L],
                    "pend": pend, "pasa": [{"n": n, "t": t, "l": self.trozo(self.g.traza(i), next((f["lon"], f["lat"]) for f in L if f["n"] == n))} for n, (t, i) in P.items()]}

    # ---------- lo que se contesta ----------
    def pide(self, m, p, yo, d):
        if yo not in self.g.nombres:
            return 403, {"error": "quien"}
        if m == "GET" and not p:
            return 200, self.lista(yo)
        if m != "PUT" or len(p) != 1:
            return 404, {"error": "no existe"}
        with self.g.lock:
            e = self.sigue(yo, int(p[0]), d or {}) if p[0].isdigit() and len(p[0]) < 15 else self.dice(yo, p[0], d or {})
            return e or (200, self.lista(yo))

    def dice(self, yo, clave, d):
        """Quien la marcó dice qué pasó, o lo cambia. Puede llegar antes que el GPX, así que trae también el sitio."""
        tipo, nota = d.get("tipo"), re.sub(r"\s+", " ", str(d.get("nota") or "")).strip()[:120]
        m = re.fullmatch(r"([A-Za-z0-9_-]{8,80})-(\d{1,3})", clave)
        if tipo not in DIAS and tipo != "nada" or not m or tipo == "otra" and not nota:
            return 400, {"error": "formato"}
        f = self.filas("clave=?", (clave,))
        if not f:
            p, t = d.get("p"), d.get("t")
            num = lambda x: isinstance(x, (int, float)) and not isinstance(x, bool) and math.isfinite(x)
            if not (isinstance(p, list) and len(p) == 2 and all(map(num, p)) and abs(p[0]) <= 180 and abs(p[1]) <= 90 and num(t) and 0 < t <= self.g.ahora() + DIA) or not 0 < int(m[2]) <= MAX:
                return 400, {"error": "formato"}
            s = self.sql("SELECT by, estado FROM salidas WHERE id=?", (m[1],))
            if s and (s[0][0] != yo or s[0][1] == "borrada"):
                return 403, {"error": "no es tuya"}
            self.sql("INSERT INTO incid(clave, salida, by, lon, lat, t) VALUES(?,?,?,?,?,?)", (clave, m[1], yo, round(p[0], 6), round(p[1], 6), t))
            f = self.filas("clave=?", (clave,))
        f = f[0]
        if f["by"] != yo:
            return 403, {"error": "no es tuya"}
        self.sql("UPDATE incid SET tipo=?, nota=?, visto=t, fin=t+?, cierra=NULL, de=NULL WHERE n=?", (tipo, nota, DIAS.get(tipo, 0) * DIA, f["n"]))
        self.sql("DELETE FROM incvisto WHERE n=?", (f["n"],))
        # si ya había una igual en el mismo sitio, esta vale como que sigue ahí
        o = next((o for o in self.hay(yo) if o["n"] != f["n"] and o["tipo"] == tipo != "otra" and metros((o["lon"], o["lat"]), (f["lon"], f["lat"])) < JUNTAS), None)
        if o and tipo != "nada":
            self.sql("UPDATE incid SET de=? WHERE n=?", (o["n"], f["n"]))
            self.confirma(yo, o, f["t"])

    def confirma(self, yo, f, t):
        t = max(t, f["visto"])
        self.sql("UPDATE incid SET visto=?, fin=? WHERE n=?", (t, t + DIAS[f["tipo"]] * DIA, f["n"]))
        self.sql("INSERT OR REPLACE INTO incvisto VALUES(?,?,'si',?)", (f["n"], yo, self.g.ahora()))

    def sigue(self, yo, n, d):
        """Alguien que ha pasado dice si sigue ahí: si, no o nose."""
        e, L = d.get("e"), self.hay(yo)
        f = next((f for f in L if f["n"] == n), None)
        if not f:
            return 404, {"error": "no existe"}
        if e not in ("si", "no", "nose"):
            return 400, {"error": "formato"}
        if e == "si":
            self.confirma(yo, f, self.pasadas(yo, [f]).get(n, (self.g.ahora(),))[0])
            return None
        self.sql("INSERT OR REPLACE INTO incvisto VALUES(?,?,?,?)", (n, yo, e, self.g.ahora()))
        if e == "no":
            self.sql("UPDATE incid SET cierra=? WHERE n=? OR de=?", (self.g.ahora(), n, n))
