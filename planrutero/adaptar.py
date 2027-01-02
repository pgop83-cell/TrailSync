#!/usr/bin/env python3
"""Monta la web de la aplicación: previa + web/movil.js + datos.
Uso: python3 -I adaptar.py <site de la previa> <datos-site> <salida de datos/sitios.py> <rutas-gpx> <destino www>
Cada cambio comprueba que el texto sigue ahí: si la previa cambia y algo no encaja, avisa en vez de callar."""
import math,sys,shutil,json,gzip,re,runpy,struct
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
for f in('movil.js','movil.css','pistas.js','normas.js','portada.js','portada.css','grupo.js','tramos.js','cerca.js','sitios.js','incidencias.js','medallas.json','mantenimiento.json'): shutil.copy(aqui/'web'/f,out/f)
shutil.copytree(aqui/'web/fuente',out/'fuente');
runpy.run_path(str(aqui/'analisis.py')) # analizar las salidas en el móvil
shutil.copy(aqui/'web/trailsync-icono.webp',out)
s=(prev/'app.js').read_text()
def r(a,b,n=1):
    global s
    if s.count(a)<n: sys.exit(f'La previa ha cambiado y no encuentro: {a[:120]}')
    s=s.replace(a,b)
def rx(a,b):
    global s
    s,n=re.subn(a,lambda m:b,s,count=1,flags=re.S)
    if n!=1: sys.exit(f'La previa ha cambiado y no encuentro el patrón: {a[:120]}')
