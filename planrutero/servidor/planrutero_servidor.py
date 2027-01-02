#!/usr/bin/env python3
"""Servidor de PlanRutero: guarda planes, votos y salidas del grupo en una base de datos SQLite.

Uso:  python3 planrutero_servidor.py            (Windows: py planrutero_servidor.py)
La primera vez crea la carpeta «datos» con la base y la clave del grupo, y la enseña en pantalla.
Solo necesita Python 3.8 o posterior, nada más.

Opciones: --puerto 8765  --datos carpeta  --solo-local (si va detrás de un túnel o proxy con https)

Las salidas grabadas llegan a /api/salidas y las analiza bot/bot.js, de una en una. Para eso hacen falta Node, Java y los
mapas .rd5, que se indican en datos/config.json: {"node": "...", "java": "...", "mapas": "...", "clave_trailsync": "archivo"}.

El muro, los puntos, las medallas y los retos del grupo están en grupo.py, con las cuentas en cuentas.py y los retos del bot en retos.py.

Las paradas (lugares que ver y bares moteros) las busca cada noche sitios.py, que tiene su propia base, datos/sitios.db. Con "sitios": false en
config.json no lo hace.

Las rutas del planificador las calcula rutas.py con el Java y los mapas del bot, en POST /api/ruta. Con "rutas": false en config.json no lo hace, y
las calcula cada móvil.

Las fotos de las motos se dejan en la carpeta «fotos-motos», sueltas o dentro de un zip. Cada una se une a su modelo de motos.json
por el nombre del archivo. Las que no casen solas se apuntan en fotos-motos/nombres.json: {"archivo.png": "id de la moto"}.

Las aplicaciones que se instalan y actualizan desde el móvil están en la carpeta «apps», con apps.json, que hace publicar.py.
El enlace para repartir PlanRutero es /d/<lo que hay en datos/enlace.txt>. Si se filtra, se borra ese archivo y al reiniciar sale otro.
"""
import argparse, base64, gzip, hashlib, hmac, html, json, math, os, re, secrets, sqlite3, subprocess, threading, time, unicodedata, zipfile, zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qsl, unquote, urlsplit

COLECCIONES = {"plans", "votes", "rides", "retos"}
MAX = 5 * 1024 * 1024          # un plan normal ocupa menos de 100 KB
MAX_GPX = 25 * 1024 * 1024     # comprimido; una salida de 5 horas ronda 0,6 MB
MAX_GPX_ABIERTO = 200 * 1024 * 1024
MAX_ANALISIS = 20 * 1024 * 1024
VIAS = ("a", "o", "n", "x", "?", "-")
MAX_FOTO = 15 * 1024 * 1024
ID = re.compile(r"[A-Za-z0-9_.-]{1,120}")


class Base:
    def __init__(self, ruta):
        self.con = sqlite3.connect(str(ruta), check_same_thread=False)
        self.lock = threading.Lock()
        with self.lock, self.con:
            self.con.execute("PRAGMA journal_mode=WAL")
            self.con.execute("CREATE TABLE IF NOT EXISTS docs(col TEXT, id TEXT, json TEXT NOT NULL, t REAL NOT NULL, PRIMARY KEY(col, id))")
            # copia de lo que había antes de cada cambio, por si alguien pisa el plan de otro
            self.con.execute("CREATE TABLE IF NOT EXISTS historial(n INTEGER PRIMARY KEY, col TEXT, id TEXT, json TEXT, t REAL)")
            # estado: nueva, repaso (alguien ha pasado por sus tramos y pueden cambiar las medallas), lista, doble (la misma salida con otra app), no (no se puede analizar), fallo, borrada
            self.con.execute("CREATE TABLE IF NOT EXISTS salidas(id TEXT PRIMARY KEY, by TEXT, who TEXT, name TEXT, app TEXT, montado INTEGER, t REAL, estado TEXT, motivo TEXT, intentos INTEGER DEFAULT 0, ride TEXT)")
            self.con.execute("CREATE TABLE IF NOT EXISTS moteros(id TEXT PRIMARY KEY, name TEXT, t REAL)")

    def sql(self, q, a=()):
        with self.lock, self.con:
            return self.con.execute(q, a).fetchall()

    def lista(self, col):
        with self.lock:
            return self.con.execute("SELECT id, json FROM docs WHERE col=? ORDER BY t DESC LIMIT 20000", (col,)).fetchall()

    def guarda(self, col, id_, texto):
        with self.lock, self.con:
            v = self.con.execute("SELECT json, t FROM docs WHERE col=? AND id=?", (col, id_)).fetchone()
            if v and v[0] == texto:
                return
            if v and col == "rides":      # la 0.2.0 puede volver a guardar una salida ya analizada: no se pierde lo del bot
                a, b = json.loads(v[0]), json.loads(texto)
                if "bot" in a and "bot" not in b:
                    texto = json.dumps({**b, "bot": a["bot"]}, ensure_ascii=False, separators=(",", ":"))
            if v:
                self.con.execute("INSERT INTO historial(col, id, json, t) VALUES(?,?,?,?)", (col, id_, *v))
                self.con.execute("DELETE FROM historial WHERE col=? AND id=? AND n NOT IN (SELECT n FROM historial WHERE col=? AND id=? ORDER BY n DESC LIMIT 20)", (col, id_, col, id_))
            self.con.execute("INSERT OR REPLACE INTO docs VALUES(?,?,?,?)", (col, id_, texto, time.time()))


def abre_gpx(b):
    """GPX en texto, venga comprimido o no, sin dejar que uno preparado a mala idea llene la memoria."""
    if b[:2] == b"\x1f\x8b":
        d = zlib.decompressobj(31)
        b = d.decompress(b, MAX_GPX_ABIERTO)
        if d.unconsumed_tail or not d.eof:
            raise ValueError("gzip")
    if len(b) > MAX_GPX_ABIERTO or not re.search(rb"<(?:[\w-]+:)?trkpt\b", b):
        raise ValueError("gpx")
    return b


