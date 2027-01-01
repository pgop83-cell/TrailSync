"""Saca de un mapa de OpenStreetMap (.osm.pbf, de Geofabrik) lo que puede ser una parada. Solo Python, sin instalar nada.
Uso: osm_pbf.py <mapa.osm.pbf> <salida.json> [id …]      (ids como n123 o w45: se buscan aunque no interesen por lo demás)
Sale [[id, lon, lat, {etiquetas}], …]. De las vías y relaciones se da el centro. Lo lanza sitios.py aparte y con prioridad baja."""
import json, struct, sys, zlib
from bisect import bisect_right
from itertools import accumulate

from sitios import COMEDOR, es_motero, km, tipo

GUARDA = ("name", "name:es", "description", "amenity", "tourism", "historic", "natural", "waterway", "man_made", "leisure", "sport", "mountain_pass", "wikidata", "ele", "phone", "contact:phone", "mobile", "website",
          "contact:website", "addr:city", "access", "motorcycle:friendly", "motorcycle_friendly", "biker_friendly", "bikers")


def varios(b):
    o, x, s = [], 0, 0
    for c in b:
        if c < 128:
            o.append(x | c << s)
            x = s = 0
        else:
            x |= (c & 127) << s
            s += 7
    return o


def sumas(b):
    return list(accumulate((v >> 1) ^ -(v & 1) for v in varios(b)))


def campos(b):
    """(número, valor) de un mensaje de protobuf."""
    i, n = 0, len(b)
    while i < n:
        k = s = 0
        while True:
            c = b[i]; i += 1; k |= (c & 127) << s; s += 7
            if c < 128: break
        t = k & 7
        if t == 0 or t == 2:
            v = s = 0
            while True:
                c = b[i]; i += 1; v |= (c & 127) << s; s += 7
                if c < 128: break
            if t == 2:
                v, i = b[i:i + v], i + v
        elif t == 1: v, i = b[i:i + 8], i + 8
        elif t == 5: v, i = b[i:i + 4], i + 4
        else: raise ValueError("pbf")
        yield k >> 3, v


class Mapa:
    def __init__(self, f):
        self.f, self.bloques = f, []      # [(posición, tamaño)] de los que llevan datos

    def lee(self, pos, n):
        self.f.seek(pos)
        d = dict(campos(self.f.read(n)))
        return d[1] if 1 in d else zlib.decompress(d[3])

    def recorre(self):
        pos = 0
        while True:
            self.f.seek(pos)
            b = self.f.read(4)
            if not b:
                return
            n = struct.unpack(">I", b)[0]
            h = dict(campos(self.f.read(n)))
            pos += 4 + n
            if h[1] == b"OSMData":
                yield pos, h[3]
            pos += h[3]


def bloque(b):
    """(textos, grupos, escala): granularidad y origen de las coordenadas."""
    S, G, g, la, lo = [], [], 100, 0, 0
    for k, v in campos(b):
        if k == 1: S = [x for _, x in campos(v)]
        elif k == 2: G.append(v)
        elif k == 17: g = v
        elif k == 19: la = v - (1 << 64) if v >> 63 else v
        elif k == 20: lo = v - (1 << 64) if v >> 63 else v
    return S, G, (g, lo, la)


