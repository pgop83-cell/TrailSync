# python3 rutas.py <carpeta rutas-gpx>: puntos de las rutas de moteros, en r0..r3.txt
import sys
import json,re
from pathlib import Path
R=Path(sys.argv[1]);L=json.load(open(R/'indice.json'));L=L if isinstance(L,list) else L['rutas'];o=[];n=0
for x in L:
    if x['origen']!='trazado_desde_itinerario': continue
    g=(R/((x['version_legal'] or {}).get('gpx') or x['gpx'])).read_bytes()
    for i,m in enumerate(re.findall(rb'<trkpt\b[^>]*>',g)): o.append(f"{x['id']}#{i} {re.search(rb'lon=.([-0-9.]+)',m)[1].decode()} {re.search(rb'lat=.([-0-9.]+)',m)[1].decode()}")
print(len(o));K=4
for k in range(K): open(f'r{k}.txt','w').write('\n'.join(o[len(o)*k//K:len(o)*(k+1)//K]))