def numero(x):
    return isinstance(x, (int, float)) and not isinstance(x, bool) and math.isfinite(x)


def analisis(b):
    """Lo que ha sacado el móvil de una salida, {huella, vistos, d}, si tiene la forma que debe. d es lo mismo que devuelve bot.js."""
    if b[:2] == b"\x1f\x8b":
        x = zlib.decompressobj(31)
        b = x.decompress(b, MAX_ANALISIS)
        if x.unconsumed_tail or not x.eof:
            raise ValueError("gzip")
    r = json.loads(b)
    d = r["d"]
    punto = lambda p: isinstance(p, list) and len(p) == 2 and all(map(numero, p)) and abs(p[0]) <= 180 and abs(p[1]) <= 90
    bien = (isinstance(r["huella"], str) and isinstance(r["vistos"], dict) and isinstance(d["by"], str)
            and all(numero(d[k]) for k in ("ts", "km", "flow")) and 0 < d["km"] < 5000 and 0 <= d["flow"] <= 100
            and isinstance(d["bot"], dict) and numero(d["bot"]["fin"]) and 0 < d["bot"]["fin"] - d["ts"] < 7 * 86400 and isinstance(d["bot"]["mapa"], bool) and isinstance(d["bot"]["x"], dict)
            and isinstance(d["med"], list) and len(d["med"]) == 3 and all(isinstance(n, int) for n in d["med"])
            and isinstance(d["sec"], list) and len(d["sec"]) <= 200 and all(isinstance(q["name"], str) and all(punto(q[k]) for k in "amb") and numero(q["len"]) and numero(q["flow"]) and isinstance(q["e"], dict) for q in d["sec"])
            and isinstance(d["traza"], list) and 0 < len(d["traza"]) < 200000 and all(isinstance(p, list) and len(p) in (4, 5) and punto(p[:2]) and numero(p[2]) and p[3] in VIAS and (len(p) == 4 or numero(p[4])) for p in d["traza"]))
    if not bien:
        raise ValueError("forma")
    return r


def recorta(gpx, casas, metros=1000):
    """Quita del recorrido todo lo que pasa cerca de donde la persona empieza o acaba sus salidas, también a mitad, para no enseñar al grupo dónde vive nadie.
    casas: centros [lon, lat] ya corridos hacia un lado (calor.py). Con el centro de verdad bastarían los cortes de varias pasadas para dar con la casa."""
    s = gpx.decode("utf-8", "replace")
    cerca = lambda la, lo: any(math.hypot((lo - c[0]) * math.cos(math.radians(la)), la - c[1]) * 111195 <= metros for c in casas)
    o, k, quedan, corte = [], 0, 0, False
    for m in re.finditer(r"<((?:[\w-]+:)?)trkpt\b([^>]*?)(?:/>|>.*?</\1trkpt>)\s*", s, re.S):
        la, lo = re.search(r"\blat\s*=\s*[\"']\s*([-+\d.eE]+)", m[2]), re.search(r"\blon\s*=\s*[\"']\s*([-+\d.eE]+)", m[2])
        o.append(s[k:m.start()])
        k = m.end()
        if not la or not lo or cerca(float(la[1]), float(lo[1])):
            corte = quedan > 0
            continue
        if corte:      # el hueco se queda como hueco, no como una recta que pase por la casa
            o.append(f"</{m[1]}trkseg><{m[1]}trkseg>")
            corte = False
        o.append(m[0])
        quedan += 1
    if not quedan:
        return None
    return re.sub(r"<((?:[\w-]+:)?(?:wpt|rte))\b(?:[^>]*/>|.*?</\1>)\s*|<(?:[\w-]+:)?bounds\b[^>]*>\s*", "", "".join(o) + s[k:], flags=re.S).encode()


