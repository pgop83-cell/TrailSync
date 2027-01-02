// PlanRutero en Android: une la aplicación web con el móvil. Se carga antes que app.js, y adaptar.py engancha las llamadas PRN.*
{
const N=window.PRNative,cbs=new Map();let cn=0;
window.__prcb=(id,err,v)=>{const c=cbs.get(id);if(!c)return;cbs.delete(id);err?c[1](Error(err)):c[0](v)};
const nat=(m,...a)=>new Promise((ok,ko)=>{const id='c'+(++cn);cbs.set(id,[ok,ko]);N[m](id,...a.map(String))});
const U=p=>new URL(p,document.baseURI).href,esc=s=>String(s??'').replace(/[&<>"']/g,c=>'&#'+c.charCodeAt(0)+';'),$=s=>document.querySelector(s);
const norm=s=>String(s).toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'').trim();
const gun=async b=>{const u=new Uint8Array(b);return u[0]===31&&u[1]===139?new Response(new Blob([u]).stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer():b};
let A; // lo que app.js deja a la vista
const X={};
window.PRN=X;

// ---------- zonas de caminos (BRouter, cuadros de 5 grados) ----------
const ZN={W10_N40:'Galicia, norte de Portugal y oeste de Castilla y León',W5_N40:'Norte y centro de España',E0_N40:'Cataluña, Aragón oriental y sur de Francia',W10_N35:'Sur de Portugal, Extremadura y oeste de Andalucía',W5_N35:'Andalucía, Murcia, La Mancha y Valencia',E0_N35:'Alicante, Ibiza y Mallorca sur',W20_N25:'Canarias occidentales y Gran Canaria',W15_N25:'Fuerteventura y Lanzarote'};
const zone=(lon,lat)=>{const a=Math.floor(lon/5)*5,b=Math.floor(lat/5)*5;return(a<0?'W'+-a:'E'+a)+'_'+(b<0?'S'+-b:'N'+b)};
let have=new Set();const zones=async()=>{have=new Set(JSON.parse(await nat('zones')));return have};
// el pasillo Santander-Barcelona viene dentro de la aplicación, con la legalidad de cada pista
const PAS=[[43.46,-3.80],[43.08,-3.55],[42.93,-3.49],[42.97,-3.02],[42.955,-2.82],[42.86,-2.40],[42.895,-2.17],[42.98,-1.75],[42.95,-1.35],[42.905,-1.09],[42.85,-.85],[42.62,-.55],[42.52,-.2],[42.45,.14],[42.43,.45],[42.42,.74],[42.43,1.13],[42.33,1.46],[42.10,1.85],[41.75,1.95],[41.41,2.15]].map(([y,x])=>[x*.736,y]);
const inPas=([lon,lat])=>{const x=lon*.736;for(let i=1;i<PAS.length;i++){const[a,b]=PAS[i-1],[c,d]=PAS[i],l=(c-a)**2+(d-b)**2,t=Math.max(0,Math.min(1,((x-a)*(c-a)+(lat-b)*(d-b))/l));if(Math.hypot(x-a-t*(c-a),lat-b-t*(d-b))<.15)return true}return false};
const zonesOf=(a,b)=>{const s=new Set();for(let i=0;i<=20;i++)s.add(zone(a[0]+(b[0]-a[0])*i/20,a[1]+(b[1]-a[1])*i/20));return[...s]};
let miss=new Set(),mt=0;
function need(L){L.forEach(z=>miss.add(z));clearTimeout(mt);mt=setTimeout(()=>zonasTip('Para trazar por aquí hacen falta los caminos de esta zona. Se descargan una vez y luego funcionan sin cobertura.'),350)}
// El motor no entra en lo restringido ni donde lo cierra el mapa de normas (Ley.java). La base sabe más de cada pista: se mira después por cuáles va y, si pisa una que no toca, se buscan otros caminos y vale el que menos pise
// Cada petición lleva el turno (gen) en que se pidió. Al cambiar algo de la ruta empieza otro turno: lo que esperaba en la cola no llega a calcularse y lo que calcula el móvil se corta.
X.gen=0;const CANC='cancelada',viva=m=>m.gen===undefined||m.gen===X.gen;
X.para=()=>{X.gen++;for(const c of[CM,CS,CW])c.limpia();try{N.routeStop()}catch{}};
const cola=max=>{let n=0,Q=[];const da=()=>{while(n<max&&Q.length){const t=Q.shift();if(!viva(t.m)){t.ko(Error(CANC));continue}n++;t.f().then(t.ok,t.ko).finally(()=>{n--;da()})}};
  return{pon:(m,f)=>new Promise((ok,ko)=>{Q.push({m,f,ok,ko});da()}),limpia(){Q=Q.filter(t=>viva(t.m)||(t.ko(Error(CANC)),false))}}};
const CM=cola(2),CS=cola(6),CW=cola(2);
X.leg=(m,ask)=>legX(m,ask).catch(e=>{if(e.message===CANC)return{err:CANC,canc:1};throw e});
const legX=async(m,ask)=>{
  const ley=m.o.ley||0,pisa=q=>q.priv+(ley&6?q.bd:0),mira=q=>X.pis.leg(q,ley).catch(e=>{console.error(e);return[]});
  if(inPas(m.a)&&inPas(m.b)){let av=m.o.av||[];for(let i=0;i<5;i++){const q=i?{...m,o:{...m.o,av}}:m,r=await CW.pon(q,()=>ask(q));if(r.err)break;r.ley=ley;const mal=await mira(r);if(!mal.length)return r;av=[...av,...mal]}}
  let r=await legNat(m),o=r,av=m.o.av||[];if(r.err)return r;const max=m.o.repa?0:Math.hypot((m.a[0]-m.b[0])*.76,m.a[1]-m.b[1])>1.3?2:6;
  for(let i=0,mal=await mira(r);mal.length&&i<max;i++){av=[...av,...mal].slice(0,290);o=await legNat({...m,o:{...m.o,av}});if(o.err)break;mal=await mira(o);if(pisa(o)<pisa(r))r=o}
  return r};
// El servidor del grupo lleva el mismo motor y los mismos perfiles. Se le pide a él si es más rápido que este móvil: los primeros tramos de cada semana los hacen los dos, se usa el que llegue antes y se comparan.
// Si no contesta, las hace el móvil y no se vuelve a probar en cinco minutos. La posición no sale a ningún otro sitio.
let MO={s:[],m:[],t:0},srvNo=0,juntos=0;try{MO=JSON.parse(localStorage.getItem('planrutero-motor'))||MO}catch{}
const med=L=>{L=L.slice(2).sort((a,b)=>a-b);return L[L.length>>1]},pide=m=>({perfil:m.style,sen:!!m.o.sen,legal:!!m.o.legal,vet:!!m.o.vet,sinauto:!!m.o.sinauto,ley:m.o.ley||0,p:[...m.a,...m.b],av:(m.o.av||[]).flat()});
const mide=(k,ms)=>{MO[k].push(Math.round(ms));if(MO.s.length>=10&&MO.m.length>=10)MO.t=Date.now();try{localStorage.setItem('planrutero-motor',JSON.stringify(MO))}catch{}};
X.motor=()=>!srv.url?'':MO.t?`Las rutas las calcula ${med(MO.s)<med(MO.m)?'tu servidor':'este móvil'}, que es más rápido: ${(med(MO.s)/1e3).toFixed(1).replace('.',',')} s el servidor y ${(med(MO.m)/1e3).toFixed(1).replace('.',',')} s el móvil por tramo.`:'Las rutas las calcula tu servidor si contesta antes que este móvil. Se sabrá tras las primeras.';
const legSrv=async m=>{const r=await CS.pon(m,()=>http('POST','/api/ruta',JSON.stringify(pide(m))));if(!r||!r.c&&/\.rd5 not found|^motor$|^normas$|memory|timeout|watchdog/i.test(r.err||'motor'))throw Error(r?.err||'motor');
  if(r.c&&(r.ley||0)!==(m.o.ley||0))throw Object.assign(Error('servidor sin normas'),{s:404});return r};
const legMov=async m=>{const f=zonesOf(m.a,m.b).filter(z=>!have.has(z));if(f.length){need(f);return{err:'falta zona'}}
  let r;for(;;){const g=X.gen;try{r=JSON.parse(await CM.pon(m,()=>nat('route',JSON.stringify(pide(m)))))}catch(e){if(e.message===CANC)throw e;r={err:e.message}}if(!r.err||g===X.gen)break;if(!viva(m))throw Error(CANC)} // se ha cortado para dejar paso a otra: si esta sigue haciendo falta, se repite
  const q=/datafile (\w+)\.rd5 not found/.exec(r.err||'');if(q)need([q[1]]);return r};
const legNat=async m=>{if(!srv.url||Date.now()<srvNo)return legMov(m);if(MO.t&&Date.now()-MO.t>6048e5)MO={s:[],m:[],t:0};
  const puede=!zonesOf(m.a,m.b).some(z=>!have.has(z)),cron=async(k,f)=>{const t=performance.now(),r=await f(m);if(r.c&&r.d>5&&!MO.t)mide(k,performance.now()-t);return r},no=e=>{if(e.message===CANC)throw e;srvNo=Date.now()+(e.s===404||e.s===401?36e5:3e5);console.warn('rutas del servidor',e.message)};
  if(puede&&MO.t&&med(MO.s)>=med(MO.m))return legMov(m);
  const s=cron('s',legSrv);if(!puede)return s.catch(e=>{no(e);return legMov(m)});
  // ya se sabe que gana el servidor: el móvil solo empieza si tarda mucho o falla. Vale lo primero que llegue
  let mv,t;const movil=()=>mv??=cron('m',legMov),sr=s.catch(e=>{no(e);return movil()}),mo=new Promise(k=>{t=setTimeout(k,!MO.t&&juntos++<12?0:Math.max(5e3,(med(MO.m)||0)*3))}).then(movil).then(r=>r.c?r:sr);
  return Promise.race([sr,mo]).finally(()=>clearTimeout(t))};
X.match=async(c,ask)=>{if(c.every((p,i)=>i%20||inPas(p)))return ask({match:c});const z=[...new Set(c.filter((_,i)=>i%10===0).map(p=>zone(...p)))].filter(z=>!have.has(z));if(z.length){need(z);return{road:0,base:0,dud:0,nueva:0,send:0,fuera:0}}
  try{const m=JSON.parse(await nat('match',JSON.stringify(c.flat())));return await X.pis.match(c,m).catch(()=>m)}catch{return{road:0,base:0,dud:0,nueva:0,send:0,fuera:0}}};
const redo=async()=>{A.memo.clear();await(A.P.stops.length||A.P.done?A.reroute():A.plan());A.focus()};
let dl={},auto=false;
window.__przona=(z,done,tot,st)=>{dl[z]={done,tot,st};const e=$('#z-'+z);if(e)e.textContent=st==='ok'?'Descargada':st==='err'?'Ha fallado, vuelve a intentarlo':`${Math.round(done/1e6)} de ${Math.round(tot/1e6)} MB`;
  if(st==='ok'||st==='err'){delete dl[z];zones().then(()=>{miss.delete(z);if(st==='ok'&&auto&&!miss.size){auto=false;A.untip();redo()}else if(e)zonasTip(null,true)})}};
let carp='';window.__prcarpeta=async()=>{await zones().catch(()=>{});if($('#carp')&&!$('#tip').hidden)zonasTip(null,true)};
async function zonasTip(t,again){await zones();carp=await nat('folder').catch(()=>'');if(!again)zonasTip.t=t;t=zonasTip.t;const only=t&&miss.size?[...miss]:Object.keys(ZN).concat([...have].filter(z=>!ZN[z]));if(t&&!miss.size)return;
  A.tip(`<b>${t?'Descargar caminos':'Zonas descargadas'}</b><p>${esc(t||'Con la zona descargada, las rutas se calculan en el móvil sin cobertura.')}</p>${only.map(z=>`<div class="place"><div><b>${esc(ZN[z]||'Zona '+z)}</b><small id="z-${z}">${have.has(z)?'Descargada':dl[z]?'Descargando…':'Sin descargar'}</small></div>${have.has(z)?`<button data-prn="zdel" data-z="${z}">Quitar</button>`:dl[z]?'':`<button data-prn="zget" data-z="${z}">Descargar</button>`}</div>`).join('')}${t&&only.length?`<button class="go" data-prn="zall" style="width:100%;margin-bottom:8px">Descargar y trazar la ruta</button>`:''}<div id="carp">${carp==='comun'?'<p class="mut">Se guardan en la carpeta MapasMoto/rd5 del móvil. No se borran al actualizar ni al desinstalar.</p>':carp==='privada'?'<p>Para que los mapas no se borren al desinstalar y otras aplicaciones puedan usarlos, da a PlanRutero acceso a los archivos.</p><button data-prn="carpeta" style="width:100%;margin-bottom:8px">Usar la carpeta común MapasMoto</button>':carp==='mal'?'<p>Pasando los mapas a la carpeta común. Si este aviso sigue aquí en un par de minutos, puede que falte espacio en el móvil.</p>':''}</div><p class="mut">Cada zona ocupa entre 20 y 130 MB. Mejor con wifi.</p><button data-a="tipx">Cerrar</button>`);
  for(const z of only)if(!have.has(z)&&!dl[z])nat('zoneSize',z).then(b=>{const e=$('#z-'+z);if(e&&+b)e.textContent=Math.round(b/1e6)+' MB'}).catch(()=>{})}

// ---------- sitios y pueblos de toda España y Portugal ----------
const cells=new Map();let idx=null;
const cellsNear=(c,m)=>{const s=new Set();let l=null;for(const p of c){if(l&&Math.hypot(p[0]-l[0],p[1]-l[1])<.04)continue;l=p;for(const a of[-m*1.35,0,m*1.35])for(const b of[-m,0,m])s.add(Math.floor((p[0]+a)*2)+'_'+Math.floor((p[1]+b)*2))}return[...s]};
X.cells=async(c,m=.14)=>{idx??=fetch(U('pois/indice.json')).then(r=>r.json()).then(a=>new Set(a));const I=await idx,L=cellsNear(c,m).filter(k=>I.has(k)),nw=L.filter(k=>!cells.has(k));
  for(const k of nw)cells.set(k,(async()=>{const D=JSON.parse(new TextDecoder().decode(await gun(await(await fetch(U(`pois/${k}.bin`))).arrayBuffer()))),R=A.pois.filter(p=>p[8]);
    for(const p of D){const r=R.find(q=>q[0]===p[0]&&Math.abs(q[1]-p[1])<.008&&Math.abs(q[2]-p[2])<.006&&norm(q[3])===norm(p[3]));if(!r)A.pois.push(p)}})().catch(()=>cells.delete(k)));
  await Promise.all(L.map(k=>cells.get(k)));if(nw.length&&A.map?.getSource('poi'))A.poiDraw()};
X.nearTowns=(T,c)=>{const g=new Set();for(const p of c){const a=Math.floor(p[0]*8),b=Math.floor(p[1]*8);for(let i=-1;i<=1;i++)for(let j=-1;j<=1;j++)g.add((a+i)+'_'+(b+j))}return T.filter(t=>g.has(Math.floor(t[1]*8)+'_'+Math.floor(t[2]*8)))};
let tn=null;const names=()=>tn??=A.towns.map(t=>norm(t[0]));
X.search=q=>{q=norm(q);if(q.length<2)return[];const n=names(),a=[],b=[];for(let i=0;i<n.length&&a.length<40;i++)if(n[i].startsWith(q))a.push(A.towns[i]);else if(b.length<20&&n[i].includes(' '+q))b.push(A.towns[i]);return[...a,...b].slice(0,12)};
X.town=v=>{const q=norm(v),i=names().indexOf(q);return i>=0?A.towns[i]:X.search(v)[0]};
document.addEventListener('input',e=>{if(e.target.dataset?.town){const l=$('#tl');if(l){const o=X.lug.busca(e.target.value,A.P.start).slice(0,8);X.lug.sug.clear();for(const p of o)X.lug.sug.set(`${p[3]} (${X.lug.tipo[p[0]]}${p[4]?', '+p[4]+' m':''})`,p);l.innerHTML=[...X.search(e.target.value).map(t=>t[0]),...X.lug.sug.keys()].map(t=>`<option value="${esc(t)}">`).join('')}}});
X.norm=norm;
/** Calles y direcciones: se pregunta a OpenStreetMap solo cuando la persona busca algo que no está en el móvil. */
X.direccion=async q=>(await(await fetch('https://nominatim.openstreetmap.org/search?format=jsonv2&limit=6&accept-language=es&viewbox=-18.4,43.95,4.5,27.4&bounded=1&q='+encodeURIComponent(q))).json()).map(r=>({lon:+(+r.lon).toFixed(5),lat:+(+r.lat).toFixed(5),name:(r.name||r.display_name.split(',')[0]).slice(0,80),txt:r.display_name.split(', ').slice(1,5).join(', ')}));

// ---------- picos, miradores, puertos, embalses, cascadas y ermitas ----------
// lugares.bin: [tipo,lon,lat,nombre,altura,zoom,id de OpenStreetMap], de más a menos conocido. PRN.lug.carga() sirve también para retos y medallas.
/** «Visitar»: la ficha del sitio en Google Maps. Con el pueblo, porque hay muchos sitios que se llaman igual; sin un nombre que lo distinga, el punto exacto. */
X.google=(n,t,lon,lat)=>'https://www.google.com/maps/search/?api=1&query='+encodeURIComponent(!n||/^(mirador|miradoiro|collado|puerto|fuente|ermita|cascada|embalse|camping|hotel|bar|restaurante)$/i.test(n.trim())?lat+','+lon:t?n+', '+t:n);
const enlace=(u,t,s='')=>`<a class="btn vis" href="${esc(u)}" target="_blank" rel="noopener"><span>${t}${s?`<small>${s}</small>`:''}</span></a>`;
/** Los enlaces de la ficha de un sitio. Si sabemos la página de Booking de un alojamiento, «Visitar» va a ella; si no, se busca allí por su nombre, que puede no estar. */
X.visitar=({n,t,lon,lat,web,cama,pers})=>{const g=X.google(n,t,lon,lat);if(!cama)return enlace(g,'Visitar','En Google Maps');
  let u=null;try{u=new URL(web)}catch{}if(u&&/(^|\.)booking\.com$/.test(u.hostname)&&u.pathname.length>1){u.protocol='https:';return enlace(u.href,'Visitar','En Booking')+enlace(g,'Ver en Google','Fotos y opiniones')}
  return enlace(g,'Visitar','En Google Maps')+enlace('https://www.booking.com/searchresults.es.html?'+new URLSearchParams({ss:t?n+', '+t:n,group_adults:pers||2}),'Buscar en Booking','Puede que no esté')};
const LU=X.lug={L:[],sug:new Map(),tipo:{m:'pico',v:'mirador',p:'puerto o collado',l:'embalse',w:'cascada',x:'ermita'},i:p=>LU.L.indexOf(p)};let lup=null,lun=null;
LU.carga=()=>lup??=(async()=>{LU.L=JSON.parse(new TextDecoder().decode(await gun(await(await fetch(U('lugares.bin'))).arrayBuffer()))).L;return LU.L})().catch(e=>{lup=null;console.error(e);return[]});
// en el mapa solo entran los de la zona que se ve y los que tocan a ese zoom: los 88.000 a la vez gastaban unos 500 MB
let luv=null,luz=null;LU.pinta=async v=>{luv=v;luz=null;await LU.carga();LU.zona()};
LU.zona=()=>{const s=luv&&A.map.getSource('lug');if(!s||!LU.L.length)return;const b=A.map.getBounds(),z=A.map.getZoom(),w=b.getWest(),e=b.getEast(),u=b.getSouth(),n=b.getNorth();
  if(luz&&w>=luz[0]&&e<=luz[1]&&u>=luz[2]&&n<=luz[3]&&z<=luz[4]&&z>luz[4]-3)return;const dx=(e-w)/2,dy=(n-u)/2,[a,c,d,f,m]=luz=[w-dx,e+dx,u-dy,n+dy,Math.floor(z)+1];
  const F=[];LU.L.forEach((p,i)=>{if(p[5]<=m&&p[1]>=a&&p[1]<=c&&p[2]>=d&&p[2]<=f&&luv[p[0]])F.push({type:'Feature',properties:{k:p[0],i,z:p[5],o:i,t:p[3]==='Mirador'?'':p[3]+(p[4]&&'mp'.includes(p[0])?'|'+p[4].toLocaleString('es')+' m':'')},geometry:{type:'Point',coordinates:[p[1],p[2]]}})});
  s.setData({type:'FeatureCollection',features:F})};
/** El sitio que hay donde se ha tocado. */
LU.en=(map,b)=>{const f=map.getLayer('lug')&&map.queryRenderedFeatures(b,{layers:['lug','lug-t']});return f?.length?LU.L[Math.min(...f.map(x=>x.properties.i))]:null};
LU.busca=(q,o)=>{q=norm(q);if(q.length<3)return[];lun??=LU.L.length?LU.L.map(p=>norm(p[3])):null;if(!lun)return[];const R=[];for(let i=0;i<lun.length;i++){const n=lun[i];if(!n.includes(q))continue;const p=LU.L[i];R.push([(n===q?0:n.startsWith(q)||n.includes(' '+q)?40:400)+p[5]*12+Math.hypot((p[1]-o.lon)*.76,p[2]-o.lat)*55,p])}return R.sort((a,b)=>a[0]-b[0]).slice(0,12).map(r=>r[1])};
/** Los nombres se dibujan como imágenes: así salen sin cobertura y sin bajar tipos de letra. */
X.rotulos=map=>{const hechos=new Set();map.on('styleimagemissing',({id})=>{if(!id.startsWith('T|')||map.hasImage(id))return;const T=id.slice(2).split('|'),g=document.createElement('canvas').getContext('2d'),F=['700 24px Overpass,sans-serif','600 21px Overpass,sans-serif'];let L=[T[0]];if(T[0].length>18){const w=T[0].split(' ');let a='';while(w.length&&(a+w[0]).length<Math.max(12,T[0].length/2))a+=(a?' ':'')+w.shift();if(w.length&&a)L=[a,w.join(' ')]}const N=L.length;if(T[1])L.push(T[1]);
    g.font=F[0];const W=Math.ceil(Math.max(...L.map(t=>g.measureText(t).width)))+12,Hh=26*L.length+8;g.canvas.width=W;g.canvas.height=Hh;g.textAlign='center';g.textBaseline='middle';g.lineJoin='round';L.forEach((t,i)=>{g.font=F[i<N?0:1];g.lineWidth=6;g.strokeStyle='#04121fe0';g.strokeText(t,W/2,18+26*i);g.fillStyle=i<N?'#fff':'#ffe9a8';g.fillText(t,W/2,18+26*i)});
    map.addImage(id,g.getImageData(0,0,W,Hh),{pixelRatio:2});hechos.add(id)});
  // con muchos nombres vistos se tiran los más antiguos; si hacen falta otra vez, se vuelven a dibujar
  map.on('moveend',()=>{if(hechos.size<900)return;for(const id of[...hechos].slice(0,hechos.size-500)){hechos.delete(id);if(map.hasImage(id))map.removeImage(id)}});
  map.on('moveend',()=>LU.zona());
  const lejos=()=>document.body.classList.toggle('lejos',map.getZoom()<11);map.on('zoom',lejos);lejos()};
// nombres de pueblos sobre el satélite: solo los que caben en pantalla
X.labels=(map,towns)=>{let mk=[];const go=()=>{const b=map.getBounds(),z=map.getZoom(),min=z>11?0:z>9.5?8:z>8?40:z>6.4?250:900,W=map.getContainer(),box=[],keep=new Map(),old=new Map(mk.map(m=>[m.n,m]));
    for(const t of towns){if(t[3]<min||box.length>26)continue;if(t[1]<b.getWest()||t[1]>b.getEast()||t[2]<b.getSouth()||t[2]>b.getNorth())continue;const p=map.project([t[1],t[2]]),w=t[0].length*8+12;if(box.some(q=>Math.abs(q.x-p.x)<(q.w+w)/2&&Math.abs(q.y-p.y)<24))continue;box.push({x:p.x,y:p.y,w});
      let m=old.get(t[0]);if(!m){const e=document.createElement('div');e.className='town';e.textContent=t[0].replace(/ \([^)]*\)$/,'');m=new maplibregl.Marker({element:e,anchor:'top'}).setLngLat([t[1],t[2]]).addTo(map);m.n=t[0]}keep.set(t[0],m)}
    for(const m of mk)if(!keep.has(m.n))m.remove();mk=[...keep.values()];if(z>=9.4)X.cells([[b.getWest(),b.getSouth()],[b.getWest(),b.getNorth()],[b.getEast(),b.getSouth()],[b.getEast(),b.getNorth()],map.getCenter().toArray()],.01)};map.on('moveend',go);go();X.ofm(map)};

// ---------- mapa en directo ----------
let es=null;const spain=(x,y)=>{const i=x-es.x,j=y-es.y,k=j*es.w+i;return i>=0&&i<es.w&&j>=0&&k<es.b.length*8&&!!(es.b[k>>3]&(128>>(k&7)))};
// dentro de España, ortofoto del PNOA (IGN); fuera y de lejos, Esri
async function foto(z,x,y,sig){es??=await fetch(U('es.json')).then(r=>r.json()).then(j=>({...j,b:Uint8Array.from(atob(j.b),c=>c.charCodeAt(0))}));const pn=z>=12&&spain(x>>(z-11),y>>(z-11)),E=`https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/${z}/${y}/${x}`,I=`https://www.ign.es/wmts/pnoa-ma?request=GetTile&service=WMTS&version=1.0.0&layer=OI.OrthoimageCoverage&style=default&format=image/jpeg&tilematrixset=GoogleMapsCompatible&tilematrix=${z}&tilerow=${y}&tilecol=${x}`;
  for(const u of pn?[I,E]:[E]){try{const r=await fetch(u,{signal:sig});if(r.ok)return r.arrayBuffer()}catch(e){if(sig?.aborted)throw e}}throw Error('sin imagen')}
maplibregl.addProtocol('foto',async(q,c)=>{const[z,x,y]=q.url.slice(7).split('/').map(Number);return{data:await foto(z,x,y,c?.signal)}});
const demM=new Map();
X.dem=u=>{const m=/10-(\d+)-(\d+)/.exec(u),x=+m[1],y=+m[2],k=x+'-'+y;if(!demM.has(k)){if(demM.size>40)demM.delete(demM.keys().next().value);demM.set(k,(async()=>{const c=new OffscreenCanvas(512,512),g=c.getContext('2d',{willReadFrequently:true});
  await Promise.all([0,1,2,3].map(async i=>{const a=i&1,b=i>>1,r=await fetch(`https://elevation-tiles-prod.s3.amazonaws.com/terrarium/11/${2*x+a}/${2*y+b}.png`);if(!r.ok)throw Error('sin relieve');g.drawImage(await createImageBitmap(await r.blob(),{colorSpaceConversion:'none',premultiplyAlpha:'none'}),a*256,b*256)}));
  return(await c.convertToBlob({type:'image/png'})).arrayBuffer()})().catch(e=>{demM.delete(k);throw e}))}return demM.get(k).then(b=>b.slice(0))};
const CL={motorway:0,trunk:1,primary:2,secondary:3,tertiary:4,minor:5,service:7,track:8,path:9};
X.via=(map,box)=>{const L=['ofm-r','ofm-t','ofm-p'].filter(l=>map.getLayer(l)),f=L.length&&map.queryRenderedFeatures(box,{layers:L})[0];if(!f)return;const p=f.properties;return{properties:{c:CL[p.class]??5,n:p.ref||'',s:p.surface==='unpaved'?3:p.surface==='paved'?1:0}}};
X.layers=()=>{const w=(a,b,c)=>['interpolate',['linear'],['zoom'],8,a,12,b,16,c],q=(id,f,col,wd,x={})=>({id,type:'line',source:'ofm','source-layer':'transportation',filter:f,layout:{'line-cap':'round','line-join':'round'},paint:{'line-color':col,'line-width':wd,...x}}),is=(...c)=>['match',['get','class'],c,true,false];
  return[q('ofm-c',is('motorway','trunk','primary','secondary','tertiary','minor','service'),'#0009',w(1,3,10),{'line-opacity':['interpolate',['linear'],['zoom'],10,0,11,1]}),
    q('ofm-p',is('path'),'#ff4fc3',w(.5,1,3),{'line-dasharray':[2,1.6]}),q('ofm-t',is('track'),'#ff8a1f',w(.6,1.4,4)),
    q('ofm-r',is('motorway','trunk','primary','secondary','tertiary','minor','service'),['match',['get','class'],['motorway','trunk'],'#4aa3ff','primary','#ffb300','secondary','#ffd21f','tertiary','#ffe98a','#ffffff'],['interpolate',['linear'],['zoom'],7,['match',['get','class'],['motorway','trunk','primary'],1,.3],12,['match',['get','class'],['motorway','trunk','primary','secondary','tertiary'],2.2,.8],16,['match',['get','class'],['motorway','trunk','primary','secondary','tertiary'],7,4]])]};
// se añade cuando responde: sin red, el mapa tiene que arrancar igual
X.ofm=async map=>{if(map.getSource('ofm'))return;try{const j=await(await fetch('https://tiles.openfreemap.org/planet')).json();map.addSource('ofm',{type:'vector',tiles:j.tiles,minzoom:j.minzoom,maxzoom:j.maxzoom});for(const l of X.layers()){const i=document.querySelector(`#lay input[data-l*="${l.id}"]`);if(i&&!i.checked)l.layout.visibility='none';map.addLayer(l,'n8')}}catch{setTimeout(()=>X.ofm(map),30000)}};
// portada: foto aérea de la zona con la ruta encima
const cov=new Map();
X.cover=legs=>{const all=legs.flatMap(l=>l.c);if(all.length<2)return null;const my=l=>Math.asinh(Math.tan(l*Math.PI/180))*6378137,mx=l=>l*111319.49;let a=1e9,b=-1e9,s=1e9,n=-1e9;for(const p of all){const x=mx(p[0]),y=my(p[1]);a=Math.min(a,x);b=Math.max(b,x);s=Math.min(s,y);n=Math.max(n,y)}
  const k=Math.max((b-a)*1.15/600,(n-s)*1.3/260,8),x0=(a+b)/2-300*k,y1=(n+s)/2+130*k,key=[x0,y1,k,all.length,...legs.flatMap(l=>l.nk||[])].map(Math.round).join();if(cov.has(key))return cov.get(key);cov.set(key,null);
  (async()=>{const r=await fetch(`https://www.ign.es/wms-inspire/pnoa-ma?service=WMS&version=1.3.0&request=GetMap&layers=OI.OrthoimageCoverage&styles=&crs=EPSG:3857&bbox=${x0},${y1-260*k},${x0+600*k},${y1}&width=600&height=260&format=image/jpeg`);const im=await createImageBitmap(await r.blob()),c=document.createElement('canvas');c.width=600;c.height=260;const g=c.getContext('2d');g.drawImage(im,0,0);g.lineJoin=g.lineCap='round';for(const w of[7,4])for(const l of legs)for(const[n,a,b]of l.niv||[[1,0,l.c.length-1]]){g.lineWidth=w;g.strokeStyle=w===7?'#04121f':A.NIV[n][1];g.beginPath();for(let i=a;i<=b;i++)g[i>a?'lineTo':'moveTo']((mx(l.c[i][0])-x0)/k,(y1-my(l.c[i][1]))/k);g.stroke()}
    cov.set(key,c.toDataURL('image/jpeg',.85));soft()})().catch(()=>cov.delete(key));return null};
// volver a pintar el panel sin molestar a quien está escribiendo
const soft=()=>{if(A.panel||/INPUT|SELECT|TEXTAREA/.test(document.activeElement?.tagName||''))return;A.refresca()};

// ---------- hora local ----------
// la frontera de Portugal, lon y lat seguidos, del Miño al Guadiana (sacada de servidor/provincias.json.gz)
const RAYA=[-8.87,41.87,-8.76,41.93,-8.74,41.97,-8.66,42.0,-8.66,42.03,-8.63,42.05,-8.55,42.05,-8.52,42.06,-8.52,42.08,-8.33,42.08,-8.32,42.1,-8.26,42.12,-8.24,42.14,-8.22,42.13,-8.2,42.15,-8.18,42.07,-8.12,42.08,-8.09,42.05,-8.09,42.02,-8.16,41.98,-8.22,41.91,-8.2,41.87,-8.17,41.88,-8.17,41.82,-8.09,41.81,-8.01,41.83,-7.99,41.87,-7.92,41.88,-7.91,41.93,-7.89,41.93,-7.89,41.86,-7.87,41.85,-7.84,41.87,-7.84,41.88,-7.76,41.9,-7.73,41.89,-7.71,41.91,-7.65,41.88,-7.59,41.88,-7.62,41.83,-7.52,41.84,-7.49,41.87,-7.48,41.86,-7.45,41.86,-7.43,41.83,-7.43,41.81,-7.36,41.85,-7.36,41.84,-7.32,41.84,-7.2,41.88,-7.17,41.92,-7.19,41.97,-7.14,41.99,-7.09,41.97,-7.08,41.95,-7.01,41.95,-6.99,41.97,-6.96,41.97,-6.94,41.94,-6.88,41.94,-6.82,41.95,-6.81,41.99,-6.77,41.98,-6.75,41.94,-6.7,41.93,-6.6,41.95,-6.59,41.97,-6.55,41.94,-6.57,41.88,-6.52,41.87,-6.57,41.74,-6.54,41.7,-6.55,41.69,-6.49,41.66,-6.46,41.67,-6.45,41.68,-6.3,41.66,-6.19,41.57,-6.31,41.45,-6.29,41.44,-6.33,41.41,-6.32,41.39,-6.35,41.38,-6.37,41.39,-6.39,41.38,-6.38,41.36,-6.42,41.35,-6.45,41.3,-6.48,41.29,-6.49,41.28,-6.48,41.28,-6.5,41.27,-6.52,41.28,-6.55,41.25,-6.58,41.24,-6.59,41.25,-6.65,41.25,-6.71,41.17,-6.77,41.13,-6.75,41.1,-6.81,41.04,-6.93,41.03,-6.92,41.0,-6.86,40.95,-6.84,40.89,-6.81,40.88,-6.8,40.85,-6.82,40.85,-6.83,40.74,-6.79,40.66,-6.85,40.57,-6.8,40.55,-6.8,40.51,-6.85,40.45,-6.84,40.41,-6.78,40.36,-6.79,40.36,-6.79,40.33,-6.86,40.3,-6.87,40.26,-6.95,40.26,-6.96,40.24,-7.01,40.23,-7.03,40.18,-7.0,40.12,-6.94,40.11,-6.92,40.07,-6.89,40.06,-6.87,40.0,-6.91,39.92,-6.9,39.87,-6.99,39.81,-6.98,39.77,-7.01,39.67,-7.15,39.65,-7.25,39.67,-7.33,39.64,-7.53,39.67,-7.5,39.59,-7.47,39.58,-7.43,39.53,-7.39,39.53,-7.38,39.49,-7.35,39.49,-7.29,39.46,-7.32,39.38,-7.31,39.34,-7.27,39.3,-7.2,39.27,-7.15,39.32,-7.18,39.33,-7.16,39.36,-7.18,39.33,-7.15,39.32,-7.2,39.27,-7.23,39.28,-7.25,39.25,-7.24,39.21,-7.13,39.17,-7.14,39.11,-7.1,39.1,-7.05,39.12,-6.98,39.09,-6.95,39.02,-7.05,38.91,-7.03,38.88,-7.1,38.81,-7.12,38.82,-7.2,38.75,-7.26,38.72,-7.27,38.64,-7.24,38.62,-7.31,38.51,-7.32,38.48,-7.3,38.48,-7.32,38.44,-7.14,38.26,-7.1,38.18,-7.09,38.17,-7.06,38.19,-7.03,38.18,-6.96,38.22,-6.94,38.22,-6.93,38.21,-6.97,38.16,-6.96,38.15,-6.97,38.11,-6.99,38.1,-7.0,38.02,-7.04,38.01,-7.1,38.04,-7.13,38.03,-7.12,38.01,-7.17,37.99,-7.2,38.0,-7.26,37.98,-7.25,37.96,-7.28,37.88,-7.32,37.82,-7.42,37.75,-7.46,37.65,-7.52,37.57,-7.51,37.52,-7.49,37.52,-7.46,37.49,-7.45,37.42,-7.46,37.41,-7.44,37.39,-7.44,37.31,-7.42,37.27,-7.43,37.25,-7.41,37.18],POR=[...Array(RAYA.length/2).keys()].map(i=>[RAYA[2*i],RAYA[2*i+1]]).concat([[-7.4,36.5],[-10,36.5],[-10,41.87]]);
/** Horas de diferencia con la península: -1 en Canarias y Portugal. */
X.huso=([x,y])=>{if(x<-12&&y<32)return-1;let d=0;for(let i=0;i<POR.length;i++){const[a,b]=POR[i],[c,e]=POR[(i+1)%POR.length];if(b>y!==e>y&&x<(c-a)*(y-b)/(e-b)+a)d=d?0:-1}return d};

// ---------- fotos de Wikimedia y previsión del tiempo ----------
const strip=h=>{const d=new DOMParser().parseFromString(String(h||''),'text/html');return(d.body.textContent||'').trim().replace(/\s+/g,' ').slice(0,60)};
let fk='';async function fotos(){const P=A.P,c=A.legs.flatMap(l=>l.c);if(!P.done&&P.q<A.flowLen()-1||c.length<20)return;const k=P.id+Math.round(c.length/400)+c[0]+c.at(-1);if(k===fk)return;fk=k;if(P.fotos?.length&&P.fotosK===k){A.photos=P.fotos;return soft()}
  const out=[];for(const f of[.12,.32,.5,.68,.88]){try{const[lon,lat]=c[Math.floor(c.length*f)],j=await(await fetch(`https://commons.wikimedia.org/w/api.php?action=query&format=json&origin=*&generator=geosearch&ggscoord=${lat}|${lon}&ggsradius=8000&ggsnamespace=6&ggslimit=20&prop=imageinfo|coordinates&iiprop=url|extmetadata|size|mime&iiurlwidth=800`)).json();
      const G=Object.values(j.query?.pages||{}).map(p=>({p,i:p.imageinfo?.[0],q:p.coordinates?.[0]})).filter(({p,i,q})=>i&&q&&i.mime==='image/jpeg'&&i.width>=1200&&i.width>i.height&&i.width<i.height*2.4&&/^(CC|Public|PD|FAL)/i.test(i.extmetadata?.LicenseShortName?.value||'')&&!out.some(o=>o.u===i.descriptionurl)&&!/mapa|map|escudo|plano|interior|retablo|sello|logo/i.test(p.title));
      const s=t=>(/puerto|collado|mirador|embalse|valle|sierra|monte|pico|lago|r[ií]o|desfiladero|garganta|cañón|panor|vista|pueblo|castillo|puente/i.test(t)?1:0);const g=G.sort((a,b)=>s(b.p.title)-s(a.p.title))[0];
      if(g)out.push({f:g.i.thumburl,c:strip(g.p.title.replace(/^File:|\.\w+$/g,'').replace(/_/g,' ')),lon:g.q.lon,lat:g.q.lat,u:g.i.descriptionurl,a:strip(g.i.extmetadata.Artist?.value)||'Wikimedia Commons',l:strip(g.i.extmetadata.LicenseShortName.value)})}catch{}}
  if(A.P.id!==P.id||!out.length)return;A.P.fotos=out;A.P.fotosK=k;A.photos=out;soft()}
const wx=new Map();let wk='',wmal=false;X.sinTiempo=()=>wmal;X.masTiempo=()=>{wk='';wmal=false;tiempo()};
async function tiempo(){const P=A.P,c=A.legs.flatMap(l=>l.c);const F=A.fecha();if(!F||c.length<2)return;const d=(new Date(F+'T12:00')-Date.now())/864e5;if(d>10||d<-P.days-1)return;
  // la malla es más fina en las rutas cortas: en montaña el tiempo cambia en pocos kilómetros
  const malla=s=>[...new Set(c.filter((_,i)=>i%12===0).map(p=>(Math.round(p[0]/s)*s).toFixed(2)+','+(Math.round(p[1]/s/.8)*s*.8).toFixed(2)))];let G=[];for(const s of[.12,.2,.35]){G=malla(s);if(G.length<=30)break}G=G.slice(0,45);const k=G.join()+new Date().toISOString().slice(0,13);if(k===wk)return;wk=k;
  const Q=[...G],one=async()=>{for(;;){const q=Q.shift();if(!q)return;const o=wx.get(q);if(o&&Date.now()-o.at<36e5)continue;try{const[lon,lat]=q.split(','),j=await(await fetch(`https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=${lat}&lon=${lon}`)).json(),H=[];
      for(const t of j.properties.timeseries){const x=t.data,n=x.next_1_hours||x.next_6_hours;if(!n)continue;const i=x.instant.details;H.push([new Date(t.time).toLocaleString('sv',{timeZone:'Europe/Madrid'}).replace(' ','T').slice(0,13),x.next_1_hours?1:6,(n.details?.precipitation_amount||0)/(x.next_1_hours?1:6),i.air_temperature,Math.round(i.wind_speed*3.6),n.summary.symbol_code])}
      wx.set(q,{at:Date.now(),p:[+lon,+lat],a:j.geometry.coordinates[2],h:H})}catch{}}};await Promise.all([one(),one(),one()]);
  const L=G.map(q=>wx.get(q)).filter(Boolean);if(k!==wk)return;wmal=!L.length;if(wmal){wk='';return A.cielo()}A.met={t:new Date().toISOString(),g:L.map(({p,a,h})=>({p,a,h}))};soft()}
let at=0;X.after=()=>{clearTimeout(at);at=setTimeout(()=>{fotos();tiempo()},900)};

// ---------- guardar: en el móvil siempre, y en el servidor de Pablo cuando está puesto ----------
const idb=new Promise((ok,ko)=>{const r=indexedDB.open('planrutero',1);r.onupgradeneeded=()=>r.result.createObjectStore('d');r.onsuccess=()=>ok(r.result);r.onerror=()=>ko(r.error)});
const tx=async(m,f)=>{const d=await idb;return new Promise((ok,ko)=>{const t=d.transaction('d',m),r=f(t.objectStore('d'));t.oncomplete=()=>ok(r?.result);t.onerror=()=>ko(t.error)})};
const put=(k,v)=>tx('readwrite',s=>s.put(v,k)),all=c=>tx('readonly',s=>s.getAll(IDBKeyRange.bound(c+'/',c+'/\uffff'))),get1=k=>tx('readonly',s=>s.get(k)),del=k=>tx('readwrite',s=>s.delete(k));
let srv={url:'',key:''},fija=false;try{fija=!!N.hasGroup()}catch{}if(fija)srv.url='grupo:';else try{srv=JSON.parse(localStorage.getItem('planrutero-servidor'))||srv}catch{}
const http=async(m,p,b='')=>{if(!srv.url)throw Error('sin servidor');const r=JSON.parse(await nat('http',m,srv.url+p,srv.key,b));if(r.s<200||r.s>299)throw Object.assign(Error('HTTP '+r.s),{s:r.s});return r.b?JSON.parse(r.b):null};
// foto de la moto: se baja del servidor la primera vez que hace falta, se guarda pequeña en el móvil y luego vale sin cobertura
const FT=new Map();let fl=null;
const pinta=()=>{X.portada?.foto();const h=$('.pfh');if(A.panel==='perfil'&&h){h.querySelector('.ava')?.remove();h.insertAdjacentHTML('afterbegin',A.avaPf())}else soft()};
const encoge=async u=>{const im=new Image();im.src=u;await im.decode();const k=Math.min(1,640/Math.max(im.width,im.height)),c=document.createElement('canvas');c.width=Math.max(1,Math.round(im.width*k));c.height=Math.max(1,Math.round(im.height*k));c.getContext('2d').drawImage(im,0,0,c.width,c.height);return c.toDataURL('image/webp',.88)};
X.foto=b=>{const id=b?.id;if(!id)return'';if(FT.has(id))return FT.get(id);FT.set(id,'');
  (async()=>{const o=await get1('foto/'+id).catch(()=>null);if(o){FT.set(id,o.foto);pinta()}
    if(!srv.url)return;try{fl??=http('GET','/api/motos');const v=(await fl).fotos[id];if(!v||v===o?.v)return;const r=await http('GET','/api/motos/'+id),foto=await encoge(r.foto);await put('foto/'+id,{foto,v:r.v});FT.set(id,foto);pinta()}
    catch{fl=null;if(!o)setTimeout(()=>FT.get(id)===''&&FT.delete(id),30000)}})();return''};
let last='';const state=t=>{last=t;const e=$('#srvst');if(e)e.textContent=t};
// cada guardado lleva su número (n). Lo que vuelve del servidor solo toca el registro si sigue siendo el mismo: si mientras tanto se ha guardado otro, manda el nuevo
const si=(k,ok,v)=>tx('readwrite',s=>{const q=s.get(k);q.onsuccess=()=>{if(ok(q.result))s.put(v(q.result),k)};return q});
let nr=0;const numero=()=>Date.now().toString(36)+'-'+(++nr)+Math.random().toString(36).slice(2,6),enviando=new Map(),noVale=new Map(); // noVale: lo que el servidor ha rechazado. No se repite hasta que cambie, y no frena a los demás
const alDia=()=>state(noVale.size?'Conectado, pero el servidor no acepta un cambio. Está guardado en este móvil.':'Conectado, todo al día');
/** Envía lo último que haya guardado en k. Los envíos de un mismo registro van de uno en uno, para que nunca llegue el viejo después del nuevo. */
const push=k=>{const p=(enviando.get(k)||Promise.resolve()).catch(()=>{}).then(async()=>{const r=await get1(k);if(!r?.dirty)return;if(noVale.has(k)&&noVale.get(k)===r.n)return;try{await http('PUT','/api/'+k,JSON.stringify(r.v))}catch(e){if([400,413,422].includes(e.s)){noVale.set(k,r.n);console.warn('el servidor no acepta',k,e.s);return}throw e}noVale.delete(k);await si(k,o=>o?.dirty&&o.n===r.n,o=>({...o,dirty:0}))});enviando.set(k,p);p.catch(()=>{}).then(()=>{if(enviando.get(k)===p)enviando.delete(k)});return p};
async function pull(c){const antes=new Map((await all(c)).map(r=>[r.k,r.n])),L=await http('GET','/api/'+c);for(const v of L){const k=c+'/'+v._id;delete v._id;await si(k,o=>!o||!o.dirty&&o.n===antes.get(k),o=>({k,v,dirty:0,...(o?.n?{n:o.n}:{})}))}
  if(c==='rides'){const S=new Set(L.map(v=>v.id));for(const r of await all(c))if(r.v.bot&&!r.dirty&&!S.has(r.v.id))await del(r.k)}alDia()}
const sync=async c=>{if(!srv.url)return;for(const r of await all(c))if(r.dirty)await push(r.k);await pull(c)};
const tryNet=p=>Promise.race([p,new Promise((_,k)=>setTimeout(k,6000,Error('tarda')))]).catch(e=>state('Sin conexión con el servidor. Se enviará después'));
const db={doc:k=>({set:async v=>{const r={k,v:JSON.parse(JSON.stringify(v)),dirty:1,n:numero()};await put(k,r);if(srv.url)push(k).then(()=>alDia()).catch(()=>state('Sin conexión con el servidor. Se enviará después'))}}),
  collection:c=>{const Q=f=>({get:async()=>{await tryNet(sync(c));return{docs:(await all(c)).map(r=>r.v).filter(f).map(v=>({data:()=>v}))}},where:(a,_,b)=>Q(v=>v[a]===b),
    onSnapshot(cb){let on=true,was='';const go=async()=>{if(!on)return;if(!document.hidden){await tryNet(sync(c));const L=(await all(c)).map(r=>r.v).filter(f),s=JSON.stringify(L);if(on&&s!==was){was=s;cb({docs:L.map(v=>({data:()=>v}))})}}setTimeout(go,srv.url?15000:60000)};go();return()=>{on=false}}});return Q(()=>true)}};
let ad=0;X.auto=()=>{if(!A)return;X.after();if(!A.P.done)return;clearTimeout(ad);ad=setTimeout(()=>{const P=A.P;if(!P.done||P.pend||A.calc||!P.name||!A.legs.length||A.legs.some(l=>l.d===0))return;X.doc().then(async d=>{const o=(await get1('plans/'+d.id))?.v;if(o&&o.saved===d.saved&&o.linea&&(o.fotos||!d.fotos))return;await db.doc('plans/'+d.id).set(d);X.portada?.cambia()}).catch(()=>{})},4000)};
/** Adelgaza un trazado (Douglas-Peucker sin recursión). e: tolerancia en grados; si pasa de max puntos, la sube. */
X.fino=(c,e=.0001,max=300)=>{for(;;e*=1.7){const k=new Uint8Array(c.length);k[0]=k[c.length-1]=1;const p=[[0,c.length-1]];while(p.length){const[a,b]=p.pop(),[x0,y0]=c[a],dx=(c[b][0]-x0)*.76,dy=c[b][1]-y0,n=dx*dx+dy*dy;let m=e,j=0;for(let i=a+1;i<b;i++){const u=(c[i][0]-x0)*.76,v=c[i][1]-y0,t=n?Math.max(0,Math.min(1,(u*dx+v*dy)/n)):0,d=Math.hypot(u-t*dx,v-t*dy);if(d>m){m=d;j=i}}if(j){k[j]=1;p.push([a,j],[j,b])}}const o=c.filter((_,i)=>k[i]);if(o.length<=max)return o.map(q=>[+q[0].toFixed(5),+q[1].toFixed(5)])}};
/** El plan como se guarda: con su dibujo y su dueño, que es quien lo guardó por primera vez. */
const TUYO=['saved','km','h','linea','by','who','fotos','fotosK','q','pend','_id'],orden=v=>Array.isArray(v)?v.map(orden):v&&typeof v==='object'?Object.fromEntries(Object.keys(v).sort().map(k=>[k,orden(v[k])])):v;
/** Lo que decide la persona en un plan, sin lo que se calcula solo (gasolineras, kilómetros, fotos). Con esto se sabe si ha cambiado algo o solo se ha abierto. */
const decide=P=>{const o={...A.def(),...P,stops:(P.stops||[]).filter(s=>!s.auto)};for(const k of TUYO)delete o[k];return JSON.stringify(orden(JSON.parse(JSON.stringify(o))))};
X.doc=async()=>{const P=JSON.parse(JSON.stringify(A.P)),t=A.total(),l=A.legs.flatMap(l=>l.c),o=(await get1('plans/'+P.id).catch(()=>null))?.v;return{...P,km:Math.round(t.d),h:+t.h.toFixed(2),linea:X.fino(l),...(o?.by?{by:o.by,who:o.who}:o?{}:{by:A.ME.id,who:A.ME.name||''}),saved:o?.saved&&decide(o)===decide(P)?o.saved:Date.now()}};
function srvTip(){if(fija){A.tip(`<b>Tu servidor</b><p>Esta aplicación ya viene conectada al servidor del grupo. Los planes, votos y salidas se guardan en este móvil y se comparten solos.</p><p class="mut" id="srvst">${esc(last||'Sin comprobar todavía')}</p><p class="mut">${esc(X.motor())}</p><div class="row"><button class="go" data-prn="stry">Probar conexión</button><button data-a="tipx">Cerrar</button></div>`);return}A.tip(`<b>Tu servidor</b><p>Los planes, votos y salidas se guardan en este móvil y se envían a tu servidor para compartirlos con el grupo.</p><label for="su">Dirección</label><input type="text" id="su" inputmode="url" autocapitalize="off" autocorrect="off" placeholder="https://…" value="${esc(srv.url)}"><label for="sk">Clave del grupo</label><input type="text" id="sk" autocapitalize="off" autocorrect="off" value="${esc(srv.key)}"><p class="mut" id="srvst">${esc(srv.url?last||'Guardado':'Sin servidor: todo se queda en este móvil')}</p><div class="row"><button class="go" data-prn="ssave">Probar y guardar</button><button data-a="tipx">Cerrar</button></div>`)}

// ---------- GPX con las aplicaciones del móvil ----------
const b64=async d=>{const u=new Uint8Array(await new Blob([d]).arrayBuffer());let s='';for(let i=0;i<u.length;i+=32768)s+=String.fromCharCode(...u.subarray(i,i+32768));return btoa(s)};
let file=null;
async function save({filename,data}){const g=/\.gpx$/i.test(filename),mime=g?'application/gpx+xml':'image/jpeg';await nat('saveFile',filename,mime,await b64(data));file={n:filename,mime};
  A.tip(`<b>${g?'Tu ruta GPX está lista':'La imagen está lista'}</b><p class="mut">${esc(filename)}</p><div class="opts">${g?'<button class="go" data-prn="fopen" style="grid-column:1/-1">Abrir con otra aplicación<small style="color:#dce9fa">TrailSync, Rodybook, OsmAnd, Wikiloc…</small></button>':''}<button data-prn="fshare" ${g?'':'class="go"'}>Compartir</button><button data-prn="fdown">Guardar en Descargas</button></div><button data-a="tipx">Cerrar</button>`)}
let hf=null,hs=null,listening=false;
const dict={active:()=>listening,stop(){},onFinal:f=>{hf=f},onPartial(){},onState:f=>{hs=f},async start(){listening=true;hs?.({state:'listening'});let t='';try{t=await nat('dictate')}catch(e){listening=false;hs?.({state:'idle'});throw Object.assign(e,{code:e.message==='cancelado'?'dismissed':'no'})}listening=false;if(t)hf?.({text:t});hs?.({state:'idle'})}};
window.claude={use:async n=>({db,downloads:{save},dictation:dict})[n]||null};
// un GPX que llega de otra aplicación
const asFile=(n,t)=>new File([t],n||'ruta.gpx',{type:'application/gpx+xml'});let inc=null;
async function incoming(){const r=JSON.parse(await nat('pending'));if(!r)return;if(r.err)return A.say(r.err);inc=asFile(r.n,r.t);const rec=(r.t.match(/<time>/g)||[]).length>30;A.tip(`<b>${esc(inc.name)}</b><p>¿Qué hago con este GPX?</p><div class="opts"><button data-prn="ginc" data-v="ruta" ${rec?'':'class="go"'}>Verlo y editarlo como ruta</button><button data-prn="ginc" data-v="salida" ${rec?'class="go"':''}>Analizar la salida</button></div><button data-a="tipx">Cerrar</button>`)}
window.__printent=()=>{if(A?.ready)incoming()};
window.__prback=()=>{if(!A?.ready)return false;const t=$('#tip'),l=$('#lay');if(!t.hidden){A.untip();quien.ok?.(false);return true}if(!l.hidden){l.hidden=true;return true}if(X.portada?.on)return X.portada.atras();if(rmOn){rmVer(false);return true}if(salOn){salVer(false);return true}const b=$('#body [data-a=rsec][data-i="-1"],#body [data-a=dx],#body [data-a=fx],#body [data-a=gx],#body [data-a=bx],#body [data-a=pfx],#body [data-a=rx],#body [data-a=back]');if(b){b.click();return true}if(X.portada){X.portada.ver(true);return true}return false};

// ---------- aplicaciones del grupo ----------
// Las APK están en el servidor. La aplicación avisa de su versión nueva y deja instalar las otras; Android siempre pide confirmar.
const YO='com.planrutero.app';let ap={},apE='',apI={},apB='',vn=null,vnT=-1,vnY=false;
async function miraApps(){const r=await http('GET','/api/apps');ap=r.apps;apE=fija?r.enlace:'';apI=JSON.parse(await nat('installed',JSON.stringify([YO,...Object.values(ap).map(a=>a.paquete)])));vnT=Date.now();ponV(Object.entries(ap).find(([,a])=>a.paquete===YO))}
const falta=a=>apI[a.paquete]<0,vieja=a=>!falta(a)&&apI[a.paquete]<a.codigo,mb=b=>Math.round(b/1e6)+' MB';
async function apps(t){A.busy('Mirando qué hay en el servidor…');try{await miraApps()}catch(e){A.busy('');return A.say(e.s===404?'El servidor todavía no reparte aplicaciones.':srv.url?'No hay conexión con el servidor. Prueba más tarde.':'Para instalar aplicaciones hace falta poner el servidor.')}A.busy('');
  const L=Object.entries(ap);A.tip(`<b>Aplicaciones del grupo</b>${t?`<p>${esc(t)}</p>`:''}${L.map(([i,a])=>`<div class="place"><div><b>${esc(a.nombre)}</b><small>${falta(a)?`Sin instalar. ${mb(a.bytes)}`:vieja(a)?`Hay una versión nueva, la ${esc(a.version)}`:'Instalada y al día'}</small></div>${falta(a)||vieja(a)?`<button data-prn="ainst" data-v="${esc(i)}">${falta(a)?'Instalar':'Actualizar'}</button>`:''}</div>`).join('')||'<p>Todavía no hay ninguna publicada en el servidor.</p>'}${apE?'<button data-prn="ainv" style="width:100%;margin:8px 0">Invitar a alguien del grupo</button><p class="mut">Se comparte un enlace para descargar PlanRutero. Quien lo tenga puede ver los planes y las salidas del grupo.</p>':''}<button data-a="tipx">Cerrar</button>`)}
function pregunta(i,luego){const a=ap[i],n=falta(a);A.tip(`<b>${n?`¿Quieres instalar ${esc(a.nombre)}?`:`Hay una versión nueva de ${esc(a.nombre)}: ${esc(a.version)}`}</b>${a.novedades?`<p style="white-space:pre-line">${esc(a.novedades)}</p>`:''}<p class="mut" id="apst">Son ${mb(a.bytes)}. ${n?'':'No pierdes nada de lo que tienes guardado. '}La primera vez, Android te pide permiso para que PlanRutero instale aplicaciones.</p><div class="row"><button class="go" id="apgo" data-prn="aget" data-v="${esc(i)}">${n?'Sí, instalarla':'Actualizar'}</button><button ${luego?`data-prn="ano" data-v="${a.codigo}"`:'data-a="tipx"'}>${luego?'Más tarde':'Cancelar'}</button></div>`)}
window.__prapp=(i,h,t)=>{const e=$('#apst');if(e&&apB===i)e.textContent=`Descargando: ${Math.round(h/t*100)} % de ${mb(t)}`};
async function instala(i){if(apB)return;apB=i;const a=ap[i],b=$('#apgo'),d=t=>{const e=$('#apst');if(e)e.textContent=t;else A.say(t)};if(b)b.disabled=true;d('Descargando…');
  try{await nat('appGet',JSON.stringify({id:i,paquete:a.paquete,codigo:a.codigo,sha256:a.sha256,bytes:a.bytes,...(fija?{}:{u:srv.url,k:srv.key})}));d('Descargada. Confirma la instalación en la pantalla de Android. Si la has cerrado, vuelve a pulsar el botón.')}
  catch(e){d(/espacio/.test(e.message)?'No queda espacio en el móvil para descargarla.':/https/.test(e.message)?'La dirección del servidor tiene que empezar por https para poder instalar.':/coincide|esperada/.test(e.message)?'La descarga no coincide con la publicada, así que no la instalo. Avisa a quien lleva el servidor.':'No se ha podido descargar. Vuelve a pulsar para seguir donde se quedó.')}finally{apB='';if(b)b.disabled=false}}
/** La versión nueva de PlanRutero, o null. Se guarda: la señal sigue puesta sin conexión y hasta que se instala. */
function ponV(e){const a=e&&vieja(e[1])?{...e[1],i:e[0]}:null;if(JSON.stringify(a)===JSON.stringify(vn))return;vn=a;try{a?localStorage.setItem('planrutero-version',JSON.stringify(a)):localStorage.removeItem('planrutero-version')}catch{}X.portada?.version()}
X.version={get v(){return vn},instala(){if(vn){const i=vn.i;pregunta(i);instala(i)}},
  /** Al tocar la notificación. */
  async abre(){try{await miraApps()}catch{}vn?pregunta(vn.i):A.say('Ya tienes la última versión de PlanRutero.')}};
/** Mira si hay versión nueva cada vez que se abre la aplicación o se vuelve a ella, como mucho una vez por minuto. La señal de Yo queda fija; la ventana se calla un día con «Más tarde» y nunca tapa otra. */
async function novedad(){if(!srv.url||apB||vnY)return;vnY=true;try{
  if(vnT<0){vnT=0;try{const g=JSON.parse(localStorage.getItem('planrutero-version'));if(g){apI=JSON.parse(await nat('installed',JSON.stringify([YO])));ap={[g.i]:g};ponV([g.i,g])}}catch{}}
  if(Date.now()-vnT>6e4)try{await miraApps()}catch{}}finally{vnY=false}if(!vn||apB)return;
  const[c,t]=(localStorage.getItem('planrutero-luego')||'').split(' ');if(+c===vn.codigo&&Date.now()-t<864e5)return;if(!$('#tip').hidden||A.panel||X.portada?.ocupada()||/INPUT|SELECT|TEXTAREA/.test(document.activeElement?.tagName||''))return;pregunta(vn.i,true)}
/** Las dos aplicaciones de navegar. Van también en <queries> del manifiesto: sin eso Android dice que no están. */
const PAQ={trailsync:'com.trailsync.nativo',rodybook:'app.rodybook'},paq=i=>ap[i]?.paquete||PAQ[i];
/** Si la aplicación está en el móvil. */
async function tiene(i){const p=paq(i);return JSON.parse(await nat('installed',JSON.stringify([p])))[p]>=0}
/** Abre una aplicación de navegar, con una ruta si se da. Si no está, pregunta si se instala. Devuelve si se ha abierto. */
async function navega(i,f){let t=await tiene(i);if(!t){try{await miraApps()}catch{}t=await tiene(i)}
  if(f){const mime='application/gpx+xml';await nat('saveFile',f.n,mime,await b64(f.data));file={n:f.n,mime}}
  if(t)try{await nat('openIn',paq(i),f?f.n:'',A.ME.name||'',A.ME.id);return true}catch(e){if(!f||!/no abre/.test(e.message)||i==='trailsync')throw e;A.tip(`<b>Esta versión de Rodybook no abre rutas de otras aplicaciones</b><p>Guarda la ruta en Descargas y cárgala desde Rodybook, o ábrela con otra aplicación.</p><div class="opts"><button class="go" data-prn="fdown">Guardar en Descargas</button><button data-prn="fopen">Abrir con otra aplicación</button></div><button data-a="tipx">Cerrar</button>`);return false}
  if(ap[i])pregunta(i);else if(f&&i!=='trailsync')await nat('openWith',f.n,'application/gpx+xml').catch(()=>A.say('No hay ninguna aplicación en el móvil que abra archivos GPX.'));
  else A.say(i==='trailsync'?(srv.url?'No tienes TrailSync, y ahora mismo no puedo descargarla del servidor. Prueba más tarde.':'No tienes TrailSync. Para descargarla hace falta poner el servidor.'):'No encuentro Rodybook en este móvil, y todavía no se puede descargar desde aquí. Instálala y vuelve a pulsar el botón.');return false}

// ---------- salidas del grupo ----------
// Llegan solas desde TrailSync y Rodybook; el bot del servidor las analiza y aquí se ven.
let salOn=false,salT=0,salL=[];const NO={corta:'Es demasiado corta para analizarla.','sin hora':'No lleva la hora de cada punto.',parada:'La moto casi no se mueve en ese recorrido.'};
const fecha=t=>new Date(t*1000).toLocaleDateString('es',{weekday:'short',day:'numeric',month:'short'}),medT=m=>['de oro','de plata','de bronce'].map((n,i)=>m?.[i]?`${m[i]} ${n}`:'').filter(Boolean).join(', ');
/** El nombre es lo que une las tres aplicaciones: si ya hay alguien que se llama igual, pregunta si eres tú. */
async function quien(nombre){const M=await http('GET','/api/moteros'),n=nombre.trim().slice(0,30),y=M.find(m=>norm(m.name)===norm(n));if(!n)return false;
  if(y&&y.id!==A.ME.id&&!await new Promise(si=>{const ok=v=>{clearInterval(mira);quien.ok=null;si(v)},mira=setInterval(()=>{if($('#tip').hidden||!$('#tip [data-prn=soy]'))ok(false)},500);quien.ok=ok;A.tip(`<b>¿Eres tú?</b><p>En el grupo ya hay alguien que se llama ${esc(y.name)}. Si eres tú, uno tus salidas de las otras aplicaciones.</p><div class="row"><button class="go" data-prn="soy" data-v="1">Sí, soy yo</button><button data-prn="soy" data-v="">No, usaré otro nombre</button></div>`)}))return false;
  if(y&&y.id!==A.ME.id){const v=A.ME.id;for(const r of await all('rides'))if(r.v.by===v)await put(r.k,{...r,v:{...r.v,by:y.id},dirty:1,n:numero()});A.ME.id=y.id;localStorage.setItem('planrutero-yo',y.id)}
  A.ME.name=n;localStorage.setItem('planrutero-nombre',n);await http('PUT','/api/moteros/'+encodeURIComponent(A.ME.id),JSON.stringify({name:n}));localStorage.setItem('planrutero-unido',A.ME.id+n);return true}
const unido=()=>A.ME.name&&localStorage.getItem('planrutero-unido')===A.ME.id+A.ME.name;
async function salCarga(){const e=$('#salt');clearTimeout(salT);if(!salOn)return;try{salL=await http('GET','/api/salidas');await sync('rides');e.textContent=''}catch(x){e.textContent=x.s===404?'El servidor todavía no recibe salidas.':'Sin conexión con el servidor. Te enseño las que ya tenías.'}
  await salPinta();if(salOn&&salL.some(s=>s.estado==='nueva'))salT=setTimeout(salCarga,5000)}
async function salPinta(){const R=(await all('rides')).map(r=>r.v),Lo=X.portada?.locales?.()||[];R.push(...Lo.filter(r=>!R.some(q=>q.id===r.id)));const P=salL.filter(s=>s.estado!=='lista').map(s=>({s,ts:s.t})),L=[...R.map(r=>({r,s:r.local?{id:r.local}:salL.find(s=>s.ride===r.id&&s.estado==='lista'),ts:r.ts})),...P.filter(x=>x.s.by===A.ME.id||x.s.estado==='nueva')].sort((a,b)=>b.ts-a.ts),yo=x=>(x.r||x.s).by===A.ME.id;
  $('#salq').hidden=!!unido();$('#sall').innerHTML=L.map(({r,s},i)=>r?`<div class="place"><div><b>${esc(r.name)}</b><small>${esc(yo({r})?'Tú':r.who||'Alguien')}, ${fecha(r.ts)}. ${Math.round(r.km)} km, flow ${r.flow}${medT(r.med)?`. Medallas: ${medT(r.med)}`:''}</small></div>${s?`<button data-prn="sver" data-v="${esc(s.id)}">Ver</button>`:''}</div>`
    :`<div class="place"><div><b>${esc(s.name)}</b><small>${esc(yo({s})?'Tú':s.who)}, recibida ${fecha(s.t)}. ${s.estado==='nueva'?'Analizando…':s.estado==='doble'?'Es la misma salida que ya mandaste con otra aplicación, así que solo cuenta una vez.':s.estado==='no'?NO[s.motivo]||'No se puede analizar.':'El análisis ha fallado.'}</small></div>${yo({s})&&s.estado!=='nueva'?`<button data-prn="sdel" data-v="${esc(s.id)}">Quitar</button>`:''}</div>`).join('')||'<p>Todavía no hay ninguna. Al terminar una ruta en TrailSync, guárdala con «Subirla al grupo y analizarla» marcado y aparecerá aquí.</p>';X.ideasSal()}
/** Con poco movimiento, debajo de las salidas van rutas para animarse. */
X.ideasSal=()=>{const e=$('#sali');if(!e||!salOn)return;const h=X.cerca?.pocas()?X.cerca.tira('data-prn="cver" data-v'):'';if(e.dataset.h!==h){e.dataset.h=h;e.innerHTML=h&&'<h3>¿Salimos?</h3>'+h}};
async function sal(){A.untip();if(rmOn)rmVer(false);if(!$('#sal')){const s=document.createElement('section');s.id='sal';s.innerHTML='<div class="row"><h2 class="grow">Salidas del grupo</h2><button data-prn="sfin">Cerrar</button></div><div id="salq" hidden><label for="saln">Tu nombre, el mismo que en TrailSync</label><div class="row"><input type="text" id="saln" maxlength="30" class="grow"><button class="go" data-prn="snom">Guardar</button></div></div><p id="salt" role="status">Cargando…</p><div id="sall"></div><div id="sali"></div><p class="mut">De las salidas de los demás no se ve, más o menos, 1 km alrededor de donde suelen empezar o acabar, tampoco si pasan por ahí a mitad.</p>';$('#sheet').append(s)}
  if(!srv.url)return A.say('Para ver las salidas del grupo hace falta poner el servidor.');$('#saln').value=A.ME.name||'';salVer(true);$('#sheet').dataset.h='high';$('#sal').scrollTop=0;if(A.ME.name&&!unido())quien(A.ME.name).then(salPinta).catch(()=>{});salCarga()}
function salVer(v){salOn=v;document.body.classList.toggle('sal',v);if(!v)clearTimeout(salT)}
async function sver(id){const lo=X.portada?.locales?.().find(r=>r.local===id),s=lo||salL.find(x=>x.id===id)||X.portada?.salida(id),r=lo||(await all('rides')).map(x=>x.v).find(x=>x.id===s.ride);A.busy('Descargando la salida…');let g;try{g=lo?await X.portada.gpxLocal(id):(await http('GET',`/api/salidas/${encodeURIComponent(id)}/gpx?yo=${encodeURIComponent(A.ME.id)}`)).gpx}catch{A.busy('');return A.say('No he podido descargar la salida. Hace falta conexión con el servidor.')}
  A.busy('');salVer(false);X.nube={by:s.by,who:s.who,montado:!!r?.bot?.montado,id};try{await A.rideFile(asFile(s.name+'.gpx',g))}finally{X.nube=null}}

// ---------- rutas de moteros ----------
// La lista son las que pasan por el trozo de mapa que se ve, y cambia sola al mover o ampliar.
let cat=null,cq='',rmOn=false,rmSel='',rmKey='',rmT=0;const HID=['rc','route','kinds','vet','alt','imp','lev','lev-c'];let rmFijo=false;
const box=(r,b)=>r.b[0]<=b[2]&&r.b[2]>=b[0]&&r.b[1]<=b[3]&&r.b[3]>=b[1];
const cruza=(p,q,b)=>{let a=0,z=1;const d=[q[0]-p[0],q[1]-p[1]];for(const i of[0,1]){if(!d[i]){if(p[i]<b[i]||p[i]>b[i+2])return false;continue}let u=(b[i]-p[i])/d[i],v=(b[i+2]-p[i])/d[i];if(u>v)[u,v]=[v,u];a=Math.max(a,u);z=Math.min(z,v);if(a>z)return false}return true};
const vista=()=>{const w=innerWidth>=800?420:0,h=w?innerHeight:Math.max(90,innerHeight-$('#sheet').offsetHeight),P=[[w,64],[innerWidth,64],[w,h],[innerWidth,h]].map(p=>A.map.unproject(p));return[Math.min(...P.map(p=>p.lng)),Math.min(...P.map(p=>p.lat)),Math.max(...P.map(p=>p.lng)),Math.max(...P.map(p=>p.lat))]};
const pasa=(r,b)=>box(r,b)&&r.c.some((p,i)=>i&&cruza(r.c[i-1],p,b));
const lejos=(r,o)=>{const k=Math.cos(o[1]*Math.PI/180);return Math.min(...r.c.map(p=>Math.hypot((p[0]-o[0])*k,p[1]-o[1])))*111.3};
const fila=(r,x='')=>`<div class="place${r.id===rmSel?' on':''}" data-prn="rsel" data-v="${esc(r.id)}"><div><b>${esc(r.n)}</b><small>${r.km} km, ${r.t}${r.r?', '+esc(r.r):''}${x}. ${r.at?`${esc(r.at)}. `:''}<a href="${esc(r.u)}" target="_blank">${r.at?'Ver su web':'Fuente'}</a></small>${r.no?`<small><b>${noVa(r)}.</b> Al abrirla se busca otro paso.</small>`:''}</div><button data-prn="rget" data-v="${esc(r.id)}">Ver</button></div>`;
/** Pinta en el mapa la ruta elegida, por tipo de camino, en lugar de la anterior. Con ajusta, la encuadra sin que cambie la lista. */
function rmElige(id,ajusta){rmSel=id;const r=cat.find(x=>x.id===id),m=A.map,n=Array(7).fill(0);m.getSource('rm1').setData({type:'FeatureCollection',features:(r?r.tz:[]).map(([v,c])=>{for(let i=1;i<c.length;i++)n[v]+=Math.hypot((c[i][0]-c[i-1][0])*.76,c[i][1]-c[i-1][1])*111.2;return{type:'Feature',properties:{col:A.NIV[v][1]},geometry:{type:'LineString',coordinates:c}}})});
  m.setPaintProperty('rm','line-opacity',r?.35:1);m.setPaintProperty('rm','line-width',r?2:3.4);m.setPaintProperty('rm-c','line-opacity',r?0:1);A.leyenda(r?n:null);for(const e of document.querySelectorAll('#rml .place'))e.classList.toggle('on',e.dataset.v===id);
  if(r&&ajusta){const S=$('#sheet');if(S.dataset.h!=='mid'||S.style.height){S.dataset.h='low';S.dataset.h='mid';document.body.classList.remove('low')}rmFijo=true;const w=innerWidth>=800;m.fitBounds([[r.b[0],r.b[1]],[r.b[2],r.b[3]]],{padding:w?{left:440,top:90,right:40,bottom:40}:{left:30,right:30,top:80,bottom:innerHeight*.46+70},duration:600,maxZoom:13})}}
function rmPinta(){if(!rmOn||rmFijo)return;const q=norm(cq),b=vista();let L,t,x=null;
  if(q){L=cat.filter(r=>norm(r.n+' '+r.r).includes(q));t=L.length?`${L.length} con ese nombre, en todo el mapa`:'Ninguna con ese nombre'}
  else{L=cat.filter(r=>pasa(r,b));t=L.length===1?'1 ruta pasa por aquí':L.length?`${L.length} rutas pasan por aquí`:'Ninguna pasa por aquí. Las más cercanas:';
    if(!L.length){const o=[(b[0]+b[2])/2,(b[1]+b[3])/2];x=cat.map(r=>[r,lejos(r,o)]).sort((a,c)=>a[1]-c[1]).slice(0,3)}}
  if(rmSel&&!L.some(r=>r.id===rmSel)&&!x?.some(e=>e[0].id===rmSel))rmElige('');L.sort((a,c)=>a.n.localeCompare(c.n,'es'));
  const k=t+rmSel+L.map(r=>r.id)+(x||[]).map(e=>e[0].id+Math.round(e[1]));if(k===rmKey)return;rmKey=k;$('#rmt').textContent=t;$('#rml').innerHTML=x?x.map(([r,d])=>fila(r,`, a ${Math.round(d)} km`)).join(''):L.map(r=>fila(r)).join('')}
const rmPronto=()=>{if(rmOn&&!rmT)rmT=setTimeout(()=>{rmT=0;rmPinta()},120)};
let catP=null;const catalogo=()=>catP??=(async()=>{const[I,T]=await Promise.all(['rutas/indice.json','rutas/trazos.json'].map(f=>fetch(U(f)).then(r=>r.json())));for(const r of I){r.tz=T[r.id];r.c=r.tz.flatMap(t=>t[1]);r.b=[0,1,2,3].map(i=>Math[i<2?'min':'max'](...r.c.map(p=>p[i%2])));r.no=r.du?'permiso':r.cl&NORMAS.ley([new Date().toLocaleDateString('sv')])?'cierre':''}return I})().catch(e=>{catP=null;throw e});
const gpxRuta=async id=>new TextDecoder().decode(await gun(await(await fetch(U(`rutas/${id}.bin`))).arrayBuffer()));
async function abreRuta(id){const r=(await catalogo()).find(x=>x.id===id),t=await gpxRuta(id),c=[...new DOMParser().parseFromString(t,'application/xml').getElementsByTagNameNS('*','trkpt')].map(p=>[+p.getAttribute('lon'),+p.getAttribute('lat')]);A.verRuta(c,r.n,{carretera:'carretera',trail:'trail'}[r.t]||'mixta')}
/** Por qué una ruta del catálogo no se puede hacer hoy tal cual: r.no es 'permiso', 'cierre' o nada. */
const noVa=r=>r.no==='cierre'?'Ahora está cerrada a las motos en parte, por la época de incendios':r.no?`En el ${r.du} % no nos consta permiso para motos`:'';
// lo que usa cerca.js
Object.assign(X,{catalogo,noVa,gpxRuta,lejos,async abreRuta(id){if(salOn)salVer(false);if(rmOn)rmVer(false);await abreRuta(id)}});
async function rutas(){A.untip();
  if(!cat){cat=await catalogo();
    const s=document.createElement('section');s.id='rm';s.innerHTML='<div class="row"><h2 class="grow">Rutas de moteros</h2><button data-prn="rfin">Cerrar</button></div><input type="search" id="rq" placeholder="Buscar por nombre o región" aria-label="Buscar por nombre o región"><p id="rmt" role="status"></p><div id="rml"></div><p class="mut">Toca una ruta y se pinta en el mapa; con «Ver» entras a editarla. Mueve el mapa y la lista cambia sola. Salen de foros y webs de moteros; el trazado lo hemos calculado nosotros con los lugares que citan. Las del Camino del Cid son del Consorcio Camino del Cid, tal como las publica.</p>';$('#sheet').append(s);
    $('#rq').addEventListener('input',e=>{cq=e.target.value;rmPinta()});new ResizeObserver(rmPronto).observe($('#sheet'));A.map.on('move',e=>{if(e.originalEvent)rmFijo=false;rmPronto()})}
  const m=A.map;if(!m.getSource('rm')){m.addSource('rm',{type:'geojson',data:{type:'FeatureCollection',features:cat.map(r=>({type:'Feature',properties:{id:r.id},geometry:{type:'LineString',coordinates:r.c}}))}});
    const J={'line-join':'round','line-cap':'round'};m.addLayer({id:'rm-c',type:'line',source:'rm',layout:J,paint:{'line-color':'#04121f','line-width':6}});m.addLayer({id:'rm',type:'line',source:'rm',layout:J,paint:{'line-color':'#ffcc00','line-width':3.4}});m.addSource('rm1',{type:'geojson',data:{type:'FeatureCollection',features:[]}});m.addLayer({id:'rm-1c',type:'line',source:'rm1',layout:J,paint:{'line-color':'#04121f','line-width':10}});m.addLayer({id:'rm-on',type:'line',source:'rm1',layout:J,paint:{'line-color':['get','col'],'line-width':6}})}
  rmVer(true);rmKey='';rmFijo=false;rmElige('');if(yo&&!tocado&&dentro(yo))mapaYo(8.5);rmPinta()}
function rmVer(v){rmOn=v;document.body.classList.toggle('rm',v);for(const l of HID)if(A.map.getLayer(l))A.map.setLayoutProperty(l,'visibility',v?'none':'visible');for(const l of['rm-c','rm','rm-1c','rm-on'])A.map.setLayoutProperty(l,'visibility',v?'visible':'none');if(!v){clearTimeout(rmT);rmT=0;$('#sheet').scrollTop=0;A.draw()}}
/** Toque en el mapa: con las rutas a la vista elige la que se toca. */
X.tap=e=>{if(!rmOn)return false;const p=e.point,f=A.map.queryRenderedFeatures([[p.x-14,p.y-14],[p.x+14,p.y+14]],{layers:['rm']});if(f.length){const I=[...new Set(f.map(x=>x.properties.id))];rmElige(I[(I.indexOf(rmSel)+1)%I.length]);[...document.querySelectorAll('#rml .place')].find(e=>e.dataset.v===rmSel)?.scrollIntoView({block:'nearest'})}else if(rmSel){rmFijo=false;rmElige('');rmPinta()}return true};
document.addEventListener('click',e=>{if(e.target.closest('#undo')){if(rmOn)rmVer(false);if(salOn)salVer(false)}},true);
const probar=async()=>{state('Probando…');try{for(const c of['plans','rides','votes'])await sync(c);alDia()}catch(e){state(e.s===401||e.s===403?(fija?'La clave ha cambiado. Pide la última versión de la aplicación':'La clave no es correcta'):fija?'No responde. Puede que el ordenador del servidor esté apagado':'No responde. Comprueba la dirección y que esté encendido')}};
const D={zget(b){nat('zoneGet',b.dataset.z);dl[b.dataset.z]={};b.remove()},zdel(b){const e=$('#z-'+b.dataset.z);if(carp==='comun'&&!b.dataset.si){b.dataset.si=1;b.textContent='Quitar igualmente';if(e)e.textContent='Rodybook usa este mismo mapa y también lo perderá';return}nat('zoneDel',b.dataset.z).then(()=>zonasTip(null,true))},zall(b){auto=true;for(const z of miss)if(!have.has(z)&&!dl[z]){nat('zoneGet',z);dl[z]={}}b.remove()},carpeta(){nat('askFolder')},zonas(){$('#lay').hidden=true;miss.clear();zonasTip(null)},
  srv(){$('#lay').hidden=true;srvTip()},async ssave(){let u=$('#su').value.trim().replace(/\/+$/,'');if(u&&!/^https?:\/\//.test(u))u='https://'+u;srv={url:u,key:$('#sk').value.trim()};localStorage.setItem('planrutero-servidor',JSON.stringify(srv));if(!u)return state('Sin servidor: todo se queda en este móvil');probar()},stry(){probar()},
  fopen(){nat('openWith',file.n,file.mime).catch(()=>apps('No hay ninguna aplicación en el móvil que abra archivos GPX. Puedes instalar una de estas.'))},apps(){apps()},ainst(b){pregunta(b.dataset.v)},aget(b){instala(b.dataset.v)},ano(b){localStorage.setItem('planrutero-luego',b.dataset.v+' '+Date.now());A.untip()},ainv(){nat('invite',apE).catch(()=>A.say('No he podido preparar el enlace.'))},fshare(){nat('share',file.n,file.mime)},fdown(){nat('toDownloads',file.n,file.mime).then(()=>A.say('Guardado en Descargas/PlanRutero.')).catch(()=>A.say('No se ha podido guardar en Descargas.'))},
  ginc(b){A.untip();X.portada?.ver(false);b.dataset.v==='ruta'?A.imp(inc):A.rideFile(inc)},async yo(){try{if(!yo){A.busy('Buscando tu posición…');await fijo();A.busy('')}mapaYo(Math.max(12,A.map.getZoom()))}catch(e){A.busy('');sinGps(e)}},async aqui(){try{if(!yo){A.busy('Buscando tu posición…');await fijo()}A.busy('');if(!dentro(yo))return A.say(LEJOS());X.mark()}catch(e){A.busy('');return sinGps(e)}const n=++vez;try{await salgo();if(n===vez)A.focus()}catch{}},rutas,rfin(){rmVer(false)},sal,sfin(){salVer(false)},sver(b){sver(b.dataset.v)},soy(b){A.untip();quien.ok?.(!!b.dataset.v)},async snom(){try{if(await quien($('#saln').value))salCarga()}catch{A.say('No he podido guardar el nombre. Hace falta conexión con el servidor.')}},async sdel(b){try{await http('DELETE',`/api/salidas/${encodeURIComponent(b.dataset.v)}?yo=${encodeURIComponent(A.ME.id)}`);salCarga()}catch{A.say('No he podido quitarla. Hace falta conexión con el servidor.')}},rsel(b){b.dataset.v===rmSel?rmElige(''):rmElige(b.dataset.v,true)},async rget(b){rmVer(false);await abreRuta(b.dataset.v)},cver(b){salVer(false);X.portada.ver(true);X.casa.ir('idea',b.dataset.v)},cgps(){X.cerca.situa()}};
document.addEventListener('click',e=>{const b=e.target.closest('[data-prn]');if(b&&A?.ready&&!(e.target.closest('a')&&b.dataset.prn==='rsel'))D[b.dataset.prn]?.(b)});

// ---------- panel: se arrastra con el dedo y se queda donde se suelta ----------
{const S=$('#sheet'),G=$('#grab');let y0=null,h0=0,mv=0,own=0;
const top=()=>Math.round(innerHeight*.9),free=h=>{S.style.setProperty('height',h+'px');document.body.style.setProperty('--panel',h+'px')};
X.panel=()=>S.style.height?Math.min(parseFloat(S.style.height),innerHeight*.5)+25:null;
// si la aplicación cambia el panel por su cuenta, manda ella
new MutationObserver(()=>{if(own){own=0;return}S.style.height='';document.body.style.removeProperty('--panel')}).observe(S,{attributes:true,attributeFilter:['data-h']});
addEventListener('resize',()=>{if(S.style.height&&parseFloat(S.style.height)>top())free(top())});
G.addEventListener('pointerdown',e=>{e.stopImmediatePropagation();y0=e.clientY;h0=S.offsetHeight;mv=0;G.setPointerCapture(e.pointerId)},true);
G.addEventListener('pointermove',e=>{e.stopImmediatePropagation();if(y0==null)return;mv=Math.max(mv,Math.abs(e.clientY-y0));if(mv<6)return;S.style.transition='none';free(Math.round(Math.max(64,Math.min(top(),h0+y0-e.clientY))))},true);
const fin=e=>{e.stopImmediatePropagation();if(y0==null)return;y0=null;S.style.transition='';if(mv<6)return;const f=S.offsetHeight/innerHeight,n=f<.25?'low':f>.65?'high':'mid';if(n!==S.dataset.h){own=1;S.dataset.h=n;document.body.classList.toggle('low',n==='low')}};
G.addEventListener('pointerup',fin,true);G.addEventListener('pointercancel',fin,true);
G.addEventListener('click',e=>{if(mv>=6){e.stopImmediatePropagation();mv=0}},true)}
X.boot=async a=>{A=a;await zones().catch(()=>{});A.ready=true;X.portada?.arranca(A);if(fija)probar()};
// la posición se pide al ver el mapa por primera vez, no encima de la portada
let listo=false,visto=!1;X.mapa=()=>{visto=true;if(listo){listo=false;gps()}};
X.started=()=>{listo=true;LU.pinta(A.vis());X.sitios?.pinta();incoming();if(visto||!X.portada)X.mapa();setTimeout(novedad,4000);document.addEventListener('visibilitychange',()=>{if(!document.hidden)setTimeout(novedad,1500)})};

// ---------- dónde estoy ----------
let vez=0,yo=null,yoM=null,wid=null,tocado=false;
const LEJOS=()=>'Estás fuera de España y Portugal, y aquí no hay caminos para trazar.',dentro=y=>y.lon>-18.4&&y.lon<4.5&&y.lat>27.4&&y.lat<43.95;
const fijo=()=>new Promise((ok,ko)=>navigator.geolocation?navigator.geolocation.getCurrentPosition(p=>{veo(p);ok(yo)},ko,{enableHighAccuracy:true,timeout:20000,maximumAge:30000}):ko({code:2}));
const apunta=q=>{if(dentro(q)&&(!ult||lejosDe(ult,q)>.2)){ult={lon:+q.lon.toFixed(5),lat:+q.lat.toFixed(5),name:cercaDe(q),t:Date.now()};try{localStorage.setItem('planrutero-ultima',JSON.stringify(ult))}catch{}}};
/** Por dónde andas, sin encender el GPS fino ni quedarse siguiéndote: para enseñar lo que hay cerca. */
X.ultima=()=>ult;X.donde=()=>new Promise((ok,ko)=>{const f=q=>{apunta(q);dentro(q)&&ult?ok(ult):ko({code:2})};yo?f(yo):navigator.geolocation?navigator.geolocation.getCurrentPosition(p=>f({lon:p.coords.longitude,lat:p.coords.latitude}),ko,{enableHighAccuracy:false,timeout:20000,maximumAge:6e5}):ko({code:2})});
function veo(p){yo={lon:p.coords.longitude,lat:p.coords.latitude,m:Math.round(p.coords.accuracy)};if(!yoM){const e=document.createElement('div');e.className='yo';e.setAttribute('role','img');e.setAttribute('aria-label','Estás aquí');yoM=new maplibregl.Marker({element:e}).setLngLat([yo.lon,yo.lat]).addTo(A.map)}else yoM.setLngLat([yo.lon,yo.lat]);
  apunta(yo);
  if(wid==null)wid=navigator.geolocation.watchPosition(veo,()=>{},{enableHighAccuracy:true,maximumAge:5000})}
const mapaYo=(z=11)=>{const h=innerWidth>=800?0:$('#sheet').offsetHeight;A.map.easeTo({center:[yo.lon,yo.lat],zoom:z,offset:[innerWidth>=800?210:0,-Math.min(h,innerHeight*.6)/2+30],duration:700})};
const sinGps=e=>A.say(e?.code===1?'PlanRutero no tiene permiso para usar la ubicación. Actívalo en los ajustes del móvil, en Aplicaciones, PlanRutero, Permisos.':'No encuentro tu posición. Comprueba que la ubicación del móvil está encendida y prueba a cielo abierto.');
const lejosDe=(a,b)=>Math.hypot((a.lon-b.lon)*.76,a.lat-b.lat)*111.3,cercaDe=q=>{const t=X.nearTowns(A.towns,[[q.lon,q.lat]]).map(t=>[t,lejosDe({lon:t[1],lat:t[2]},q)]).sort((a,b)=>a[1]-b[1])[0];return t&&t[1]<6?t[0][0]:'Mi posición'};
let ult=null;try{ult=JSON.parse(localStorage.getItem('planrutero-ultima'));if(!(ult?.lon&&Date.now()-ult.t<2592e6))ult=null}catch{}
/** De dónde sale una ruta nueva: de donde estás. Mientras no se sepa, de la última posición conocida; def avisa de que no hay ninguna. */
X.salida=()=>{const p=yo&&dentro(yo)?{lon:+yo.lon.toFixed(5),lat:+yo.lat.toFixed(5),name:cercaDe(yo)}:ult;return p?{name:p.name,lon:p.lon,lat:p.lat,gps:true}:{name:'Santander',lon:-3.8,lat:43.455,def:true}};
X.fijo=()=>yo?Promise.resolve(yo):fijo();X.sinGps=e=>sinGps(e);
/** La salida no la ha elegido nadie: es la de fábrica (también en los borradores de antes) o la de la posición. */
const suya=()=>{const s=A.P.start;return s.def||s.gps||s.lon===-3.8&&s.lat===43.455};
/** Pone la salida de un plan sin terminar en la posición actual, si nadie ha elegido otra. */
X.sitio=async()=>{try{if(!yo)await fijo()}catch{return}const P=A.P;if(P.done||A.panel||!dentro(yo)||!suya()||lejosDe(P.start,yo)<.3)return;await salgo();A.focus()};
async function salgo(){const P=A.P;P.start=X.salida();if(P.mode==='dia'&&P.forma!=='ida')P.end={...P.start};await(P.done?A.reroute():A.plan())}
/** Al abrir: sin ningún plan a medias, la salida es donde estás. Con uno a medias no se toca, solo se marca tu sitio. */
async function gps(){A.map.on('movestart',e=>{if(e.originalEvent)tocado=true});const b=document.createElement('button');b.id='yo';b.dataset.prn='yo';b.setAttribute('aria-label','Ir a donde estoy');b.innerHTML='<svg viewBox="0 0 24 24"><path d="M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8zm8.9 3A9 9 0 0 0 13 3.1V1h-2v2.1A9 9 0 0 0 3.1 11H1v2h2.1a9 9 0 0 0 7.9 7.9V23h2v-2.1a9 9 0 0 0 7.9-7.9H23v-2zM12 19a7 7 0 1 1 0-14 7 7 0 0 1 0 14z"/></svg>';$('#sheet').append(b);
  try{await fijo()}catch{return}if(!dentro(yo)||A.P.done||A.panel)return;if(!tocado&&$('#tip').hidden)mapaYo(9.5);if(suya()&&lejosDe(A.P.start,yo)>=.3)await salgo().catch(()=>{})}
// lo que usa la portada (portada.js)
X.k={esc,norm,nat,http,all,get1,put,del,sync,db,quien,unido,sver,sal,apps,srv:srvTip,tiene,navega,tesela:foto,hay:()=>!!srv.url,
 met:async(la,lo)=>(await(await fetch(`https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=${la.toFixed(2)}&lon=${lo.toFixed(2)}`)).json()).properties.timeseries};
}
