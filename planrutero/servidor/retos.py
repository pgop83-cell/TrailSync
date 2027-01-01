"""El bot que propone retos: 5 fáciles por semana y 10 más serios al mes, cerca de Castro Urdiales y Barakaldo.

Son sobre todo de trail: subir a un sitio por pista o sumar km de off. De carretera hay uno por semana y uno o dos al mes.
Cada reto es una regla de cuentas.py, así que el servidor comprueba solo quién lo cumple. Los sitios están en lugares.json: a todos
se llega por vía abierta a motos y los altos que cierran con nieve solo salen en su época. «pista» son los km de pista del final;
«cierre», que esas pistas son de Cantabria y no se proponen mientras están cerradas (2, además, las del oeste y el sur, de agosto a mediados de octubre). «d» es la descripción de un sitio que merece la visita; «p» es
donde para la moto, aunque después haya que andar. Ningún reto habla de velocidad ni de tiempo.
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


def abierto(p, ini, fin=None):
    """Si a ese sitio se puede ir entre esos dos días: ni nieve ni pistas cerradas."""
    fin = fin or ini
    return all(not p.get("meses") or p["meses"][0] <= d.month <= p["meses"][1] for d in (ini, fin)) and not (
        p.get("cierre") and (cierra(ini) or cierra(fin)) or p.get("cierre") == 2 and any(801 <= d.month * 100 + d.day <= 1015 for d in (ini, fin)))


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


def separa(S, a):
    """El siguiente de la lista que no cae por el mismo lado que a."""
    return next((p for p in S if p is not a and abs(p["p"][0] - a["p"][0]) + abs(p["p"][1] - a["p"][1]) > .2), next(p for p in S if p is not a))


def semana(ini, L, usados, activos):
    fin, r = ini + timedelta(6), random.Random(f"semana {ini}")
    seco = not (cierra(ini) or cierra(fin))
    M = sitios(L, ini, fin, usados, r, lambda p: de_pista(p) and p["km"][0] <= (62 if seco else 82))
    A = sitios(L, ini, fin, usados, r, lambda p: not de_pista(p) and p["km"][0] <= 60 and p["km"][1] <= 82)
    A.sort(key=lambda p: (usados.get(p["id"], 0), not p.get("antes"), p["n"].split()[0] not in ("Puerto", "Portillo", "Alto")))       # los puertos, antes que los miradores
    a = M[0]
    F = ["Sube {al}", "Por pista {al}", "Hoy toca {el}", "Escapada {al}"]
    r.shuffle(F)
    R = [al_sitio(a, "fácil", F[:2], r), al_sitio(separa(M, a), "fácil", F[2:], r)]
    k = r.choice([30, 40, 50] if seco else [20, 25, 30])
    R.append({"n": r.choice(["Barro en las botas", f"{k} km de pistas", "Ración de monte"]), "tx": f"Suma {k} km de off entre todas tus salidas de la semana. " + nota_off(ini, fin), "dato": "off_km", "meta": k})
    R.append(al_sitio(A[0], "fácil", ["Conquista {el}", "Hasta {el} y vuelta", "Uno de carretera: {N}"] if not A[0].get("d") else ["Descubre {el}", "Hasta {el} y vuelta"], r))
    u, f = r.choice([10, 12, 15]), r.choice([70, 72, 75])
    X = [{"n": "Media y media", "tx": f"Una salida con 20 km de asfalto y {u} de off. " + nota_off(ini, fin), "dato": "salidas", "meta": 1, "si": {"road_min": 20, "off_min": u}},
         {"n": "Camino nuevo", "tx": "Haz 15 km por donde no habías pasado nunca.", "dato": "km_nuevos", "meta": 15},
         {"n": "Colonizador", "tx": "Pisa 5 cuadros del mapa en los que nunca habías estado.", "dato": "cuadros_nuevos", "meta": 5},
         {"n": "Fino en el barro", "tx": f"Flow de {f} o más en una salida con {u} km de off. " + nota_off(ini, fin), "dato": "flow", "meta": f, "ambito": "salida", "si": {"off_min": u}},
         {"n": "Cuesta arriba", "tx": "Suma 1.200 m de subida en la semana.", "dato": "subida", "meta": 1200}]
    if activos > 1:
        X += [{"n": "Mejor en compañía", "tx": "Sal con alguien del grupo. Con ir juntos 5 km vale, si los dos subís la salida.", "dato": "grupo_salidas", "meta": 1}] * 2
    R.append(r.choice(X))
    for q in R:
        q.update({"dif": "fácil", "pts": PTS["fácil"]})
    return R


def mes(ini, fin, L, usados, activos):
    r, seco = random.Random(f"mes {ini}"), not (cierra(ini) or cierra(fin))
    verano = 5 <= ini.month <= 10
    alto = 900 if verano else 800
    M = sitios(L, ini, fin, usados, r, de_pista)
    P = []
    for ok in (lambda p: (p.get("alt") or 0) >= alto, lambda p: p["n"].startswith(("Embalse", "Lago", "Cascada")), lambda p: p["km"][0] >= 65, lambda p: p["km"][0] >= 40):
        P.append(next((p for p in M if ok(p) and p not in P), None) or next(p for p in M if p not in P))
    G = ["{N}, sin excusas", "A por {el}", "{N} te espera", "Hasta arriba: {N}" if (P[0].get("alt") or 0) >= alto else "Foto o no vale: {N}"]
    Q = [al_sitio(p, "difícil" if p["km"][0] >= 65 or (p.get("alt") or 0) >= 1100 else "medio", [g], r) for p, g in zip(P, [G[3]] + r.sample(G[:3], 3))]
    C = sitios(L, ini, fin, usados, r, lambda p: not de_pista(p) and (p.get("d") or ((p.get("alt") or 0) >= (1000 if verano else 800) or p["km"][0] >= 100) and p["n"].split()[0] in ("Puerto", "Portillo", "Alto")))
    Q.append(al_sitio(C[0], "difícil" if C[0]["km"][0] > 100 or (C[0].get("alt") or 0) >= 1200 else "medio", ["Descubre {el}" if C[0].get("d") else "Conquista {el}"], r))
    if not verano:
        for q, p in zip(Q, P + C[:1]):
            if (p.get("alt") or 0) >= 800:
                q["tx"] += " Mira antes si hay nieve o hielo."
    off, sem, una = r.choice([150, 180, 200] if seco else [80, 100, 120]), r.choice([200, 220] if seco else [120, 150]), r.choice([50, 60] if seco else [35, 40])
    n, nota = max(2, activos), nota_off(ini, fin)
    R = Q + [
        {"n": "Mes de barro", "tx": f"{off} km de off en el mes. " + nota, "dif": "difícil", "dato": "off_km", "meta": off},
        {"n": "Semana de monte", "tx": f"{sem} km de off en una misma semana, de lunes a domingo. " + nota, "dif": "épico", "dato": "off_km", "meta": sem, "ambito": "semana"} if r.random() < .5 else
        {"n": f"{una} km de pistas del tirón", "tx": f"Una sola salida con {una} km de off, a tu ritmo y con las paradas que quieras. " + nota, "dif": "medio", "dato": "off_km", "meta": una, "ambito": "salida"}]
    a = r.choice([1500, 1500, 1600]) if verano else r.choice([900, 1000])
    R.append({"n": f"Por encima de {a}", "tx": f"Sube con la moto a {a} m de altitud, por donde quieras. El bot lo mira en el mapa." + ("" if verano else " Mira antes si hay nieve o hielo."), "dif": "difícil" if verano else "medio", "dato": "alt_max", "meta": a, "ambito": "salida"})
    f, u = r.choice([78, 80, 82]), r.choice([8, 10, 12])
    X = [{"n": "Fino en el monte", "tx": f"Flow de {f} o más en una salida con 25 km de off. " + nota, "dif": "difícil", "dato": "flow", "meta": f, "ambito": "salida", "si": {"off_min": 25}},
         {"n": "Cuatro días de tierra", "tx": "Cuatro salidas con 15 km de off o más. " + nota, "dif": "difícil", "dato": "salidas", "meta": 4, "si": {"off_min": 15}},
         {"n": "Escalera al cielo", "tx": "6.000 m de subida en el mes.", "dif": "difícil", "dato": "subida", "meta": 6000},
         {"n": "Mapa en blanco", "tx": "Pisa 40 cuadros nuevos del mapa.", "dif": "medio", "dato": "cuadros_nuevos", "meta": 40},
         {"n": "Terreno desconocido", "tx": "Haz 120 km por donde no habías pasado nunca.", "dif": "difícil", "dato": "km_nuevos", "meta": 120},
         {"n": "Coleccionista de puertos", "tx": f"{u} puertos distintos en el mes.", "dif": "difícil", "dato": "puertos_dist", "meta": u}]
    if activos > 1:
        X.append({"n": "Cuadrilla fija", "tx": "Tres salidas con alguien del grupo.", "dif": "medio", "dato": "grupo_salidas", "meta": 3})
    R.append(r.choice(X))
    e = (70 if seco else 45) * n
    R.append({**r.choice([{"n": "Todos al monte", "tx": f"{e} km de off entre todo el grupo. " + nota, "dato": "off_km", "meta": e}] * 2 + [
        {"n": "A pintar el mapa", "tx": f"{30 * n} cuadros nuevos entre todo el grupo.", "dato": "cuadros_nuevos", "meta": 30 * n}]), "dif": "medio", "equipo": 1})
    for q in R:
        q["pts"] = PTS[q["dif"]]
    return R
