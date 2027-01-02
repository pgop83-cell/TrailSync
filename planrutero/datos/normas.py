"""Mapa de normas para el motor de rutas: qué regla tiene cada sitio para ir en moto por una pista. Escribe motor/perfiles/normas.bin.
Uso: python3 -I normas.py <carpeta validador>   (reglas.json, regiones.json y zonas.json)

Cuadros de 0,002 grados (unos 200 m). Cada uno es una suma de:
  1 parque nacional: ninguna pista, ni asfaltada
  2 parque natural o parecido: depende de su plan
  4 comunidad donde las pistas solo valen si están autorizadas (o sin norma consultada, o fuera de España): solo las que el mapa marca abiertas a motos
  8 se cierra en la primera época de incendios de Cantabria, 16 en la segunda, 32 en la de Andalucía. Las fechas están en CIERRES, en web/normas.js
En los bordes manda lo más estricto. Los parques de APROX no están en zonas.json: son rectángulos o franjas hechos a ojo, con margen.
Formato, sin signo y el más bajo primero: u16 ancho, u16 alto, i32 oeste, i32 sur, i32 paso (en 1e-6 grados), y por fila, de sur a norte, u16 trozos y por trozo u16 principio y u8 valor.
"""
import json,struct,sys
from pathlib import Path
import numpy as np
from PIL import Image,ImageDraw
from shapely.geometry import box,mapping,shape
W,S,E,N,P=-18.4,27.4,4.5,44.0,.002
sal=Path(__file__).resolve().parent.parent/'motor/perfiles/normas.bin';val=Path(sys.argv[1]);an,al=round((E-W)/P),round((N-S)/P)
def mancha(G,borde=True):
    """Los cuadros que toca una geometría (con borde) o solo los que tienen el centro dentro, más o menos."""
    im=Image.new('1',(an,al));d=ImageDraw.Draw(im)
    for g in G:
        g=shape(g)
        for p in getattr(g,'geoms',[g]):
            if p.geom_type!='Polygon': continue
            q=lambda r:[((x-W)/P,(y-S)/P) for x,y in r.coords]
            d.polygon(q(p.exterior),fill=1,outline=int(borde))
            for r in p.interiors: d.polygon(q(r),fill=0,outline=int(borde))
    return np.array(im)
reglas=json.loads((val/'reglas.json').read_text())['regiones'];reg={k:shape(v['geojson']).buffer(0) for k,v in json.loads((val/'regiones.json').read_text()).items()};zon=json.loads((val/'zonas.json').read_text())
cyl,can=reg['castilla-y-leon'],reg['cantabria']
APROX={'Arribes del Duero':cyl.intersection(reg['portugal'].buffer(.11)).intersection(box(-7,40.95,-6,41.6)),'Sierra Norte de Guadarrama':cyl.intersection(reg['madrid'].buffer(.12)).intersection(box(-4.45,40.55,-3.35,41.3)),
 'Hoces del Río Riaza':box(-3.67,41.46,-3.49,41.57),'Laguna Negra y Urbión':box(-2.93,41.95,-2.71,42.07),'Sabinares del Arlanza':box(-3.56,41.92,-3.28,42.11),'Lago de Sanabria':box(-6.90,42.06,-6.66,42.22),
 'La Mata y Torrevieja':box(-.78,37.97,-.66,38.08),'Puebla de San Miguel':box(-1.18,39.99,-1.06,40.09),'Font Roja':box(-.58,38.63,-.49,38.70),'Desert de les Palmes':box(-.03,40.02,.09,40.14),'Turia':box(-.80,39.48,-.40,39.70),
 'Carrascoy y El Valle':box(-1.35,37.77,-1.04,37.94),'Peña Cabarga':box(-3.84,43.35,-3.71,43.42),'Dunas de Liencres':box(-4.0,43.42,-3.94,43.47),'Oyambre':box(-4.42,43.35,-4.24,43.41)}
M=np.zeros((al,an),np.uint8)
M[mancha([z['geojson'] for z in zon.values() if z['cat']=='nacional'])]|=1
M[mancha([z['geojson'] for z in zon.values() if z['cat']!='nacional']+[mapping(g) for g in APROX.values()])]|=2
libre=[k for k,r in reglas.items() if r['pistas']=='permitido' and not r.get('ancho_estricto') and k in reg]
L=mancha([mapping(reg[k]) for k in libre],False);R=mancha([mapping(g) for k,g in reg.items() if k not in libre])
# la costa dibujada no es exacta: lo que queda a menos de 1 km de una comunidad libre y no es de nadie, es suyo. Junto a Francia, no
mar=mancha([mapping(reg[k].buffer(.01).difference(box(-1.95,42.25,3.4,44))) for k in libre],False)
M[R|~(L|mar)]|=4
M[mancha([mapping(can)])]|=8
M[mancha([mapping(can.intersection(box(-5,42.7,-4.4,43.6).union(box(-5,42.7,-3.8,43.13))))])]|=16      # Liébana, Campoo y Los Valles, con margen
M[mancha([mapping(reg['andalucia'])])]|=32
b=bytearray(struct.pack('<HHiii',an,al,round(W*1e6),round(S*1e6),round(P*1e6)))
for f in M:
    i=np.flatnonzero(np.diff(f,prepend=f[0]^1));b+=struct.pack('<H',len(i))
    for k in i: b+=struct.pack('<HB',k,f[k])
import gzip
sal.write_bytes(gzip.compress(bytes(b),9,mtime=0));print(libre,len(b),sal.stat().st_size)
def en(x,y): return int(M[int((y-S)/P),int((x-W)/P)])
for n,x,y in [('Castro',-3.22,43.38),('Barakaldo',-2.99,43.297),('Mena',-3.28,43.1),('Saja',-4.25,43.15),('Picos',-4.82,43.19),('Ayllon',-3.38,41.42),('Burgos',-3.7,42.3),('Costa Valencia',-.33,39.35),('Hendaya',-1.77,43.34),('Pau',-.37,43.3)]: print(n,en(x,y))
