"""El bot de sitios: cada noche amplía una base propia con lugares que merecen una parada en moto y con bares y restaurantes moteros.

La base es datos/sitios.db y las fotos van a datos/sitios-fotos. Cada noche baja el mapa de alguna comunidad, de más cerca a más lejos de Castro
Urdiales, saca lo que interesa (osm_pbf.py) y completa unos cuantos trozos de un grado con descripción y foto. Al acabar España vuelve a empezar, una
vez al mes. Si el PC estaba apagado a esa hora, lo hace al encenderse. Un fallo de red no borra nada: lo que no salga hoy se repite otro día.

De dónde sale cada cosa, siempre de sitios que dejan usarlo con programas:
- Qué hay y dónde: OpenStreetMap (ODbL), con los mapas por comunidad de Geofabrik, que están para eso. Overpass no vale: no quieren que lo usen
  aplicaciones, y bloquean. «Motero» (m=2) solo si lo dice el propio nombre o la ficha de OpenStreetMap.
- Cuánto se conoce y qué foto tiene: Wikidata (CC0). Descripción: el principio de su artículo de Wikipedia (CC BY-SA), o una hecha con los datos.
- Fotos: Wikimedia Commons, solo con licencia libre, y siempre con autor y licencia. Si no hay, va sin foto.
- sitios_semilla.json: los elegidos a mano, con la página que los recomienda. Mandan sobre lo que encuentre el bot.

La posición y las rutas de la gente no pasan por aquí: el móvil se baja la base entera y busca él lo que cae cerca.
"""
import gzip, hashlib, html, json, math, os, re, secrets, subprocess, sys, threading, time, unicodedata, urllib.error, urllib.parse, urllib.request
from datetime import datetime, timedelta
from pathlib import Path

AQUI = Path(__file__).resolve().parent
HORA = 3                   # de madrugada, hora del PC
TROZOS, MAPAS = 14, 1       # trozos y mapas por noche
PRIMERA = 30, 3            # y la primera vez, para empezar con algo
TOPE = 3 * 3600            # lo que puede durar una noche
POR_TROZO = 50             # sitios de ver, los más conocidos; los de comer van todos
CASA = (-3.22, 43.38)
ANCHO_FOTO = 500           # uno de los tamaños que Wikimedia ya tiene hechos
AGENTE = "PlanRuteroBot/1.0 (bot de un grupo de motos; Python-urllib)"
GEOFABRIK = "https://download.geofabrik.de/"
# comunidad -> provincias, de más cerca a más lejos
REGIONES = {"cantabria": "S", "pais-vasco": "BI SS VI", "castilla-y-leon": "AV BU LE P SA SG SO VA ZA", "la-rioja": "LO", "asturias": "O", "navarra": "NA", "aragon": "HU TE Z", "madrid": "M", "galicia": "C LU OU PO",
            "cataluna": "B GI L T", "castilla-la-mancha": "AB CR CU GU TO", "valencia": "A CS V", "extremadura": "BA CC", "murcia": "MU", "andalucia": "AL CA CO GR H J MA SE", "islas-baleares": "PM", "ceuta": "CE", "melilla": "ML",
            "canary-islands": "GC TF"}
DE_PROV = {p: r for r, L in REGIONES.items() for p in L.split()}
INE = dict(zip(range(1, 53), "VI AB A AL AV BA PM B BU CC CA CS CR CO C CU GI GR GU SS H HU J LE L LO LU M MA MU NA OU O P GC PO SA TF S SG SE SO T TE TO V VA BI ZA Z CE ML".split()))
LIBRE = re.compile(r"(CC0|CC[ -]BY(-SA)?([ -]\d|$)|Public domain|PD\b)", re.I)
MOTERO = re.compile(r"\b(moter[oa]s?|motoristas?|bikers?|motards?)\b", re.I)
COMEDOR = ("bar", "pub", "cafe", "restaurant", "fast_food", "biergarten")
FICHA = ("motorcycle:friendly", "motorcycle_friendly", "biker_friendly", "bikers")
TIPOS = {"puerto": "Puerto", "mirador": "Mirador", "cascada": "Cascada", "castillo": "Castillo", "monasterio": "Monasterio", "puente": "Puente", "cueva": "Cueva", "arco": "Arco natural", "presa": "Presa",
         "faro": "Faro", "ruinas": "Ruinas", "ermita": "Ermita", "pueblo": "Pueblo", "bosque": "Bosque", "manantial": "Manantial", "museo": "Museo de motos", "circuito": "Circuito", "monumento": "Monumento motero", "bar": "Bar", "cafe": "Cafetería", "restaurante": "Restaurante"}