# planificador: la línea en colores, el inicio de la ruta, los sitios y la ruta de un día están en web/planificador.js
for n in('MODE','HOURS','dayTime','fits','again','FROM','LOOP','flow','flowN','ends','mix'): rx(r"(?<=\n)const "+n+r"=.*?\n(?=(?:const|function|let) |\];)","")
rx(r"async function imp\(f\)\{.*?\n(?=function useimp\(\))",(aqui/'web/importar.js').read_text())
r("function render(){","function render(){pintaOtra();")
r("import(){$('#gpxin').click()},useimp,","import(){$('#gpxin').click()},useimp(){const l=b.dataset.i&&imported.l?.[i];if(l)imported=l;return useimp()},")
rx(r"// vuelta circular al azar:.*?(?=const placeOf=)",(aqui/'web/planificador.js').read_text())
rx(r"const STY=\{.*?\};","const STY={directa:['Carretera rápida','Lo más rápido, con autovía'],divertida:['Carretera divertida','Nacionales y secundarias'],carretera:['Carretera de curvas','Asfalto secundario y puertos'],mixta:['Mixta','Pista y asfalto a partes parecidas'],facil:['Trail fácil','Pistas anchas y buenas'],trail:['Trail medio','Toda la pista posible'],dificil:['Trail difícil','Pistas rotas y con piedra']};")
r("const LAD=['directa','carretera','mixta','trail']","const LAD=['directa','divertida','carretera','mixta','facil','trail','dificil']")
r("while(as?i<3:i>0)","while(as?i<LAD.length-1:i>0)")
r("const def=()=>({v:1,id:'p'+Date.now().toString(36),name:'',cover:'sat',start:{name:'Santander',lon:-3.8,lat:43.455},","const def=()=>({v:1,id:'p'+Date.now().toString(36),name:'',cover:'sat',start:PRN.salida(),forma:'circ',dest:null,meta:'horas',kms:100,sinauto:false,")
r("const opt=()=>({sen:P.sen,legal:P.legal,","const opt=()=>({vet:true,ley:leyes(),...(P.sinauto?{sinauto:true}:{}),")
r("async function plan(){if(P.mode==='dia')return loop();","async function plan0(){sinImp();if(P.mode==='dia')return loop();delete P.fija;")
r("async function reroute(my=++seq){busy('Recalculando…');","async function traza0(my=++seq){sinImp();marca(calc===buscando&&calc?'Buscando otra ruta…':'Calculando la ruta…');")
r("k:Array(5).fill(0),priv:0,bl:0,bd:0,i0:i}","k:Array(5).fill(0),n:Array(7).fill(0),priv:0,bl:0,bd:0,i0:i}")
r("cur.d+=L.d;cur.h+=","cur.d+=L.d;suma(cur.n,L);cur.h+=")
r("k:a.k.map((v,i)=>v+D.k[i]),priv:a.priv+D.priv,bl:a.bl+D.bl,bd:a.bd+D.bd}),{d:0,h:0,k:[0,0,0,0],","k:a.k.map((v,i)=>v+D.k[i]),n:a.n.map((v,i)=>v+D.n[i]),priv:a.priv+D.priv,bl:a.bl+D.bl,bd:a.bd+D.bd}),{d:0,h:0,k:[0,0,0,0],n:[0,0,0,0,0,0,0],")
rx(r"  map\.getSource\('route'\)\.setData\(fc\(D\.map\(\(d,i\)=>.*?map\.getSource\('kinds'\)\.setData\(fc\(kf\)\);","  pintaRuta(D);")
r("function draw(){if(!map.getSource('route'))return;","function draw(){if(!map.getSource('route'))return;leyenda();map.getSource('vet').setData(fc([]));")
r("if(s.type==='end'&&P.mode==='dia')return;","if(s.type==='end'&&redonda()&&P.mode==='dia')return;")
r("if(i===0&&P.mode==='dia'){Object.assign(P.end,{lon:+q.lng.toFixed(5),lat:+q.lat.toFixed(5)})}const o=i===0?P.start:i===S.length-1?P.end:P.stops[i-1];","const giro=redonda(),o=i===0?P.start:i===S.length-1?P.end:P.stops[i-1];delete o.gps;delete o.def;delete o.lug;")
r("P.q||P.done?reroute():plan()});mk.push(m)})","if(P.mode==='dia'){if(!i&&giro)P.end={...P.start};if(i&&i===S.length-1||o.dest)P.dest={...o}}P.q||P.done?reroute():plan()});mk.push(m)})")
r("kinds:{type:'geojson',data:fc([])},","kinds:{type:'geojson',data:fc([])},vet:{type:'geojson',data:fc([])},lug:{type:'geojson',data:fc([]),maxzoom:14},")
r("paint:{'line-color':'#04121f','line-width':['case',['get','on'],9,6]}}","paint:{'line-color':'#04121f','line-width':['case',['get','on'],10,6]}}")
r("paint:{'line-color':['case',['get','on'],'#19e0ff','#bfeaf2'],'line-width':['case',['get','on'],6,3.2]}},","paint:{'line-color':['coalesce',['get','col'],'#ffffff'],'line-opacity':['case',['get','on'],1,.6],'line-width':['case',['get','on'],6,3.2]}},{id:'vet',type:'line',source:'vet',paint:{'line-color':'#04121f','line-width':6,'line-dasharray':[.6,.9]}},")
r("mk=[];const S=seqStops();let n=0;","mk=[];const S=seqStops();let n=0;map.getContainer().classList.toggle('muchas',S.filter(s=>s.type==='via').length>12);")
r("'icon-padding':1}}]}});","'icon-padding':1}},{id:'lug-t',type:'symbol',source:'lug',minzoom:8,filter:['all',['>=',['zoom'],['get','z']],['!=',['get','t'],'']],layout:{'icon-image':['concat','T|',['get','t']],'icon-anchor':'top','icon-offset':[0,21],'symbol-sort-key':['get','o'],'icon-padding':2}},{id:'lug',type:'symbol',source:'lug',filter:['>=',['zoom'],['get','z']],layout:{'icon-image':['get','k'],'icon-size':['interpolate',['linear'],['zoom'],7,.5,13,.95],'symbol-sort-key':['get','o'],'icon-padding':3}}]}});PRN.rotulos(map);")
r("const poiDraw=()=>map.getSource('poi').setData(fc(pois.map((p,i)=>[p,i]).filter(([p])=>vis[p[0]])","const poiDraw=()=>map.getSource('poi').setData(fc(pois.map((p,i)=>[p,i]).filter(([p])=>vis[p[0]]&&!LK[p[0]])")
r("let vis={r:1,h:1,c:1,g:1,t:1,v:1,p:0};","let vis={r:1,h:1,c:1,g:1,t:1,v:1,p:1,m:1,l:1,w:1,x:0};try{Object.assign(vis,JSON.parse(localStorage.getItem('planrutero-sitios'))||{})}catch{}")
r("else if(K[k]){vis[k]=+t.checked;poiDraw()}","else if(K[k]){vis[k]=+t.checked;try{localStorage.setItem('planrutero-sitios',JSON.stringify(vis))}catch{}LK[k]?PRN.lug.pinta(vis):poiDraw()}")
r("v:['Miradores','#0a7285'],p:['Puertos y collados','#7a4a1d']}","m:['Picos','#5b3a86'],v:['Miradores','#0a7285'],p:['Puertos y collados','#7a4a1d'],l:['Embalses','#1767c2'],w:['Cascadas','#0d8f8a'],x:['Ermitas','#8a5a00']}")
r("const I={r:'","const I={m:'M12 4 2 20h20L12 4zm0 5 2.4 3.9-1.4 1-1-1.1-1 1.1-1.4-1L12 9z',l:'M2 7c2.5 0 2.5 1.6 5 1.6S9.500 7 12 7s2.500 1.600 5 1.600S19.500 7 22 7v2.500c-2.500 0-2.500 1.600-5 1.600s-2.500-1.600-5-1.600-2.500 1.600-5 1.600S4.500 9.500 2 9.500V7zm0 6.500c2.500 0 2.500 1.600 5 1.600s2.500-1.600 5-1.600 2.500 1.600 5 1.600 2.500-1.600 5-1.600V16c-2.500 0-2.500 1.600-5 1.600S14.500 16 12 16s-2.500 1.600-5 1.600S4.500 16 2 16v-2.500z',w:'M5 3h14v3H5V3zm1 5h2.500v8H6V8zm4.700 0h2.600v10h-2.600V8zM15.500 8H18v8h-2.500V8zM4 19c2 0 2 1.500 4 1.500S10 19 12 19s2 1.500 4 1.500 2-1.500 4-1.500v2.500H4V19z',x:'M11 2h2v2h2v2h-2v2.300l6 4.200V22h-5v-5h-4v5H5v-9.500l6-4.200V6H9V4h2V2z',r:'")
# «Visitar» en la ficha de cada sitio del mapa y en las listas; el teléfono y la web, en su línea
r("""' · ')}</small>`;""","""' · ')}</small>`;
const visita=p=>PRN.visitar({n:p[3],t:p[5]||near({lon:p[1],lat:p[2]}),lon:p[1],lat:p[2],web:p[7],cama:p[0]==='h',pers:P.people});""")
r("""target="_blank" rel="noopener">Web</a>`:''].filter""","""target="_blank" rel="noopener">Web</a>`:'',ficha?'':`<a href="${esc(PRN.google(p[3],p[5]||near({lon:p[1],lat:p[2]}),p[1],p[2]))}" target="_blank" rel="noopener">Visitar</a>`].filter""")
r("const contact=p=>","const contact=(p,ficha)=>")
r("${recTxt(p)}${contact(p)}${pr(p)}<div class=\"opts\">","${recTxt(p)}${contact(p,1)}${pr(p)}<div class=\"opts\">${visita(p)}")
r("T0={lon:+lng.toFixed(5),lat:+lat.toFixed(5)};","T0={lon:+lng.toFixed(5),lat:+lat.toFixed(5)};const lu=PRN.lug.en(map,box);if(lu)return lugTip(lu);")
r("if(pick){const f=pick;pick=null;busy('');return f({lon:+lng.toFixed(5),lat:+lat.toFixed(5)})}","if(pick){const f=pick,l=PRN.lug.en(map,[[e.point.x-14,e.point.y-14],[e.point.x+14,e.point.y+14]]);pick=null;busy('');return f(l?lugDe(l):{lon:+lng.toFixed(5),lat:+lat.toFixed(5)})}")
r("""'Acerca el mapa para ver pistas y senderos.':''}</p>
""","""'Acerca el mapa para ver pistas y senderos.':''}</p>${onR&&legs.length?cortes():''}
""")
r("""<p class="mut">Arrástralo en el mapa para cambiar la ruta.</p>${mid?`""","""<p class="mut">${andTxt(andando(s,i-1))} Arrástralo en el mapa para cambiar la ruta.</p>${mid?`${cortes(i)}""")
r("}[x.s.type]}, ${km(x.L.d)} km desde la anterior</small>","}[x.s.type]}, ${km(x.L.d)} km desde la anterior. ${andTxt(andando(x.s,x.i))}</small>")
r("<div><b>${D.length}</b><span>${D.length===1?'día':'días'}</span></div></div>${mix(t)}","<div><b>${D.length}</b><span>${D.length===1?'día':'días'}</span></div></div>${mix(t)}${editaIni()}")
r("lon:q.lon,lat:q.lat,name:near(q)||'Punto elegido'","lon:q.lon,lat:q.lat,name:near(q)||'Punto elegido'") if s.count("lon:q.lon,lat:q.lat,name:near(q)||'Punto elegido'") else None
r("pick=q=>{mark();P[k]={...q,name:near(q)||'Punto elegido'};if(P.mode==='dia')P.end={...P.start};size('mid');plan().then(focus)}}","pick=q=>{size('mid');coloca(k,{...q,name:q.name||near(q)||'Punto elegido'})}}")
r("setA(){untip();mark();P.start={...T0,name:near(T0)||'Salida'};if(P.mode==='dia')P.end={...P.start};plan().then(focus)},setB(){untip();mark();P.mode='multi';P.end={...T0,name:near(T0)||'Llegada'};plan().then(focus)}","""setA(){untip();coloca('start',{...T0,name:near(T0)||'Salida'})},setB(){untip();if(P.mode==='dia')P.forma='ida';coloca('end',{...T0,name:near(T0)||'Llegada'})},
   forma(){mark();P.forma=v;if(v==='circ'&&P.meta==='justo'&&!visitas().length)P.meta='horas';P.stops=P.stops.filter(s=>s.mine&&!s.dest);P.end=fin();plan().then(focus)},corta(){untip();const s=b.dataset.i===''?T0:seqStops()[i];corta(s,v)},eligeini(){untip();size('low');busy('Toca la ruta donde quieres empezar');pick=q=>{size('mid');corta(q,'ini')}},
   alreves(){mark();const a=P.start;P.start=P.end;P.end=a;for(const s of P.stops)delete s.style;delete P.endStyle;P.stops.reverse();const n=days().length;for(const k of['dayStyle','dayLunch','levels'])if(P[k])P[k]=Object.fromEntries(Object.entries(P[k]).map(([d,x])=>[n-1-d,x]));if(P.mode==='dia'&&P.forma==='ida')P.dest={...P.end};reroute().then(focus)},async desdeaqui(){untip();try{await PRN.fijo()}catch(e){return PRN.sinGps(e)}mark();saleDe(PRN.salida(),true);reroute().then(focus)},
   lleva(){untip();mark();llega(lugDe(PRN.lug.L[i]))},lugadd(){untip();const o=lugDe(PRN.lug.L[i]);P.mode==='dia'&&!P.done?coloca('visita',o):put('poi',o)},lugs(){lsp=b.dataset.k;busy('Buscando sitios…');lugLista().finally(()=>busy(''))},lsk(){lsk=v;lugLista()},lsel(){untip();coloca(lsp,lugDe(PRN.lug.L[i]))},bsel(){untip();coloca(busca.k,busca.R[i][0])},
   vsube(){mark();const j=P.stops.findIndex(s=>s.id===v),V=visitas(),a=V[V.findIndex(s=>s.id===v)-1],q=P.stops.indexOf(a);[P.stops[j],P.stops[q]]=[P.stops[q],P.stops[j]];plan().then(focus)},vquita(){mark();P.stops=P.stops.filter(s=>s.id!==v);plan().then(focus)},
   vorden(){mark();const V=visitas(),d=P.stops.filter(s=>s.dest),H=(a,b)=>Plan.hav([a.lon,a.lat],[b.lon,b.lat]),F=d[0]||fin(),L=O=>[P.start,...O,F].reduce((t,s,i,A)=>i?t+H(A[i-1],s):0,0);let O=[],R=[...V];while(R.length){const u=O.at(-1)||P.start;R.sort((a,b)=>H(u,a)-H(u,b));O.push(R.shift())}for(let ok=true;ok;){ok=false;for(let i=0;i<O.length;i++)for(let j=i+1;j<O.length;j++){const Z=[...O.slice(0,i),...O.slice(i,j+1).reverse(),...O.slice(j+1)];if(L(Z)<L(O)-.01){O=Z;ok=true}}}P.stops=[...O,...d];plan().then(focus)}""")
