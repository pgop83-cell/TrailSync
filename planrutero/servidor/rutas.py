"""Calcula rutas en el PC con el mismo motor, los mismos perfiles y las mismas opciones que el móvil (motor/btools/router/Rutas.java).

El motor se enciende con la primera ruta y se apaga tras diez minutos sin ninguna, para no gastar memoria. Usa el Java y los .rd5 del bot.
No se guarda ni se escribe en ningún sitio desde dónde ni hasta dónde va la ruta."""
import itertools, math, os, subprocess, threading, time
from pathlib import Path

PERFILES = {"directa", "divertida", "carretera", "mixta", "facil", "trail", "dificil"}
COLA, ESPERA, OCIO = 24, 19, 600      # el móvil deja de esperar a los 20 s, y el motor abandona a los 17 (Rutas.java)


class Rutas:
    def __init__(self, java, mapas, bot):
        self.java, self.mapas, self.bot = java, mapas, Path(bot)
        self.lock, self.n, self.pide, self.p, self.uso = threading.Lock(), itertools.count(1), {}, None, 0
        self.hilos = max(2, min(6, (os.cpu_count() or 2) - 1))

    def vale(self):
        return bool(self.java and self.mapas and all((self.bot / (x + ".brf")).is_file() for x in PERFILES))

    def enciende(self):
        """Con el cerrojo echado."""
        if self.p and self.p.poll() is None:
            return
        cp = os.pathsep.join(str(self.bot / x) for x in ("brouter.jar", "moto.jar"))
        self.p = subprocess.Popen([str(self.java), "-Xmx768m", "-cp", cp, "btools.router.Rutas", str(self.mapas), str(self.bot), str(self.hilos)],
                                  stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, creationflags=0x08000000 if os.name == "nt" else 0)  # sin ventana
        threading.Thread(target=self.lee, args=(self.p,), daemon=True).start()
        threading.Thread(target=self.vigila, args=(self.p,), daemon=True).start()

    def lee(self, p):
        for l in p.stdout:
            i, _, r = l.rstrip(b"\r\n").partition(b"\t")
            with self.lock:
                q = self.pide.get(i)
            if q:
                q[1] = r
                q[0].set()
        with self.lock:      # se ha apagado: que nadie se quede esperando
            for q in self.pide.values():
                if q[2] is p:
                    q[0].set()

    def vigila(self, p):
        while p.poll() is None:
            time.sleep(20)
            with self.lock:
                if not self.pide and time.time() - self.uso > OCIO:
                    p.stdin.close()
                    break
        p.wait()

    def calcula(self, d):
        """Devuelve (estado http, json en bytes)."""
        try:
            per, pts, av = d["perfil"], [float(x) for x in d["p"]], [float(x) for x in d.get("av") or []]
            ley = d.get("ley", 0)      # qué normas se respetan (Ley.java). Las aplicaciones de antes de la 0.14.0 no lo mandan
            assert type(ley) is int and 0 <= ley < 256
            assert per in PERFILES and len(pts) == 4 and len(av) % 3 == 0 and len(av) <= 900 and all(map(math.isfinite, pts + av))
            assert all(-20 < x < 6 for x in pts[::2]) and all(26 < y < 45 for y in pts[1::2])
        except (KeyError, TypeError, ValueError, AssertionError):
            return 400, b'{"error":"formato"}'
        i, lista = str(next(self.n)).encode(), lambda v: ",".join("%.6f" % x for x in v)
        l = "\t".join([i.decode(), per, "".join("1" if d.get(k) is True else "0" for k in ("sen", "legal", "vet", "sinauto")) + str(ley), lista(pts), lista(av)])
        with self.lock:
            if len(self.pide) >= COLA:
                return 503, b'{"error":"ocupado"}'
            try:
                self.enciende()
                q = self.pide[i] = [threading.Event(), None, self.p]
                self.p.stdin.write((l + "\n").encode())
                self.p.stdin.flush()
            except (OSError, ValueError):
                self.pide.pop(i, None)
                return 503, b'{"error":"motor"}'
            self.uso = time.time()
        q[0].wait(ESPERA)
        with self.lock:
            self.pide.pop(i, None)
            self.uso = time.time()
        return (200, q[1]) if q[1] else (503, b'{"error":"motor"}')
