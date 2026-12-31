#!/usr/bin/env python3
"""Servidor de PlanRutero: guarda planes, votos y salidas del grupo en una base de datos SQLite.

Uso:  python3 planrutero_servidor.py            (Windows: py planrutero_servidor.py)
La primera vez crea la carpeta «datos» con la base y la clave del grupo, y la enseña en pantalla.
Solo necesita Python 3.8 o posterior, nada más.

Opciones: --puerto 8765  --datos carpeta  --solo-local (si va detrás de un túnel o proxy con https)
"""
import argparse, hmac, json, re, secrets, sqlite3, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import unquote, urlsplit

COLECCIONES = {"plans", "votes", "rides"}
MAX = 5 * 1024 * 1024          # un plan normal ocupa menos de 100 KB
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

    def lista(self, col):
        with self.lock:
            return self.con.execute("SELECT id, json FROM docs WHERE col=? ORDER BY t DESC LIMIT 2000", (col,)).fetchall()

    def guarda(self, col, id_, texto):
        with self.lock, self.con:
            v = self.con.execute("SELECT json, t FROM docs WHERE col=? AND id=?", (col, id_)).fetchone()
            if v and v[0] == texto:
                return
            if v:
                self.con.execute("INSERT INTO historial(col, id, json, t) VALUES(?,?,?,?)", (col, id_, *v))
                self.con.execute("DELETE FROM historial WHERE col=? AND id=? AND n NOT IN (SELECT n FROM historial WHERE col=? AND id=? ORDER BY n DESC LIMIT 20)", (col, id_, col, id_))
            self.con.execute("INSERT OR REPLACE INTO docs VALUES(?,?,?,?)", (col, id_, texto, time.time()))


def manejador(base, clave):
    class M(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        server_version = "PlanRutero"
        timeout = 30

        def resp(self, estado, cuerpo=b"", cerrar=False):
            self.send_response(estado)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(cuerpo)))
            if cerrar:
                self.send_header("Connection", "close")
                self.close_connection = True
            self.end_headers()
            self.wfile.write(cuerpo)

        def ruta(self):
            """Devuelve (colección, id o None); contesta y devuelve None si la petición no vale."""
            p = urlsplit(self.path).path.strip("/").split("/")
            if p == ["salud"]:
                self.resp(200, b'{"ok":true}')
                return None
            if not hmac.compare_digest(self.headers.get("X-PlanRutero-Key", "").encode(), clave.encode()):
                time.sleep(0.5)      # frena a quien pruebe claves
                self.resp(401, b'{"error":"clave"}', True)
                return None
            if len(p) not in (2, 3) or p[0] != "api" or p[1] not in COLECCIONES or (len(p) == 3 and not ID.fullmatch(unquote(p[2]))):
                self.resp(404, b'{"error":"no existe"}', True)
                return None
            return p[1], unquote(p[2]) if len(p) == 3 else None

        def do_GET(self):
            r = self.ruta()
            if not r:
                return
            col, id_ = r
            filas = [f for f in base.lista(col) if id_ in (None, f[0])]
            self.resp(200, json.dumps([{**json.loads(j), "_id": i} for i, j in filas], ensure_ascii=False).encode())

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
            print(time.strftime("%d/%m %H:%M:%S"), self.command or "", urlsplit(self.path).path if getattr(self, "path", None) else "", a[1] if len(a) > 1 else "")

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
    s = ThreadingHTTPServer(("127.0.0.1" if o.solo_local else "0.0.0.0", o.puerto), manejador(Base(d / "planrutero.db"), clave))
    s.daemon_threads = True
    print(f"PlanRutero en marcha en el puerto {o.puerto}\nClave del grupo: {clave}\nBase de datos: {d / 'planrutero.db'}\nPara pararlo: Ctrl+C")
    try:
        s.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