class Bot(threading.Thread):
    """Analiza las salidas que llegan, de una en una, con las mismas cuentas que la aplicación."""

    def __init__(self, base, datos, cfg):
        super().__init__(daemon=True)
        self.base, self.dir, self.cfg, self.aviso = base, datos / "salidas", cfg, threading.Event()
        self.dir.mkdir(exist_ok=True)
        self.js = Path(__file__).resolve().parent / "bot" / "bot.js"
        try:        # las cuentas que hace este servidor: si las del móvil son otras, su análisis no vale
            self.huella = hashlib.sha256(b"".join((self.js.parent / n).read_bytes() for n in ("analisis.js", "flow.js", "datos/lugares.json.gz", "datos/legal.json.gz"))).hexdigest()
        except OSError:
            self.huella = ""
        for f in self.dir.glob("*.movil.gz"):       # análisis cuya salida no llegó nunca
            if time.time() - f.stat().st_mtime > 7 * 86400:
                f.unlink(missing_ok=True)
        self.grupo, self.hecho = None, 0      # el muro, los puntos y los retos: ver grupo.py

    def archivo(self, id_):
        return self.dir / (id_ + ".gpx.gz")

    def del_movil(self, id_):
        return self.dir / (id_ + ".movil.gz")

    def movil(self, id_, by, who, name, app, montado, rides, otras=()):
        """El análisis que ha hecho el móvil, si vale, y si hay que repasarlo porque él no conocía alguna salida que pasa por el mismo sitio. None si hay que analizarla aquí."""
        f = self.del_movil(id_)
        try:
            r = analisis(f.read_bytes())
        except FileNotFoundError:
            return None
        except (OSError, ValueError, KeyError, TypeError, zlib.error) as e:
            print("análisis del móvil:", repr(e)[:200])
            return None
        finally:
            f.unlink(missing_ok=True)
        d = r["d"]
        if not self.huella or r["huella"] != self.huella or d["by"] != by or not d["bot"]["mapa"]:
            return None
        d.update(id=f"r{math.floor(d['ts'] + .5)}-{by[:6]}", who=who, name=name, saved=int(time.time() * 1000))
        d["bot"].update(app=app, montado=bool(montado), movil=True)
        nuevas = [o for o in rides if r["vistos"].get(o.get("id")) != o.get("saved") or o.get("id") in otras]
        celdas = {(round(p[0], 2), round(p[1], 2)) for p in d["traza"]}
        pasa = lambda m: any((round(m[0] + i * .01, 2), round(m[1] + j * .01, 2)) in celdas for i in (-1, 0, 1) for j in (-1, 0, 1))
        return d, any(pasa(x["m"]) for o in nuevas for x in o.get("sec") or [])

    def run(self):
        while True:
            try:
                f = self.base.sql("SELECT id, by, who, name, app, montado, intentos FROM salidas WHERE estado IN ('nueva', 'repaso') ORDER BY estado, intentos, t LIMIT 1")
                if f and self.cfg.get("node") and self.js.exists():
                    self.una(*f[0])
                    self.hecho = 0
                    time.sleep(.2)      # que el PC respire
                    continue
                p = self.grupo.tramos.pendiente(self.archivo) if self.grupo and self.cfg.get("node") and self.js.exists() else None
                if p:
                    self.mide(p)
                    self.hecho = 0
                    time.sleep(.2)
                    continue
                if self.grupo and time.time() - self.hecho > 600:
                    self.grupo.tic()
                    self.hecho = time.time()
            except Exception as e:
                print("bot:", e)
            self.aviso.wait(60)
            self.aviso.clear()

    def node(self, n, trabajo):
        """Pasa un trabajo a bot.js y devuelve lo que contesta."""
        t = self.dir / (n + ".trabajo.json")
        try:
            t.write_text(json.dumps({"java": self.cfg.get("java"), "mapas": self.cfg.get("mapas"), **trabajo}), encoding="utf-8")
            r = subprocess.run([self.cfg["node"], str(self.js), str(t)], capture_output=True, timeout=300, creationflags=0x08004000 if os.name == "nt" else 0)  # sin ventana y con prioridad baja
            if r.returncode:
                raise RuntimeError(r.stderr.decode("utf-8", "replace")[-300:])
            return json.loads(r.stdout.decode("utf-8"))
        finally:
            t.unlink(missing_ok=True)

    def mide(self, p):
        """Una salida en los tramos por los que pasa: ver tramos.py."""
        try:
            r = self.node("tramos", {"gpx": p["gpx"], "tramos": p["tramos"], "o": {"montado": p["montado"]}})
            if "error" in r:
                raise RuntimeError(r["error"])
        except Exception as e:
            print("tramos:", str(e)[:300])
            r = None
        self.grupo.tramos.apunta(p, r)

    def una(self, id_, by, who, name, app, montado, intentos):
        def fin(estado, motivo="", ride=None):
            # si la han borrado mientras se analizaba, se queda borrada
            self.base.sql("UPDATE salidas SET estado=?, motivo=?, ride=?, intentos=? WHERE id=? AND estado=?", (estado, motivo[:300], ride, 0 if estado == "lista" else intentos + 1, id_, antes))

        antes, vieja, visto = self.base.sql("SELECT estado, ride, t FROM salidas WHERE id=?", (id_,))[0]
        rides = [json.loads(j) for _, j in self.base.lista("rides")]
        repasa, cerrados = False, lambda o: [bool(x.get("closed")) for x in o.get("sec") or []]
        try:
            sabe = [cerrados(o) for o in rides]
            if self.grupo:
                self.grupo.tramos.cierres(rides)
            otras = {o.get("id") for o, c in zip(rides, sabe) if cerrados(o) != c}     # el móvil no sabe que ha cambiado el cierre de un tramo
            m = self.movil(id_, by, who, name, app, montado, rides, otras) if antes == "nueva" else None
            if m:
                d, repasa = m
            else:
                d = self.node(id_, {"gpx": str(self.archivo(id_)), "past": rides, "o": {"by": by, "who": who, "name": name, "app": app, "montado": bool(montado)}})
        except Exception as e:
            if antes == "repaso":       # el análisis que ya tenía sigue valiendo
                return fin("lista", ride=vieja)
            fin("nueva" if intentos < 2 else "fallo", str(e))
            time.sleep(1)
            return
        if "error" in d:
            return fin("no", d["error"]) if antes == "nueva" else fin("lista", ride=vieja)
        z = d.pop("traza", None)        # lleva la salida y la llegada: no puede ir en el documento que ve el grupo
        a, b = d["ts"], d["bot"]["fin"]
        gana = []
        for o in rides:     # la misma salida dos veces (con TrailSync y Rodybook, o guardada dos veces) solo cuenta una: la más larga
            x, y = o.get("ts"), (o.get("bot") or {}).get("fin")
            if antes == "nueva" and o.get("by") == by and y and min(b, y) - max(a, x) > .5 * min(b - a, y - x):
                if d["km"] <= o["km"] * 1.05:
                    return fin("doble", o["bot"].get("app") or "", o["id"])
                gana.append(o["id"])
        for o in gana:
            self.base.sql("UPDATE salidas SET estado='doble', motivo=?, ride=? WHERE ride=? AND estado IN ('lista', 'repaso')", (app, d["id"], o))
            self.base.sql("DELETE FROM docs WHERE col='rides' AND id=?", (o,))
        if self.base.sql("SELECT 1 FROM salidas WHERE id=? AND estado=?", (id_, antes)):
            self.base.guarda("rides", d["id"], json.dumps(d, ensure_ascii=False, separators=(",", ":")))
            if self.grupo:
                o = next((o for o in rides if o.get("id") == d["id"]), None)
                try:
                    self.grupo.nueva(d, z, visto)
                    if o and antes == "repaso":
                        self.grupo.oro(o, d)
                except Exception as e:      # el grupo no puede dejar a nadie sin su análisis
                    print("grupo:", repr(e))
            fin("lista", ride=d["id"])
            if repasa:
                self.base.sql("UPDATE salidas SET estado='repaso' WHERE id=? AND estado='lista'", (id_,))
            if antes == "nueva":
                junto = lambda p, q: math.hypot((p[0] - q[0]) * math.cos(math.radians(p[1])), p[1] - q[1]) * 111195 < 150
                for o in rides:
                    if o.get("id") != d["id"] and any(junto(x["m"], y["m"]) for x in d["sec"] for y in o.get("sec") or []):
                        self.base.sql("UPDATE salidas SET estado='repaso' WHERE ride=? AND estado='lista'", (o["id"],))


