"""El bot que propone retos: 5 fáciles por semana y 10 más serios al mes, cerca de Castro Urdiales y Barakaldo.

Son sobre todo de trail: subir a un sitio por pista o sumar km de off, con uno de carretera. Como con mal tiempo apenas se sale, los cinco de la
semana caben en una sola salida, y nueve de los diez del mes en otra: los sitios se eligen en la misma vuelta y lo demás sale por el camino.
Los de la semana miran la previsión (tiempo.py): van donde haga mejor y, si no se ve ningún día bueno, quedan más cerca.
Cada reto es una regla de cuentas.py, así que el servidor comprueba solo quién lo cumple. Los sitios están en lugares.json: a todos
se llega por vía abierta a motos y los altos que cierran con nieve solo salen en su época. «pista» son los km de pista del final;
«cierre», que esas pistas son de Cantabria y no se proponen mientras están cerradas (2, además, las del oeste y el sur, de agosto a mediados de octubre). «d» es la descripción de un sitio que merece la visita; «p» es
donde para la moto, aunque después haya que andar. Ningún reto habla de velocidad ni de tiempo.
"""
import math
import random
from datetime import timedelta
from itertools import permutations

import tiempo as TI

PTS = {"fácil": 20, "medio": 30, "difícil": 60, "épico": 100}


def cierra(d):
    """Cantabria cierra las pistas a las motos por los incendios en estas fechas."""
    return 115 <= d.month * 100 + d.day <= 430


def nota_off(ini, fin):
    q = "Cuenta la pista donde consta que se puede ir en moto."
    return q + (" Ahora Cantabria las tiene cerradas a las motos: tira hacia Burgos, por el valle de Mena o Las Merindades." if cierra(ini) or cierra(fin) else "")


def abierto(p, ini, fin=None):
    """Si a ese sitio se puede ir todos los días entre esos dos: ni nieve ni pistas cerradas."""
    for i in range(((fin or ini) - ini).days + 1):
        d = ini + timedelta(i)
        if p.get("meses") and not p["meses"][0] <= d.month <= p["meses"][1] or p.get("cierre") and cierra(d) or p.get("cierre") == 2 and 801 <= d.month * 100 + d.day <= 1015:
            return False
    return True


def sitios(L, ini, fin, usados, rnd, ok):
    q = [p for p in L if ok(p) and abierto(p, ini, fin)]
    rnd.shuffle(q)
    return sorted(q, key=lambda p: (usados.get(p["id"], 0), not p.get("antes")))      # primero los que hace más que no salen, y de esos los pedidos


def el(n):
    """«el puerto de Orduña» y «la cascada de Peñaladros», pero «Frías»."""
    a = "el " if n.split()[0] in ("Puerto", "Mirador", "Alto", "Portillo", "Faro", "Balcón", "Embalse", "Monte", "Pico", "Collado", "Castillo", "Monasterio", "Columpio", "Salto", "Pozo") else \
        "la " if n.split()[0] in ("Cascada", "Ermita", "Torre", "Fuentona") else "las " if n.split()[0] == "Secuoyas" else ""
    return a + n[0].lower() + n[1:] if a else n


def al(n):
    return "al" + el(n)[2:] if el(n).startswith("el ") else "a " + el(n)


def al_sitio(p, dif, frases, rnd):
    alt = f" Está a {p['alt']} m." if (p.get("alt") or 0) >= 500 else ""
    a, b = p["km"]
    lejos = (f"entre {a} y {b} km, según de dónde salgas" if b - a > 4 else f"a unos {a} km") + (". Da para un fin de semana con noche fuera." if b > 190 else ".")
    if p.get("pista"):
        lejos += f" El final es de pista, unos {max(1, round(p['pista']))} km."
        alt += ("" if p.get("d") else " Vale llegar por la pista hasta el sitio.") + " Si una señal lo prohíbe, no sigas."
    if p.get("d"):
        alt += " " + p["d"]
    return {"n": rnd.choice(frases).format(N=p["n"], el=el(p["n"]), al=al(p["n"])), "tx": f"Llega {al(p['n'])}, {lejos}{alt}",
            "dif": dif, "dato": "lugar", "meta": 1, "si": {"sitio": "l:" + p["id"]}, "lugar": p["id"]}


def de_pista(p):
    return bool(p.get("pista"))


def hav(a, b):
    return math.hypot((a[0] - b[0]) * math.cos(math.radians(a[1])), a[1] - b[1]) * 111.195


def orden(P):
    """Los sitios en el orden de la vuelta más corta desde casa, y sus km, contados desde la casa que queda más lejos. Por carretera se hacen casi dos km por cada uno en línea recta."""
    return min(((list(q), round(q[0]["km"][1] + q[-1]["km"][1] + sum(hav(a["p"], b["p"]) * 1.9 for a, b in zip(q, q[1:])))) for q in permutations(P)), key=lambda x: x[1])