def llano(s):
    return re.sub(r"[^a-z0-9]+", " ", unicodedata.normalize("NFD", s.lower()).encode("ascii", "ignore").decode()).strip()


def km(a, b):
    return math.hypot((a[0] - b[0]) * math.cos(math.radians((a[1] + b[1]) / 2)), a[1] - b[1]) * 111.195


def toca(ahora, ultima):
    """Si falta la pasada de la última noche. Vale también al encender el PC de día: la noche que se saltó sigue pendiente."""
    d = datetime.fromtimestamp(ahora)
    t = d.replace(hour=HORA, minute=0, second=0, microsecond=0)
    if t > d:
        t -= timedelta(days=1)
    return ultima < t.timestamp()


class Ocupado(Exception):
    """La web pide que se espere, o no responde."""


class Red:
    """Peticiones de una en una y sin prisa. Si la web dice que se espere, se espera lo que diga."""
    def __init__(self, pausa=1.0, duerme=time.sleep):
        self.pausa, self.duerme = pausa, duerme

    def pide(self, url, datos=None, tope=40 << 20, veces=6):
        for n in range(veces):
            self.duerme(self.pausa)
            try:
                q = urllib.request.Request(url, urllib.parse.urlencode(datos).encode() if datos else None, {"User-Agent": AGENTE, "Accept-Encoding": "gzip"})
                with urllib.request.urlopen(q, timeout=120) as r:
                    b = r.read(tope + 1)
                    if len(b) > tope:
                        raise ValueError("demasiado grande")
                    return gzip.decompress(b) if r.headers.get("Content-Encoding") == "gzip" else b
            except urllib.error.HTTPError as e:
                if e.code not in (429, 500, 502, 503, 504):
                    raise
                espera = e.headers.get("Retry-After") or ""
                espera = int(espera) if espera.isdigit() else 0
            except (OSError, EOFError):
                espera = 0
            if espera > 900:
                break
            if n < veces - 1:
                self.duerme(max(espera, 5 * 2 ** n))
        raise Ocupado(urllib.parse.urlsplit(url).netloc)

    def archivo(self, url, f):
        """Baja un archivo grande a disco. Si se corta, no deja nada."""
        x = Path(str(f) + ".parte")
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": AGENTE}), timeout=120) as r, x.open("wb") as o:
                total, n = int(r.headers.get("Content-Length") or 0), 0
                for b in iter(lambda: r.read(1 << 18), b""):
                    n += o.write(b)
                    if n > 900 << 20:
                        raise ValueError("demasiado grande")
            if total and n != total:
                raise Ocupado("descarga cortada")
            x.replace(f)
        finally:
            x.unlink(missing_ok=True)

    def json(self, url, datos=None, **k):
        return json.loads(self.pide(url, datos, **k))

    def wiki(self, sitio, **q):
        d = self.json(f"https://{sitio}/w/api.php", {"format": "json", "formatversion": 2, **q})
        if "error" in d:
            raise Ocupado(sitio + ": " + str(d["error"].get("code")))
        return d


class Municipios:
    """En qué municipio y provincia cae un punto, con los límites de municipios.json.gz."""
    def __init__(self, archivo=AQUI / "municipios.json.gz"):
        d = json.loads(gzip.decompress(Path(archivo).read_bytes()))
        (ex, ey), (ox, oy) = d["transform"]["scale"], d["transform"]["translate"]
        A = []
        for a in d["arcs"]:
            x = y = 0
            L = []
            for u, v in a:
                x, y = x + u, y + v
                L.append((x * ex + ox, y * ey + oy))
            A.append(L)
        self.q = {}      # cuadro de una décima de grado -> [(caja, anillo, municipio, provincia, código)]
        for id_, n, P in d["m"]:
            for anillos in P:
                R = []
                for i in anillos[0]:
                    R += A[i] if i >= 0 else A[~i][::-1]
                X, Y = zip(*R)
                c = (min(X), min(Y), max(X), max(Y))
                for i in range(math.floor(c[0] * 10), math.floor(c[2] * 10) + 1):
                    for j in range(math.floor(c[1] * 10), math.floor(c[3] * 10) + 1):
                        self.q.setdefault((i, j), []).append((c, R, n, INE.get(int(id_[:2]), ""), id_[:2]))

    def en(self, p):
        """(municipio, provincia). Vale pegado a la costa: un faro puede caer fuera del dibujo."""
        cerca = [(0, 0)] + [(a * r, b * r) for r in (.005, .02) for a, b in ((1, 0), (-1, 0), (0, .75), (0, -.75))]
        for a, b in cerca:
            x, y = p[0] + a, p[1] + b
            for c, R, n, k, id_ in self.q.get((math.floor(x * 10), math.floor(y * 10)), ()):
                if c[0] <= x <= c[2] and c[1] <= y <= c[3]:
                    s, (u, v) = False, R[-1]
                    for q, w in R:
                        if (w > y) != (v > y) and x < (u - q) * (y - w) / (v - w) + q:
                            s = not s
                        u, v = q, w
                    if s and (k or id_ == "54"):
                        return n, k
                    if s and len(cerca) == 9:      # terreno de varios pueblos: vale el más cercano
                        cerca += [(a * r, b * r) for r in (.04, .07, .1, .15) for a, b in ((1, 0), (-1, 0), (0, .75), (0, -.75))]
        return "", ""