def llano(s):
    return re.sub(r"[^a-z0-9]+", " ", unicodedata.normalize("NFD", s.lower()).encode("ascii", "ignore").decode()).strip()


class Fotos:
    """Fotos de las motos. Mira la carpeta en cada petición, así que basta con dejar los archivos: no hay que reiniciar nada."""
    def __init__(self, carpeta, motos):
        self.dir, self.lock, self.firma, self.hay, self.sin = Path(carpeta), threading.Lock(), None, {}, []
        self.motos = {}                      # nombre pegado y sin adornos -> ids posibles
        for id_, marca, modelo in motos:
            for n in {marca + modelo, modelo, id_}:
                self.motos.setdefault(llano(n).replace(" ", ""), set()).add(id_)
        self.ids = {m[0] for m in motos}

    def casa(self, nombre):
        """El modelo de un archivo, solo si no hay duda: es mejor el hueco que la foto de otra moto."""
        *sub, n = nombre.replace("\\", "/").split("/")
        n = llano(n.rsplit(".", 1)[0])
        sin_ano = re.sub(r"\b(19|20)\d\d\b", " ", n)       # «Tuareg 660 2024»
        limpio = re.sub(r"\b(foto|imagen|image|img|moto|png|transparente|sin fondo|removebg|preview|copia|copy)\b", " ", sin_ano)
        limpio = re.sub(r"^\s*\d{1,3}\s+(?=[a-z])", "", limpio)      # «012 honda nx500»
        for x in (n, sin_ano, limpio):
            x = x.replace(" ", "")
            for y in ([llano(sub[-1]).replace(" ", "") + x] if sub else []) + [x]:
                if len(self.motos.get(y, ())) == 1:
                    return next(iter(self.motos[y]))
        return None

    def mira(self):
        with self.lock:
            try:
                fs = sorted(f for f in self.dir.rglob("*") if f.is_file())
                firma = [(str(f), f.stat().st_mtime_ns, f.stat().st_size) for f in fs]
            except OSError:
                return self.hay
            if firma == self.firma:
                return self.hay
            hay, sin, todas = {}, [], []
            for f in fs:
                if f.suffix.lower() == ".zip":
                    try:
                        with zipfile.ZipFile(f) as z:
                            todas += [(i.filename, f, i.filename, f"{i.CRC:08x}", i.file_size) for i in z.infolist() if not i.is_dir()]
                    except (OSError, zipfile.BadZipFile):    # a medio copiar: cuando acabe cambia la firma y se vuelve a mirar
                        pass
                else:
                    e = f.stat()
                    todas.append((f.relative_to(self.dir).as_posix(), f, None, f"{e.st_mtime_ns:x}-{e.st_size:x}", e.st_size))
            try:
                a_mano = json.loads((self.dir / "nombres.json").read_text(encoding="utf-8-sig"))
                a_mano = {str(k): v for k, v in a_mano.items() if v in self.ids}
            except (OSError, ValueError, AttributeError, TypeError):
                a_mano = {}
            for n, f, dentro, v, tam in todas:
                corto = n.replace("\\", "/").rsplit("/", 1)[-1]
                if not corto.lower().endswith((".png", ".webp", ".jpg", ".jpeg")) or corto.startswith("._") or tam > MAX_FOTO:
                    continue
                m = a_mano.get(n) or a_mano.get(corto)
                id_ = m or self.casa(n)
                if not id_:
                    sin.append(n)
                elif m or id_ not in hay:
                    hay[id_] = (f, dentro, v)
            self.firma, self.hay, self.sin = firma, hay, sin
            return hay

    def lee(self, id_):
        """(versión, tipo, bytes) o None."""
        x = self.mira().get(id_)
        if not x:
            return None
        f, dentro, v = x
        try:
            if dentro is None:
                b = f.read_bytes()
            else:
                with zipfile.ZipFile(f) as z:
                    b = z.read(dentro)
        except (OSError, KeyError, RuntimeError, NotImplementedError, zipfile.BadZipFile, zlib.error):
            return None
        t = "image/png" if b[:8] == b"\x89PNG\r\n\x1a\n" else "image/jpeg" if b[:3] == b"\xff\xd8\xff" else "image/webp" if b[:4] == b"RIFF" and b[8:12] == b"WEBP" else None
        return (v, t, b) if t else None


class Apps:
    """Las APK publicadas. Se leen en cada petición: para publicar basta con dejar la APK y después apps.json."""
    def __init__(self, carpeta):
        self.dir, self.lock, self.huellas = Path(carpeta), threading.Lock(), {}

    def mira(self):
        """{id: datos}, solo de las APK que están enteras: una a medio copiar no se ofrece."""
        try:
            d = json.loads((self.dir / "apps.json").read_text(encoding="utf-8-sig"))
        except (OSError, ValueError):
            return {}
        hay = {}
        with self.lock:
            for id_, a in d.items():
                try:
                    f = self.dir / Path(a["archivo"]).name
                    e = f.stat()
                    firma = (str(f), e.st_mtime_ns, e.st_size)
                    if firma not in self.huellas:
                        h = hashlib.sha256()
                        with f.open("rb") as x:
                            for b in iter(lambda: x.read(1 << 20), b""):
                                h.update(b)
                        self.huellas[firma] = h.hexdigest()
                    if self.huellas[firma] == a["sha256"]:
                        hay[id_] = {**{k: str(a[k]) for k in ("nombre", "paquete", "version", "sha256")}, "codigo": int(a["codigo"]), "novedades": str(a.get("novedades", "")), "bytes": e.st_size, "archivo": f}
                except (OSError, KeyError, TypeError, ValueError):
                    pass
        return hay


