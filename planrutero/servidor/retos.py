"""El bot que propone retos: 5 fáciles por semana y 10 más serios al mes, cerca de Castro Urdiales y Barakaldo.

Cada reto es una regla de cuentas.py, así que el servidor comprueba solo quién lo cumple. Los sitios están en lugares.json: a todos
se llega por vía abierta a motos y los altos que cierran con nieve solo salen en su época. Ningún reto habla de velocidad ni de tiempo.
"""
import random
from datetime import timedelta

PTS = {"fácil": 20, "medio": 30, "difícil": 60, "épico": 100}


def cierra(d):
    """Cantabria cierra las pistas a las motos por los incendios en estas fechas."""
    return 115 <= d.month * 100 + d.day <= 430


def nota_off(ini, fin):
    q = "Cuenta la pista donde consta que se puede ir en moto."
    return q + (" Ahora Cantabria las tiene cerradas a las motos: tira hacia Burgos, por el valle de Mena o Las Merindades." if cierra(ini) or cierra(fin) else "")


def sitios(L, mes, usados, rnd, ok):
    q = [p for p in L if ok(p) and (not p.get("meses") or p["meses"][0] <= mes <= p["meses"][1])]
    rnd.shuffle(q)
    return sorted(q, key=lambda p: usados.get(p["id"], 0))      # primero los que hace más que no salen


def el(n):
    """«el puerto de Orduña», pero «Frías»."""
    return "el " + n[0].lower() + n[1:] if n.split()[0] in ("Puerto", "Mirador", "Alto", "Portillo", "Faro", "Balcón") else n


def al(n):
    return "a " + n if el(n) == n else "al" + el(n)[2:]


def al_sitio(p, dif, frases, rnd):
    alt = f" Está a {p['alt']} m." if (p.get("alt") or 0) >= 500 else ""
    a, b = p["km"]
    lejos = (f"entre {a} y {b} km, según de dónde salgas" if b - a > 4 else f"a unos {a} km") + (". Da para un fin de semana con noche fuera." if b > 190 else ".")
    return {"n": rnd.choice(frases).format(N=p["n"], el=el(p["n"]), al=al(p["n"])), "tx": f"Llega {al(p['n'])}, {lejos}{alt}",
            "dif": dif, "dato": "lugar", "meta": 1, "si": {"sitio": "l:" + p["id"]}, "lugar": p["id"]}


def semana(ini, L, usados, activos):
    fin, r = ini + timedelta(7), random.Random(f"semana {ini}")
    S = sitios(L, ini.month, usados, r, lambda p: p["km"][0] <= 60 and p["km"][1] <= 82)
    a = S[0]
    b = next((p for p in S[1:] if abs(p["p"][0] - a["p"][0]) + abs(p["p"][1] - a["p"][1]) > .25), S[1])     # que no caigan los dos en el mismo lado
    F = ["Asómate {al}", "Hasta {el} y vuelta", "Vuelta corta: {N}", "Hoy toca {el}", "Escapada {al}"]
    R = [al_sitio(a, "fácil", F[:3], r), al_sitio(b, "fácil", F[3:], r)]
    k = r.choice([15, 20, 25, 30])
    v = r.choice([80, 100, 120, 150])
    R.append(r.choice([
        {"n": "Barro en las botas", "tx": f"Suma {k} km de off entre todas tus salidas de la semana. " + nota_off(ini, fin), "dato": "off_km", "meta": k},
        {"n": "La vuelta de siempre, más larga", "tx": f"Suma {v} km en la semana.", "dato": "km", "meta": v},
        {"n": "Media y media", "tx": "Una salida con 25 km de asfalto y 10 de off. " + nota_off(ini, fin), "dato": "salidas", "meta": 1, "si": {"road_min": 25, "off_min": 10}},
        {"n": "Rizar el rizo", "tx": "Una salida con 100 curvas. Bien hechas, sin prisa.", "dato": "curvas", "meta": 100, "ambito": "salida"}]))
    f, h = r.choice([70, 72, 75, 78]), r.choice([85, 88, 90])
    R.append(r.choice([
        {"n": "Mano de seda", "tx": f"Flow de {f} o más en una salida de 30 km.", "dato": "flow", "meta": f, "ambito": "salida", "si": {"km_min": 30}},
        {"n": "Frena como si llevaras huevos", "tx": f"Frenada de {h} o más en una salida de 30 km.", "dato": "reg", "meta": h, "ambito": "salida", "si": {"km_min": 30}},
        {"n": "Por el carril bueno", "tx": "Una salida de 30 km con el 90 % dentro del límite.", "dato": "dentro", "meta": 90, "ambito": "salida", "si": {"km_min": 30}},
        {"n": "Suave, suave", "tx": f"Suavidad de {f + 5} o más en una salida de 30 km.", "dato": "suave", "meta": f + 5, "ambito": "salida", "si": {"km_min": 30}}]))
    X = [{"n": "Colonizador", "tx": "Pisa 5 cuadros del mapa en los que nunca habías estado.", "dato": "cuadros_nuevos", "meta": 5},
         {"n": "Uno de puerto", "tx": "Cruza 2 puertos distintos.", "dato": "puertos_dist", "meta": 2},
         {"n": "Doble sesión", "tx": "Sal en moto dos días distintos.", "dato": "dias", "meta": 2},
         {"n": "Para y mira", "tx": "Pasa por un mirador, el que quieras.", "dato": "miradores", "meta": 1},
         {"n": "Camino nuevo", "tx": "Haz 15 km por donde no habías pasado nunca.", "dato": "km_nuevos", "meta": 15}]
    if activos > 1:
        X += [{"n": "Mejor en compañía", "tx": "Sal con alguien del grupo. Con ir juntos 5 km vale, si los dos subís la salida.", "dato": "grupo_salidas", "meta": 1}] * 2
    R.append(r.choice(X))
    for q in R:
        q.update({"dif": "fácil", "pts": PTS["fácil"]})
    return R


