"""Picos, miradores, puertos, embalses, cascadas y ermitas con nombre, para el mapa, los retos y las medallas.
Uso: python3 -I lugares.py baja <carpeta>   (descarga de Overture Maps, que los toma de OpenStreetMap)
     python3 -I lugares.py saca <carpeta> <lugares.json.gz>
Sale {"v":1,"cols":[...],"L":[[tipo,lon,lat,nombre,altura,zoom,id],...]}, de más a menos conocido.
 tipo: m pico, v mirador, p puerto o collado, l embalse, w cascada, x ermita. altura en metros, 0 si no se sabe.
 zoom: desde cuál se enseña; cuanto más bajo, más conocido. id: el de OpenStreetMap (n nodo, w vía, r relación), que no cambia entre versiones."""
import sys,os,math,json,gzip,collections
V='2026-12-16.0';J={'land':('base','land',['peak','volcano','saddle','mountain_pass'],['elevation']),'infra':('base','infrastructure',['viewpoint','dam'],[]),'water':('base','water',['waterfall','reservoir'],[]),'build':('buildings','building',['chapel'],[])}
def baja(d):
    import pyarrow.dataset as ds,pyarrow.fs as fs,pyarrow.compute as pc,pyarrow.parquet as pq
    s3=fs.S3FileSystem(anonymous=True,region='us-west-2',proxy_options=os.environ.get('HTTPS_PROXY'),request_timeout=90,connect_timeout=30);b=lambda n:pc.field('bbox',n)
    for n,(t,y,c,x) in J.items():
        D=ds.dataset(f'overturemaps-us-west-2/release/{V}/theme={t}/type={y}/',filesystem=s3,format='parquet')
        for reg,(w,s,e,o) in dict(pen=(-9.7,35.7,4.5,43.95),can=(-18.4,27.4,-13.2,29.6)).items():
            f=(b('xmax')>w)&(b('xmin')<e)&(b('ymax')>s)&(b('ymin')<o)&pc.field('class').isin(c);C=['id','geometry','names','class','sources']+x+(['wikidata','source_tags'] if t=='base' else [])
            T=D.to_table(columns=C,filter=f);pq.write_table(T,f'{d}/{n}-{reg}.parquet');print(n,reg,T.num_rows,flush=True)
