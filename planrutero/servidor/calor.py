"""El mapa de calor: por dónde pasa el grupo y cuántas veces, sin decir quién ni cuándo.

Se manda en cuadros de unos 55 m con el número de salidas que han pasado (hasta 9), nunca recorridos. Para que no se pueda adivinar de
dónde sale nadie, aunque salga cien veces del mismo sitio:
- Alrededor de cada principio y final se tapa 1 km a la redonda, en las salidas de todos, también en las que solo pasan por allí.
- El centro de lo tapado no es el sitio: está corrido entre 200 y 450 m hacia un lado al azar, que se sortea una vez y se guarda. Si
  se sorteara cada vez, o por cada salida, la media daría el sitio.
- Hasta 2,5 km del centro todo vale una pasada, para que lo más pisado no señale el camino a casa.
Tampoco se pinta por donde el mapa dice que está prohibido.
"""
import base64, json, math, random
from cuentas import metros

Z, JUNTOS, TAPA, IGUAL = 19, 250, 1000, 2500
N = 1 << Z


def cuadro(p):
    return int((p[0] + 180) / 360 * N), int((1 - math.asinh(math.tan(math.radians(p[1]))) / math.pi) / 2 * N)


class Calor:
    def __init__(self, g):
        self.g, self.mem, self.hecho = g, {}, {}
        g.base.sql("CREATE TABLE IF NOT EXISTS zonas(id INTEGER PRIMARY KEY, lon REAL, lat REAL, cx REAL, cy REAL)")
        g.base.sql("CREATE TABLE IF NOT EXISTS puntas(ride TEXT PRIMARY KEY, z TEXT)")

    def puntas(self):
        """Principio y final de cada salida. Se guardan aparte para no abrir todos los recorridos cada vez."""
        sql = self.g.base.sql
        for (i,) in sql("SELECT t.ride FROM trazos t LEFT JOIN puntas p ON p.ride=t.ride WHERE p.ride IS NULL"):
            z = self.g.traza(i)
            sql("INSERT INTO puntas VALUES(?,?)", (i, json.dumps([z[0][:2], z[-1][:2]] if z else [])))
        sql("DELETE FROM puntas WHERE ride NOT IN (SELECT ride FROM trazos)")
        return [p for (j,) in sql("SELECT z FROM puntas ORDER BY ride") for p in json.loads(j)]

    def sitios(self):
        """Dónde empieza o acaba alguna salida, todas las que hay."""
        self.zonas()
        return [list(p) for p in self.g.base.sql("SELECT lon, lat FROM zonas")]

    def zonas(self):
        sql, P, az = self.g.base.sql, self.puntas(), random.SystemRandom()
        H = sql("SELECT id, lon, lat, cx, cy FROM zonas")
        for z in H:
            if not any(metros(z[1:3], p) <= JUNTOS for p in P):     # ya no queda ninguna salida de ahí
                sql("DELETE FROM zonas WHERE id=?", (z[0],))
        H = sql("SELECT lon, lat, cx, cy FROM zonas")
        for p in P:
            if not any(metros(z[:2], p) <= JUNTOS for z in H):
                a, d = az.uniform(0, 2 * math.pi), az.uniform(200, 450) / 111195
                z = (*p, p[0] + math.cos(a) * d / math.cos(math.radians(p[1])), p[1] + math.sin(a) * d)
                sql("INSERT INTO zonas(lon, lat, cx, cy) VALUES(?,?,?,?)", z)
                H.append(z)
        return sorted((z[2], z[3]) for z in H)

    def casas(self, ride):
        """Centros, ya corridos, de lo que hay que tapar a los demás en una salida: donde empieza o acaba cualquier salida de la misma persona. None si no se sabe."""
        with self.g.lock:
            self.zonas()
            sql = self.g.base.sql
            if not sql("SELECT 1 FROM puntas WHERE ride=? AND z!='[]'", (ride,)):
                return None
            P = [p for (j,) in sql("SELECT z FROM puntas WHERE ride=? OR ride IN (SELECT ride FROM rasgos WHERE by=(SELECT by FROM rasgos WHERE ride=?))", (ride, ride)) for p in json.loads(j)]
            return [z[2:] for z in sql("SELECT lon, lat, cx, cy FROM zonas") if any(metros(z[:2], p) <= JUNTOS for p in P)]

    def de(self, i, zonas):
        """Cuadros de una salida: {cuadro: si está cerca de algo tapado}."""
        z, o = self.g.traza(i) or [], {}
        X = [q for q in zonas if z and min(p[0] for p in z) - .05 < q[0] < max(p[0] for p in z) + .05 and min(p[1] for p in z) - .05 < q[1] < max(p[1] for p in z) + .05]
        def pon(p):
            d = min((metros(p, q) for q in X), default=9e9)
            if d > TAPA:
                c = cuadro(p)
                o[c] = o.get(c, False) or d < IGUAL
        for a, b in zip(z, z[1:]):
            if a[3] in "-x" or b[3] in "-x" or metros(a, b) > 150:
                continue
            for k in (0, .5):
                pon((a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k))
        return o

    def pide(self, by=""):
        """{z, t: {"x/y" de zoom 12: base64 de (dx, dy, pasadas)}}. by: solo las salidas de esa persona."""
        g = self.g
        with g.lock:
            zonas = self.zonas()
            R = g.base.sql("SELECT r.ride, r.by, r.json FROM rasgos r JOIN trazos t ON t.ride=r.ride ORDER BY r.ride")
            firma = hash((tuple(zonas), tuple(r[0] for r in R)))
            if firma != self.hecho.get("firma"):
                self.hecho = {"firma": firma}
            if by not in self.hecho:
                n = {}
                self.mem = {k: v for k, v in self.mem.items() if k[1] == tuple(zonas)}
                for i, q, _ in R:
                    if by and q != by:
                        continue
                    k = (i, tuple(zonas))
                    if k not in self.mem:
                        self.mem[k] = self.de(i, zonas)
                    for c, junto in self.mem[k].items():
                        n[c] = 1 if junto else min(9, n.get(c, 0) + 1)
                T = {}
                for (x, y), v in sorted(n.items()):
                    T.setdefault(f"{x >> 7}/{y >> 7}", bytearray()).extend((x & 127, y & 127, v))
                self.hecho[by] = {"z": Z, "n": len({r[0] for r in R if not by or r[1] == by}), "t": {k: base64.b64encode(b).decode() for k, b in T.items()}}
            return {"v": str(firma), **self.hecho[by]}