r("if(v==='dia'){P.end={...P.start}}else{P.end=def().end}plan().then(focus)},again(){mark();P.stops=[];loop().then(focus)}","P.dest=null;if(P.start.def||P.start.gps)P.start=PRN.salida();if(v==='dia'){P.forma='circ';P.end={...P.start}}else{P.end=def().end}plan().then(focus);PRN.sitio()},again(){return otra()},prop(){return vuelve(+v)}")
r("P[k]=k==='days'||k==='hours'?+v:","P[k]=['days','hours','kms'].includes(k)?+v:")
r("const REPLAN={days:1,","const REPLAN={meta:1,kms:1,days:1,")
r("tipx:untip,","tipx(){untip();sinImp()},")
r("next(){if(P.q","next(){if(P.q===1&&falta())return say('Elige primero adónde queréis ir.');if(P.q")
r("day=0;untip();reroute().then(focus)}\n// ---------- acciones","day=0;untip();sinImp();return reroute().then(focus)}\n// ---------- acciones")
r("days:1,both:false,stops:v,done:true,q:9}","days:1,both:false,stops:v,done:true,fija:true,q:9,...(imported.style?{style:imported.style}:{})}")
r("['people','range'].includes(t.dataset.in)?+t.value:","t.dataset.in==='kms'?Math.min(600,Math.max(10,Math.round(+t.value)||100)):['people','range'].includes(t.dataset.in)?+t.value:")
r("if(t.dataset.in==='range'){","if(t.dataset.in==='kms')plan().then(focus);if(t.dataset.in==='range'){")
rx(r"if\(t\.dataset\.town\)\{const n=.*?o márcalo en el mapa\.'\)\}","if(t.dataset.town)busca(t.dataset.town,t.value);")
r("map.getSource('route').setData(fc(DI.days.map(d=>ln(d.c,{on:true}))))","map.getSource('route').setData(fc(DI.days.map(d=>ln(d.c,{on:true,col:'#ffcc00'}))))")
r("const auto=()=>P.mode==='dia'?`Vuelta desde ${P.start.name} de ${P.hours} h`:","const auto=()=>P.mode==='dia'?autoDia():")
r("${P.mode==='dia'?again():''}<h3>Llévatela","<h3>Llévatela")
# zona y motor
r("bottom:{low:140,mid:innerHeight*.46+25,high:innerHeight*.5}[$('#sheet').dataset.h]","bottom:PRN.panel()??{low:140,mid:innerHeight*.46+25,high:innerHeight*.5}[$('#sheet').dataset.h]")
r("const mark=()=>{","const mark=PRN.mark=()=>{")
# las incidencias del grupo que se rodean: dejan de contar al caducar y tienen su propio dibujo
r("const CUT=x=>x.cut;","const CUT=x=>x.cut&&!(x.fin<new Date().toISOString().slice(0,10));")
r("if(showInc)P.inc.forEach((x,i)=>{","if(showInc)P.inc.forEach((x,i)=>{if(x.ic)return;")
r("map.on('click',e=>tap(e))","map.on('click',e=>PRN.tap(e)||!pick&&(PRN.inc.tap(e)||PRN.sitios.tap(e)||PRN.tramos.tap(e,tap))||tap(e))")
r("const Z={w:-4.05,e:2.3,s:41.3,n:43.6}","const Z={w:-18.4,e:4.5,s:27.4,n:43.95}")
r("memo.set(k,ask({a:[a.lon,a.lat],b:[b.lon,b.lat],style,o}))","memo.set(k,PRN.leg({a:[a.lon,a.lat],b:[b.lon,b.lat],style,o},ask))")
r("await ask({match:I.map(i=>[S.q[i].lon,S.q[i].lat])})","await PRN.match(I.map(i=>[S.q[i].lon,S.q[i].lat]),ask)")
r("P.stops=Plan.split(base.c,towns.map(","await PRN.cells(base.c);P.stops=Plan.split(base.c,PRN.nearTowns(towns,base.c).map(")
r("const bad=R.some(r=>r.err);","const bad=R.some(r=>r.err);await PRN.cells(R.flatMap(r=>r.c));if(my!==seq)return;")
r("P.stops=st;legs=R;gaps=g;","P.stops=st;legs=R;SL=seqStops();gaps=g;lista();PRN.after();")
r("JSON.stringify(P))}catch{}};\nconst mark","JSON.stringify(P))}catch{}PRN.auto()};\nconst mark")
# salidas que llegan solas: se ven desde quien la hizo, y lo mío se compara solo con lo anterior
r("!est&&P.some(p=>p.lean!=null)&&!await askMount()","!est&&P.some(p=>p.lean!=null)&&!(PRN.nube?PRN.nube.montado:await askMount())")
r("me=r=>!r.by||r.by===ME.id,past=","me=r=>PRN.nube?r.by===PRN.nube.by:!r.by||r.by===ME.id,past=")
r("for(const r of past)for(const q of r.sec||[]){","for(const r of past)if(!me(r)||r.ts<T[0].t)for(const q of r.sec||[]){")
r("A={id:id+'-'+ME.id.slice(0,6),","A={nube:PRN.nube,id:id+'-'+ME.id.slice(0,6),")
r("<h3>Tu flow</h3>","<h3>${A.nube&&A.nube.by!==ME.id?'El flow de '+esc(A.nube.who):'Tu flow'}</h3>")
r("<h3>Tus medallas aquí</h3>","<h3>${A.nube&&A.nube.by!==ME.id?'Las medallas de '+esc(A.nube.who)+' aquí':'Tus medallas aquí'}</h3>")
r("const myRun=x=>({...x.e,n:'Tú',","const myRun=x=>({...x.e,n:A.nube&&A.nube.by!==ME.id?A.nube.who:'Tú',")
# el perfil de altitud: un relieve que no baja no se queda apuntado como malo ni se pinta a cero, y se vuelve a pedir
r("return g.getImageData(0,0,512,512).data}catch{return null}})());","return g.getImageData(0,0,512,512).data}catch{setTimeout(()=>demC.delete(k),10000);return null}})());")
r("async function profile(d){const cum=","async function profile(d){clearTimeout(profile.t);const my=profile.n=(profile.n||0)+1,cum=")
r("else el.push(el.at(-1)??0)}","else el.push(null)}\n  if(my!==profile.n||!$('#prof'))return;if(el.filter(e=>e==null).length>N*.05){$('#prof').innerHTML='';$('#ptx').textContent='No he podido bajar el relieve de esta etapa. El perfil saldrá solo al volver la cobertura.';profile.t=setTimeout(()=>{if($('#prof'))profile(d)},15000);return}\n  for(let i=0;i<=N;i++)el[i]??=el[i-1]??el.find(e=>e!=null);")
# sol y tiempo con la hora del sitio de donde se sale ese día: en Canarias y Portugal, una menos
r("sun=Avisos.sun(...S.at(-1).p,w.d),up=Avisos.sun(...S[0].p,w.d).up;","hz=PRN.huso(S[0].p),z0=Avisos.sun(...S.at(-1).p,w.d),sun={up:z0.up+hz,down:z0.down+hz},up=Avisos.sun(...S[0].p,w.d).up+hz;")
r("Avisos.at(met,s.p,w.d,s.t,await elev(s.p))","Avisos.at(met,s.p,w.d,s.t-hz,await elev(s.p))")
# sin salida elegida se pregunta cuál: la previa abría una de ejemplo, con datos inventados, y parecía propia
r("if(!A)await demo();draw();","draw();")
r("<h2>Analizar una salida</h2><p>Preparando…</p>",'<h2>Analizar una salida</h2><p>¿Cuál quieres ver?</p><div class="opts"><button class="go" data-prn="sal" style="grid-column:1/-1">Salidas del grupo<small style="color:#dce9fa">Las tuyas y las de los demás, desde TrailSync</small></button><button data-a="rup" style="grid-column:1/-1">Abrir un GPX del móvil<small>De una salida ya hecha. Tiene que llevar la hora</small></button><button data-a="rx" style="grid-column:1/-1">Volver al planificador</button></div>')
r("${A.demo?'':'<button data-a=\"rsave\">","${A.nube?'<button data-prn=\"sal\">Salidas del grupo<small>Volver a la lista</small></button>':A.demo?'':'<button data-a=\"rsave\">")
# foto de la moto: del servidor del grupo
r("mimg=b=>U(`motos/${b.id}.webp`)","mimg=b=>PRN.foto(b)")
r("pic=m=>!!bikeOf(m)?.img","pic=m=>!!PRN.foto(bikeOf(m))")
r("const r=await ask({buf:b},[b]);","const nv=await bytes('niveles.bin').catch(()=>null),nm=await bytes('normas.bin').catch(()=>null),r=await ask({buf:b,nv,nm},[b]);")
# mapa
r("maplibregl.addProtocol('pr',async q=>({data:await bytes(q.url.slice(5))}));","maplibregl.addProtocol('pr',async q=>({data:await(q.url.startsWith('pr://dem')?PRN.dem(q.url):bytes(q.url.slice(5)))}));")
r("await bytes(`dem/10-${k}.png`)","await PRN.dem(`dem/10-${k}.png`)")
r("sat:{type:'raster',tiles:['pr://sat/{z}-{x}-{y}.webp'],tileSize:1024,minzoom:9,maxzoom:11,bounds:b}","sat:{type:'raster',tiles:['foto://{z}/{x}/{y}'],tileSize:256,maxzoom:19}")
r("{id:'sat',type:'raster',source:'sat',minzoom:9.4},","{id:'sat',type:'raster',source:'sat'},")
# la base de pistas, de toda España (web/pistas.js); la de la previa solo cubría el pasillo
r("route:{type:'geojson',data:fc([])},kinds:","pis:{type:'geojson',data:fc([]),maxzoom:15},route:{type:'geojson',data:fc([])},kinds:")
r("{id:'base',type:'line',source:'n11','source-layer':'r',minzoom:11,filter:['all',['==',['get','c'],8],['has','e']],","{id:'base',type:'line',source:'pis',minzoom:11,")
r("{id:'tracks',type:'line',","{id:'base-t',type:'line',source:'pis',minzoom:11,paint:{'line-color':'#ff8a1f','line-width':['interpolate',['linear'],['zoom'],11,.8,16,4]}},{id:'tracks',type:'line',")
r("r.properties.e===1?'En nuestra base, sin prohibición conocida':r.properties.e===2?'En nuestra base, por comprobar':''","")
r("].filter(Boolean).join('. '):map.getZoom()<11?","].filter(Boolean).join('. '):!enB&&map.getZoom()<11?")
r("'Acerca el mapa para ver pistas y senderos.':''}</p>","'Acerca el mapa para ver pistas y senderos.':''}</p>${enB?`<p class=\"mut\">${esc(enB)}</p>`:''}")
r("onR=map.queryRenderedFeatures(box,{layers:['route']}).length;","onR=map.queryRenderedFeatures(box,{layers:['route']}).length,enB=!r||r.properties.c>4&&r.properties.c<9?PRN.pis.en(map,box):'';")
r(":onR?'Tu ruta':'Punto del mapa'",":onR?'Tu ruta':enB?'Pista':'Punto del mapa'")
r("{layers:['roads','tracks','paths']})[0]","{layers:['roads','tracks','paths']})[0]||PRN.via(map,box)")
r("['n8,roads,roads-c'","['n8,roads,roads-c,ofm-r,ofm-c'");r("['tracks','Pistas'","['tracks,ofm-t,base-t','Pistas'");r("['paths','Senderos'","['paths,ofm-p','Senderos'")
r("minZoom:4.5,maxZoom:17.5","minZoom:4.5,maxZoom:18.5")
r("customAttribution:'Satélite: Copernicus Sentinel-2 2025-2026 · Caminos y pistas: © OpenStreetMap, Overture Maps","customAttribution:'Fotos aéreas: PNOA CC-BY 4.0 scne.es, Esri, Maxar, Copernicus Sentinel-2 · Caminos: © OpenStreetMap, OpenFreeMap, BRouter, Overture Maps")
r("'Satélite: Copernicus Sentinel-2'","'Fotos aéreas: PNOA scne.es, Esri, Maxar'")
rx(r"const tm=\[\];for\(const t of towns\.filter.*?map\.on\('zoomend',tz\);tz\(\);","PRN.labels(map,towns);PRN.pis.mapa(map);")
r("function satCover(){","function satCover(){const pc=PRN.cover(legs);if(pc)return pc;if(legs.some(l=>l.c.some(p=>p[0]<-4.4||p[0]>2.7||p[1]<41.25||p[1]>43.7)))return U('sat/over.webp');")
# arranque: sin datos de muestra
r("['pois.json','towns.json','prices.json','photos.json','recs.json','met.json','motos.json'].map(J)","['','towns.json','prices.json','','recs.json','','motos.json'].map(f=>f?J(f):[])")
r("mergeRecs();\n","mergeRecs();met=null;photos=P.fotos||[];await PRN.boot(APP);\n")
r("else getDb();initAsk()})();","else getDb();initAsk();PRN.started()})();")
r("(async()=>{render();const J=","""const APP={def,get P(){return P},get pois(){return pois},get towns(){return towns},get legs(){return legs},get map(){return map},get panel(){return panel},memo,get met(){return met},set met(v){met=v},get photos(){return photos},set photos(v){photos=v},flowLen:()=>flow().length,avaPf:()=>ava(pf,190),plan,reroute,render,draw,focus,tip,untip,say,busy,poiDraw,total,imp,verRuta(c,name,style){imported={c,name,style};useimp()},leyenda,NIV,vis:()=>vis,rideFile,ME,elev,bikeOf,get motos(){return motos},get ready(){return ready},get calc(){return calc},refresca:()=>refresca(),
 setPf(o){pf={...pub(),...o,id:ME.id,own:!o.moto};pfSave();if(panel==='perfil')panel=null;render();return fuelCheck()},
 async abrePlan(p){if(panel==='vuelo')flyEnd();mark();P={...def(),...JSON.parse(JSON.stringify(p))};photos=P.fotos||[];day=0;panel=null;untip();grpSync();await reroute();focus()},
 // traza un plan guardado sin tocar el que se está editando: P y legs solo cambian mientras no hay esperas
 async planDe(p){const q={...def(),...JSON.parse(JSON.stringify(p)),levels:null},con=f=>{const o=[P,legs,SL,libre];P=q;SL=null;libre=true;try{return f()}finally{[P,legs,SL,libre]=o}},R=await con(()=>trace(q.stops));if(R.some(r=>r.err))return null;await PRN.cells(R.flatMap(r=>r.c));
  const g=con(()=>{legs=R;return[total(),gpx()]});return{km:g[0].d,h:g[0].h,c:R.flatMap(r=>r.c),gpx:await g[1]}}};
(async()=>{render();const J=""")
r("P={...def(),...JSON.parse(JSON.stringify(plans.L[i]))};day=0;","P={...def(),...JSON.parse(JSON.stringify(plans.L[i]))};photos=P.fotos||[];day=0;")
r("new(){mark();P=def();day=0;","new(){mark();P=def();photos=[];day=0;PRN.sitio();")
r("await d.doc('plans/'+P.id).set({...JSON.parse(JSON.stringify(P)),km:Math.round(t.d),saved:Date.now()});busy('');say(`«${P.name}» está guardado.`)","await d.doc('plans/'+P.id).set(await PRN.doc());PRN.portada?.cambia();busy('');say(`«${P.name}» está guardado. Lo tienes en tu perfil, en «Mis rutas».`)")
# textos
for a,b in [
 ("La previa cubre un pasillo de unos 35 km entre Santander y Barcelona.","Mueve la salida o la llegada a una carretera o pista."),
 ("En la base de datos de la previa","En el móvil y en tu servidor"),
 ("La aplicación la pedirá en el momento.",""),("Previsión de MET Norway guardada el","Previsión de MET Norway del"),
 ("En la aplicación, tu paso las dejará marcadas como confirmadas, aunque pasar no quiere decir que sea legal.","Que se pueda pasar no quiere decir que sea legal."),
 ("Previa: Cantabria a Barcelona por el Pirineo","Planificador de rutas en moto"),
 (" Abre la previa con tu cuenta de Claude para bajar el GPX.",""),
 ("Pregunta ${q+1} de ${F.length}. La ruta del mapa ya se puede tocar y mover.","Pregunta ${q+1} de ${F.length}. La ruta del mapa ya se puede tocar y mover.")]: r(a,b)
