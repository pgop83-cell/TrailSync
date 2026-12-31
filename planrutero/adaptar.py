#!/usr/bin/env python3
"""Monta la web de la aplicación: previa + web/movil.js + datos.
Uso: python3 -I adaptar.py <site de la previa> <datos-site> <salida de datos/sitios.py> <rutas-gpx> <destino www>
Cada cambio comprueba que el texto sigue ahí: si la previa cambia y algo no encaja, avisa en vez de callar."""
import math,sys,shutil,json,gzip,re
from pathlib import Path
aqui=Path(__file__).parent;prev,dat,sit,rut,out=map(Path,sys.argv[1:6])
shutil.rmtree(out,ignore_errors=True);out.mkdir(parents=True)
for f in 'app.css plan.js flow.js avisos.js router.js index.html motos.json prices.json recs.json'.split(): shutil.copy(prev/f,out/f)
shutil.copy(dat/'graph.bin',out);shutil.copytree(dat/'lib',out/'lib');shutil.copytree(dat/'net',out/'net');(out/'sat').mkdir();shutil.copy(dat/'sat/over.webp',out/'sat')
(out/'pois').mkdir();G=sorted((sit/'pois').glob('*.gz')) # sin .gz: el empaquetador de Android descomprime y renombra esa extensión
for p in G: shutil.copy(p,out/'pois'/(p.stem+'.bin'))
(out/'pois/indice.json').write_text(json.dumps([p.stem for p in G]))
shutil.copy(sit/'towns.json',out);shutil.copy(aqui/'datos/es.json',out)
# motos añadidas después de la previa
M=json.load(open(out/'motos.json'));M['motos']+=[m for m in json.load(open(aqui/'datos/motos-nuevas.json')) if m['id'] not in {x['id'] for x in M['motos']}];(out/'motos.json').write_text(json.dumps(M,ensure_ascii=False))
for f in('movil.js','movil.css','portada.js','portada.css','grupo.js','medallas.json','mantenimiento.json'): shutil.copy(aqui/'web'/f,out/f)
shutil.copytree(aqui/'web/fuente',out/'fuente');shutil.copy(aqui/'web/trailsync-icono.webp',out)
s=(prev/'app.js').read_text()
def r(a,b,n=1):
    global s
    if s.count(a)<n: sys.exit(f'La previa ha cambiado y no encuentro: {a[:120]}')
    s=s.replace(a,b)
def rx(a,b):
    global s
    s,n=re.subn(a,lambda m:b,s,count=1,flags=re.S)
    if n!=1: sys.exit(f'La previa ha cambiado y no encuentro el patrón: {a[:120]}')
