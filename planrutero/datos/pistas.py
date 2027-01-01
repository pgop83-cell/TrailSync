"""Base de pistas para la aplicación: pasa las celdas GeoJSON de «Recopilar rutas» a datos/pistas/, mucho más pequeñas.
Uso: python3 -I pistas.py <carpeta pistas-v2>

Cada <lat>_<lon>.bin (gzip) lleva, en este orden:
  n (uint32)
  n bytes: tipo 0-4 | estado<<3 (1 legal, 2 dudoso, 3 prohibido) | «general»<<5 | viable con dudas<<6
  n bytes: motivo, posición en indice.json
  n x 5 bytes: los 7 primeros caracteres del id, en base 36 (no se repiten dentro de una celda)
  por tramo: número de puntos y diferencias de lon y lat en 1e-5 grados, en varint con signo (zigzag)
indice.json: {"v","motivos":[...],"celdas":{"42_-4":[oeste,sur,este,norte]}}; los tramos pueden asomar fuera de su grado, por eso va el rectángulo.
"""
import gzip,json,struct,sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
TIPO=['rural_asfaltada','pista_buena','pista_media','pista_mala','pista_muy_mala'];EST={'legal':1,'dudoso':2,'prohibido':3}

def lee(f):
    R=[]
    for q in json.loads(f.read_bytes())['features']:
        p=q['properties'];c=[]
        for x,y in q['geometry']['coordinates']:
            z=(round(x*1e5),round(y*1e5))
            if not c or c[-1]!=z: c.append(z)
        if len(c)<2: continue
        R.append((p['id'],TIPO.index(p['tipo']),EST[p['estado']],bool(p.get('general')),p.get('viable')!='si',p.get('motivo') or '',c))
    return f.stem,R

def fina(c):
    """Douglas-Peucker en metros, sin recursión."""
    k=math.cos(math.radians(c[0][1]/1e5))
    P=[(x*k*1.11195,y*1.11195) for x,y in c];si=[0]*len(c);si[0]=si[-1]=1;S=[(0,len(c)-1)]
    while S:
        a,b=S.pop();ax,ay=P[a];dx,dy=P[b][0]-ax,P[b][1]-ay;L=dx*dx+dy*dy;m,w=TOL,0
        for i in range(a+1,b):
            px,py=P[i][0]-ax,P[i][1]-ay;t=max(0,min(1,(px*dx+py*dy)/L)) if L else 0;d=math.hypot(px-t*dx,py-t*dy)
            if d>m: m,w=d,i
        if w: si[w]=1;S+=[(a,w),(w,b)]
    return [q for q,s in zip(c,si) if s]

def vi(b,d):
    d=d*2 if d>=0 else -d*2-1
    while d>127: b.append(d&127|128);d>>=7
    b.append(d)

if __name__=='__main__':
    ent=Path(sys.argv[1]);sal=Path(__file__).resolve().parent/'pistas';sal.mkdir(exist_ok=True)
    for f in sal.iterdir(): f.unlink()
    with ProcessPoolExecutor() as x: C=sorted(x.map(lee,sorted(ent.glob('*_*.geojson'))))
    M=sorted({r[5] for _,R in C for r in R});assert M[0]=='' and len(M)<256
    I={};n=pts=0
    for k,R in C:
        ids=[int(r[0][:7],36) for r in R];assert len(set(ids))==len(ids),k
        b=bytearray(struct.pack('<I',len(R)))
        b+=bytes(r[1]|r[2]<<3|r[3]<<5|r[4]<<6 for r in R)+bytes(M.index(r[5]) for r in R)+b''.join(i.to_bytes(5,'little') for i in ids)
        X=[];Y=[]
        for r in R:
            vi(b,len(r[6]));u=v=0
            if X: u,v=X[-1],Y[-1]
            for x,y in r[6]: vi(b,x-u);vi(b,y-v);u,v=x,y;X.append(x);Y.append(y)
        (sal/f'{k}.bin').write_bytes(gzip.compress(bytes(b),9,mtime=0));I[k]=[min(X)/1e5,min(Y)/1e5,max(X)/1e5,max(Y)/1e5];n+=len(R);pts+=len(X)
    (sal/'indice.json').write_text(json.dumps({'v':json.loads((ent/'indice.json').read_text())['generado'],'motivos':M,'celdas':I},ensure_ascii=False,separators=(',',':')))
    print(n,'tramos',pts,'puntos',sum(f.stat().st_size for f in sal.iterdir())/1e6,'MB')
