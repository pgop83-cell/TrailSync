# python3 junta.py <rutas-niveles.json>: une q0..q3.txt (la salida de Niveles.java con r0..r3)
import sys
import json,collections,math,re
from pathlib import Path
D=collections.defaultdict(list)
for k in range(4):
    for l in open(f'q{k}.txt'): i,v=l.split();D[i.split('#')[0]].append(max(1,int(v)) if int(v)>=0 else 1)
json.dump({i:(lambda R:R)([[v,sum(1 for _ in g)] for v,g in __import__('itertools').groupby(L)]) for i,L in D.items()},open(sys.argv[1],'w'),separators=(',',':'))