def tipo(t):
    """El tipo de un elemento de OpenStreetMap por sus etiquetas, o None si no interesa."""
    a = t.get("amenity")
    if a in COMEDOR:
        return {"bar": "bar", "pub": "bar", "biergarten": "bar", "cafe": "cafe"}.get(a, "restaurante")
    if t.get("access") in ("private", "no") or any(k.startswith(("disused:", "abandoned:")) for k in t):
        return None
    if t.get("tourism") == "museum":
        return "museo" if re.search(r"\bmoto", t.get("name", ""), re.I) else None
    if t.get("leisure") == "track":
        return "circuito" if re.search("motor|motocross", t.get("sport", "")) else None
    h = t.get("historic")
    if h in ("memorial", "monument"):
        return "monumento" if MOTERO.search(t.get("name", "")) else None
    return ("mirador" if t.get("tourism") == "viewpoint" else {"waterfall": "cascada", "dam": "presa"}.get(t.get("waterway")) or {"cave_entrance": "cueva", "arch": "arco"}.get(t.get("natural"))
            or ("faro" if t.get("man_made") == "lighthouse" else {"castle": "castillo", "fort": "castillo", "monastery": "monasterio", "bridge": "puente", "aqueduct": "puente", "ruins": "ruinas", "archaeological_site": "ruinas"}.get(h))
            or ("puerto" if t.get("mountain_pass") == "yes" else None))


def es_motero(t):
    return any(t.get(k) in ("yes", "designated", "customary") for k in FICHA) or bool(MOTERO.search(t.get("name", "") + " " + t.get("description", "")))


def alto(t):
    m = re.fullmatch(r"(\d{1,4})([.,]\d+)?\s*m?", t.get("ele", "").strip())
    return int(m[1]) if m else 0


def enlace(u):
    u = (u or "").split(";")[0].strip()
    return u if re.match(r"https?://[^\s\"'<>]+$", u) and len(u) < 300 else ""


def telefono(t):
    x = (t.get("phone") or t.get("contact:phone") or t.get("mobile") or "").split(";")[0].strip()
    return x if re.fullmatch(r"\+?[\d ()./-]{9,24}", x) else ""


def corta(s, tope=420):
    """El principio de un texto, acabado en frase entera."""
    s = re.sub(r"\s*\[\d+\]", "", re.sub(r"\s+", " ", re.sub("[\u200b-\u200f\ufeff]", "", s))).strip()
    s = re.sub(r"\s*\(\s*[,;]?\s*\)", "", s)
    if len(s) <= tope:
        return s
    c = [m.end() for m in re.finditer(r"(?<!\b[A-ZÁÉÍÓÚ])(?<!\b(?:a|d|s)\. C)[.!?](?= [A-ZÁÉÍÓÚ¿¡«])", s[:tope])]
    return s[:c[-1]] if c and c[-1] > 60 else s[:tope].rsplit(" ", 1)[0].rstrip(",;:") + "…"


def sin_html(s, tope=80):
    s = re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]*>", " ", s or ""))).strip()
    return s if len(s) <= tope else s[:tope - 1].rstrip() + "…"