# zona y motor
r("bottom:{low:140,mid:innerHeight*.46+25,high:innerHeight*.5}[$('#sheet').dataset.h]","bottom:PRN.panel()??{low:140,mid:innerHeight*.46+25,high:innerHeight*.5}[$('#sheet').dataset.h]")
r("`).join('')+`<datalist id=\"tl\">","${k==='start'?'<button data-prn=\"aqui\" style=\"width:100%;margin-top:8px\">Salir desde donde estoy</button>':''}`).join('')+`<datalist id=\"tl\">")
r("const mark=()=>{","const mark=PRN.mark=()=>{")
r("map.on('click',e=>tap(e))","map.on('click',e=>PRN.tap(e)||tap(e))")
r("const Z={w:-4.05,e:2.3,s:41.3,n:43.6}","const Z={w:-18.4,e:4.5,s:27.4,n:43.95}")
r("memo.set(k,ask({a:[a.lon,a.lat],b:[b.lon,b.lat],style,o}))","memo.set(k,PRN.leg({a:[a.lon,a.lat],b:[b.lon,b.lat],style,o},ask))")
r("await ask({match:I.map(i=>[S.q[i].lon,S.q[i].lat])})","await PRN.match(I.map(i=>[S.q[i].lon,S.q[i].lat]),ask)")
r("P.stops=Plan.split(base.c,towns.map(","await PRN.cells(base.c);P.stops=Plan.split(base.c,PRN.nearTowns(towns,base.c).map(")
r("x=Plan.split(c,towns.filter(","x=Plan.split(c,PRN.nearTowns(towns,c).filter(")
r("goal=(P.hours-rest)*.95,own=P.stops.filter(x=>x.mine);","goal=(P.hours-rest)*.95,own=P.stops.filter(x=>x.mine);await PRN.cells([[s.lon,s.lat]],Math.min(.9,goal*.12));if(my!==seq)return;")
r("const bad=R.some(r=>r.err);","const bad=R.some(r=>r.err);await PRN.cells(R.flatMap(r=>r.c));if(my!==seq)return;")
r("P.stops=st;legs=R;gaps=g;","P.stops=st;legs=R;gaps=g;PRN.after();")
r("JSON.stringify(P))}catch{}};\nconst mark","JSON.stringify(P))}catch{}PRN.auto()};\nconst mark")
r("const n=towns.find(x=>x[0].toLowerCase()===t.value.trim().toLowerCase());","const n=PRN.town(t.value);")
r("${towns.map(t=>`<option value=\"${esc(t[0])}\">`).join('')}","")
# salidas que llegan solas: se ven desde quien la hizo, y lo mío se compara solo con lo anterior
r("!est&&P.some(p=>p.lean!=null)&&!await askMount()","!est&&P.some(p=>p.lean!=null)&&!(PRN.nube?PRN.nube.montado:await askMount())")
r("me=r=>!r.by||r.by===ME.id,past=","me=r=>PRN.nube?r.by===PRN.nube.by:!r.by||r.by===ME.id,past=")
r("for(const r of past)for(const q of r.sec||[]){","for(const r of past)if(!me(r)||r.ts<T[0].t)for(const q of r.sec||[]){")
r("A={id:id+'-'+ME.id.slice(0,6),","A={nube:PRN.nube,id:id+'-'+ME.id.slice(0,6),")
r("<h3>Tu flow</h3>","<h3>${A.nube&&A.nube.by!==ME.id?'El flow de '+esc(A.nube.who):'Tu flow'}</h3>")
r("<h3>Tus medallas aquí</h3>","<h3>${A.nube&&A.nube.by!==ME.id?'Las medallas de '+esc(A.nube.who)+' aquí':'Tus medallas aquí'}</h3>")
r("const myRun=x=>({...x.e,n:'Tú',","const myRun=x=>({...x.e,n:A.nube&&A.nube.by!==ME.id?A.nube.who:'Tú',")
r("${A.demo?'':'<button data-a=\"rsave\">","${A.nube?'<button data-prn=\"sal\">Salidas del grupo<small>Volver a la lista</small></button>':A.demo?'':'<button data-a=\"rsave\">")
# foto de la moto: del servidor del grupo
r("mimg=b=>U(`motos/${b.id}.webp`)","mimg=b=>PRN.foto(b)")
r("pic=m=>!!bikeOf(m)?.img","pic=m=>!!PRN.foto(bikeOf(m))")
# mapa
r("maplibregl.addProtocol('pr',async q=>({data:await bytes(q.url.slice(5))}));","maplibregl.addProtocol('pr',async q=>({data:await(q.url.startsWith('pr://dem')?PRN.dem(q.url):bytes(q.url.slice(5)))}));")
r("await bytes(`dem/10-${k}.png`)","await PRN.dem(`dem/10-${k}.png`)")
r("sat:{type:'raster',tiles:['pr://sat/{z}-{x}-{y}.webp'],tileSize:1024,minzoom:9,maxzoom:11,bounds:b}","sat:{type:'raster',tiles:['foto://{z}/{x}/{y}'],tileSize:256,maxzoom:19}")
r("{id:'sat',type:'raster',source:'sat',minzoom:9.4},","{id:'sat',type:'raster',source:'sat'},")
r("{layers:['roads','tracks','paths']})[0]","{layers:['roads','tracks','paths']})[0]||PRN.via(map,box)")
r("['n8,roads,roads-c'","['n8,roads,roads-c,ofm-r,ofm-c'");r("['tracks','Pistas'","['tracks,ofm-t','Pistas'");r("['paths','Senderos'","['paths,ofm-p','Senderos'")
r("minZoom:4.5,maxZoom:17.5","minZoom:4.5,maxZoom:18.5")
r("customAttribution:'Satélite: Copernicus Sentinel-2 2025-2026 · Caminos y pistas: © OpenStreetMap, Overture Maps","customAttribution:'Fotos aéreas: PNOA CC-BY 4.0 scne.es, Esri, Maxar, Copernicus Sentinel-2 · Caminos: © OpenStreetMap, OpenFreeMap, BRouter, Overture Maps")
r("'Satélite: Copernicus Sentinel-2'","'Fotos aéreas: PNOA scne.es, Esri, Maxar'")
rx(r"const tm=\[\];for\(const t of towns\.filter.*?map\.on\('zoomend',tz\);tz\(\);","PRN.labels(map,towns);")
r("function satCover(){","function satCover(){const pc=PRN.cover(legs);if(pc)return pc;if(legs.some(l=>l.c.some(p=>p[0]<-4.4||p[0]>2.7||p[1]<41.25||p[1]>43.7)))return U('sat/over.webp');")
# arranque: sin datos de muestra
r("['pois.json','towns.json','prices.json','photos.json','recs.json','met.json','motos.json'].map(J)","['','towns.json','prices.json','','recs.json','','motos.json'].map(f=>f?J(f):[])")
r("mergeRecs();\n","mergeRecs();met=null;photos=P.fotos||[];await PRN.boot(APP);\n")
r("else getDb();initAsk()})();","else getDb();initAsk();PRN.started()})();")
r("(async()=>{render();const J=","""const APP={get P(){return P},get pois(){return pois},get towns(){return towns},get legs(){return legs},get map(){return map},get panel(){return panel},memo,get met(){return met},set met(v){met=v},get photos(){return photos},set photos(v){photos=v},flowLen:()=>flow().length,avaPf:()=>ava(pf,190),plan,reroute,render,draw,focus,tip,untip,say,busy,poiDraw,total,imp,rideFile,ME,elev,bikeOf,get motos(){return motos},get ready(){return ready},
 setPf(o){pf={...pub(),...o,id:ME.id,own:!o.moto};pfSave();if(panel==='perfil')panel=null;render();return fuelCheck()},
 async abrePlan(p){if(panel==='vuelo')flyEnd();mark();P={...def(),...JSON.parse(JSON.stringify(p))};photos=P.fotos||[];day=0;panel=null;untip();grpSync();await reroute();focus()},
 // traza un plan guardado sin tocar el que se está editando: P y legs solo cambian mientras no hay esperas
 async planDe(p){const q={...def(),...JSON.parse(JSON.stringify(p)),levels:null},con=f=>{const o=[P,legs];P=q;try{return f()}finally{[P,legs]=o}},R=await con(()=>trace(q.stops));if(R.some(r=>r.err))return null;await PRN.cells(R.flatMap(r=>r.c));
  const g=con(()=>{legs=R;return[total(),gpx()]});return{km:g[0].d,h:g[0].h,c:R.flatMap(r=>r.c),gpx:await g[1]}}};
(async()=>{render();const J=""")
r("P={...def(),...JSON.parse(JSON.stringify(plans.L[i]))};day=0;","P={...def(),...JSON.parse(JSON.stringify(plans.L[i]))};photos=P.fotos||[];day=0;")
r("new(){mark();P=def();day=0;","new(){mark();P=def();photos=[];day=0;")
r("await d.doc('plans/'+P.id).set({...JSON.parse(JSON.stringify(P)),km:Math.round(t.d),saved:Date.now()});busy('');say(`«${P.name}» está guardado.`)","await d.doc('plans/'+P.id).set(await PRN.doc());PRN.portada?.cambia();busy('');say(`«${P.name}» está guardado. Lo tienes en tu perfil, en «Mis rutas».`)")
# textos
for a,b in [
 ("La previa cubre un pasillo de unos 35 km entre Santander y Barcelona.","Mueve la salida o la llegada a una carretera o pista."),
 (" dentro de la zona de la previa."," cerca."),
 ("Esta previa cubre el pasillo entre Santander y Barcelona. La aplicación cubrirá toda España.","Escribe las primeras letras y elige de la lista, o márcalo en el mapa."),
 ("En la base de datos de la previa","En el móvil y en tu servidor"),
 ("La aplicación la pedirá en el momento.",""),("Previsión de MET Norway guardada el","Previsión de MET Norway del"),
 ("En la aplicación, tu paso las dejará marcadas como confirmadas, aunque pasar no quiere decir que sea legal.","Que se pueda pasar no quiere decir que sea legal."),
 ("Previa: Cantabria a Barcelona por el Pirineo","Planificador de rutas en moto"),
 (" Abre la previa con tu cuenta de Claude para bajar el GPX.",""),
 ("Se sale de la zona de esta previa, así que aquí solo se puede ver.","Queda fuera de España y Portugal, así que aquí solo se puede ver."),
 ("No encuentro ese pueblo en la zona de la previa.","No encuentro ese pueblo.")]: r(a,b)