PAGINA = """<!DOCTYPE html><html lang="es"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex">
<title>Instalar PlanRutero</title><meta property="og:title" content="Instalar PlanRutero"><meta property="og:description" content="La aplicación de rutas en moto del grupo, para Android">
<style>body{margin:0;background:#0b4ea2;color:#fff;font:18px/1.5 system-ui,sans-serif}main{max-width:30rem;margin:auto;padding:2.5rem 1.25rem}h1{font-size:2.1rem;line-height:1.15;margin:0 0 .5rem}
a{display:block;background:#ffd21f;color:#10243a;font-weight:700;font-size:1.25rem;text-align:center;text-decoration:none;border-radius:14px;padding:1rem;margin:1.5rem 0 .5rem}a:focus-visible{outline:4px solid #fff;outline-offset:3px}
li{margin:.6rem 0}ol{padding-left:1.4rem}small,.n{color:#dce9fa}.n{white-space:pre-line}h2{font-size:1.15rem;margin:2rem 0 0}</style>
<main><h1>PlanRutero</h1><p>Planificador de rutas en moto del grupo, para móviles Android 8 o posterior.</p>%s</main></html>"""
BOTON = """<a href="%s">Descargar PlanRutero</a><small>Versión %s, %d MB</small>
<ol><li>Pulsa el botón. Si el navegador avisa de que el archivo puede ser dañino, elige descargarlo igualmente: sale en todas las aplicaciones que no vienen de Play Store.</li>
<li>Abre el archivo descargado.</li><li>La primera vez, Android te pide permiso para instalar aplicaciones desde el navegador. Actívalo y vuelve atrás.</li><li>Pulsa «Instalar».</li></ol>
<p>Si ya la tienes, se instala encima y no pierdes nada. A partir de la 0.4.0 avisa ella sola cuando hay una versión nueva, y desde dentro puedes instalar TrailSync.</p>%s
<h2>Es solo para el grupo</h2><p>No publiques este enlace ni el archivo: dan acceso a los planes y las salidas de todos.</p>"""


TIPOS = {".webp": "image/webp", ".woff2": "font/woff2"}


def presenta(carpeta, a, enlace):
    """La página de descarga: pagina/index.html con los datos de la versión publicada. Se lee en cada visita, así que se cambia sin
    reiniciar. Lo que va entre <!--desde X.Y.Z--> y <!--/desde--> solo sale si la publicada es esa o una posterior. Si falta, None."""
    try:
        t = (carpeta / "index.html").read_text(encoding="utf-8")
    except (OSError, ValueError):
        return None
    num = lambda v: [int(x) for x in re.findall(r"\d+", v)[:3]]
    t = re.sub(r"<!--desde ([\d.]+)-->(.*?)<!--/desde-->", lambda m: m[2] if num(a["version"]) >= num(m[1]) else "", t, flags=re.S)
    d = {"E": f"/d/{enlace}", "APK": f"/d/{enlace}/planrutero.apk", "VERSION": html.escape(a["version"]), "MB": str(round(a["bytes"] / 1e6)),
         "NOVEDADES": "".join(f"<li>{html.escape(x.strip())}</li>" for x in a["novedades"].splitlines() if x.strip())}
    return re.sub(r"\{\{([A-Z]+)\}\}", lambda m: d.get(m[1], ""), re.sub(r"<!--.*?-->", "", t, flags=re.S))