class Sitios(threading.Thread):
    def __init__(self, datos, municipios=None, ahora=time.time, red=None, semilla=AQUI / "sitios_semilla.json"):
        super().__init__(daemon=True)
        import sqlite3
        self.ahora, self.red, self.lock = ahora, red or Red(), threading.RLock()
        self.dir = Path(datos)
        self.fotos = self.dir / "sitios-fotos"
        self.fotos.mkdir(exist_ok=True)
        self.con = sqlite3.connect(str(Path(datos) / "sitios.db"), check_same_thread=False)
        self.sql("PRAGMA journal_mode=WAL")
        # rev: número de cambio, para que el móvil pida solo lo nuevo. baja: ya no está. mano: viene de la semilla
        self.sql("CREATE TABLE IF NOT EXISTS sitios(id TEXT PRIMARY KEY, rev INTEGER NOT NULL, baja INTEGER DEFAULT 0, mano INTEGER DEFAULT 0, trozo TEXT, osm TEXT, wd TEXT, json TEXT NOT NULL)")
        self.sql("CREATE INDEX IF NOT EXISTS por_rev ON sitios(rev)")
        self.sql("CREATE TABLE IF NOT EXISTS mapas(r TEXT PRIMARY KEY, t REAL DEFAULT 0, intento REAL DEFAULT 0)")
        self.sql("CREATE TABLE IF NOT EXISTS osm(id TEXT PRIMARY KEY, trozo TEXT, lon REAL, lat REAL, tags TEXT)")      # lo que interesa del mapa, antes de completarlo
        self.sql("CREATE INDEX IF NOT EXISTS por_trozo ON osm(trozo)")
        self.sql("CREATE TABLE IF NOT EXISTS trozos(z TEXT PRIMARY KEY, t REAL DEFAULT 0, intento REAL DEFAULT 0, h TEXT DEFAULT '')")      # t: cuándo se completó; 0 nunca, 1 ha cambiado desde entonces
        self.sql("CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY, v TEXT)")
        if "pv" not in {c[1] for c in self.sql("PRAGMA table_info(trozos)")}:
            self.sql("ALTER TABLE trozos ADD COLUMN pv TEXT")      # provincias que toca
        self.mun = municipios or Municipios()
        for c in REGIONES:
            self.sql("INSERT OR IGNORE INTO mapas(r) VALUES(?)", (c,))
        self.base = self.meta("base") or self.meta("base", pon=secrets.token_hex(6))      # si se empieza de cero, el móvil lo nota
        self.siembra(semilla)
        self.situa()

    def sql(self, q, a=()):
        with self.lock, self.con:
            return self.con.execute(q, a).fetchall()

    def meta(self, k, d=None, pon=None):
        if pon is not None:
            self.sql("INSERT OR REPLACE INTO meta VALUES(?,?)", (k, str(pon)))
            return pon
        f = self.sql("SELECT v FROM meta WHERE k=?", (k,))
        return f[0][0] if f else d

    def region(self, p):
        return DE_PROV.get(self.mun.en(p)[1], "")

    def situa(self):
        """Pone municipio y provincia a lo que se guardó antes de que se apuntaran."""
        for i, t in self.sql("SELECT id, json FROM sitios WHERE baja=0 AND json NOT LIKE '%\"pv\":%'"):
            d = json.loads(t)
            d["mu"], d["pv"] = self.mun.en(d["p"])
            with self.lock:
                self.sql("UPDATE sitios SET json=?, rev=(SELECT MAX(rev)+1 FROM sitios) WHERE id=?", (json.dumps(d, ensure_ascii=False, separators=(",", ":")), i))
        for (z,) in self.sql("SELECT z FROM trozos WHERE t=0 AND pv IS NULL"):
            self.sql("UPDATE trozos SET pv=? WHERE z=?", (" ".join(sorted({self.mun.en(p)[1] for p in self.sql("SELECT lon, lat FROM osm WHERE trozo=?", (z,))})), z))

    def falta(self):
        """Provincias en las que el bot aún no ha terminado su primera pasada."""
        o = {k for (r,) in self.sql("SELECT r FROM mapas WHERE t=0") for k in REGIONES.get(r, "").split()}
        for (v,) in self.sql("SELECT pv FROM trozos WHERE t=0"):
            o.update((v or "").split())
        return sorted(o)

    # ---------- la base ----------
    def pon(self, id_, d, trozo="", osm="", wd="", mano=0):
        """Guarda un sitio, con su municipio y su provincia. Solo cuenta como cambio si algo es distinto."""
        if "pv" not in d:
            d = dict(d)
            d["mu"], d["pv"] = self.mun.en(d["p"])
        t = json.dumps(d, ensure_ascii=False, separators=(",", ":"))
        with self.lock:
            v = self.sql("SELECT json, baja FROM sitios WHERE id=?", (id_,))
            if v and v[0] == (t, 0):
                self.sql("UPDATE sitios SET trozo=?, osm=?, wd=?, mano=? WHERE id=?", (trozo, osm, wd, mano, id_))
                return False
            self.sql("INSERT OR REPLACE INTO sitios(id, rev, baja, mano, trozo, osm, wd, json) VALUES(?,(SELECT COALESCE(MAX(rev),0)+1 FROM sitios),0,?,?,?,?,?)", (id_, mano, trozo, osm, wd, t))
        return True

    def quita(self, id_):
        with self.lock:
            self.sql("UPDATE sitios SET baja=1, rev=(SELECT MAX(rev)+1 FROM sitios) WHERE id=? AND baja=0", (id_,))

    def lista(self, desde=0, tope=1000):
        """Lo que ha cambiado desde la revisión que tiene el móvil."""
        f = self.sql("SELECT id, rev, baja, json FROM sitios WHERE rev>? ORDER BY rev LIMIT ?", (desde, tope + 1))
        mas, f = len(f) > tope, f[:tope]
        sin = {z.split("|")[0] for (z,) in self.sql("SELECT z FROM trozos WHERE t=0")}
        h, t = sum(r not in sin for (r,) in self.sql("SELECT r FROM mapas WHERE t>0")), len(REGIONES)
        return {"base": self.base, "rev": f[-1][1] if f else desde, "mas": mas, "hechas": h, "zonas": t, "falta": self.falta(), "fuera": [i for i, _, b, _ in f if b], "s": [{"id": i, **json.loads(j)} for i, _, b, j in f if not b]}

    def foto(self, id_):
        f = self.sql("SELECT json FROM sitios WHERE id=? AND baja=0", (id_,))
        a = f and json.loads(f[0][0]).get("foto")
        try:
            b = (self.fotos / a["f"]).read_bytes() if a else None
        except OSError:
            return None
        return ("image/png" if b[:4] == b"\x89PNG" else "image/jpeg", b) if b else None

    def siembra(self, archivo):
        """Mete los elegidos a mano. Solo cuando la lista ha cambiado."""
        try:
            b = Path(archivo).read_bytes()
        except OSError:
            return
        h = hashlib.sha256(b).hexdigest()
        if self.meta("semilla") == h:
            return
        L = json.loads(b)
        viejos = {i: json.loads(j).get("foto") for i, j in self.sql("SELECT id, json FROM sitios WHERE mano=1")}
        for s in L:
            s = dict(s)
            i, osm, wd = s.pop("id"), s.pop("osm", ""), s.pop("wd", "")
            if viejos.get(i):
                s["foto"] = viejos[i]
            self.pon(i, s, "", osm, wd, 1)
            for (o,) in self.sql("SELECT id FROM sitios WHERE mano=0 AND baja=0 AND (osm=? AND osm!='' OR wd=? AND wd!='')", (osm, wd)):
                self.quita(o)
        for i in set(viejos) - {s["id"] for s in L}:
            self.quita(i)
            self.sql("UPDATE sitios SET mano=0, osm='', wd='' WHERE id=?", (i,))
        self.meta("semilla", pon=h)

    # ---------- buscar ----------
    def mapa(self, r):
        """Baja el mapa de una comunidad y apunta lo que interesa. Lo que ha cambiado queda pendiente de completar."""
        mano = [(i, o, json.loads(j)) for i, o, j in self.sql("SELECT id, osm, json FROM sitios WHERE mano=1 AND osm!=''")]
        mano = [m for m in mano if self.region(m[2]["p"]) == r]
        L = [e for e in self.extrae(r, [o for _, o, _ in mano]) if self.region(e[1:3]) == r]
        antes = self.sql("SELECT COUNT(*) FROM osm WHERE trozo LIKE ?", (r + "|%",))[0][0]
        if not L or len(L) < antes * .6:
            raise ValueError(f"mapa raro: {len(L)} sitios y antes {antes}")
        E = {e[0]: e[3] for e in L}
        for i, o, j in mano:      # un bar elegido a mano que ya no está en el mapa, o que ha dejado de ser un bar, ha cerrado. Si vuelve, vuelve
            if o not in E or not tipo(E[o]):
                self.quita(i)
            else:
                t = E[o]
                j.update({a: b for a, b in (("tel", telefono(t)), ("web", enlace(t.get("website") or t.get("contact:website")))) if b})
                self.pon(i, j, "", o, "", 1)
        Z = {z: [] for (z,) in self.sql("SELECT z FROM trozos WHERE z LIKE ?", (r + "|%",))}
        PV = {}
        for e in sorted(L):
            PV.setdefault(f"{r}|{math.floor(e[1])},{math.floor(e[2])}", set()).add(self.mun.en(e[1:3])[1])
            Z.setdefault(f"{r}|{math.floor(e[1])},{math.floor(e[2])}", []).append(e)
        with self.lock, self.con:
            self.con.execute("DELETE FROM osm WHERE trozo LIKE ?", (r + "|%",))
            for z, E in Z.items():
                h = hashlib.sha256(json.dumps(E, ensure_ascii=False, sort_keys=True).encode()).hexdigest()
                self.con.executemany("INSERT OR REPLACE INTO osm VALUES(?,?,?,?,?)", [(i, z, x, y, json.dumps(t, ensure_ascii=False)) for i, x, y, t in E])
                self.con.execute("INSERT OR IGNORE INTO trozos(z) VALUES(?)", (z,))
                self.con.execute("UPDATE trozos SET pv=? WHERE z=?", (" ".join(sorted(PV.get(z, ()))), z))
                self.con.execute("UPDATE trozos SET t=MIN(t, 1), h=? WHERE z=? AND h!=?", (h, z, h))
        return len(L)

    def extrae(self, r, pedidos):
        """Lo que interesa del mapa de una comunidad. Se hace en otro proceso, con prioridad baja, para no frenar el servidor."""
        f, s = self.dir / "sitios-mapa.pbf", self.dir / "sitios-mapa.json"
        try:
            self.red.archivo(GEOFABRIK + ("africa/" if r == "canary-islands" else "europe/spain/") + r + "-latest.osm.pbf", f)
            q = subprocess.run([sys.executable, str(AQUI / "osm_pbf.py"), str(f), str(s), *pedidos], capture_output=True, timeout=3600, creationflags=0x08004000 if os.name == "nt" else 0)
            if q.returncode:
                raise RuntimeError(q.stderr.decode("utf-8", "replace")[-200:])
            return json.loads(s.read_text(encoding="utf-8"))
        finally:
            f.unlink(missing_ok=True)
            s.unlink(missing_ok=True)

    def trozo(self, z):
        """Completa los sitios de un trozo. Si algo falla por el camino salta la excepción y no se ha tocado nada."""
        mano = [(w, json.loads(j)) for w, j in self.sql("SELECT wd, json FROM sitios WHERE mano=1 AND baja=0")]
        vale, wds = {o for (o,) in self.sql("SELECT osm FROM sitios WHERE mano=1")}, {w for w, _ in mano if w}
        cerca = lambda p, n: any(km(p, j["p"]) < .4 and (llano(n) in llano(j["n"]) or llano(j["n"]) in llano(n)) for _, j in mano)
        W, S = {}, []
        for id_, x, y, t in self.sql("SELECT id, lon, lat, tags FROM osm WHERE trozo=? ORDER BY id", (z,)):
            p, t = [x, y], json.loads(t)
            k, n = tipo(t), (t.get("name:es") or t.get("name") or "").strip()[:80]
            if not k or id_ in vale or t.get("wikidata") in wds or n and cerca(p, n):
                continue
            if k in ("bar", "cafe", "restaurante"):
                if n:
                    S.append((id_, p, t, k, n, es_motero(t), t.get("_puerto", "")))
            elif re.fullmatch(r"Q\d+", t.get("wikidata", "")):
                W.setdefault(t["wikidata"], (id_, p, t, k, n))
            elif k in ("museo", "circuito", "monumento") and n:
                S.append((id_, p, t, k, n, False, ""))
        ent, V = self.wikidata(list(W)), []
        for q, (id_, p, t, k, n) in W.items():
            e = ent.get(q)
            n = n or e and e["n"]
            if not e or not n or n.lower() == "mirador":
                continue
            # conocido: que lo cuente alguien. Un castillo del que solo consta que existe no es una parada
            if k in ("museo", "circuito", "monumento") or e["img"] and (e["es"] or e["links"] > 1):
                V.append((e["links"] + (4 if e["es"] else 0) + (4 if k in ("puerto", "mirador", "cascada") else 0), q, id_, p, t, k, n, e))
        V = sorted(V, key=lambda v: (-v[0], v[1]))[:POR_TROZO]
        tx, F, nuevos = self.wikipedia([v[7]["es"] for v in V if v[7]["es"]]), self.commons([v[7]["img"] for v in V if v[7]["img"]]), {}
        for w, q, id_, p, t, k, n, e in V:
            s = self.ficha(p, t, k, n)
            s["w"] = min(99, w)
            if tx.get(e["es"]):
                s.update(tx=tx[e["es"]], f={"n": "Wikipedia, CC BY-SA 4.0", "u": "https://es.wikipedia.org/wiki/" + urllib.parse.quote(e["es"].replace(" ", "_"))})
            nuevos[id_] = (s, q, F.get(e["img"]))
        for id_, *a in S:
            nuevos[id_] = (self.ficha(*a), "", None)
        hay = {i: json.loads(j).get("foto") for i, j in self.sql("SELECT id, json FROM sitios WHERE trozo=? AND baja=0", (z,))}
        n = sum(self.pon(i, self.con_foto(s, a, hay.get(i)), z, i, q) for i, (s, q, a) in nuevos.items())
        for i in set(hay) - set(nuevos):
            self.quita(i)
        return n

    def con_foto(self, s, a, vieja):
        """Baja la foto. Si hoy no se puede, vale la que ya había."""
        f = a and self.baja_foto(a["url"])
        foto = {**{x: y for x, y in a.items() if x != "url"}, "f": f} if f else vieja
        return {**s, "foto": foto} if foto else s

    def completa(self):
        """La foto de los elegidos a mano, si tienen ficha en Wikidata."""
        L = [(i, w, json.loads(j)) for i, w, j in self.sql("SELECT id, wd, json FROM sitios WHERE mano=1 AND baja=0 AND wd!=''")]
        L = [x for x in L if not x[2].get("foto")]
        ent = self.wikidata([w for _, w, _ in L])
        F = self.commons([e["img"] for e in ent.values() if e["img"]])
        for i, w, j in L:
            self.pon(i, self.con_foto(j, F.get(ent.get(w, {}).get("img")), None), "", "", w, 1)

    def ficha(self, p, t, k, n, mot=False, pu=""):
        """Lo que se enseña de un sitio, con una descripción hecha solo con lo que consta."""
        come, h, tel, web = k in ("bar", "cafe", "restaurante"), alto(t), telefono(t), enlace(t.get("website") or t.get("contact:website"))
        donde = (t.get("addr:city") or "").strip()[:60]
        s = {"g": "comer" if come else "ver", "t": k, "n": n, "p": p}
        if come:
            s["para"] = {"bar": ["tomar"], "cafe": ["desayunar", "tomar"]}.get(k, ["comer"])
            s["m"] = 2 if mot else 0
            x = TIPOS[k] + (f" junto a {pu}" if pu else "") + (f", en {donde}" if donde else "") + "."
            x += " En OpenStreetMap consta como sitio de moteros." if mot else " Está a pie de puerto; no nos consta que sea motero."
        else:
            x = TIPOS[k] + (f" en {donde}" if donde else "") + (f", a {h} m de altitud" if h else "") + "."
            if k in ("circuito", "monumento", "museo"):
                s["w"] = 12
        if h and not come:
            s["alt"] = h
        s.update({a: b for a, b in (("tel", tel), ("web", web)) if b})
        return {**s, "tx": x, "f": {"n": "OpenStreetMap", "u": "https://www.openstreetmap.org/copyright"}}

    def wikidata(self, Q):
        o = {}
        for i in range(0, len(Q), 50):
            d = self.red.wiki("www.wikidata.org", action="wbgetentities", ids="|".join(Q[i:i + 50]), props="claims|labels|sitelinks", languages="es", languagefallback=1)
            for q, e in d.get("entities", {}).items():
                c, L = e.get("claims") or {}, e.get("sitelinks") or {}
                v = lambda k: next((s["mainsnak"]["datavalue"]["value"] for s in sorted(c.get(k, []), key=lambda s: s.get("rank") != "preferred") if s.get("mainsnak", {}).get("datavalue")), None)
                o[q] = {"img": v("P18") or "", "es": (L.get("eswiki") or {}).get("title", ""), "links": sum(k.endswith("wiki") and k != "commonswiki" for k in L), "n": ((e.get("labels") or {}).get("es") or {}).get("value", "")[:80]}
        return o

    def wikipedia(self, T):
        o = {}
        for i in range(0, len(T), 20):
            d = self.red.wiki("es.wikipedia.org", action="query", prop="extracts", exintro=1, explaintext=1, exlimit=20, titles="|".join(T[i:i + 20]))
            for p in d.get("query", {}).get("pages", []):
                x = corta(p.get("extract") or "")
                if len(x) > 40:
                    o[p["title"]] = x
        return o

    def commons(self, N):
        o, N = {}, sorted(set(N))
        for i in range(0, len(N), 50):
            d = self.red.wiki("commons.wikimedia.org", action="query", prop="imageinfo", iiprop="url|mime|extmetadata", iiurlwidth=ANCHO_FOTO, iiextmetadatafilter="Artist|LicenseShortName", titles="|".join("File:" + n for n in N[i:i + 50]))
            for p in d.get("query", {}).get("pages", []):
                f = (p.get("imageinfo") or [{}])[0]
                m = f.get("extmetadata") or {}
                lic, u = sin_html((m.get("LicenseShortName") or {}).get("value"), 40), (f.get("thumburl") or "").split("?")[0]
                if f.get("mime") in ("image/jpeg", "image/png") and LIBRE.match(lic) and not re.search(r"\b(NC|ND)\b", lic) and re.match(r"https://(upload|thumb)\.wikimedia\.org/", u):
                    o[p["title"].split(":", 1)[1]] = {"url": u, "a": sin_html((m.get("Artist") or {}).get("value")) or "Autor en Wikimedia Commons", "l": lic, "u": f.get("descriptionurl") or ""}
        return {n: dict(o[n.replace("_", " ")]) for n in N if n.replace("_", " ") in o}

    def baja_foto(self, u):
        n = hashlib.sha256(u.encode()).hexdigest()[:20]
        if (self.fotos / n).exists():
            return n
        try:
            b = self.red.pide(u, tope=3 << 20, veces=3)
        except (Ocupado, ValueError, OSError):
            return ""
        if b[:3] != b"\xff\xd8\xff" and b[:8] != b"\x89PNG\r\n\x1a\n":
            return ""
        x = self.fotos / (n + ".parte")
        x.write_bytes(b)
        x.replace(self.fotos / n)
        return n

    # ---------- cada noche ----------
    def noche(self):
        """Lo que toca hoy. Devuelve cuántas cosas han salido bien; 0 es que no ha podido con ninguna."""
        t0, n_z, n_m = self.ahora(), *(PRIMERA if not self.meta("noche") else (TROZOS, MAPAS))
        orden, bien, mal, intentos = list(REGIONES), 0, 0, 0
        lejos = lambda z: km([int(v) + .5 for v in z.split("|")[1].split(",")], CASA)
        # primero lo que no se ha mirado nunca, de cerca a lejos; lo que falló otro día, al final; luego lo más antiguo, si tiene ya un mes
        pend = lambda L, cerca: [x[0] for x in sorted((x for x in L if not x[1] or t0 - x[1] > 30 * 86400), key=lambda x: (x[1] > 0, x[2] if x[2] > x[1] else 0, x[1], cerca(x[0])))]
        tareas = [("mapas", "r", self.mapa, n_m, orden.index), ("trozos", "z", self.trozo, n_z, lejos)]
        for tabla, k, hace, tope, cerca in tareas:
            mal = 0
            for c in pend(self.sql(f"SELECT {k}, t, intento FROM {tabla}"), cerca)[:tope]:
                if self.ahora() - t0 > TOPE or mal > 2:
                    break
                intentos += 1
                self.sql(f"UPDATE {tabla} SET intento=? WHERE {k}=?", (self.ahora(), c))
                try:
                    n = hace(c)
                    self.sql(f"UPDATE {tabla} SET t=? WHERE {k}=?", (self.ahora(), c))
                    print(f"sitios: {c}, {n}")
                    bien, mal = bien + 1, 0
                except Exception as e:
                    print("sitios:", c, repr(e)[:200])
                    mal += 1
        try:
            self.completa()
        except Exception as e:
            print("sitios: fotos", repr(e)[:200])
        usadas = {(json.loads(j).get("foto") or {}).get("f") for (j,) in self.sql("SELECT json FROM sitios WHERE baja=0")}
        for f in self.fotos.iterdir():
            if f.name not in usadas:
                f.unlink(missing_ok=True)
        return bien if intentos else 1

    def run(self):
        time.sleep(300)      # al encender el PC, primero lo demás
        while True:
            try:
                if toca(self.ahora(), float(self.meta("noche", 0))):
                    t = self.ahora()
                    if self.noche():
                        self.meta("noche", pon=t)
                    else:
                        time.sleep(3600)      # sin red: dentro de un rato se vuelve a probar
            except Exception as e:
                print("sitios:", repr(e))
            time.sleep(300)