rx(r"<p class=\"mut\">En la aplicación Android,.*?</p>",'<p class="mut">El plan se guarda solo. «Sacar GPX» abre la lista de aplicaciones del móvil para elegir con cuál navegar.</p>')
r("pistas y senderos, un poco más cerca.</p>`","pistas y senderos, un poco más cerca.</p><div class=\"row\"><button data-prn=\"srv\">Tu servidor</button><button data-prn=\"zonas\">Zonas sin cobertura</button></div>`")
rx(r"<h3>Invitar al grupo</h3>.*?(?=`|\$\{)",'<h3>Invitar al grupo</h3><p>Cada uno instala PlanRutero. Después abre el plan en «Mis planes» y vota desde su móvil.</p><button data-prn="srv" style="width:100%">Tu servidor</button>')
r('Flow, inclinación y sectores para picaros con el grupo</small></button></div>`','Flow, inclinación y tramos para picaros con el grupo</small></button><button data-prn="sal" style="grid-column:1/-1">Salidas del grupo<small>Llegan solas desde TrailSync, ya analizadas</small></button><button data-prn="rutas" style="grid-column:1/-1">Rutas de moteros<small>Sacadas de foros y webs, listas para editar</small></button><button data-prn="apps" style="grid-column:1/-1">Aplicaciones del grupo<small>Instalar TrailSync, actualizar e invitar</small></button><button data-prn="srv">Tu servidor</button><button data-prn="zonas">Zonas sin cobertura</button></div>`')
# el tiempo del día de la ruta (web/cielo.js): qué día se hace, avisos por zona y su dibujo en el mapa
rx(r"async function avis\(n\)\{",(aqui/'web/cielo.js').read_text()+"async function avis(n){")
rx(r"  let W=\[\];if\(w\.wx\)\{for.*?\n  return\{out,S,W,w,sun,up,fs\}\}","  let W=[];if(w.wx){W=await ratos(d,w.d);out.push(...avisosTiempo(W,d))}\n  return{out,S,W,w,sun,up,fs}}")
r("vet:{type:'geojson',data:fc([])},","vet:{type:'geojson',data:fc([])},cielo:{type:'geojson',data:fc([])},")
r("{id:'rc',type:'line',source:'route',","{id:'cielo',type:'line',source:'cielo',layout:{'line-join':'round','line-cap':'round'},paint:{'line-color':['get','col'],'line-width':22,'line-opacity':.55}},{id:'rc',type:'line',source:'route',")
r("leyenda();map.getSource('vet').setData(fc([]));map.getSource('lev')","leyenda();cielo();map.getSource('vet').setData(fc([]));map.getSource('lev')")
r("function render(){pintaOtra();","function render(){pintaOtra();queueMicrotask(cieYa);")
r("set met(v){met=v},","set met(v){met=v;cielo()},cielo:()=>cielo(),fecha:()=>P.date||(sePide()?today():''),")
r("book(){mark();","fecha(){mark();P.date=v;draft();draw();const y=body.scrollTop;render();body.scrollTop=y},ponfecha(){P.done=false;P.q=flow().indexOf(P.mode==='dia'?CUANDO:WHEN);day=0;draft();draw();render();body.scrollTop=0},ciever(){size('low');fit(cieC)},ciemas(){PRN.masTiempo();cielo()},\n   book(){mark();")
r("antes de salir.</p>`;","antes de salir, y para el tiempo que hará.</p><div id=\"pron\"></div>`;")
r("${mix(t)}${editaIni()}","${mix(t)}<div id=\"pron\"></div>${editaIni()}")
r("'Para esa fecha todavía no hay previsión: sale unos nueve días antes.'","(w.d<today()?'Ese día ya ha pasado.':'Para esa fecha todavía no hay previsión: sale unos nueve días antes.')")
# la ruta, en segundo plano (web/planificador.js): los cálculos no tapan la pantalla y lo que se ve es siempre una ruta entera
r("busy('Trazando la ruta…');","marca('Calculando la ruta…');")
r("if(base.err){legs=[base];busy('');draw();","if(base.err){legs=[base];SL=null;lista();draw();refresca();")
r("for(const s of own)insert(s);await reroute(my)}\nconst uid","for(const s of own)insert2(s);await reroute(my)}\n/** Mete una parada de la persona; la comida y el alojamiento ocupan el sitio del que se había propuesto más cerca. */\nfunction insert2(s){if(s.type!=='lunch'&&s.type!=='night')return insert(s);const o=P.stops.filter(x=>x.type===s.type&&!x.mine).sort((a,b)=>Plan.hav([a.lon,a.lat],[s.lon,s.lat])-Plan.hav([b.lon,b.lat],[s.lon,s.lat]))[0];if(o)P.stops[P.stops.indexOf(o)]=s;else insert(s)}\nconst uid")
r("if(day>=n+1)day=n;busy('');draft();draw();render();","if(day>=n+1)day=n;draft();draw();refresca();")
r("function days(){const S=seqStops(),","function days(){const S=hecha(),")
r("async function leg(a,b,style){","let libre=false; // los planes guardados se trazan aparte: no se cortan al cambiar el que se edita\nasync function leg(a,b,style){const gen=libre?undefined:PRN.gen;")
r("style,o},ask))}const r=await memo.get(k);","style,o,gen},ask))}const pr=memo.get(k),r=await pr;if(r.canc){if(memo.get(k)===pr)memo.delete(k);if(gen===undefined||gen===PRN.gen)return leg(a,b,style)}")
r("P.stops.splice(j,0,s)}\n// Trozo","const q=hecha()[j+1],k=q?.type==='end'?P.stops.length:q?sitioDe(q):-1;k<0?insert(s):P.stops.splice(k,0,s)}\n// Trozo")
r("if(old)P.stops[old.i]=s;else insertOnRoute(s)","const oj=old?sitioDe(old.s):-1;if(oj>=0)P.stops[oj]=s;else insertOnRoute(s)")
r("o=i===0?P.start:i===S.length-1?P.end:P.stops[i-1];delete","o=i===0?P.start:i===S.length-1?P.end:P.stops[sitioDe(s)];if(!o)return draw();delete")
r('<button data-a="del" data-i="${x.i}"','<button data-a="del" data-i="${x.i}" data-s="${esc(x.s.id||\'\')}"')
r('<button data-a="del" data-i="${i-1}">','<button data-a="del" data-i="${i-1}" data-s="${esc(s.id||\'\')}">')
r("del(){untip();mark();if(P.stops[i].auto)P.skipGas=[...(P.skipGas||[]),gKey(P.stops[i])];P.stops.splice(i,1);","del(){untip();const j=b.dataset.s?P.stops.findIndex(x=>x.id===b.dataset.s):i;if(!P.stops[j])return;mark();if(P.stops[j].auto)P.skipGas=[...(P.skipGas||[]),gKey(P.stops[j])];P.stops.splice(j,1);")
r("const focus=()=>{if(panel==='vuelo')return;","const focus=()=>{if(calc||panel==='vuelo')return;")
r("  await X[a]?.()}\n","  if(calc&&['gpx','save','fly','bcalc','grp'].includes(a))await pend;\n  await X[a]?.()}\n")
r("Recarga la página.')}\n","Recarga la página.')}busy('');\n")
# dónde comer, con propuestas en la misma pregunta
rx(r"(?<=\n) \(\)=>`<h2>¿Dónde vais a comer\?</h2>.*?\n"," null,\n")
r("if(k==='style')P.dayStyle=null;","if(k==='style')P.dayStyle=null;if(k==='both'&&!P.both)P.stops=P.stops.filter(s=>s.type!=='lunch'||!s.mine);if(k==='lunch'){comN=5;P.dayLunch=null}")
r("book(){mark();","comd(){comD=+v;comN=5;const y=body.scrollTop;render();body.scrollTop=y},comm(){comN+=10;const y=body.scrollTop;render();body.scrollTop=y},come(){const m=b.dataset.m&&PRN.sitios.una(b.dataset.m);return come(m?{lon:m.p[0],lat:m.p[1],k:'r',place:m.n,name:m.mu?`${m.n} (${m.mu})`:m.n}:placeOf(pois[i],'lunch'))},\n   book(){mark();")
# --- solo por donde se puede ir (web/normas.js, motor/btools/router/Ley.java) ---
# Las normas que cuentan en los días del viaje; sin fecha, las de hoy. P.dud: aceptar también las pistas por comprobar
r("let libre=false;","""const leyes=()=>{const F=[],h=new Date().toLocaleDateString('sv');for(let i=0,n=P.mode==='dia'?1:P.days||1;i<n;i++)F.push(P.date?addD(P.date,i):addD(h,i));return NORMAS.ley(F,P.dud)},otraLey=()=>{const l=leyes();if(legs.some(x=>!x.err&&(x.ley||0)!==l))return reroute()};
let libre=false;""")
r(",sen:false,legal:false,stops:[]",",dud:false,stops:[]")
r("P.inc,P.legal,P.sen,","P.inc,leyes(),")
rx(r'<label class="chk"><input type="checkbox" id="sen".*?</label>','')
r("legal(){mark();P.legal=!P.legal;reroute()}","legal(){mark();P.dud=!P.dud;reroute()}")
r("b=f();P.legal=true;await reroute();did=true;R.push(`Recalculado más legal: sin prohibición conocida pasa del ${b} % al ${f()} %. Lo que falta está por comprobar.`)","b=f();P.dud=false;await reroute();did=true;R.push(`La ruta va solo por donde no consta ninguna prohibición (${f()} %; antes, ${b} %).`)")
rx(r"function legalCard\(t\)\{.*?</button></div>`\}","""function legalCard(t){const s=t.d||1,bad=Math.min(s,t.priv+t.k[3]),ok=Math.max(0,t.d-bad-t.k[2]+Math.min(t.bl,t.k[2])),dud=Math.max(0,t.d-ok-bad),pc=x=>Math.round(x/s*100),C=Object.keys(NORMAS.CIERRES).filter(k=>leyes()&k).map(k=>NORMAS.CIERRES[k][2]);return`<h3>¿Es legal?</h3><div class="bar" aria-hidden="true"><i style="width:${ok/s*100}%;background:#2f9e5b"></i><i style="width:${dud/s*100}%;background:#ffcc00"></i><i style="width:${bad/s*100}%;background:#e3231b"></i></div><div class="key"><span><i style="background:#2f9e5b"></i>Sin prohibición conocida ${km(ok)} km</span>${dud>=.1?`<span><i style="background:#ffcc00"></i>Por comprobar ${km(dud)} km</span>`:''}${bad>=.1?`<span><i style="background:#e3231b"></i>Restringido o cerrado ${km(bad)} km</span>`:''}</div>
<p>${P.dud?'Has aceptado pistas por comprobar: en ellas hace falta una autorización que no nos consta. Siguen fuera las prohibidas, los parques nacionales y los cierres por incendios.':'La ruta se busca solo por carreteras abiertas y pistas sin prohibición conocida. Quedan fuera senderos, caminos privados o restringidos, parques, las comunidades donde solo valen las pistas autorizadas y los cierres por incendios.'}</p>${bad>=.1?'<p><b>No he encontrado otro paso para lo que sale en rojo.</b> Mueve ese punto o no lo hagas.</p>':''}${dud>=.1&&!P.dud?'<p>Por lo que sale en amarillo no he encontrado otro paso y nos falta confirmar que se pueda. Mueve ese punto o compruébalo antes de salir.</p>':''}${C.length?`<p>En ${P.date?'esas fechas':'esta época'} las pistas de ${C.join(', de ')} están cerradas a las motos por riesgo de incendio.</p>`:''}
<p class="mut">Sale de OpenStreetMap y de las normas autonómicas que hemos reunido. No sabemos de todos los montes públicos, vías pecuarias y espacios protegidos, ni de cortes del día, y ninguna pista la ha confirmado todavía un motero. Mandan siempre la señal, la barrera y el agente.</p><div class="row"><button data-a="legal" aria-pressed="${!!P.dud}">${P.dud?'Volver a solo lo permitido':'Aceptar también pistas por comprobar'}</button></div>`}""")
r("Mueve el punto a una carretera o pista, o revisa «solo legal» y los cortes marcados.')}","Por ahí no hay paso permitido para motos. Mueve el punto a una carretera o revisa los cortes marcados.');else aviLejos()}\nfunction aviLejos(){const S=hecha(),L=S.slice(1).filter((q,i)=>legs[i]&&['poi','lunch','night','end'].includes(q.type)&&Plan.hav([q.lon,q.lat],legs[i].c.at(-1))>.6);if(L.length)say(`${L.slice(0,2).map(q=>q.name||'Un punto').join(' y ')}: no nos consta un acceso permitido para motos hasta allí. La ruta te deja en el camino abierto más cercano.`)}")
r("sinImp();return reroute().then(focus)}","sinImp();return reroute().then(async()=>{const S=hecha(),F=new Set(S.slice(1).filter((q,i)=>q.type==='via'&&legs[i]&&!legs[i].err&&Plan.hav([q.lon,q.lat],legs[i].c.at(-1))>.4).map(q=>q.id));if(F.size){P.stops=P.stops.filter(q=>!F.has(q.id));await reroute();say(`He quitado ${F.size===1?'un punto':F.size+' puntos'} del recorrido original: por ahí no nos consta paso permitido para motos. La ruta va por el camino abierto más parecido.`)}}).then(focus)}")
r("fecha(){mark();P.date=v;draft();draw();","fecha(){mark();P.date=v;draft();otraLey();draw();")
r("if(t.dataset.in==='kms')plan().then(focus);","if(t.dataset.in==='kms')plan().then(focus);if(t.dataset.in==='date')otraLey();")