def saca(d,out):
    import pyarrow.parquet as pq,shapely
    def lee(n):
        for reg in('pen','can'):
            T=pq.read_table(f'{d}/{n}-{reg}.parquet');G=shapely.from_wkb(T['geometry'].to_numpy(zero_copy_only=False))
            for r,g in zip(T.drop(['geometry']).to_pylist(),G):
                q=(r['sources'] or [{}])[0];r['osm']=(q.get('record_id') or '').split('@')[0] if q.get('dataset')=='OpenStreetMap' else '';r['n']=((r['names'] or {}).get('primary') or '').strip();r['t']=dict(r.get('source_tags') or []);yield r,g
    dentro=lambda x,y:not(y<35.98 and -6.5<x<-1 and not(35.85<y<35.92 and -5.40<x<-5.27) and not(35.25<y<35.33 and -3.0<x<-2.9)) and y<43.95 and not(x>-1.5 and y<37.5)
    K=math.cos(math.radians(40.5))*111.3;num=lambda s:float(str(s).replace(',','.').split()[0]) if str(s or '').strip()[:1].isdigit() and str(s).replace(',','.').split()[0].replace('.','',1).isdigit() else 0
    fam=lambda r:bool(r.get('wikidata') or 'wikipedia' in r['t'] or 'wikimedia_commons' in r['t'])
    O=[];P=[]
    for r,g in lee('land'):
        p=shapely.point_on_surface(g);x,y=p.x,p.y
        if not dentro(x,y): continue
        e=r['elevation'] or num(r['t'].get('ele'))
        if r['class'] in('peak','volcano'): P.append((x,y,e,r))
        elif r['n']:
            pt=r['t'].get('mountain_pass')=='yes' or r['class']=='mountain_pass';O.append(['p',x,y,r['n'],e,8 if pt and fam(r) else 9.5 if pt else 11.5,r['osm'],-e])
    # un pico es conocido cuando hay que ir lejos para encontrar otro más alto: es una medida del terreno, no una opinión
    g=collections.defaultdict(list)
    for x,y,e,_ in P: g[(int(x*10),int(y*10))].append((x,y,e))
    def solo(x,y,e):
        b=60.;i,j=int(x*10),int(y*10)
        for r in range(0,8):
            for a in range(i-r,i+r+1):
                for c in range(j-r,j+r+1):
                    if max(abs(a-i),abs(c-j))!=r: continue
                    for X,Y,E in g.get((a,c),()):
                        if E>e+1: b=min(b,math.hypot((X-x)*K,(Y-y)*111.2))
            if b<r*8.4: break
        return b
    for x,y,e,r in P:
        if not r['n'] or r['n'].isdigit(): continue
        s=solo(x,y,e) if e else .3;f=fam(r)
        if s<.5 and not f: continue
        q=s*(2.5 if f else 1);O.append(['m',x,y,r['n'],e,6.5 if q>=60 and f else 8 if q>=20 and f else 9 if q>=8 else 10 if q>=3 else 11.5,r['osm'],-q])
    presa=collections.defaultdict(list)
    for r,g0 in lee('infra'):
        p=shapely.point_on_surface(g0)
        if r['class']=='dam': presa[(int(p.x*20),int(p.y*20))].append(p)
        elif dentro(p.x,p.y) and r['t'].get('access') not in('no','private'): O.append(['v',p.x,p.y,r['n'] or 'Mirador',num(r['t'].get('ele')),(9 if fam(r) else 10.5) if r['n'] else 12.5,r['osm'],0 if r['n'] else 1])
    for r,g0 in lee('water'):
        if not r['n']: continue
        if r['class']=='waterfall': p=shapely.point_on_surface(g0);k='w';z=9.5 if fam(r) else 10.5;s=0;e=0
        else:
            km=g0.area*K*111.2
            if r['n'].lower().startswith(('plaça','plaza')): continue
            if km<(.05 if any(w in r['n'].lower() for w in('embalse','pantano','presa','pant','encoro','albufeira','barragem','urtegi')) else .3): continue
            p=shapely.shortest_line(g0.boundary,g0.centroid).interpolate(0);D=[q for a in(-1,0,1) for b in(-1,0,1) for q in presa.get((int(p.x*20)+a,int(p.y*20)+b),())];D=[(q.distance(g0),q) for q in D];D=[q for q in D if q[0]<.004]
            if D: p=min(D,key=lambda q:q[0])[1] # en la presa casi siempre hay carretera
            k='l';z=8 if km>8 else 9 if km>2 else 10 if km>.5 else 11;s=-km;e=num(r['t'].get('ele'))
        if dentro(p.x,p.y): O.append([k,p.x,p.y,r['n'],e,z,r['osm'],s])
    for r,g0 in lee('build'):
        p=shapely.point_on_surface(g0)
        if r['n'] and dentro(p.x,p.y): O.append(['x',p.x,p.y,r['n'],0,12,r['osm'],0])
    O.sort(key=lambda o:(o[5],o[7]));L=[];v=collections.defaultdict(list)
    for k,x,y,n,e,z,i,_ in O: # el mismo sitio dibujado dos veces: se queda el más conocido
        c=(k,n.lower());m=.15 if n=='Mirador' else 1.2 if k!='l' else 15
        if any(math.hypot((x-a)*K,(y-b)*111.2)<m for a,b in v[c]): continue
        v[c].append((x,y));L.append([k,round(x,5),round(y,5),n[:60],round(e),z,i])
    b=gzip.compress(json.dumps({'v':1,'cols':['tipo','lon','lat','nombre','altura','zoom','id'],'L':L},ensure_ascii=False,separators=(',',':')).encode(),9,mtime=0);open(out,'wb').write(b)
    print(len(L),collections.Counter(l[0] for l in L),collections.Counter((l[0],l[5]) for l in L),round(len(b)/1e6,2),'MB')
if __name__=='__main__': {'baja':baja,'saca':saca}[sys.argv[1]](*sys.argv[2:])