def manejador(base, clave, bot, clave_ts="", fotos=None, apps=None, enlace="", sitios=None, rutas=None):
    class M(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        server_version = "PlanRutero"
        timeout = 30

        def resp(self, estado, cuerpo=b"", cerrar=False, tipo="application/json; charset=utf-8", gz=False):
            gz = gz and len(cuerpo) > 1000 and "gzip" in self.headers.get("Accept-Encoding", "")
            if gz:
                cuerpo = gzip.compress(cuerpo, 5)
            self.send_response(estado)
            if gz:
                self.send_header("Content-Encoding", "gzip")
            self.send_header("Content-Type", tipo)
            self.send_header("Content-Length", str(len(cuerpo)))
            if cerrar:
                self.send_header("Connection", "close")
                self.close_connection = True
            self.end_headers()
            self.wfile.write(cuerpo)

        def baja(self, a):
            """Manda la APK. Si la descarga se cortó, sigue desde donde iba."""
            total, et, ini = a["bytes"], f'"{a["sha256"]}"', 0
            m = re.fullmatch(r"bytes=(\d+)-", self.headers.get("Range", ""))
            if m and self.headers.get("If-Range", et) == et:
                ini = int(m[1])
                if ini >= total:
                    return self.resp(416, b'{"error":"rango"}', True)
            with a["archivo"].open("rb") as f:
                f.seek(ini)
                self.send_response(206 if ini else 200)
                self.send_header("Content-Type", "application/vnd.android.package-archive")
                self.send_header("Content-Disposition", f'attachment; filename="{a["archivo"].name}"')
                self.send_header("Content-Length", str(total - ini))
                if ini:
                    self.send_header("Content-Range", f"bytes {ini}-{total - 1}/{total}")
                for k, v in (("Accept-Ranges", "bytes"), ("ETag", et), ("Cache-Control", "private, no-store"), ("X-Robots-Tag", "noindex")):
                    self.send_header(k, v)
                self.end_headers()
                queda = total - ini
                while queda:
                    b = f.read(min(queda, 1 << 18))
                    if not b:       # han cambiado el archivo a mitad: se corta, y el móvil lo nota por el tamaño
                        self.close_connection = True
                        return
                    self.wfile.write(b)
                    queda -= len(b)

        def pagina(self, p):
            """/d/<enlace>: página para el grupo. /d/<enlace>/planrutero.apk: la aplicación. /d/<enlace>/<foto>: lo de pagina/. No lleva clave: lo secreto es el enlace."""
            if self.command != "GET" or len(enlace) < 20 or len(p) not in (2, 3) or not hmac.compare_digest(p[1].encode(), enlace.encode()) or not re.fullmatch(r"|planrutero\.apk|[a-z0-9-]{1,40}\.(webp|woff2)", "/".join(p[2:])):
                time.sleep(0.5)
                return self.resp(404, b"No existe", True, "text/plain; charset=utf-8")
            pag = Path(__file__).resolve().parent / "pagina"
            if len(p) == 3 and p[2] != "planrutero.apk":
                try:
                    b = (pag / p[2]).read_bytes()
                except OSError:
                    return self.resp(404, b"No existe", True, "text/plain; charset=utf-8")
                self.send_response(200)
                for k, v in (("Content-Type", TIPOS[Path(p[2]).suffix]), ("Content-Length", str(len(b))), ("Cache-Control", "private, max-age=3600"), ("X-Robots-Tag", "noindex")):
                    self.send_header(k, v)
                self.end_headers()
                return self.wfile.write(b)
            a = apps.mira().get("planrutero")
            if len(p) == 3:
                return self.baja(a) if a else self.resp(404, b"No existe", True, "text/plain; charset=utf-8")
            nov = f'<h2>Novedades</h2><p class="n">{html.escape(a["novedades"])}</p>' if a and a["novedades"] else ""
            b = (a and presenta(pag, a, enlace) or PAGINA % (BOTON % (f"/d/{enlace}/planrutero.apk", html.escape(a["version"]), round(a["bytes"] / 1e6), nov) if a else "<p>Ahora mismo no hay ninguna versión para descargar. Prueba más tarde.</p>")).encode()
            self.send_response(200)
            for k, v in (("Content-Type", "text/html; charset=utf-8"), ("Content-Length", str(len(b))), ("Cache-Control", "no-store"), ("X-Robots-Tag", "noindex"), ("Referrer-Policy", "no-referrer"), ("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; img-src 'self'; font-src 'self'")):
                self.send_header(k, v)
            self.end_headers()
            self.wfile.write(b)

        def ruta(self):
            """Devuelve (colección, id o None); contesta y devuelve None si la petición no vale."""
            p = urlsplit(self.path).path.strip("/").split("/")
            if p == ["salud"]:
                self.resp(200, b'{"ok":true}')
                return None
            if apps and p[0] == "d":
                self.pagina(p)
                return None
            grupo = hmac.compare_digest(self.headers.get("X-PlanRutero-Key", "").encode(), clave.encode())
            # TrailSync ya lleva la clave de los mapas: con ella solo puede mandar salidas y ver quién es quién
            ts = len(clave_ts) >= 32 and hmac.compare_digest(self.headers.get("X-TrailSync-Key", "").encode(), clave_ts.encode())
            if not grupo and not (ts and p[:1] == ["api"] and p[1:2] in (["salidas"], ["moteros"]) and p[3:] != ["gpx"]):
                time.sleep(0.5)      # frena a quien pruebe claves
                self.resp(401, b'{"error":"clave"}', True)
                return None
            if bot.grupo and grupo and p[:2] == ["api", "grupo"]:
                d = None
                if self.command != "GET" and int(self.headers.get("Content-Length") or 0):
                    b = self.cuerpo(8000)
                    if b is None:
                        return None
                    try:
                        d = json.loads(b)
                        assert isinstance(d, dict)
                    except (ValueError, AssertionError):
                        return self.json({"error": "formato"}, 400)
                e, r = bot.grupo.pide(self.command, [unquote(x) for x in p[2:]], dict(parse_qsl(urlsplit(self.path).query)), d)
                self.json(r, e)
                return None
            if p[0] == "api" and p[1:2] in (["salidas"], ["moteros"]):
                self.salidas([unquote(x) for x in p[1:]], dict(parse_qsl(urlsplit(self.path).query)))
                return None
            if rutas and p == ["api", "ruta"] and self.command == "POST":
                b = self.cuerpo(40000)
                if b is None:
                    return None
                try:
                    d = json.loads(b)
                    assert isinstance(d, dict)
                except (ValueError, AssertionError):
                    return self.json({"error": "formato"}, 400)
                e, r = rutas.calcula(d)
                self.resp(e, r, gz=True)
                return None
            if fotos and p[:2] == ["api", "motos"] and self.command == "GET" and len(p) < 4:
                self.motos(unquote(p[2]) if len(p) == 3 else None)
                return None
            if sitios and p[:2] == ["api", "sitios"] and self.command == "GET" and (len(p) == 2 or len(p) == 4 and p[3] == "foto"):
                # la base de paradas: entera o lo que ha cambiado. No se pregunta dónde está nadie
                if len(p) == 2:
                    d = dict(parse_qsl(urlsplit(self.path).query)).get("desde", "0")
                    self.json(sitios.lista(int(d) if d.isdigit() and len(d) < 16 else 0))
                else:
                    x = sitios.foto(unquote(p[2]))
                    self.json({"foto": f"data:{x[0]};base64,{base64.b64encode(x[1]).decode()}"}) if x else self.resp(404, b'{"error":"no existe"}', True)
                return None
            if apps and p[:2] == ["api", "apps"] and self.command == "GET" and len(p) < 4:
                # solo con la clave del grupo: la de TrailSync no vale, porque la APK de PlanRutero lleva dentro la del grupo
                hay = apps.mira()
                if len(p) == 2:
                    self.json({"apps": {i: {k: v for k, v in a.items() if k != "archivo"} for i, a in hay.items()}, "enlace": f"/d/{enlace}" if "planrutero" in hay else ""})
                elif p[2][-4:] == ".apk" and p[2][:-4] in hay:
                    self.baja(hay[p[2][:-4]])
                else:
                    self.resp(404, b'{"error":"no existe"}', True)
                return None
            if len(p) not in (2, 3) or p[0] != "api" or p[1] not in COLECCIONES or (len(p) == 3 and not ID.fullmatch(unquote(p[2]))):
                self.resp(404, b'{"error":"no existe"}', True)
                return None
            return p[1], unquote(p[2]) if len(p) == 3 else None

        def json(self, d, estado=200):
            self.resp(estado, json.dumps(d, ensure_ascii=False).encode(), gz=True)

        def motos(self, id_):
            """/api/motos: qué motos tienen foto. /api/motos/<id>: la foto en JSON, para la aplicación. /api/motos/<id>.png: la foto tal cual."""
            if not id_:
                hay = fotos.mira()
                return self.json({"fotos": {i: x[2] for i, x in sorted(hay.items())}, "sin_casar": fotos.sin})
            tal = id_.endswith(".png")
            x = fotos.lee(id_[:-4] if tal else id_)
            if not x:
                return self.resp(404, b'{"error":"no existe"}', True)
            if tal:
                return self.resp(200, x[2], tipo=x[1])
            self.json({"v": x[0], "foto": f"data:{x[1]};base64,{base64.b64encode(x[2]).decode()}"})

        def cuerpo(self, tope):
            try:
                n = int(self.headers.get("Content-Length", ""))
            except ValueError:
                n = -1
            if n < 2 or n > tope:
                self.resp(413 if n > tope else 400, b'{"error":"tama\\u00f1o"}', True)
                return None
            return self.rfile.read(n)

        def salidas(self, p, q):
            m, id_, by = self.command, p[1] if len(p) > 1 else None, q.get("yo", "")
            if id_ is not None and not ID.fullmatch(id_) or id_ in (".", "..") or len(p) > 3 or len(p) == 3 and p[2] != "gpx" and (m, p[2]) != ("PUT", "analisis"):
                return self.resp(404, b'{"error":"no existe"}', True)
            if p[0] == "moteros":
                if m == "GET" and not id_:
                    g = {}
                    for _, j in reversed(base.lista("rides")):
                        d = json.loads(j)
                        if d.get("by") and d.get("who"):
                            g[d["by"]] = d["who"]
                    for _, j in reversed(base.lista("votes")):
                        d = json.loads(j)
                        if d.get("id") and d.get("name"):
                            g[d["id"]] = d["name"]
                    g.update(base.sql("SELECT id, name FROM moteros ORDER BY t"))
                    return self.json([{"id": str(i), "name": str(n)[:30]} for i, n in g.items()])
                if m == "PUT" and id_:
                    b = self.cuerpo(2000)
                    if b is None:
                        return
                    try:
                        n = str(json.loads(b)["name"]).strip()[:30]
                    except (ValueError, KeyError, TypeError):
                        n = ""
                    if not n:
                        return self.json({"error": "nombre"}, 400)
                    base.sql("INSERT OR REPLACE INTO moteros VALUES(?,?,?)", (id_, n, time.time()))
                    return self.json({"ok": True})
                return self.resp(404, b'{"error":"no existe"}', True)
            if m == "GET" and not id_:
                c = "id by who name app t estado motivo ride".split()
                return self.json([{**dict(zip(c, f)), "estado": "lista" if f[6] == "repaso" else f[6]} for f in base.sql(f"SELECT {','.join(c)} FROM salidas WHERE estado!='borrada' ORDER BY t DESC LIMIT 20000")])
            f = base.sql("SELECT by, estado, motivo, ride FROM salidas WHERE id=?", (id_,)) if id_ else []
            if len(p) == 3 and p[2] == "analisis":      # lo que ha sacado el móvil; llega justo antes que su GPX
                b = self.cuerpo(MAX_GPX)
                if b is None:
                    return
                if f:
                    return self.json({"ok": True})
                try:
                    analisis(b)
                except (ValueError, KeyError, TypeError, zlib.error):
                    return self.json({"error": "analisis"}, 400)
                a = bot.del_movil(id_)
                x = a.with_name(f"{id_}.{secrets.token_hex(4)}.parte")
                x.write_bytes(b if b[:2] == b"\x1f\x8b" else gzip.compress(b))
                x.replace(a)
                return self.json({"ok": True})
            if m == "PUT" and len(p) == 2:
                b = self.cuerpo(MAX_GPX)
                if b is None:
                    return
                if f:       # ya la teníamos: el móvil no se enteró y la manda otra vez
                    return self.json({"ok": True, "estado": f[0][1]})
                who = q.get("quien", "").strip()[:30]
                if not ID.fullmatch(by) or not who:
                    return self.json({"error": "quien"}, 400)
                try:
                    g = abre_gpx(b)
                except (ValueError, zlib.error):
                    return self.json({"error": "gpx"}, 400)
                a = bot.archivo(id_)
                x = a.with_name(f"{id_}.{secrets.token_hex(4)}.parte")
                x.write_bytes(b if b[:2] == b"\x1f\x8b" else gzip.compress(g))
                x.replace(a)
                base.sql("INSERT OR IGNORE INTO salidas(id, by, who, name, app, montado, t, estado) VALUES(?,?,?,?,?,?,?,'nueva')",
                         (id_, by, who, q.get("nombre", "").strip()[:80] or "Salida", q.get("app", "")[:20], q.get("montado") == "1", time.time()))
                base.sql("INSERT OR REPLACE INTO moteros VALUES(?,?,?)", (by, who, time.time()))
                if bot.grupo:
                    try:
                        bot.grupo.incid.nueva(id_, by, g)
                    except Exception as e:      # las incidencias no pueden dejar a nadie sin su salida
                        print("incidencias:", repr(e))
                bot.aviso.set()
                return self.json({"ok": True, "estado": "nueva"})
            if not f or f[0][1] == "borrada":
                return self.resp(404, b'{"error":"no existe"}', True)
            if m == "GET" and len(p) == 2:
                r = base.sql("SELECT json FROM docs WHERE col='rides' AND id=?", (f[0][3],))
                r = json.loads(r[0][0]) if r else {}
                return self.json({**dict(zip(("by", "estado", "motivo", "ride"), f[0])), "estado": "lista" if f[0][1] == "repaso" else f[0][1], "flow": r.get("flow"), "med": r.get("med"), "km": r.get("km")})
            if m == "GET":
                try:
                    g = abre_gpx(bot.archivo(id_).read_bytes())
                except (OSError, ValueError, zlib.error):
                    return self.resp(404, b'{"error":"no existe"}', True)
                if by != f[0][0]:
                    casas = bot.grupo.calor.casas(f[0][3]) if bot.grupo and f[0][3] else None      # si no se sabe qué tapar, no se enseña
                    g = recorta(g, casas) if casas else None
                return self.json({"gpx": g.decode("utf-8", "replace")}) if g else self.json({"error": "corta"}, 404)
            if m == "DELETE" and len(p) == 2:
                if by != f[0][0]:
                    return self.json({"error": "no es tuya"}, 403)
                base.sql("UPDATE salidas SET estado='borrada', motivo='' WHERE id=?", (id_,))
                if f[0][1] in ("lista", "repaso"):
                    base.sql("DELETE FROM docs WHERE col='rides' AND id=?", (f[0][3],))
                    base.sql("DELETE FROM historial WHERE col='rides' AND id=?", (f[0][3],))
                    if bot.grupo:
                        bot.grupo.quita(f[0][3])
                if bot.grupo:
                    bot.grupo.incid.quita(id_)
                bot.archivo(id_).unlink(missing_ok=True)
                return self.json({"ok": True})
            self.resp(404, b'{"error":"no existe"}', True)

        def do_DELETE(self):
            if self.ruta():
                self.resp(404, b'{"error":"no existe"}', True)

        def do_POST(self):
            if self.ruta():
                self.resp(404, b'{"error":"no existe"}', True)

        def do_GET(self):
            r = self.ruta()
            if not r:
                return
            col, id_ = r
            filas = [f for f in base.lista(col) if id_ in (None, f[0])]
            self.resp(200, json.dumps([{**json.loads(j), "_id": i} for i, j in filas], ensure_ascii=False).encode(), gz=True)

        def do_PUT(self):
            r = self.ruta()
            if not r:
                return
            col, id_ = r
            try:
                n = int(self.headers.get("Content-Length", ""))
            except ValueError:
                n = -1
            if not id_ or n < 2 or n > MAX:
                return self.resp(413 if n > MAX else 400, b'{"error":"tama\\u00f1o"}', True)
            try:
                d = json.loads(self.rfile.read(n))
                assert isinstance(d, dict)
            except (ValueError, AssertionError):
                return self.resp(400, b'{"error":"formato"}')
            base.guarda(col, id_, json.dumps(d, ensure_ascii=False, separators=(",", ":")))
            self.resp(200, b'{"ok":true}')

        def log_message(self, f, *a):
            r = urlsplit(self.path).path if getattr(self, "path", None) else ""
            print(time.strftime("%d/%m %H:%M:%S"), self.command or "", "/d/…" if r.startswith("/d/") else r, a[1] if len(a) > 1 else "")

    return M


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--puerto", type=int, default=8765)
    a.add_argument("--datos", default=str(Path(__file__).resolve().parent / "datos"))
    a.add_argument("--solo-local", action="store_true")
    o = a.parse_args()
    d = Path(o.datos)
    d.mkdir(parents=True, exist_ok=True)
    f = d / "clave.txt"
    if not f.exists():
        f.write_text(secrets.token_urlsafe(12))
    clave = f.read_text().strip()
    if len(clave) < 8:
        raise SystemExit("La clave de clave.txt es demasiado corta")
    f = d / "enlace.txt"
    if not f.exists():
        f.write_text(secrets.token_hex(16))      # sin guiones: los chats cortan un enlace que acabe en guion
    enlace = f.read_text().strip()
    f = d / "config.json"
    cfg = json.loads(f.read_text(encoding="utf-8-sig")) if f.exists() else {}
    try:
        clave_ts = Path(cfg["clave_trailsync"]).read_text().strip()
    except (KeyError, OSError):
        clave_ts = ""
    base = Base(d / "planrutero.db")
    bot = Bot(base, d, cfg)
    try:
        import grupo
        import tiempo
        bot.grupo = grupo.Grupo(base, cielo=tiempo.pide if cfg.get("tiempo", True) else None)
    except Exception as e:      # sin el grupo, los planes y las salidas siguen funcionando
        print("grupo:", repr(e))
    bot.start()
    paradas = None
    if cfg.get("sitios", True):
        try:
            import sitios
            paradas = sitios.Sitios(d)
            paradas.start()
        except Exception as e:      # sin las paradas, todo lo demás sigue funcionando
            print("sitios:", repr(e))
    aqui = Path(__file__).resolve().parent
    calc = None
    if cfg.get("rutas", True):
        try:
            import rutas
            calc = rutas.Rutas(cfg.get("java"), cfg.get("mapas"), aqui / "bot")
            calc = calc if calc.vale() else None
        except Exception as e:      # sin esto, las rutas las calcula el móvil
            print("rutas:", repr(e))
    try:
        motos = json.loads((aqui / "motos.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        motos = []
    fotos = Fotos(cfg.get("fotos") or aqui / "fotos-motos", motos)
    s = ThreadingHTTPServer(("127.0.0.1" if o.solo_local else "0.0.0.0", o.puerto), manejador(base, clave, bot, clave_ts, fotos, Apps(cfg.get("apps") or aqui / "apps"), enlace, paradas, calc))
    s.daemon_threads = True
    print(f"PlanRutero en marcha en el puerto {o.puerto}\nClave del grupo: {clave}\nBase de datos: {d / 'planrutero.db'}\nPara pararlo: Ctrl+C")
    try:
        s.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