def mes(ini, fin, L, usados, activos):
    r, m = random.Random(f"mes {ini}"), ini.month
    verano = 5 <= m <= 10
    altos = sitios(L, m, usados, r, lambda p: (p.get("alt") or 0) >= (1200 if verano else 850))
    lejos = [p for p in sitios(L, m, usados, r, lambda p: p["km"][0] >= 85) if p not in altos[:2]]
    G = ["{N}, sin excusas", "A por {el}", "{N} te espera", "Foto o no vale: {N}"]
    r.shuffle(G)
    P = altos[:2] + lejos[:2]
    R = [al_sitio(p, "difícil" if p["km"][0] > 100 or (p.get("alt") or 0) >= 1200 else "medio", [g], r) for p, g in zip(P, G)]
    if not verano:
        for q, p in zip(R, P):
            if (p.get("alt") or 0) >= 850:
                q["tx"] += " Mira antes si hay nieve o hielo."
    off, sem = r.choice([120, 150, 180]), r.choice([200, 220])
    R.append({"n": "Semana de monte", "tx": f"{sem} km de off en una misma semana, de lunes a domingo. " + nota_off(ini, fin), "dif": "épico", "dato": "off_km", "meta": sem, "ambito": "semana"} if r.random() < .5 or not verano and off > 150 else
             {"n": "Mes de barro", "tx": f"{off} km de off en el mes. " + nota_off(ini, fin), "dif": "difícil", "dato": "off_km", "meta": off})
    a = r.choice([1500, 1500, 1600]) if verano else r.choice([900, 1000])
    R.append({"n": f"Por encima de {a}", "tx": f"Sube con la moto a {a} m de altitud, por donde quieras. El bot lo mira en el mapa." + ("" if verano else " Mira antes si hay nieve o hielo."), "dif": "difícil" if verano else "medio", "dato": "alt_max", "meta": a, "ambito": "salida"})
    f = r.choice([82, 84, 85])
    R.append(r.choice([
        {"n": "Fino de verdad", "tx": f"Flow de {f} o más en una salida de 80 km.", "dif": "difícil", "dato": "flow", "meta": f, "ambito": "salida", "si": {"km_min": 80}},
        {"n": "Cuatro de cuatro", "tx": "Cuatro salidas de 30 km con flow de 75 o más.", "dif": "difícil", "dato": "salidas", "meta": 4, "si": {"km_min": 30, "flow_min": 75}},
        {"n": "Ni un frenazo", "tx": "40 km seguidos sin ningún frenazo brusco.", "dif": "medio", "dato": "sin_frenazo", "meta": 40, "ambito": "salida"}]))
    k, c, u = r.choice([500, 600, 800]), r.choice([800, 1000, 1200]), r.choice([8, 10, 12])
    R.append(r.choice([
        {"n": "Rueda gastada", "tx": f"{k} km en el mes.", "dif": "medio" if k < 800 else "difícil", "dato": "km", "meta": k},
        {"n": "Mareo garantizado", "tx": f"{c} curvas en el mes.", "dif": "medio", "dato": "curvas", "meta": c},
        {"n": "Coleccionista de puertos", "tx": f"{u} puertos distintos en el mes.", "dif": "difícil", "dato": "puertos_dist", "meta": u},
        {"n": "Escalera al cielo", "tx": "6.000 m de subida en el mes.", "dif": "difícil", "dato": "subida", "meta": 6000}]))
    X = [{"n": "Mapa en blanco", "tx": "Pisa 40 cuadros nuevos del mapa.", "dif": "medio", "dato": "cuadros_nuevos", "meta": 40},
         {"n": "Turista accidental", "tx": "Pasa por 6 miradores distintos.", "dif": "medio", "dato": "miradores", "meta": 6},
         {"n": "Seis días de moto", "tx": "Sal en moto seis días distintos.", "dif": "medio", "dato": "dias", "meta": 6},
         {"n": "Terreno desconocido", "tx": "Haz 120 km por donde no habías pasado nunca.", "dif": "difícil", "dato": "km_nuevos", "meta": 120}]
    if activos > 1:
        X.append({"n": "Cuadrilla fija", "tx": "Tres salidas con alguien del grupo.", "dif": "medio", "dato": "grupo_salidas", "meta": 3})
    R.append(r.choice(X))
    n = max(2, activos)
    R.append({**r.choice([
        {"n": "Todos al monte", "tx": f"{70 * n} km de off entre todo el grupo. " + nota_off(ini, fin), "dato": "off_km", "meta": 70 * n},
        {"n": "Kilómetros a escote", "tx": f"{400 * n} km entre todo el grupo.", "dato": "km", "meta": 400 * n},
        {"n": "A pintar el mapa", "tx": f"{30 * n} cuadros nuevos entre todo el grupo.", "dato": "cuadros_nuevos", "meta": 30 * n},
        {"n": "Puertos a pachas", "tx": f"{12 * n} puertos cruzados entre todo el grupo.", "dato": "puertos", "meta": 12 * n}]), "dif": "medio", "equipo": 1})
    for q in R:
        q["pts"] = PTS[q["dif"]]
    return R
