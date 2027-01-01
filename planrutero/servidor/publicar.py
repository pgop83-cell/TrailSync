#!/usr/bin/env python3
"""Prepara lo que se deja en C:\\bots\\planrutero\\apps para que los móviles se actualicen solos.
Uso: ANDROID_HOME=… publicar.py <carpeta de salida> <id>=<apk>=<novedades.txt> …     (ids: planrutero, trailsync)
Comprueba la firma, porque con otra Android no instala encima. En el PC se copian primero las APK y al final apps.json.
Las TrailSync ya instaladas miran además el servidor de los mapas: ahí va la misma APK, y en estado.json lo que sale en trailsync-estado.json."""
import hashlib, json, os, re, shutil, subprocess, sys
from pathlib import Path

FIRMA = {"planrutero": ("PlanRutero", "com.planrutero.app", "883a7e76dc7ebac08d33e5cb42581ecf1328d3600ca80a6be68eaaa59428a770"),
         "trailsync": ("TrailSync", "com.trailsync.nativo", "8c374e48de5899ce9c31c95bf9dfdbeb7a173554256082115746d45da4f62636")}
bt = max((Path(os.environ["ANDROID_HOME"]) / "build-tools").iterdir(), key=lambda p: [int(x) for x in re.findall(r"\d+", p.name)])
corre = lambda *a: subprocess.run([str(x) for x in a], check=True, capture_output=True, text=True).stdout
sal = Path(sys.argv[1])
sal.mkdir(parents=True, exist_ok=True)
d = {}
for x in sys.argv[2:]:
    id_, apk, nov = x.split("=")
    nombre, paquete, firma = FIRMA[id_]
    m = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", corre(bt / "aapt2", "dump", "badging", apk))
    certs = re.findall(r"certificate SHA-256 digest: (\w+)", corre(bt / "apksigner", "verify", "--print-certs", apk))
    if m[1] != paquete or set(certs) != {firma}:
        sys.exit(f"{apk}: no es {nombre} o no lleva su firma de siempre")
    n = f"TrailSync-Nativa-{m[2]}.apk" if id_ == "trailsync" else f"{nombre}-{m[3]}.apk"      # el servidor de mapas solo entrega ese nombre
    if not Path(nov).read_text(encoding="utf-8").strip():
        sys.exit(f"{nov}: faltan las novedades. Es lo que lee el grupo cuando la aplicación avisa")
    shutil.copy(apk, sal / n)
    d[id_] = dict(nombre=nombre, paquete=paquete, codigo=int(m[2]), version=m[3], archivo=n, sha256=hashlib.sha256((sal / n).read_bytes()).hexdigest(), novedades=Path(nov).read_text(encoding="utf-8").strip())
    print(n, m[2], d[id_]["sha256"])
(sal / "apps.json").write_text(json.dumps(d, ensure_ascii=False, indent=1), encoding="utf-8")
if "trailsync" in d:
    (sal / "trailsync-estado.json").write_text(json.dumps({"app": {k: d["trailsync"][k] for k in ("codigo", "version", "archivo", "sha256", "novedades")}}, ensure_ascii=False, indent=1), encoding="utf-8")