def vuelta(M, A, n, tope, pista, cielo, ok=lambda p: True):
    """Una salida que pasa por n sitios con pista y uno de carretera, de entre 75 y «tope» km: (sitios en orden, km, mejor día).

    M y A vienen con los que hace más que no salen primero. Con previsión, entre las primeras opciones gana la que tenga mejor día."""
    V = []
    for i, a in enumerate(M):
        if not ok(a):
            continue
        P = [a]
        for S, c in ((M, n - 1), (A, 1)):
            for _ in range(c):
                # que pille cerca y que no haya salido hace poco. Dos sitios a menos de 1 km serían el mismo reto dos veces
                q = [(orden(P + [p])[1] + 30 * j / len(S), j) for j, p in enumerate(S) if all(hav(p["p"], x["p"]) > 1 for x in P) and min(hav(p["p"], x["p"]) for x in P) < 30]
                if q:
                    P.append(S[min(q)[1]])
        R, km = orden(P)
        if len(P) == n + 1 and 75 <= km <= tope and sum(p.get("pista") or 0 for p in P) >= pista:
            m = cielo(P)
            V.append((-i * 3 + (TI.nota(m[1]) if m else 0), -i, R, km, m))
            if len(V) == (30 if m else 1):
                break
    return max(V, key=lambda v: v[:2])[2:] if V else None


def busca(M, A, n, tope, pista, cielo, ok=lambda p: True):
    """Como vuelta, aflojando lo que se pide hasta que salga alguna."""
    for t, q, o in ((tope, pista, ok), (tope * 1.3, pista, ok), (tope * 1.3, pista, lambda p: True), (999, 0, lambda p: True)):
        v = vuelta(M, A, n, t, q, cielo, o)
        if v:
            return v


def de_off(P, lo, hi):
    """Km de off que salen casi solos en esa vuelta: las pistas del final, ida y vuelta."""
    return max(lo, min(hi, int(sum(p.get("pista") or 0 for p in P) * 1.7 / 5) * 5))


def semana(ini, L, usados, activos, cielo=None, hoy=None):
    """Cinco retos que caben en una sola salida. cielo(sitios, desde, hasta) da el mejor día, si hay previsión."""
    fin, r = ini + timedelta(6), random.Random(f"semana {ini}")
    seco, desde = not (cierra(ini) or cierra(fin)), max(ini, hoy or ini)
    M = sitios(L, ini, fin, usados, r, lambda p: de_pista(p) and p["km"][0] <= 82)
    A = sitios(L, ini, fin, usados, r, lambda p: not de_pista(p) and p["km"][0] <= 82 and p["km"][1] <= 95)
    mira = lambda P: cielo and cielo(P, desde, fin)
    V, km, m = busca(M, A, 2, 155 if seco else 135, 5, mira)
    mal = bool(m) and TI.malo(m[1])
    if mal:     # no se ve ni un día bueno: que al menos sea corta, por si se abre un rato
        V, km, m = busca(M, A, 2, 110, 5, mira)
    a, b = [p for p in V if de_pista(p)]
    c = next(p for p in V if not de_pista(p))
    F = ["Sube {al}", "Por pista {al}", "Hoy toca {el}", "Escapada {al}"]
    r.shuffle(F)
    R = [al_sitio(a, "fácil", F[:2], r), al_sitio(b, "fácil", F[2:], r)]
    k = de_off(V, 10, 15 if mal else 30)
    R.append({"n": r.choice(["Barro en las botas", f"{k} km de pistas", "Ración de monte"]), "tx": f"Suma {k} km de off, de una vez o en varias salidas. " + nota_off(ini, fin), "dato": "off_km", "meta": k})
    R.append(al_sitio(c, "fácil", ["Conquista {el}", "Hasta {el} y vuelta", "Uno de carretera: {N}"] if not c.get("d") else ["Descubre {el}", "Hasta {el} y vuelta"], r))
    f = r.choice([70, 72, 75])
    X = [{"n": "Media y media", "tx": "Una salida con 20 km de asfalto y 10 de off. " + nota_off(ini, fin), "dato": "salidas", "meta": 1, "si": {"road_min": 20, "off_min": 10}},
         {"n": "Camino nuevo", "tx": "Haz 15 km por donde no habías pasado nunca, siempre por vías abiertas a las motos.", "dato": "km_nuevos", "meta": 15},
         {"n": "Colonizador", "tx": "Pisa 5 cuadros del mapa en los que nunca habías estado, siempre por vías abiertas a las motos.", "dato": "cuadros_nuevos", "meta": 5},
         {"n": "Fino en el barro", "tx": f"Flow de {f} o más en una salida con 10 km de off. " + nota_off(ini, fin), "dato": "flow", "meta": f, "ambito": "salida", "si": {"off_min": 10}},
         {"n": "Cuesta arriba", "tx": "Suma 800 m de subida.", "dato": "subida", "meta": 800}]
    if activos > 1 and not mal:
        X += [{"n": "Mejor en compañía", "tx": "Sal con alguien del grupo. Con ir juntos 5 km vale, si los dos subís la salida.", "dato": "grupo_salidas", "meta": 1}] * 2
    R.append(r.choice(X))
    for q in R:
        q.update({"dif": "fácil", "pts": PTS["fácil"], "junto": 1})
    R[0]["vuelta"] = {"l": [p["id"] for p in V], "km": km}
    return R