rx(r"<p class=\"mut\">En la aplicación Android,.*?</p>",'<p class="mut">El plan se guarda solo. «Sacar GPX» abre la lista de aplicaciones del móvil para elegir con cuál navegar.</p>')
r("pistas y senderos, un poco más cerca.</p>`","pistas y senderos, un poco más cerca.</p><div class=\"row\"><button data-prn=\"srv\">Tu servidor</button><button data-prn=\"zonas\">Zonas sin cobertura</button></div>`")
rx(r"<h3>Invitar al grupo</h3>.*?(?=`|\$\{)",'<h3>Invitar al grupo</h3><p>Cada uno instala PlanRutero. Después abre el plan en «Mis planes» y vota desde su móvil.</p><button data-prn="srv" style="width:100%">Tu servidor</button>')
r('Flow, inclinación y sectores para picaros con el grupo</small></button></div>`','Flow, inclinación y tramos para picaros con el grupo</small></button><button data-prn="sal" style="grid-column:1/-1">Salidas del grupo<small>Llegan solas desde TrailSync, ya analizadas</small></button><button data-prn="rutas" style="grid-column:1/-1">Rutas de moteros<small>Sacadas de foros y webs, listas para editar</small></button><button data-prn="apps" style="grid-column:1/-1">Aplicaciones del grupo<small>Instalar TrailSync, actualizar e invitar</small></button><button data-prn="srv">Tu servidor</button><button data-prn="zonas">Zonas sin cobertura</button></div>`')
(out/'app.js').write_text(s)
h=(out/'index.html').read_text()
h=re.sub(r'<link rel="stylesheet" href="https://fonts[^>]*>','<link rel="stylesheet" href="fuente/overpass.css">',h);h=re.sub(r'<meta name="claude:search"[^>]*>\n','',h)
for a,b in [('<link rel="stylesheet" href="app.css">','<link rel="stylesheet" href="app.css"><link rel="stylesheet" href="movil.css">'),('<script src="plan.js">','<script src="movil.js"></script><script src="portada.js"></script><script src="grupo.js"></script><script src="plan.js">'),('width=device-width,initial-scale=1"','width=device-width,initial-scale=1,viewport-fit=cover"'),('Previa: Cantabria a Barcelona por el Pirineo','Planificador de rutas en moto')]:
    if a not in h: sys.exit('index.html ha cambiado: '+a)
    h=h.replace(a,b)