def saca(ruta, pedidos=()):
    pedidos = set(pedidos)
    O, V, R, pos_n, pos_v = {}, {}, {}, [], []      # sitios; vías y relaciones sin centro todavía; primer id de cada bloque, para volver a él
    vale = lambda id_, t: id_ in pedidos or tipo(t) or t.get("mountain_pass") == "yes" and t.get("name")
    with open(ruta, "rb") as f:
        M = Mapa(f)
        for pos, n in M.recorre():
            S, G, (gr, lo0, la0) = bloque(M.lee(pos, n))
            T = None

            def etiquetas(ks, vs):
                return {T[k]: T[v] for k, v in zip(ks, vs)}

            for g in G:
                for k, e in campos(g):
                    if T is None:
                        T = [s.decode("utf-8", "replace") for s in S]
                    if k == 2:
                        d = dict(campos(e))
                        ids = sumas(d[1])
                        pos_n.append((ids[0], pos, n))
                        kv = varios(d.get(10, b""))
                        if not any(kv):
                            continue
                        X = Y = None
                        j = 0
                        for i, id_ in enumerate(ids):
                            if kv[j] == 0:
                                j += 1
                                continue
                            z = kv.index(0, j)
                            t = etiquetas(kv[j:z:2], kv[j + 1:z:2])
                            j = z + 1
                            if vale("n%d" % id_, t):
                                if X is None:
                                    Y, X = sumas(d[8]), sumas(d[9])
                                O["n%d" % id_] = ((lo0 + gr * X[i]) * 1e-9, (la0 + gr * Y[i]) * 1e-9, t)
                    elif k in (3, 4):
                        d = {}
                        for a, v in campos(e):
                            d[a] = v
                        if k == 3 and (not pos_v or pos_v[-1][1] != pos):
                            pos_v.append((d[1], pos, n))
                        if 2 not in d:
                            continue
                        t, id_ = etiquetas(varios(d[2]), varios(d[3])), "wr"[k - 3] + str(d[1])
                        if vale(id_, t):
                            if k == 3:
                                V[id_] = (sumas(d.get(8, b"")), t)
                            else:
                                R[id_] = ([(tp, m) for tp, m in zip(varios(d.get(10, b"")), sumas(d.get(9, b"")))], t)
        # relaciones: con sus primeras vías y nodos basta para situarlas
        quiero = {m for L, _ in R.values() for tp, m in L[:6] if tp == 1}
        W, ini = {}, [p[0] for p in pos_v]
        for q in {bisect_right(ini, w) - 1 for w in quiero} - {-1}:
            for g in bloque(M.lee(*pos_v[q][1:]))[1]:
                for k, e in campos(g):
                    if k == 3:
                        d = dict(campos(e))
                        if d[1] in quiero:
                            W[d[1]] = sumas(d.get(8, b""))
        refs = {i: L for i, (L, _) in V.items()}
        for i, (L, _) in R.items():
            refs[i] = [m for tp, m in L[:6] if tp == 0] + [r for tp, m in L[:6] if tp == 1 for r in W.get(m, ())]
        faltan, por, ini, XY = {r for L in refs.values() for r in L}, {}, [p[0] for p in pos_n], {}
        for r in faltan:
            por.setdefault(bisect_right(ini, r) - 1, set()).add(r)
        for q, Q in por.items():
            if q < 0:
                continue
            _, G, (gr, lo0, la0) = bloque(M.lee(*pos_n[q][1:]))
            for g in G:
                for k, e in campos(g):
                    if k == 2:
                        d = dict(campos(e))
                        for i, y, x in zip(sumas(d[1]), sumas(d[8]), sumas(d[9])):
                            if i in Q:
                                XY[i] = ((lo0 + gr * x) * 1e-9, (la0 + gr * y) * 1e-9)
        for i, L in refs.items():
            P = [XY[r] for r in L if r in XY]
            if P:
                X, Y = zip(*P)
                O[i] = ((min(X) + max(X)) / 2, (min(Y) + max(Y)) / 2, (V.get(i) or R.get(i))[1])
    # los de comer: moteros, pedidos o a pie de puerto
    pu = {}
    for x, y, t in O.values():
        if t.get("mountain_pass") == "yes" and t.get("name"):
            for a in (-1, 0, 1):
                for b in (-1, 0, 1):
                    pu.setdefault((int(x // .02) + a, int(y // .02) + b), []).append((x, y, t["name"]))
    sal = []
    for i, (x, y, t) in O.items():
        t2 = {k: t[k][:400] for k in GUARDA if k in t}
        if t.get("amenity") in COMEDOR:
            c = min(((km((x, y), q), q[2]) for q in pu.get((int(x // .02), int(y // .02)), ())), default=None)
            if c and c[0] < .7:
                t2["_puerto"] = c[1]
            elif i not in pedidos and not es_motero(t):
                continue
        sal.append([i, round(x, 5), round(y, 5), t2])
    return sal


if __name__ == "__main__":
    r = saca(sys.argv[1], sys.argv[3:])
    with open(sys.argv[2], "w", encoding="utf-8") as f:
        json.dump(r, f, ensure_ascii=False)
