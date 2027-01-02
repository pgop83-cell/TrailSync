"""El tiempo en los sitios de los retos: previsión de MET Norway (unos nueve días) y qué días pasados fueron buenos para la moto.

Solo se pregunta por los sitios de lugares.json, redondeados a una cuadrícula de unos 20 km: nunca por dónde está o dónde vive nadie.
Sin conexión no pasa nada: los retos salen igual, sin mirar el tiempo.
"""
import json
import math
import threading
import time
import urllib.request
from datetime import date, datetime, timedelta

AGENTE = "PlanRuteroBot/1.0 (bot de un grupo de motos; Python-urllib)"
DESDE, HASTA = 9, 19        # las horas de moto
FIESTAS = {101, 106, 501, 815, 1012, 1101, 1206, 1208, 1225}       # las de toda España con día fijo
CERCA = 90                  # km: por ahí andan los retos de la semana


def pide(lon, lat):
    u = f"https://api.met.no/weatherapi/locationforecast/2.0/compact?lat={lat:.2f}&lon={lon:.2f}"
    with urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": AGENTE}), timeout=6) as r:
        return json.loads(r.read())


def celda(p):
    return f"{round(p[0] / .25) * .25:.2f},{round(p[1] / .2) * .2:.2f}"


def dias(j):
    """De la respuesta de MET a {día: [agua mm, viento km/h, mínima, máxima, nieve]} entre las 9:00 y las 19:00."""
    D = {}
    for x in j["properties"]["timeseries"]:
        d = x["data"]
        n, h = (d.get("next_1_hours"), 1) if d.get("next_1_hours") else (d.get("next_6_hours"), 6)
        if not n:
            continue
        t = datetime.fromtimestamp(datetime.fromisoformat(x["time"].replace("Z", "+00:00")).timestamp())
        dentro = max(0, min(HASTA, t.hour + h) - max(DESDE, t.hour))
        if not dentro:
            continue
        i, mm = d["instant"]["details"], n.get("details", {}).get("precipitation_amount") or 0
        v, c = i["wind_speed"] * 3.6, i["air_temperature"]
        o = D.setdefault(str(t.date()), [0, 0, 99, -99, 0, 0])
        o[0] += mm * dentro / h
        o[1] = max(o[1], v)
        o[2], o[3] = min(o[2], c), max(o[3], c)
        o[4] = o[4] or int(mm >= .2 and c < 1.2 or any(k in n["summary"]["symbol_code"] for k in ("snow", "sleet")))
        o[5] += dentro
    # un día con pocas horas de datos (hoy por la tarde, o el último) no dice nada
    return {k: [round(o[0], 1), round(o[1]), round(o[2]), round(o[3]), o[4]] for k, o in D.items() if o[5] >= 6}


def malo(o):
    """Un día en el que casi nadie coge la moto."""
    return o[0] >= 5 or o[1] >= 50 or o[3] < 3 or bool(o[4])


def nota(o):
    return 100 - o[0] * 8 - max(0, o[1] - 20) * 1.5 - max(0, 8 - o[3]) * 4 - max(0, o[3] - 32) * 4 - (20 if o[2] < 1 else 0) - (60 if malo(o) else 0)


class Tiempo:
    pausa = .6      # segundos entre zona y zona: MET rechaza (429) a quien pide muchas de golpe

    def __init__(self, meta, lugares, ahora=time.time, pide=pide):
        self.meta, self.ahora, self.pide, self.lock, self.probado = meta, ahora, pide, threading.Lock(), 0
        self.medio = {}     # lo que ya se ha bajado de una previsión que se quedó a medias: {zona: (cuándo, previsión)}
        self.celdas = sorted({celda(p["p"]) for p in lugares if p["km"][0] <= CERCA})
        self.cerca = {celda(p["p"]) for p in lugares if p["km"][0] <= 50}
        try:
            self.c = json.loads(meta("cielo", "{}"))
        except ValueError:
            self.c = {}

    def mira(self, edad=3 * 3600, espera=60):
        """Pide la previsión si la que hay tiene más de «edad» segundos. No lo intenta más de una vez cada diez minutos."""
        with self.lock:
            a = self.ahora()
            if a - self.c.get("t", 0) < edad or a - self.probado < 590:
                return
            self.probado, tope, fallo = a, time.monotonic() + espera, None
            R = {k: v for k, v in self.medio.items() if a - v[0] < 3600}
            for k in self.celdas:
                if k in R:
                    continue
                if time.monotonic() > tope:
                    fallo = fallo or "tarda"
                    break
                try:
                    j = self.pide(*map(float, k.split(",")))
                    R[k] = a, {"alt": (j["geometry"]["coordinates"] + [None] * 3)[2], "d": dias(j)}
                except Exception as e:
                    fallo = repr(e)[:150]
                    if getattr(e, "code", 0) in (403, 429) or not R:      # nos frenan, o no hay conexión: se sigue dentro de diez minutos por donde iba
                        break
                time.sleep(self.pausa)
            self.medio = R
            if len(R) < len(self.celdas) * .7:
                print(f"tiempo: sin previsión, {len(R)} de {len(self.celdas)} zonas,", fallo)
                return
            self.medio, R = {}, {k: v[1] for k, v in R.items()}
            hoy, pas = date.fromtimestamp(a), dict(self.c.get("pas", {}))
            h = [malo(R[k]["d"][str(hoy)]) for k in self.cerca if k in R and str(hoy) in R[k]["d"]]
            if h:       # lo que se dice hoy de hoy es lo que queda apuntado
                pas[str(hoy)] = int(sum(h) < len(h) / 2)
            self.c = {"t": a, "c": R, "pas": {k: v for k, v in pas.items() if k >= str(hoy - timedelta(45))}}
            self.meta("cielo", 0, json.dumps(self.c, separators=(",", ":")))

    def dia(self, p, d):
        """[agua, viento, mínima, máxima, nieve] en un sitio ese día, con la temperatura corregida por la altura; None si no se sabe."""
        if self.ahora() - self.c.get("t", 0) > 36 * 3600:
            return None
        q = self.c["c"].get(celda(p["p"]))
        o = q and q["d"].get(str(d))
        if not o:
            return None
        k = ((q["alt"] if q["alt"] is not None else p.get("alt") or 0) - (p.get("alt") or 0)) * .0065
        lo, hi = round(o[2] + k), round(o[3] + k)
        return [o[0], o[1], lo, hi, int(bool(o[4]) or o[0] >= .5 and (lo + hi) / 2 < 1.2)]

    def junto(self, P, d):
        """Lo peor de una vuelta por varios sitios ese día."""
        L = [self.dia(p, d) for p in P]
        return None if not L or None in L else [max(o[0] for o in L), max(o[1] for o in L), min(o[2] for o in L), min(o[3] for o in L), max(o[4] for o in L)]

    def mejor(self, P, desde, hasta):
        """(día, tiempo) del mejor día de esa vuelta entre dos fechas. A igualdad, el fin de semana o un festivo. None si no hay previsión."""
        L = [(d, o) for d in (desde + timedelta(n) for n in range((hasta - desde).days + 1)) for o in [self.junto(P, d)] if o]
        return max(L, key=lambda x: nota(x[1]) + (15 if x[0].weekday() > 4 or x[0].month * 100 + x[0].day in FIESTAS else 0), default=None)

    def finde_malo(self, sabado):
        """True solo si consta que ni el sábado ni el domingo fueron días de moto."""
        return all(self.c.get("pas", {}).get(str(sabado + timedelta(k))) == 0 for k in (0, 1))
