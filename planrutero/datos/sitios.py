import re,json,collections,math,pyarrow.parquet as pq,shapely,numpy as np,os,gzip
M={'restaurant':'r','casual_eatery':'r','gas_station':'g','hotel':'h','lodging':'h','private_lodging':'h','bed_and_breakfast':'h','campground':'c','automotive_service':'t','vehicle_service':'t'}
BAD=re.compile(r'recarga|charging|lavado|wash|seguros|taller|pneum|neum|butano|gas natural|supercor|distribuci|gas[oó]leos|tesla|wallbox|endesa x|iberdrola|electroliner|zunder|ionity|autogas$|^AS 24|\bHAM\b|^MOL$|molgas|eurocam|\bITV\b|aurgi|bosch|recambios|china motor|nif/cif|teleperformance|oficina',re.I)
NOR=re.compile(r'bakery|cafe$|coffee|dessert|ice_cream|donut|juice|fast_food|food_delivery|food_truck',re.I)
def rd(t):
    for reg in('pen','can'):
        T=pq.read_table(f'{t}-{reg}.parquet');c=shapely.get_coordinates(shapely.point_on_surface(shapely.from_wkb(T['geometry'].to_numpy(zero_copy_only=False))))
        yield from zip(T.drop(['geometry']).to_pylist(),c)
def keep(x,y): return not(y<36.0-.05 and x>-6 and x<-2 and not(35.8<y<35.97 and -5.45<x<-5.25) and not(35.2<y<35.4)) # sin Marruecos, con Ceuta
out=[];skip=collections.Counter()
for r,(x,y) in rd('place'):
    b=r['basic_category'];k=M[b];tx=(r['taxonomy'] or {}).get('primary') or '';cc=((r['addresses'] or [{}])[0] or {}).get('country')
    if cc=='MA' or cc=='DZ': continue
    if r['confidence']<(.7 if k=='r' else .6 if k!='g' else .5) or r['operating_status'] in('permanently_closed','temporarily_closed') or not (r['names'] or {}).get('primary'): skip[k]+=1;continue
    n=r['names']['primary']
    if k=='t' and not re.search('repair|tire|motorcycle|towing|roadside',tx): continue
    if k=='g' and (tx=='truck_gas_station' or BAD.search(n)): continue
    if k=='r' and NOR.search(tx): continue
    ad=(r['addresses'] or [{}])[0] or {};w=(r['websites'] or [''])[0]
    out.append([k,round(float(x),5),round(float(y),5),n[:70],tx,(ad.get('locality') or '')[:40],(r['phones'] or [''])[0],w if w.startswith('http') and len(w)<=90 else '',r['confidence']])
for r,(x,y) in rd('infrastructure'): out.append(['v',round(float(x),5),round(float(y),5),(r['names'] or {}).get('primary') or 'Mirador','','','',''])
for r,(x,y) in rd('land'):
    if r['names']: out.append(['p',round(float(x),5),round(float(y),5),r['names']['primary'],str(r['elevation'] or ''),'','',''])
out=[p for p in out if not(p[2]<35.75 and -6.5<p[1]<-1 and not(35.25<p[2]<35.33 and -3.0<p[1]<-2.9))]
# en ciudad no caben todos: por cuadro de ~2 km se quedan los 10 bares y 8 alojamientos con más datos
q=collections.defaultdict(list)
for p in out:
    if p[0] in 'rht': q[(p[0],int(p[1]*40),int(p[2]*50))].append(p)
bad=set()
for (k,_,_),L in q.items():
    L.sort(key=lambda p:-(p[8]+(.3 if p[6] else 0)+(.1 if p[7] else 0)+(.6 if p[4]=='motorcycle_repair' else 0)));bad.update(id(p) for p in L[{'r':10,'h':8,'t':5}[k]:])
CNT=[(p[1],p[2],p[0]) for p in out]
out=[p[:8] for p in out if id(p) not in bad]
print(collections.Counter(p[0] for p in out),skip)
cell=collections.defaultdict(list)
for p in out: cell[f'{math.floor(p[1]*2)}_{math.floor(p[2]*2)}'].append(p)
__import__('shutil').rmtree('/tmp/ov/out/pois',ignore_errors=True);os.makedirs('/tmp/ov/out/pois');tot=0;mx=0
for k,L in cell.items():
    z=gzip.compress(json.dumps(L,ensure_ascii=False,separators=(',',':')).encode(),9);tot+=len(z);mx=max(mx,len(L));open(f'/tmp/ov/out/pois/{k}.gz','wb').write(z)
print(len(cell),'celdas',tot/1e6,'MB; máx',mx)
# pueblos: [nombre,lon,lat,servicios,camas,gasolineras]
P=CNT;g=collections.defaultdict(list)
for x,y,k in P: g[(int(x*50),int(y*50))].append((x,y,k))
def cnt(x,y,R=2.5):
    c=collections.Counter();i,j=int(x*50),int(y*50)
    for a in range(i-2,i+3):
        for b in range(j-2,j+3):
            for X,Y,k in g.get((a,b),()):
                if math.hypot((X-x)*math.cos(math.radians(y)),Y-y)*111.2<R: c[k]+=1
    return c
T=[]
for r,(x,y) in rd('division'):
    if r['country'] not in('ES','PT','AD','FR','GI') or not r['names']: continue
    if r['country']=='FR' and y>43.7: continue
    c=cnt(x,y);T.append([r['names']['primary'],round(float(x),5),round(float(y),5),c['r'],c['h']+c['c'],c['g'],r['population'] or 0,r['class'],[h['name'] for h in (r['hierarchies'] or [[]])[0]][1:-1]])

# fuera las aldeas sin servicios; si el nombre se repite, el más grande va solo y los demás con su provincia
T=[t for t in T if t[7]];big=collections.defaultdict(list)
for t in T:
    if t[7]!='hamlet': big[(int(t[1]*30),int(t[2]*30))].append(t)
near=lambda t:any(math.hypot((b[1]-t[1])*.76,b[2]-t[2])*111<2.5 for i in(-1,0,1) for j in(-1,0,1) for b in big.get((int(t[1]*30)+i,int(t[2]*30)+j),()))
T=[t for t in T if t[7]!='hamlet' or t[3]+t[4]>=1 and not near(t)]
T.sort(key=lambda t:-(t[6]+20*t[3]));seen=set();O=[]
for t in T:
    n=t[0]
    if n.lower() in seen:
        pr=(t[8][1] if len(t[8])>1 else t[8][0] if t[8] else '')
        n=f'{n} ({pr})' if pr else n
        if n.lower() in seen: n=f'{t[0]} ({t[8][-1]})' if t[8] else n
        if n.lower() in seen: continue
    seen.add(n.lower());O.append([n,t[1],t[2],t[3],t[4],t[5]])
b=json.dumps(O,ensure_ascii=False,separators=(',',':'));open('/tmp/ov/out/towns.json','w').write(b);print(len(O),len(b)/1e6,O[:4],[o for o in O if o[0].startswith('Ronda')])