(out/'index.html').write_text(h)
# rutas de moteros: solo las trazadas por nosotros; las 219 de MotoRuta son de sus autores y no se incluyen
d=json.load(open(rut/'indice.json'));L=d if isinstance(d,list) else d['rutas'];I=[];(out/'rutas').mkdir()
REG={'cataluna':'Cataluña','aragon':'Aragón','andalucia':'Andalucía','castilla-y-leon':'Castilla y León','pais-vasco':'País Vasco','castilla-la-mancha':'Castilla-La Mancha','la-rioja':'La Rioja','murcia':'Murcia','comunidad-valenciana':'Comunidad Valenciana','navarra':'Navarra'}
T={'carretera':'carretera','trail':'trail','mixta':'mixta'}
def fino(c,e=.0004):
    """Douglas-Peucker sin recursión; unos 40 m de tolerancia, de sobra para dibujarla de lejos."""
    k=[False]*len(c);k[0]=k[-1]=True;p=[(0,len(c)-1)]
    while p:
        a,b=p.pop();(x0,y0),(x1,y1)=c[a],c[b];dx,dy=(x1-x0)*.76,y1-y0;n=dx*dx+dy*dy;m,j=0,0
        for i in range(a+1,b):
            u,v=(c[i][0]-x0)*.76,c[i][1]-y0;t=max(0,min(1,(u*dx+v*dy)/n)) if n else 0;d=math.hypot(u-t*dx,v-t*dy)
            if d>m: m,j=d,i
        if m>e: k[j]=True;p+=[(a,j),(j,b)]
    return [[round(x,4),round(y,4)] for (x,y),q in zip(c,k) if q]
TR={}
for x in L:
    if x['origen']!='trazado_desde_itinerario': continue
    g=(rut/((x['version_legal'] or {}).get('gpx') or x['gpx'])).read_bytes();(out/'rutas'/(x['id']+'.bin')).write_bytes(gzip.compress(g,9))
    TR[x['id']]=fino([(float(re.search(rb'lon="([^"]+)"',m)[1]),float(re.search(rb'lat="([^"]+)"',m)[1])) for m in re.findall(rb'<trkpt\b[^>]*>',g)]);assert len(TR[x['id']])>1,x['id']
    I.append(dict(id=x['id'],n=x['nombre'],t=T.get(x['tipo'],x['tipo']),km=round((x['version_legal'] or x)['km']),r=', '.join(REG.get(q,q.replace('-',' ').title()) for q in x['regiones']),u=x['fuente']))
(out/'rutas/trazos.json').write_text(json.dumps(TR,separators=(',',':')))
(out/'rutas/indice.json').write_text(json.dumps(sorted(I,key=lambda i:i['n']),ensure_ascii=False));print(len(I),'rutas')
if re.search(r'previa(?!m)',s): print('aviso: queda «previa» en',[s[m.start()-60:m.end()+40] for m in re.finditer(r'previa(?!m)',s)])
