"""Prueba el servidor y el bot de verdad, en una carpeta temporal. Uso: prueba.py <carpeta con planrutero_servidor.py y bot/> <GPX grabado> <java> <carpeta .rd5>"""
import gzip, json, re, shutil, subprocess, sys, tempfile, time, urllib.error, urllib.request
from pathlib import Path
srv, gpx, java, seg = map(Path, sys.argv[1:5]); d = Path(tempfile.mkdtemp()); K, M = "clave-de-prueba", "m" * 40
(d / "clave.txt").write_text(K); (d / "maps.txt").write_text(M)
(d / "config.json").write_text(json.dumps(dict(node=shutil.which("node"), java=str(java), mapas=str(seg), clave_trailsync=str(d / "maps.txt"), fotos=str(d / "fotos"), apps=str(d / "apps"))))
P = subprocess.Popen([sys.executable, str(srv / "planrutero_servidor.py"), "--datos", str(d), "--puerto", "8799", "--solo-local"], stdout=subprocess.DEVNULL)
def h(m, p, b=None, k={"X-PlanRutero-Key": K}):
    try:
        r = urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8799" + p, b, k, method=m), timeout=60); return r.status, json.loads(r.read())
    except urllib.error.HTTPError as e: return e.code, json.loads(e.read())
def espera(i):
    for _ in range(200):
        e = h("GET", "/api/salidas/" + i)[1]
        if e["estado"] != "nueva": return e
        time.sleep(.2)
    raise SystemExit("el bot no termina")