def mes(ini, fin, L, usados, activos):
    """Diez retos: nueve caben en una sola salida, más larga que la de la semana, y el otro es para ir sumando."""
    r, seco = random.Random(f"mes {ini}"), not (cierra(ini) or cierra(fin))
    verano = 5 <= ini.month <= 10
    alto = 900 if verano else 800
    M = sitios(L, ini, fin, usados, r, lambda p: de_pista(p) and p["km"][0] <= 100)
    A = sitios(L, ini, fin, usados, r, lambda p: not de_pista(p) and p["km"][0] <= 110 and (p.get("d") or (p.get("alt") or 0) >= 500))
    V, km, _ = busca(M, A, 4, 225 if verano else 165, 12, lambda P: None, lambda p: (p.get("alt") or 0) >= alto)
    P, c = [p for p in V if de_pista(p)], next(p for p in V if not de_pista(p))
    P.sort(key=lambda p: -(p.get("alt") or 0))
    G = ["{N}, sin excusas", "A por {el}", "{N} te espera", "Hasta arriba: {N}" if (P[0].get("alt") or 0) >= alto else "Foto o no vale: {N}"]
    Q = [al_sitio(p, "difícil" if p["km"][0] >= 65 or (p.get("alt") or 0) >= 1100 else "medio", [g], r) for p, g in zip(P, [G[3]] + r.sample(G[:3], 3))]
    Q.append(al_sitio(c, "difícil" if c["km"][0] > 100 or (c.get("alt") or 0) >= 1200 else "medio", ["Descubre {el}" if c.get("d") else "Conquista {el}"], r))
    if not verano:
        for q, p in zip(Q, P + [c]):
            if (p.get("alt") or 0) >= 800:
                q["tx"] += " Mira antes si hay nieve o hielo."
    una = de_off(V, 15, 50)
    off = max(una + 30, r.choice([100, 120, 140] if verano else [60, 70, 80]))
    n, nota, a = max(2, activos), nota_off(ini, fin), max(3, (P[0].get("alt") or 0) // 100) * 100
    R = Q + [
        {"n": "Mes de barro", "tx": f"{off} km de off en el mes. " + nota, "dif": "difícil", "dato": "off_km", "meta": off},
        {"n": f"{una} km de pistas del tirón", "tx": f"Una sola salida con {una} km de off, a tu ritmo y con las paradas que quieras. " + nota, "dif": "medio", "dato": "off_km", "meta": una, "ambito": "salida"},
        {"n": f"Por encima de {a}", "tx": f"Sube con la moto a {a} m de altitud, por cualquier vía abierta a las motos. El bot lo mira en el mapa." + ("" if verano else " Mira antes si hay nieve o hielo."), "dif": "medio", "dato": "alt_max", "meta": a, "ambito": "salida"}]
    f, u = r.choice([78, 80, 82]), min(una, 25)
    X = [{"n": "Fino en el monte", "tx": f"Flow de {f} o más en una salida con {u} km de off. " + nota, "dif": "difícil", "dato": "flow", "meta": f, "ambito": "salida", "si": {"off_min": u}},
         {"n": "Escalera al cielo", "tx": "1.500 m de subida en una sola salida.", "dif": "medio", "dato": "subida", "meta": 1500, "ambito": "salida"},
         {"n": "Mapa en blanco", "tx": "Pisa 15 cuadros nuevos del mapa, siempre por vías abiertas a las motos.", "dif": "medio", "dato": "cuadros_nuevos", "meta": 15},
         {"n": "Terreno desconocido", "tx": "Haz 40 km por donde no habías pasado nunca, siempre por vías abiertas a las motos.", "dif": "medio", "dato": "km_nuevos", "meta": 40}]
    if activos > 1:
        X.append({"n": "Cuadrilla", "tx": "Una salida de 30 km de off o más con alguien del grupo." if una >= 30 else "Una salida con alguien del grupo y 15 km de off o más.", "dif": "medio", "dato": "grupo_salidas", "meta": 1, "si": {"off_min": 30 if una >= 30 else 15}})
    R.append(r.choice(X))
    R.append({**r.choice([{"n": "Todos al monte", "tx": f"{una * n} km de off entre todo el grupo. " + nota, "dato": "off_km", "meta": una * n}] * 2 + [
        {"n": "A pintar el mapa", "tx": f"{15 * n} cuadros nuevos entre todo el grupo, siempre por vías abiertas a las motos.", "dato": "cuadros_nuevos", "meta": 15 * n}]), "dif": "medio", "equipo": 1})
    for q in R:
        q["pts"] = PTS[q["dif"]]
        if q["n"] != "Mes de barro":
            q["junto"] = 1
    R[0]["vuelta"] = {"l": [p["id"] for p in V], "km": km}
    return R
