"""Un compañero de mentira del grupo, para las pruebas de native-grupo.sh. Uso: companero.py <código> <lat> <lon> <carpeta>
Habla igual que la app (ver GroupCrypto.kt). Manda su posición y, cuando aparece el archivo <carpeta>/marca, una incidencia donde está.
Apunta en <carpeta>/recibido lo que le llega de los demás."""
import hashlib, json, os, ssl, sys, time
from pathlib import Path
import paho.mqtt.client as mqtt
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
code, lat, lon, d = sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), Path(sys.argv[4])
key = AESGCM(hashlib.pbkdf2_hmac("sha256", code.encode(), f"trailsync-v18-salt|{code}".encode(), 600_000, 32))
base = "trailsync/e2e/v18/" + hashlib.sha256(f"trailsync-topic-v18|{code}".encode()).hexdigest()[:32]
yo = "peer_nora"


def cifra(o):
    iv = os.urandom(12)
    return json.dumps({"iv": list(iv), "data": list(key.encrypt(iv, json.dumps(o).encode(), None))})


def llega(c, u, m):
    try:
        x = json.loads(m.payload)
        o = json.loads(key.decrypt(bytes(x["iv"]), bytes(x["data"]), None))
    except Exception:
        return
    if o.get("peerId") != yo:
        with open(d / "recibido", "a") as f:
            f.write(json.dumps(o, ensure_ascii=False) + "\n")


C = []
for h in ("broker.emqx.io", "broker.hivemq.com"):
    c = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2)
    c.tls_set_context(ssl.create_default_context())
    c.on_connect = lambda c, *a: (c.subscribe(base + "/#"), print("conectado", flush=True))
    c.on_message = llega
    try:
        c.connect(h, 8883, 30)
        c.loop_start()
        C.append(c)
    except OSError as e:
        print(h, e, flush=True)
manda = lambda o: [c.publish(f"{base}/{yo}", cifra(o), 1) for c in C]
t0, hecha = time.time(), False
while time.time() - t0 < 900 and not (d / "fin").exists():
    ms = int(time.time() * 1000)
    o = {"peerId": yo, "nick": "Nora", "kind": "POS", "lat": lat, "lon": lon, "hasFix": True, "heading": 0, "speedKmh": 0, "ts": ms}
    manda(o)
    if (d / "marca").exists() and not hecha:
        hecha = True
        manda({**o, "kind": "WAYPOINT", "waypoint": {"id": f"inc_{ms}", "label": "⚠️ Incidencia", "author": "Nora", "lat": lat, "lon": lon, "ts": ms, "incident": True}})
        print("incidencia mandada", flush=True)
    time.sleep(3)