try:
    for _ in range(50):
        try: h("GET", "/salud"); break
        except OSError: time.sleep(.1)
    # aplicaciones: solo las que están enteras, solo con la clave del grupo o el enlace, y descarga que se reanuda
    import hashlib, os
    V, K_ = d / "apps", {"X-PlanRutero-Key": K}; V.mkdir(); E = "/d/" + (d / "enlace.txt").read_text(); apk = os.urandom(700000); assert len(E) > 30
    def g(p, k={}):
        try: r = urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8799" + p, headers=k)); return r.status, r.read(), r.headers
        except urllib.error.HTTPError as e: return e.code, e.read(), e.headers
    assert h("GET", "/api/apps")[1] == {"apps": {}, "enlace": ""} and b"no hay ninguna" in g(E)[1] and g(E + "/planrutero.apk")[0] == 404
    f = lambda n, x: dict(nombre=n, paquete="x." + n, codigo=400, version="0.4.0", archivo=n + ".apk", sha256=hashlib.sha256(x).hexdigest(), novedades="<b>Hola</b>")
    (V / "apps.json").write_text(json.dumps({"planrutero": f("PlanRutero", apk), "trailsync": f("TrailSync", b"entera"), "mala": {"archivo": 3}})); (V / "PlanRutero.apk").write_bytes(apk); (V / "TrailSync.apk").write_bytes(b"a med")
    r = h("GET", "/api/apps")[1]; assert list(r["apps"]) == ["planrutero"] and r["enlace"] == E and r["apps"]["planrutero"]["bytes"] == len(apk) and "archivo" not in r["apps"]["planrutero"], r
    (V / "TrailSync.apk").write_bytes(b"entera"); assert len(h("GET", "/api/apps")[1]["apps"]) == 2
    for p in (E + "/planrutero.apk", "/api/apps/planrutero.apk"):
        x = g(p, K_); assert x[0] == 200 and x[1] == apk and x[2]["Content-Type"].endswith("package-archive")
        y = g(p, {**K_, "Range": "bytes=500000-", "If-Range": x[2]["ETag"]}); assert y[0] == 206 and y[1] == apk[500000:] and y[2]["Content-Range"] == "bytes 500000-699999/700000"
        y = g(p, {**K_, "Range": "bytes=500000-", "If-Range": '"otra"'}); assert y[0] == 200 and y[1] == apk
        assert g(p, {**K_, "Range": "bytes=700000-"})[0] == 416
    x = g(E)[1].decode(); assert E + "/planrutero.apk" in x and "&lt;b&gt;Hola" in x and "0.4.0" in x
    # la página: fotos solo con el enlace, y lo de versiones posteriores no se anuncia
    pag = srv / "pagina"; assert "Mapa conquistado" not in x and "Mapa de calor" not in x and "desde 0.7.0" not in x and "{{" not in x and K not in x and M not in x
    for i in set(re.findall(E + r"/([\w-]+\.(?:webp|woff2))", x)): y = g(E + "/" + i); assert y[0] == 200 and y[1] == (pag / i).read_bytes() and y[2]["Content-Type"] in ("image/webp", "font/woff2"), i
    for p in ("/d/monte.webp", "/d/" + "x" * 32 + "/monte.webp", E + "/index.html", E + "/no-existe.webp", E + "/..%2fmotos.webp", E + "/a/monte.webp"): assert g(p)[0] == 404, p
    j = json.loads((V / "apps.json").read_text()); j["planrutero"]["version"] = "0.10.0"; (V / "apps.json").write_text(json.dumps(j)); z = g(E)[1].decode(); assert "Mapa conquistado" in z and "Mapa de calor" in z
    for p in ("/api/apps", "/api/apps/planrutero.apk", "/api/apps/trailsync.apk"): assert g(p)[0] == 401 and g(p, {"X-TrailSync-Key": M})[0] == 401, p
    for p in ("/d", "/d/", "/d/" + "x" * 32, E + "x", E + "/trailsync.apk", E + "/../api/plans", "/d/" + "x" * 32 + "/planrutero.apk"): assert g(p)[0] == 404, p
    for p in ("/api/apps/..%2fapps.json", "/api/apps/apps.json", "/api/apps/mala.apk"): assert g(p, K_)[0] == 404, p
    # fotos: en zip y sueltas, dudosas fuera, y a mano las que no casan
    import io, zipfile
    png = b"\x89PNG\r\n\x1a\n" + b"prueba"; F = d / "fotos"; F.mkdir(); assert h("GET", "/api/motos")[1] == {"fotos": {}, "sin_casar": []}
    with zipfile.ZipFile(F / "motos.zip", "w") as z:
        for n in ("motos/BMW R 1250 GS.png", "motos/cfmoto_450mt.png", "motos/Honda/NX500.png", "motos/012 Aprilia Tuareg-660 (2024).png", "motos/Derbi Mulhacén 125.png", "motos/BMW R1300GS Adventure.png", "motos/adventure.png", "__MACOSX/motos/._cfmoto_450mt.png", "LEEME.txt"): z.writestr(n, png)
    r = h("GET", "/api/motos")[1]; assert sorted(r["fotos"]) == ["aprilia-tuareg-660", "bmw-r-1250-gs", "bmw-r-1300-gs-adventure", "cfmoto-450mt", "derbi-mulhacen-125", "honda-nx500"] and r["sin_casar"] == ["motos/adventure.png"], r
    (F / "nombres.json").write_text('{"adventure.png": "ktm-390-adventure", "x.png": "no-existe"}'); (F / "a medias.zip").write_bytes(b"PK"); (F / "yamaha tenere 700.jpg").write_bytes(b"no es una foto")
    r = h("GET", "/api/motos")[1]; assert "ktm-390-adventure" in r["fotos"] and not r["sin_casar"], r
    r = h("GET", "/api/motos/cfmoto-450mt"); assert r[0] == 200 and r[1]["foto"].startswith("data:image/png;base64,") and r[1]["v"], r
    assert h("GET", "/api/motos/yamaha-tenere-700")[0] == 404 and h("GET", "/api/motos/..%2fclave")[0] == 404 and h("GET", "/api/motos", k={})[0] == 401 and h("GET", "/api/motos", k={"X-TrailSync-Key": M})[0] == 401
    x = urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8799/api/motos/cfmoto-450mt.png", headers={"X-PlanRutero-Key": K})); assert x.headers["Content-Type"] == "image/png" and x.read() == png
    T = {"X-TrailSync-Key": M}; g = gpx.read_bytes(); z = gzip.compress(g)
    q = lambda by, quien, app="trailsync": f"?yo={by}&quien={quien}&app={app}&montado=1&nombre=Vuelta%20de%20prueba"
    assert h("PUT", "/api/salidas/a1" + q("ana12345", "Ana"), z, {})[0] == 401
    assert h("PUT", "/api/salidas/a1" + q("ana12345", "Ana"), z, {"X-TrailSync-Key": "x" * 40})[0] == 401
    assert h("GET", "/api/plans", k=T)[0] == 401 and h("GET", "/api/salidas/a1/gpx", k=T)[0] == 401
    assert h("PUT", "/api/salidas/a0" + q("ana12345", ""), z, T)[0] == 400 and h("PUT", "/api/salidas/a0" + q("ana12345", "Ana"), b"hola", T)[0] == 400
    assert h("PUT", "/api/salidas/..%2f..%2fx" + q("ana12345", "Ana"), z, T)[0] == 404
    assert h("PUT", "/api/salidas/a1" + q("ana12345", "Ana"), z, T) == (200, {"ok": True, "estado": "nueva"})
    e = espera("a1"); assert e["estado"] == "lista" and e["flow"] > 0 and len(e["med"]) == 3, e
    assert h("PUT", "/api/salidas/a1" + q("ana12345", "Ana"), z, T)[1]["estado"] == "lista"
    R = h("GET", "/api/rides")[1]; assert len(R) == 1 and R[0]["by"] == "ana12345" and R[0]["bot"]["mapa"] and R[0]["name"] == "Vuelta de prueba" and R[0]["sec"], R
    # la misma, a la vez y con la otra app
    h("PUT", "/api/salidas/a2" + q("ana12345", "Ana", "rodybook"), g, T); assert espera("a2")["estado"] == "doble"
    # guardada dos veces, primero un trozo: se queda la larga
    trozo = b"</trkpt>".join(g.split(b"</trkpt>")[:60]) + b"</trkpt></trkseg></trk></gpx>"
    h("PUT", "/api/salidas/d1" + q("dani1234", "Dani"), trozo, T); assert espera("d1")["estado"] == "lista"
    h("PUT", "/api/salidas/d2" + q("dani1234", "Dani"), z, T); assert espera("d2")["estado"] == "lista" and espera("d1")["estado"] == "doble"
    assert [r["km"] > 50 for r in h("GET", "/api/rides")[1] if r["by"] == "dani1234"] == [True]
    h("PUT", "/api/salidas/d3" + q("dani1234", "Dani"), trozo, T); assert espera("d3")["estado"] == "doble"; assert h("DELETE", "/api/salidas/d2?yo=dani1234")[0] == 200
    # otra persona por el mismo sitio: se comparan tramos y hay medallas contra el grupo
    h("PUT", "/api/salidas/b1" + q("beto1234", "Beto"), z, T); assert espera("b1")["estado"] == "lista"
    b = [r for r in h("GET", "/api/rides")[1] if r["by"] == "beto1234"][0]; assert [s["name"] for s in b["sec"]] == [s["name"] for s in R[0]["sec"]]
    time.sleep(3); a = [r for r in h("GET", "/api/rides")[1] if r["by"] == "ana12345"][0]; assert any(z[2] == "grupo" for t in b["bot"]["tramos"] + a["bot"]["tramos"] for z in t["med"]) or a["flow"] == b["flow"], a; assert a["saved"] > R[0]["saved"], "no se ha repasado"
    assert {m["id"]: m["name"] for m in h("GET", "/api/moteros", k=T)[1]} == {"ana12345": "Ana", "beto1234": "Beto", "dani1234": "Dani"}
    # el grupo: solo con su clave, con todo calculado y sin enseñar el recorrido a nadie
    assert h("GET", "/api/grupo?yo=ana12345", k=T)[0] == 401 and h("GET", "/api/grupo", k={})[0] == 401 and h("GET", "/api/grupo")[0] == 400 and h("GET", "/api/grupo/nada?yo=a")[0] == 404
    y = h("GET", "/api/grupo?yo=ana12345"); assert y[0] == 200 and {x["n"] for x in y[1]["gente"]} == {"Ana", "Beto", "Dani"} and len(y[1]["bot"]["mes"]["l"]) == 10 and any(m["tipo"] == "salida" for m in y[1]["muro"]), y
    y = [x for x in y[1]["gente"] if x["n"] == "Ana"][0]; assert y["tot"]["n"] >= 10 and y["off"] > 5, y; assert all("traza" not in r and r["bot"]["v"] == 2 for r in h("GET", "/api/rides")[1])
    y = h("PUT", "/api/grupo/muro?yo=ana12345", '{"tx": "¡Aúpa!"}'.encode()); assert y[0] == 200 and any(m.get("tx") == "¡Aúpa!" for m in y[1]["muro"]) and h("PUT", "/api/grupo/muro?yo=ana12345", b"[1]")[0] == 400
    # quien acaba de darse de alta ya puede escribir, aunque el servidor lo tuviera todo calculado
    assert h("PUT", "/api/moteros/nuevo123", '{"name": "Eva"}'.encode())[0] == 200; y = h("PUT", "/api/grupo/muro?yo=nuevo123", '{"tx": "Hola, soy nueva"}'.encode()); assert y[0] == 200 and "Eva" in {x["n"] for x in y[1]["gente"]}, y
    # rutas del planificador: con la clave del grupo, mismo perfil y opciones que el móvil, y comprimidas si las aceptan
    Q = dict(perfil="facil", legal=True, sen=False, vet=False, sinauto=True, p=[-3.315, 43.345, -3.46, 43.255], av=[]); J = lambda **k: json.dumps({**Q, **k}).encode()
    e, r = h("POST", "/api/ruta", J()); assert e == 200 and 10 < r["d"] < 60 and len(r["c"]) > 100 and r["niv"], r
    z = urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8799/api/ruta", J(), {"X-PlanRutero-Key": K, "Accept-Encoding": "gzip"}, method="POST")); assert z.headers["Content-Encoding"] == "gzip" and json.loads(gzip.decompress(z.read())) == r
    # con normas: en Gorbeia, que es parque y solo valen las pistas autorizadas, no entra; sin ellas, sí
    gor = dict(perfil="trail", p=[-2.79, 43.03, -2.78, 43.05]); assert h("POST", "/api/ruta", J(ley=7, vet=True))[1]["ley"] == 7 and h("POST", "/api/ruta", J(**gor))[1]["d"] > 0 and "camino permitido" in h("POST", "/api/ruta", J(ley=7, **gor))[1]["err"]
    for k in (dict(perfil="../mixta"), dict(p=[1, 2]), dict(p=[0, 0, 0, 0]), dict(av=["x"]), dict(ley=-1), dict(ley="7"), dict(ley=True), dict(p=[float("nan")] * 4)): assert h("POST", "/api/ruta", J(**k))[0] == 400, k
    assert h("POST", "/api/ruta", J(), T)[0] == 401 and h("POST", "/api/ruta", b"[]")[0] == 400 and h("GET", "/api/ruta")[0] == 404 and h("POST", "/api/plans", b"{}")[0] == 404
    # la 0.2.0 vuelve a guardar una salida sin perder lo del bot
    v = {k: x for k, x in R[0].items() if k not in ("bot", "_id")}; h("PUT", "/api/rides/" + R[0]["id"], json.dumps(v).encode()); assert any("bot" in r for r in h("GET", "/api/rides/" + R[0]["id"])[1])
    n = lambda y: len(re.findall("<trkpt", h("GET", "/api/salidas/a1/gpx?yo=" + y)[1]["gpx"]))
    print("puntos: dueño", n("ana12345"), "y grupo", n("beto1234")); assert n("ana12345") > n("beto1234") > 100
    corta = re.sub(rb"(<trkpt.*?</trkpt>\s*){20}.*</trkseg>", lambda m: m[0][:2000].rsplit(b"</trkpt>", 1)[0] + b"</trkpt></trkseg>", g, count=1, flags=re.S)
    h("PUT", "/api/salidas/c1" + q("ana12345", "Ana"), corta, T); assert espera("c1") | {} and espera("c1")["estado"] == "no", espera("c1")
    # analizada en el móvil: vale si las cuentas son las mismas, y se repasa aquí si el móvil no conocía alguna salida que pasa por el mismo sitio
    import hashlib as hh; bb = srv / "bot"; hu = hh.sha256(b"".join((bb / n).read_bytes() for n in ("analisis.js", "flow.js", "datos/lugares.json.gz", "datos/legal.json.gz"))).hexdigest(); (d / "m.gpx").write_bytes(g)
    def movil(i, by, conoce, **k):
        past = h("GET", "/api/rides")[1] if conoce else []; (d / "t.json").write_text(json.dumps(dict(java=str(java), mapas=str(seg), gpx=str(d / "m.gpx"), past=past, o=dict(by=by, who="X", name="N", app="a", montado=True))))
        D = json.loads(subprocess.run([shutil.which("node"), str(bb / "bot.js"), str(d / "t.json")], capture_output=True).stdout); assert "flow" in D, D; D["flow"] = 33
        return h("PUT", f"/api/salidas/{i}/analisis", gzip.compress(json.dumps(dict(huella=hu, vistos={r["id"]: r.get("saved") for r in past}, d=D) | k).encode()))
    doc = lambda by: [r for r in h("GET", "/api/rides")[1] if r["by"] == by][0]
    z = gzip.compress(g); y = movil("e1", "eva12345", True); assert y[0] == 200, y; assert True and h("GET", "/api/salidas/e1")[0] == 404; h("PUT", "/api/salidas/e1" + q("eva12345", "Eva"), z, T); assert espera("e1")["flow"] == 33
    e = doc("eva12345"); assert e["bot"]["movil"] and e["who"] == "Eva" and e["name"] == "Vuelta de prueba" and "traza" not in e and not list((d / "salidas").glob("*.movil.gz")), e
    assert movil("f1", "fran1234", True, huella="otra")[0] == 200; h("PUT", "/api/salidas/f1" + q("fran1234", "Fran"), z, T); assert espera("f1")["flow"] != 33 and "movil" not in doc("fran1234")["bot"]
    assert movil("g1", "gema1234", False)[0] == 200; h("PUT", "/api/salidas/g1" + q("gema1234", "Gema"), z, T); espera("g1"); time.sleep(6); assert doc("gema1234")["flow"] != 33 and "movil" not in doc("gema1234")["bot"]
    for x in (b"[]", b'{"huella": "", "vistos": {}, "d": {}}', b"\x1f\x8bmal"): assert h("PUT", "/api/salidas/h1/analisis", x)[0] == 400, x
    assert h("DELETE", "/api/salidas/a1?yo=beto1234")[0] == 403 and h("DELETE", "/api/salidas/a1?yo=ana12345")[0] == 200
    assert all(r["by"] != "ana12345" for r in h("GET", "/api/rides")[1]) and not (d / "salidas/a1.gpx.gz").exists()
    assert h("PUT", "/api/plans/p1", b'{"id":"p1"}')[0] == 200 and h("GET", "/api/plans")[1][0]["id"] == "p1"
    print("todo bien")
finally:
    P.terminate(); P.wait(); shutil.rmtree(d, ignore_errors=True)