# la línea de salida a llegada de un viaje solo sirve para repartir las etapas, que se trazan después: con una pasada basta
r("async function leg(a,b,style){","async function leg(a,b,style,repa){");r("const o=opt(),k=","const o={...opt(),...(repa?{repa:1}:{})},k=");r("const base=await leg(P.start,P.end,P.style);","const base=await leg(P.start,P.end,P.style,1);")
(out/'app.js').write_text(s)
# motor de la previa: niveles de dificultad de cada pista (datos/niveles.bin, un byte por tramo del grafo) y las opciones nuevas
app=s;s=(out/'router.js').read_text();sys.path.insert(0,str(aqui/'motor'));import perfiles
r("  directa:[.55","".join("  %s:[%s,1e9],\n"%(n,','.join(map(str,perfiles.P[n][:9]))) for n in('divertida','facil','dificil'))+"  directa:[.55")
r("let OPT={},BL=new Set();","let OPT={},BL=new Set(),NF=null;const NFS=%s;\nconst nivel=e=>{const c=G.cs[e]&15,s=G.cs[e]>>4,n=G.nv?G.nv[e]:0;if(c===0)return 0;if(c===9)return 5;if(n&&n<6)return n;if(c<8)return s>1?2:1;return s===1?1:s===2?2:s?3:6};"%json.dumps({k:list(v) for k,v in perfiles.N.items()}))
r("const c=G.cs[e]&15,s=G.cs[e]>>4,f=G.fl[e];if(f&4)return 1e9;","const c=G.cs[e]&15,s=G.cs[e]>>4,f=G.fl[e];if(f&4||c===0&&OPT.sinauto)return 1e9;if(OPT.ley&&c>7&&(!G.ny0||f&32&&OPT.ley&6||NORMAS.cierra(s===1?1:f&16?2:3,G.ny0[e],OPT.ley)))return 1e9;")
r("if(p===PROF.mixta&&s===4)m*=1.35;if(c===8){","if(c===8){const n=nivel(e);m*=(NF||[1,1,1.6,1])[n===4?2:n===6?3:n<3?0:1];")
r("if(f&8){if(OPT.legal)return 1e9;","if(f&8){if(OPT.legal||OPT.vet)return 1e9;")
r("const p=PROF[style]||PROF.mixta,","NF=NFS[style];const p=PROF[style]||PROF.mixta,")
r("const c=[],km=new Array(10).fill(0),runs=[];","const c=[],km=new Array(10).fill(0),runs=[],niv=[],nk=new Array(7).fill(0);")
r("else runs.push([kind,s0,c.length-1]);","else runs.push([kind,s0,c.length-1]);const nn=nivel(e),V=niv[niv.length-1];nk[nn]+=l/1000;if(V&&V[0]===nn)V[2]=c.length-1;else niv.push([nn,s0,c.length-1]);")
r("return{c,km,h:h1,d:D,runs,priv,bl,bd}}","return{c,km,h:h1,d:D,runs,priv,bl,bd,niv,nk}}")
r("if(m.buf){parse(m.buf);","if(m.buf){parse(m.buf);if(m.nv&&m.nv.byteLength===G.E){const nv=new Uint8Array(m.nv);G.nv=nv.map(v=>v&7);for(let e=0;e<G.E;e++)G.fl[e]=G.fl[e]&~48|nv[e]&48|(nv[e]&64?4:0)}if(m.nm){const en=NORMAS.abre(new Uint8Array(m.nm));G.ny0=new Uint8Array(G.E);for(let e=0;e<G.E;e++)if((G.cs[e]&15)>7){let n=0;for(let q=G.off[e];q<G.off[e+1];q++)n|=en(G.xy[2*q]/1e5,G.xy[2*q+1]/1e5);G.ny0[e]=n}}") # y lo que dice la base de cada una: 16 sin prohibición, 32 por comprobar, 64 prohibida
(out/'router.js').write_text((aqui/'web/normas.js').read_text()+s);s=app;shutil.copy(aqui/'motor/perfiles/normas.bin',out)
(out/'niveles.bin').write_bytes((aqui/'datos/niveles.bin.gz').read_bytes());(out/'lugares.bin').write_bytes((aqui/'datos/lugares.json.gz').read_bytes());shutil.copytree(aqui/'datos/pistas',out/'pistas')
h=(out/'index.html').read_text()
h=re.sub(r'<link rel="stylesheet" href="https://fonts[^>]*>','<link rel="stylesheet" href="fuente/overpass.css">',h);h=re.sub(r'<meta name="claude:search"[^>]*>\n','',h)
for a,b in [('<link rel="stylesheet" href="app.css">','<link rel="stylesheet" href="app.css"><link rel="stylesheet" href="movil.css">'),('<script src="plan.js">','<script src="movil.js"></script><script src="normas.js"></script><script src="pistas.js"></script><script src="portada.js"></script><script src="grupo.js"></script><script src="tramos.js"></script><script src="cerca.js"></script><script src="sitios.js"></script><script src="incidencias.js"></script><script src="plan.js">'),('width=device-width,initial-scale=1"','width=device-width,initial-scale=1,viewport-fit=cover"'),('Previa: Cantabria a Barcelona por el Pirineo','Planificador de rutas en moto')]:
    if a not in h: sys.exit('index.html ha cambiado: '+a)
    h=h.replace(a,b)
