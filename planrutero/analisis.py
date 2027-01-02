"""Pone en <www>/analisis lo que hace falta para analizar las salidas en el móvil: las mismas cuentas y los mismos datos que el bot del servidor.
La huella le dice al servidor si son las suyas. Uso: python3 -I analisis.py <www>. También lo llama adaptar.py."""
import hashlib,shutil,sys
from pathlib import Path
aqui=Path(__file__).resolve().parent;out=Path(sys.argv[-1])/'analisis'
shutil.rmtree(out,ignore_errors=True);shutil.copytree(aqui/'web/analisis',out)
fl,an,lu,le=[(aqui/'bot'/f).read_bytes() for f in('flow.js','analisis.js','datos/lugares.json.gz','datos/legal.json.gz')]
(out/'bot.js').write_bytes(b"const FL={},AN={};(module=>{"+fl+b"\n})(FL);((module,require)=>{"+an+b"\n})(AN,()=>FL.exports);const BOT=AN.exports;\n")
(out/'lugares.bin').write_bytes(lu);(out/'legal.bin').write_bytes(le);(out/'huella.txt').write_text(hashlib.sha256(an+fl+lu+le).hexdigest())
