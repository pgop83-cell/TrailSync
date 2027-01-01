// Paradas que merecen la pena: lugares que ver y bares o restaurantes moteros. Las reúne cada noche el servidor (servidor/sitios.py) y aquí se
// proponen cerca de donde estás y a lo largo de la ruta. La base entera se guarda en el móvil: se busca aquí, sin decir a nadie dónde estás ni por dónde vas.
{
const{V,X,K,ver,A,ir,pinta,cierra,bar,I,i,n0,n1,raiz}=PRN.casa,esc=K.esc,CL='cfg/sitios';
const T={puerto:'Puerto',mirador:'Mirador',cascada:'Cascada',castillo:'Castillo',monasterio:'Monasterio',puente:'Puente',cueva:'Cueva',arco:'Arco natural',presa:'Presa',faro:'Faro',ruinas:'Ruinas',museo:'Museo de motos',circuito:'Circuito',monumento:'Monumento motero',ermita:'Ermita',pueblo:'Pueblo',bosque:'Bosque',manantial:'Manantial',bar:'Bar',cafe:'Cafetería',restaurante:'Restaurante'};
const PARA={desayunar:'Desayunar',comer:'Comer',tomar:'Tomar algo'},G={ver:'Lugares',comer:'Comer y beber'};
Object.assign(I,{lugar:'<path d="M3 19l6.500-11 4 6.500 2-3L21 19z"/><circle cx="17" cy="6.500" r="1.800"/>',mesa:'<path d="M7 3v7M4.500 3v4.500a2.500 2.500 0 0 0 5 0V3M7 10v11M17 21v-7M17 14c-2.200 0-3-2-3-5.500S15.300 3 17 3z"/>'});
let D={base:'',rev:0,s:{},hechas:0,zonas:0,falta:[]},L=[],g='ver',trayendo=null,pide=false,mal='';
const km=(a,b)=>Math.hypot((a[0]-b[0])*Math.cos((a[1]+b[1])*Math.PI/360),a[1]-b[1])*111.195;
const hayL=()=>L.length>0,una=id=>D.s[id],repinta=()=>{L=Object.values(D.s);pinta(1);PRN.sitios.pinta()};
/** Un sitio de altura se propone solo en sus meses, para no mandar a nadie a la nieve. */
const ahora=s=>{const m=new Date().getMonth()+1;return!s.meses||m>=s.meses[0]&&m<=s.meses[1]};
const peso=s=>s.g==='comer'?(s.m||0)*9:Math.min(s.w||0,40)*.3+(s.foto?3:0);
/** Trae lo que ha cambiado desde la última vez. Si el servidor ha empezado una base nueva, se pide entera. */
const trae=()=>trayendo??=(async()=>{try{if(!K.hay())return;let d={...D,s:{...D.s}},n=0;for(let mas=true;mas&&n<60;n++){const r=await K.http('GET','/api/sitios?desde='+d.rev);if(r.base!==d.base&&d.rev){d={base:r.base,rev:0,s:{}};continue}
    for(const q of r.fuera)delete d.s[q];for(const q of r.s)d.s[q.id]=q;Object.assign(d,{base:r.base,rev:r.rev,hechas:r.hechas,zonas:r.zonas,falta:r.falta||[]});mas=r.mas}
  if(JSON.stringify([d.base,d.rev,d.hechas,d.falta])!==JSON.stringify([D.base,D.rev,D.hechas,D.falta||[]])){D=d;await K.put(CL,D);repinta()}}catch(e){if(e.s!==404)console.warn('sitios',e.message)}finally{trayendo=null}})();

/* ---------- fotos: del servidor la primera vez que se ven, y luego del móvil ---------- */
const FT=new Map(),yendo=new Map();
const foto=s=>{const f=s.foto.f;if(!yendo.has(f))yendo.set(f,(async()=>{const o=await K.get1('sfoto/'+f).catch(()=>null);let u=o?.u;if(!u){u=(await K.http('GET',`/api/sitios/${encodeURIComponent(s.id)}/foto`)).foto;if(!/^data:image\/(jpeg|png);base64,/.test(u))throw Error('foto');await K.put('sfoto/'+f,{u}).catch(()=>{})}FT.delete(f);FT.set(f,u);if(FT.size>40)FT.delete(FT.keys().next().value);return u})().finally(()=>yendo.delete(f)));return yendo.get(f)};
const img=s=>s.foto?`<img ${FT.has(s.foto.f)?`src="${FT.get(s.foto.f)}"`:`data-sf="${esc(s.id)}"`} alt="">`:'';
const ojo=new IntersectionObserver(E=>{for(const e of E)if(e.isIntersecting){ojo.unobserve(e.target);const s=una(e.target.dataset.sf);if(s?.foto)foto(s).then(u=>{e.target.src=u}).catch(()=>{})}},{rootMargin:'200px'});
const mira=r=>new MutationObserver(()=>r.querySelectorAll('img[data-sf]:not([src])').forEach(e=>ojo.observe(e))).observe(r,{childList:true,subtree:true});
const cred=s=>s.foto?`Foto: ${esc(s.foto.a)}, ${esc(s.foto.l)}, <a href="${esc(/^https:/.test(s.foto.u)?s.foto.u:'https://commons.wikimedia.org/')}" target="_blank" rel="noopener">Wikimedia Commons</a>.`:'';

/* ---------- qué proponer ---------- */
/** Lo de cerca de un punto: pesa la distancia, y un poco lo conocido que sea o que conste como motero. */
function cerca(p,t,max=6){const o=L.filter(s=>s.g===t&&ahora(s)).map(s=>({s,d:km(p,s.p)}));for(const r of[60,150]){const c=o.filter(x=>x.d<=r);if(c.length>=Math.min(3,max)||r===150)return c.sort((a,b)=>a.d-peso(a.s)-(b.d-peso(b.s))).slice(0,max)}}
/** Lo que queda a mano de un recorrido, en el orden en que se pasa: d es el desvío en línea recta y k el km de la ruta. */
function porRuta(c,t,max=24){if(!c||c.length<2)return[];const C=new Set(),q=.07;for(let j=1;j<c.length;j++){const[a,b]=[c[j-1],c[j]],n=Math.max(1,Math.ceil(Math.max(Math.abs(a[0]-b[0]),Math.abs(a[1]-b[1]))/q*2));for(let m=0;m<=n;m++){const x=Math.floor((a[0]+(b[0]-a[0])*m/n)/q),y=Math.floor((a[1]+(b[1]-a[1])*m/n)/q);C.add(x+'_'+y)}}
  const junto=p=>{const x=Math.floor(p[0]/q),y=Math.floor(p[1]/q);for(let a=-1;a<2;a++)for(let b=-1;b<2;b++)if(C.has((x+a)+'_'+(y+b)))return true},W=L.filter(s=>s.g===t&&ahora(s)&&junto(s.p)).map(s=>({s,d:1e9,k:0}));
  let k=0;for(let j=1;j<c.length;j++){const a=c[j-1],b=c[j],l=km(a,b),f=Math.cos(a[1]*Math.PI/180),dx=(b[0]-a[0])*f,dy=b[1]-a[1],n=dx*dx+dy*dy;for(const w of W){const u=(w.s.p[0]-a[0])*f,v=w.s.p[1]-a[1],e=n?Math.max(0,Math.min(1,(u*dx+v*dy)/n)):0,d=Math.hypot(u-e*dx,v-e*dy)*111.195;if(d<w.d-.05){w.d=d;w.k=k+l*e}}k+=l}
  return W.filter(w=>w.d<=(w.s.m?6:3)).sort((a,b)=>peso(b.s)-b.d*2-(peso(a.s)-a.d*2)).slice(0,max).sort((a,b)=>a.k-b.k)}
const lejos=d=>d<1?'aquí al lado':`a\u00a0${n0(d)}\u00a0km`,desvio=(d,k)=>`km ${n0(k)}${d<.3?', junto a la ruta':`, a ${d<1?n0(d*10)*100+' m':n1(d)+' km'} de la ruta`}`;
const sello=s=>s.m===2?'Motero':s.m===1?'Recomendado en foros':'',clase=s=>T[s.t]||'Sitio';

/* ---------- buscar: por tipo, nombre, pueblo y provincia, en todas las paradas guardadas ---------- */
/** Provincias: como se enseña y, detrás, las otras maneras de escribirla. */
const PV=Object.fromEntries(`VI Álava,araba|AB Albacete|A Alicante,alacant|AL Almería|AV Ávila|BA Badajoz|PM Baleares,islas baleares,illes balears|B Barcelona|BU Burgos|CC Cáceres|CA Cádiz|CS Castellón,castello|CR Ciudad Real|CO Córdoba|C A Coruña,la coruna,coruna|CU Cuenca|GI Girona,gerona|GR Granada|GU Guadalajara|SS Gipuzkoa,guipuzcoa|H Huelva|HU Huesca|J Jaén|LE León|L Lleida,lerida|LO La Rioja,rioja|LU Lugo|M Madrid|MA Málaga|MU Murcia|NA Navarra,nafarroa|OU Ourense,orense|O Asturias|P Palencia|GC Las Palmas|PO Pontevedra|SA Salamanca|TF Tenerife,santa cruz de tenerife|S Cantabria|SG Segovia|SE Sevilla|SO Soria|T Tarragona|TE Teruel|TO Toledo|V Valencia|VA Valladolid|BI Bizkaia,vizcaya|ZA Zamora|Z Zaragoza|CE Ceuta|ML Melilla`.split('|').map(x=>{const j=x.indexOf(' ');return[x.slice(0,j),x.slice(j+1).split(',')]}));
const CCAA={'pais vasco':'VI BI SS',euskadi:'VI BI SS','castilla y leon':'AV BU LE P SA SG SO VA ZA','castilla la mancha':'AB CR CU GU TO',aragon:'HU TE Z',galicia:'C LU OU PO',cataluna:'B GI L T',catalunya:'B GI L T','comunidad valenciana':'A CS V',extremadura:'BA CC',andalucia:'AL CA CO GR H J MA SE',canarias:'GC TF'};
const llano=t=>(t||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/[^a-z0-9]+/g,' ').trim();
const ZON=[...Object.entries(PV).flatMap(([k,N])=>N.map(n=>[llano(n),[k]])),...Object.entries(CCAA).map(([n,k])=>[n,k.split(' ')])].sort((a,b)=>b[0].length-a[0].length);
/** Otras palabras con que se busca cada tipo. */
const TAMB={puerto:'paso alto',mirador:'vista',cascada:'salto',castillo:'fortaleza alcazar',monasterio:'convento abadia',cueva:'gruta',presa:'embalse pantano',manantial:'fuente nacedero',ermita:'iglesia',monumento:'motorista',bar:'taberna cerveza',cafe:'cafe',restaurante:'meson asador',circuito:'motocross'};
const MUDAS=new Set('a al alguna alguno algun con cerca de del e el en la las lo los mi o para por provincia que sitio sitios un una ver y'.split(' ')),DOC=new WeakMap();
const doc=s=>{let d=DOC.get(s);if(!d){const p=t=>llano(t).split(' ').filter(Boolean);d={f:` ${llano(s.n)} | ${llano(s.mu)} `,a:new Set([...p(T[s.t]),...p(TAMB[s.t]),...(s.para||[]).flatMap(x=>p(PARA[x])),...(s.m===2?['motero']:s.m===1?['recomendado']:[]),...p(s.n),...p(s.mu),...(PV[s.pv]||[]).flatMap(p)]),x:p(s.tx)};d.b=[...d.a];DOC.set(s,d)}return d};
/** «castillos» vale por «castillo» y «miradores» por «mirador». */
const formas=t=>[t,...(t.length>4&&t.endsWith('s')?[t.slice(0,-1),...(t.endsWith('es')?[t.slice(0,-2)]:[])]:[])];
/** Lo que pide el texto: las provincias que nombra y las paradas. Primero las que lo cumplen con palabras enteras; si solo sale en la descripción, cuenta cuando no hay otra cosa. */
function busca(q){let r=` ${llano(q)} `;const Z=[];for(const[n,k]of ZON)if(r.includes(` ${n} `)){Z.push([n,k]);r=r.replace(` ${n} `,'  ')}
  const P=r.split(' ').filter(t=>t&&!MUDAS.has(t)).map(formas),pv=[...new Set(Z.flatMap(z=>z[1]))],o=[];if(!P.length&&!Z.length)return null;
  for(const s of L){const d=doc(s);let n=0;for(const[z,k]of Z)if(!k.includes(s.pv)){if(d.f.includes(` ${z} `))n=Math.max(n,1);else{n=9;break}}
    if(n<9)for(const F of P){const v=F.some(f=>d.a.has(f))?0:d.b.some(w=>w.startsWith(F[0]))?1:d.x.some(w=>F.includes(w))?2:9;n=Math.max(n,v);if(v===9)break}if(n<9)o.push([n,s])}
  const hay=o.some(x=>x[0]<2);return{pv,S:hay?o.filter(x=>x[0]<2):o}}
let Q='',N=100,tq=0;
/** Todas las de una clase, o las que salen al buscar, de cerca a lejos. Sin posición, primero lo más conocido. */
const todas=()=>{const p=PRN.ultima(),b=Q.trim()?busca(Q):null,R=(b?b.S:L.filter(s=>s.g===g).map(s=>[0,s])).map(([n,s])=>({n,s,d:p?km([p.lon,p.lat],s.p):null}));return{b,R:R.sort((x,y)=>x.n-y.n||(p?x.d-y.d:peso(y.s)-peso(x.s)))}};
const sitio=s=>{const v=PV[s.pv]?.[0]||'',m=s.mu||'';return m&&v&&llano(m)!==llano(v)?`${m} (${v})`:m||v};
const pendiente=b=>{const F=(b?.pv||[]).filter(k=>D.falta?.includes(k)).map(k=>PV[k][0]);return F.length?`<p class="mut avf">El servidor todavía no ha terminado de repasar ${F.length>1?F.slice(0,-1).join(', ')+' y '+F.at(-1):F[0]}. Pueden faltar paradas: se van añadiendo cada noche.</p>`:''};
const filas=(R,a,b)=>R.slice(a,b).map(x=>filaS(x.s,x.d===null?'':lejos(x.d),true)).join('');
const masB=R=>R.length>N?`<button class="w" id="sitmas" data-a="sitmas">Cargar más<small> (quedan ${n0(R.length-N)})</small></button>`:'';
function result(){const{b,R}=todas(),n=R.length;return(b?'':sel())+`<p class="mut" id="sitn" role="status">${b?n?`${n0(n)} ${n===1?'parada':'paradas'}${PRN.ultima()?', de más cerca a más lejos':''}.`:`No encuentro ninguna parada con «${esc(Q.trim())}».`:`${n0(n)} ${g==='ver'?'lugares':'sitios para comer o beber'}${PRN.ultima()?', de más cerca a más lejos':''}.`}</p>${pendiente(b)}${!n&&b&&!pendiente(b)&&D.hechas<D.zonas?`<p class="mut avf">El servidor lleva completas ${D.hechas} de ${D.zonas} comunidades y sigue cada noche: puede que esté en una de las que faltan.</p>`:''}<div id="sitl">${filas(R,0,N)}</div>${masB(R)}`}

/* ---------- pintar ---------- */
const tarjeta=(s,tx)=>`<button class="id${s.foto?'':' sf '+s.g}" data-a="sitio" data-v="${esc(s.id)}">${s.foto?img(s):i(I[s.g==='comer'?'mesa':'lugar'])}<span class="idt"><span>${esc(clase(s))}</span>${sello(s)?`<span>${sello(s)}</span>`:''}</span><span class="idn"><b>${esc(s.n)}</b><small>${esc(tx)}</small></span></button>`;
const filaS=(s,tx,donde)=>`<button class="it" data-a="sitio" data-v="${esc(s.id)}"><span class="map th sth ${s.g}">${s.foto?img(s):i(I[s.g==='comer'?'mesa':'lugar'])}</span><span class="g"><b>${esc(s.n)}</b><br><span class="mut">${[clase(s),sello(s),donde&&sitio(s),tx].filter(Boolean).map(esc).join(', ')}</span></span></button>`;
const sel=()=>`<div class="seg">${Object.entries(G).map(([k,t])=>`<button data-a="sitg" data-v="${k}" aria-pressed="${g===k}">${t}</button>`).join('')}</div>`;
const nada=t=>`<p class="mut">${t==='comer'?'Todavía no tengo bares ni restaurantes moteros':'Todavía no tengo lugares'} por aquí. La lista crece cada noche.</p>`;
const enYo=()=>{if(!hayL())return'';Q='';N=100;const p=PRN.ultima();
  if(!p)return`<section class="card"><h2>Paradas cerca de ti</h2><p class="mut" style="margin:4px 0 12px">Lugares que ver y bares moteros cerca de donde estás. Tu posición no sale del móvil.</p><button class="go w" data-a="sitgps"${pide?' disabled':''}>${pide?'Buscando tu posición…':'Ver paradas cerca de mí'}</button>${mal?`<p class="err" role="alert">${mal}</p>`:''}</section>`;
  const c=cerca([p.lon,p.lat],g);return`<section class="card"><div class="hd"><h2>Paradas cerca de ${p.name&&p.name!=='Mi posición'?esc(p.name):'ti'}</h2><button class="txt" data-go="sitios">Ver todas</button></div>${sel()}${c.length?`<div class="ids">${c.map(x=>tarjeta(x.s,lejos(x.d))).join('')}</div>`:nada(g)}</section>`};
V.sitios=()=>bar('Paradas')+`<section class="card"><input type="search" id="sitq" value="${esc(Q)}" placeholder="Castillo en Burgos" aria-label="Buscar paradas por tipo, nombre, pueblo o provincia" autocomplete="off" enterkeyhint="search" maxlength="80">${PRN.ultima()?'':`<button class="go w" style="margin-top:10px" data-a="sitgps"${pide?' disabled':''}>${pide?'Buscando tu posición…':'Ordenar por cercanía'}</button>${mal?`<p class="err" role="alert">${mal}</p>`:''}`}<div id="sitr">${result()}</div></section><p class="mut" style="padding:0 20px">${D.zonas&&D.hechas<D.zonas?`El servidor lleva completas ${D.hechas} de ${D.zonas} comunidades y sigue cada noche.`:'El servidor las repasa cada noche.'} Datos: © colaboradores de OpenStreetMap, Wikidata y Wikipedia. Municipios: IGN. Las distancias son en línea recta.</p>`;
V.sitios.after=()=>{const e=raiz.querySelector('#sitq');e.addEventListener('input',()=>{clearTimeout(tq);tq=setTimeout(()=>{if(!e.isConnected)return;Q=e.value;N=100;raiz.querySelector('#sitr').innerHTML=result()},150)});e.addEventListener('keydown',q=>{if(q.key==='Enter')e.blur()})};
const notas=s=>[s.alt&&!/m de altitud/.test(s.tx)?`Está a ${n0(s.alt)} m.`:'',s.and?`Desde donde se deja la moto se andan unos ${s.and<1000?n0(s.and)+' m':n1(s.and/1000)+' km'}.`:'',s.meses?'Con nieve puede estar cortado.':''].filter(Boolean).join(' ');
const fte=s=>s.f?.u&&/^https?:/.test(s.f.u)?`${s.m===1?'Lo recomiendan en':'Fuente:'} <a href="${esc(s.f.u)}" target="_blank" rel="noopener">${esc(s.f.n)}</a>.`:'';
V.sitio=id=>{const s=una(id);if(!s)return bar('Parada')+'<section class="card vac"><p>Esta parada ya no está en la lista.</p></section>';const p=PRN.ultima(),come=s.g==='comer';
  return bar(s.n)+`<section class="card" style="padding:0;overflow:hidden">${s.foto?`<span class="map wide">${img(s)}</span>`:''}<div class="pad"><span class="tag" style="margin:0">${esc(clase(s))}</span>${sello(s)?` <span class="tag" style="margin:0">${sello(s)}</span>`:''}${sitio(s)?` <span class="tag" style="margin:0">${esc(sitio(s))}</span>`:''}${p?` <span class="tag" style="margin:0">${lejos(km([p.lon,p.lat],s.p))}</span>`:''}
  <p style="margin-top:12px">${esc(s.tx||'')}</p>${notas(s)?`<p style="margin-top:8px">${notas(s)}</p>`:''}${come&&s.para?.length?`<p style="margin-top:8px"><b>Para:</b> ${s.para.map(x=>PARA[x]?.toLowerCase()).filter(Boolean).join(', ')}.</p>`:''}<p class="mut" style="margin-top:10px">${fte(s)} ${cred(s)}</p></div></section>
  ${come?`<section class="card"><p class="mut">No sé el horario ni si hoy abren. ${s.tel?'Llama antes de ir, sobre todo si sois grupo.':'Compruébalo antes de ir.'}</p>${s.tel?`<a class="bt" href="tel:${esc(s.tel.replace(/[^\d+]/g,''))}">Llamar al ${esc(s.tel)}</a>`:''}${s.web&&/^https?:/.test(s.web)?`<a class="bt" href="${esc(s.web)}" target="_blank" rel="noopener">Ver su web</a>`:''}</section>`:''}
  <section class="card"><button class="w" data-a="sitsuma" data-v="${esc(id)}">Añadir a la ruta que tengo en el planificador</button>${PRN.grupo?.hay?`<button class="w" style="margin-top:10px" data-a="sitgrupo" data-v="${esc(id)}">Proponérsela al grupo</button>`:''}</section>
  <div class="dock"><button class="go w" data-a="sitlleva" data-v="${esc(id)}">Llévame aquí</button></div>`};
/** Para la ficha de una ruta: lo que hay por el camino. */
const ruta=c=>{if(!hayL()||!c||c.length<2)return'';const R=porRuta(c,g,12),otra=R.length||porRuta(c,g==='ver'?'comer':'ver',1).length;return otra?`<section class="card"><h2 style="margin-bottom:10px">Paradas por el camino</h2>${sel()}${R.length?`<div class="ids">${R.map(x=>tarjeta(x.s,desvio(x.d,x.k))).join('')}</div>`:nada(g)}</section>`:''};

/* ---------- en el planificador ---------- */
const linea=()=>A().legs.flatMap(l=>l.c),oDe=s=>{const[lon,lat]=s.llega||s.p;return{lon,lat,name:s.n.slice(0,80),lug:1}};
const suma=s=>{const o=oDe(s);return PRN.pon.suma(s.g==='comer'&&(s.para||[]).includes('comer')?'lunch':'poi',o)};
function lista(){const c=linea(),R=porRuta(c,g);A().tip(`<b>Paradas por el camino</b><div class="seg" style="margin:10px 0">${Object.entries(G).map(([k,t])=>`<button data-sit="g" data-v="${k}" aria-pressed="${g===k}">${t}</button>`).join('')}</div>${R.map(x=>`<div class="place"><div><b>${esc(x.s.n)}</b><small>${[clase(x.s),sello(x.s),desvio(x.d,x.k)].filter(Boolean).map(esc).join(', ')}</small></div><button data-sit="ver" data-v="${esc(x.s.id)}">Ver</button></div>`).join('')||`<p>${g==='comer'?'No tengo bares ni restaurantes moteros a menos de 6 km de esta ruta.':'No tengo lugares a menos de 3 km de esta ruta.'} La lista crece cada noche.</p>`}<p class="mut">Las distancias a la ruta son en línea recta.</p><button data-a="tipx">Cerrar</button>`)}
function ficha(s,vuelve){A().tip(`${s.foto?`<span class="sfo">${img(s)}</span>`:''}<b>${esc(s.n)}</b><p class="mut">${[clase(s),sello(s)].filter(Boolean).map(esc).join(', ')}</p><p>${esc(s.tx||'')} ${notas(s)}</p>${s.g==='comer'?'<p class="mut">No sé el horario: compruébalo antes de ir.</p>':''}<p class="mut">${fte(s)} ${cred(s)}</p>${s.tel||s.web?`<p>${s.tel?`<a href="tel:${esc(s.tel.replace(/[^\d+]/g,''))}">${esc(s.tel)}</a>`:''}${s.tel&&s.web?', ':''}${s.web&&/^https?:/.test(s.web)?`<a href="${esc(s.web)}" target="_blank" rel="noopener">su web</a>`:''}</p>`:''}<div class="opts"><button class="go" data-sit="suma" data-v="${esc(s.id)}">Añadir a la ruta</button><button data-sit="lleva" data-v="${esc(s.id)}">Llévame aquí<small>Ruta nueva desde donde estás</small></button></div>${vuelve?'<button data-sit="ruta" style="width:100%;margin-bottom:8px">Volver a la lista</button>':''}<button data-a="tipx">Cerrar</button>`)}
const AC={ruta:lista,g(v){g=v;lista()},ver(v){ficha(una(v),true)},suma(v){suma(una(v))},lleva(v){PRN.pon.lleva(oDe(una(v)))}};
document.addEventListener('click',e=>{const b=e.target.closest('[data-sit]');if(b&&A()?.ready)AC[b.dataset.sit]?.(b.dataset.v)});
/** Dibujos del mapa: círculo naranja para comer y azul para ver; con aro amarillo, los moteros. */
const dibujo=(k,mot)=>{const c=document.createElement('canvas');c.width=c.height=60;const x=c.getContext('2d');x.beginPath();x.arc(30,30,24,0,7);x.fillStyle=k==='comer'?'#c4460e':'#0b4ea2';x.fill();x.lineWidth=5;x.strokeStyle=mot?'#ffcc00':'#fff';x.stroke();x.translate(13.200,13.200);x.scale(1.400,1.400);x.strokeStyle='#fff';x.lineWidth=2.200;x.lineCap=x.lineJoin='round';for(const m of I[k==='comer'?'mesa':'lugar'].matchAll(/ d="([^"]+)"/g))x.stroke(new Path2D(m[1]));return x.getImageData(0,0,60,60)};
let visible=true;try{visible=localStorage.getItem('planrutero-paradas')!=='0'}catch{}
const pintaMapa=()=>{const m=A()?.map,d={type:'FeatureCollection',features:L.map(s=>({type:'Feature',properties:{id:s.id,k:s.g+(s.m===2?'-m':''),o:-peso(s)},geometry:{type:'Point',coordinates:s.p}}))};if(!m||!m.isStyleLoaded()&&!m.getSource('route'))return;
  if(m.getSource('sit'))return m.getSource('sit').setData(d);for(const[k,q]of[['ver',0],['comer',0],['comer-m',1],['ver-m',1]])m.addImage('sit-'+k,dibujo(k.split('-')[0],q),{pixelRatio:2});
  m.addSource('sit',{type:'geojson',data:d});m.addLayer({id:'sit',type:'symbol',source:'sit',minzoom:8,layout:{visibility:visible?'visible':'none','icon-image':['concat','sit-',['get','k']],'icon-size':['interpolate',['linear'],['zoom'],8,.6,13,1.05],'symbol-sort-key':['get','o'],'icon-padding':3}});
  const l=document.querySelector('#lay label.chk');if(l&&!document.querySelector('#l-sit')){const e=document.createElement('label');e.className='chk';e.innerHTML=`<input type="checkbox" id="l-sit" ${visible?'checked':''}><svg viewBox="0 0 24 24" style="background:#c4460e" aria-hidden="true"><circle cx="12" cy="12" r="5" fill="none" stroke="#ffcc00" stroke-width="3"/></svg>Paradas y bares moteros`;l.before(e);e.querySelector('input').addEventListener('change',q=>{visible=q.target.checked;try{localStorage.setItem('planrutero-paradas',visible?'1':'0')}catch{}m.setLayoutProperty('sit','visibility',visible?'visible':'none')})}};

async function situa(){if(pide)return;pide=true;mal='';pinta(1);try{await PRN.donde()}catch(e){mal=e?.code===1?'PlanRutero no tiene permiso para usar la ubicación. Actívalo en los ajustes del móvil.':'No encuentro tu posición. Comprueba que la ubicación está encendida.'}pide=false;pinta(1)}
Object.assign(X,{sitio:id=>ir('sitio',id),sitg(v){g=v;N=100;pinta(2)},sitmas(){const{R}=todas(),a=N;N+=100;raiz.querySelector('#sitl').insertAdjacentHTML('beforeend',filas(R,a,N));const m=raiz.querySelector('#sitmas'),h=masB(R);if(h)m.outerHTML=h;else m.remove();raiz.querySelectorAll('#sitl>.it')[a]?.focus({preventScroll:true})},sitgps:situa,sitlleva(id){ver(false);PRN.pon.lleva(oDe(una(id)))},
  sitsuma(id){if(!PRN.pon.hay())return A().say('Primero empieza una ruta en Planificar. Luego podrás añadirle paradas.');ver(false);suma(una(id))},
  sitgrupo(id){const s=una(id);PRN.grupo.propone(`¿Paramos en «${s.n}»? ${s.tx||''}`.slice(0,260))}});
PRN.sitios={enYo,ruta,porRuta,cerca,una,
  /** Bares y restaurantes moteros a menos de r km de un punto, los mejores primero. */
  comer:(p,r)=>L.filter(s=>s.g==='comer'&&ahora(s)).map(s=>({...s,d:km(p,s.p)})).filter(s=>s.d<=r).sort((a,b)=>a.d-peso(a)-(b.d-peso(b))).slice(0,12),pinta:pintaMapa,trae,
  /** El botón de la ficha de la ruta, en el planificador. */
  boton:()=>{if(!hayL())return'';const c=linea();if(c.length<2)return'';const a=porRuta(c,'ver').length,b=porRuta(c,'comer').length;return`<button data-sit="ruta" style="width:100%;margin:8px 0">Paradas por el camino<small>${a+b?`${a} ${a===1?'lugar':'lugares'} y ${b} para comer o tomar algo`:'Lugares que ver y bares moteros'}</small></button>`},
  tap(e){const m=A().map;if(!visible||!m.getLayer('sit'))return false;const p=e.point,f=m.queryRenderedFeatures([[p.x-12,p.y-12],[p.x+12,p.y+12]],{layers:['sit']})[0],s=f&&una(f.properties.id);if(!s)return false;ficha(s);return true},
  async arranca(){mira(raiz);const t=document.querySelector('#tip');if(t)mira(t);D=await K.get1(CL).catch(()=>null)||D;if(Object.keys(D.s).length)repinta();await trae();setInterval(()=>{if(!document.hidden)trae()},216e5);
    // al volver a la aplicación se mira otra vez por dónde andas, si ya habías dado permiso
    document.addEventListener('visibilitychange',()=>{if(!document.hidden&&PRN.ultima())PRN.donde().then(()=>pinta(1)).catch(()=>{})})}};
}