(out/'index.html').write_text(h)
# rutas de moteros: solo las trazadas por nosotros; las 219 de MotoRuta son de sus autores y no se incluyen
d=json.load(open(rut/'indice.json'));L=d if isinstance(d,list) else d['rutas'];nu=aqui/'datos/rutas-nuestras';L=L+[{**x,'gpx':str(nu/x['gpx'])} for x in json.load(open(nu/'indice.json'))] # las nuestras van en el repositorio
I=[];(out/'rutas').mkdir()
REG={'cataluna':'Cataluña','aragon':'Aragón','andalucia':'Andalucía','castilla-y-leon':'Castilla y León','pais-vasco':'País Vasco','castilla-la-mancha':'Castilla-La Mancha','la-rioja':'La Rioja','murcia':'Murcia','valencia':'Comunidad Valenciana','comunidad-valenciana':'Comunidad Valenciana','navarra':'Navarra'}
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
_n=gzip.decompress((aqui/'motor/perfiles/normas.bin').read_bytes());_an,_al,_x0,_y0,_p=struct.unpack_from('<HHiii',_n);_F=[];_i=16
for _ in range(_al): _F.append(_i);_i+=2+3*struct.unpack_from('<H',_n,_i)[0]
def norma(lon,lat): # lo mismo que NORMAS.abre
    x,y=int((lon*1e6-_x0)//_p),int((lat*1e6-_y0)//_p)
    if not(0<=x<_an and 0<=y<_al): return 4
    v=4
    for k in range(struct.unpack_from('<H',_n,_F[y])[0]):
        a,w=struct.unpack_from('<HB',_n,_F[y]+2+3*k)
        if a>x: break
        v=w
    return v
TR={};NV=json.load(open(aqui/'datos/rutas-niveles.json')) # [nivel, puntos seguidos] de cada GPX, sacado con herramientas/Niveles.java
for x in L:
    if x['origen']!='trazado_desde_itinerario' and not x.get('atribucion'): continue # de otros, solo las que se pueden repartir citando la fuente
    g=(rut/((x['version_legal'] or {}).get('gpx') or x['gpx'])).read_bytes();g=gzip.decompress(g) if g[:2]==b'\x1f\x8b' else g;(out/'rutas'/(x['id']+'.bin')).write_bytes(gzip.compress(g,9))
    c=[(float(re.search(rb'lon="([^"]+)"',m)[1]),float(re.search(rb'lat="([^"]+)"',m)[1])) for m in re.findall(rb'<trkpt\b[^>]*>',g)];n=NV.get(x['id'],[]);T1=[];i=0
    if sum(q[1] for q in n)!=len(c): sys.exit('Faltan los niveles de '+x['id']+' en datos/rutas-niveles.json')
    for v,q in n: # los trozos de menos de 200 m se juntan con el anterior
        j=min(len(c)-1,i+q);d=sum(math.hypot((c[k+1][0]-c[k][0])*.76,c[k+1][1]-c[k][1]) for k in range(i,j))*111.2;i0=i;i=j
        if T1 and (T1[-1][0]==v or d<.2): T1[-1][2]=j
        elif j>i0: T1.append([v,i0,j])
    TR[x['id']]=[[v,fino(c[a:b+1])] for v,a,b in T1];assert TR[x['id']],x['id']
    # cierres por incendios que tocan sus pistas: las normas de web/normas.js donde pasa de medio kilómetro
    cl=0
    if x['tipo']=='trail':
        for b in 8,16,32:
            if sum(math.hypot((c[k+1][0]-c[k][0])*.76,c[k+1][1]-c[k][1])*111.2 for v,a,z in T1 if v>1 for k in range(a,z) if norma(*c[k])&b)>.5: cl|=b
    # minutos de moto, punto más alto, tanto por ciento donde no consta que se pueda ir en moto y si tiene vista en relieve (datos/vistas, hechas con herramientas/vistas.js)
    al=re.findall(rb'<ele>([-\d.]+)',g) or re.findall(rb'<ele>([-\d.]+)',(rut/x['gpx']).read_bytes());v=aqui/'datos/vistas'/(x['id']+'.webp')
    if v.exists(): (out/'rutas/vistas').mkdir(exist_ok=True);shutil.copy(v,out/'rutas/vistas')
    I.append(dict(m=x['minutos_en_marcha'],top=round(max(map(float,al)),-1) if al else 0,**({'cl':cl} if cl else {}),du=round(x['legalidad']['dudoso']+x['legalidad']['prohibido']),v=int(v.exists()),pr=int(x['propuesta_propia']),id=x['id'],n=x['nombre'],t=T.get(x['tipo'],x['tipo']),km=round((x['version_legal'] or x)['km']),r=', '.join(REG.get(q,q.replace('-',' ').title()) for q in x['regiones']),u=x['fuente'],**({'at':x['atribucion']} if x.get('atribucion') else {})))
(out/'rutas/trazos.json').write_text(json.dumps(TR,separators=(',',':')))
(out/'rutas/indice.json').write_text(json.dumps(sorted(I,key=lambda i:i['n']),ensure_ascii=False));print(len(I),'rutas')
if re.search(r'previa(?!m)',s): print('aviso: queda «previa» en',[s[m.start()-60:m.end()+40] for m in re.finditer(r'previa(?!m)',s)])
