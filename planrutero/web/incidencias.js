// Incidencias en la ruta. En marcha solo se marca el sitio con un botón (TrailSync y, cuando lo tenga, Rodybook); aquí se pregunta qué pasó, se enseñan en
// el mapa y se avisa si una ruta pasa por alguna. El servidor (servidor/incidencias.py) decide quién ve cada una y cuándo caducan. Sin conexión, lo
// marcado se lee de la salida guardada en el móvil y lo contestado espera aquí. Se carga después de sitios.js.
{
const{V,X,K,A,ir,pinta,bar,i,I,dia,n1,yo,mapa,ver,es,act,xy,raiz,a:tab}=PRN.casa,esc=K.esc,url=PRN.grupo.pz.url,CL='cfg/incid',CM='cfg/incid-mio',DIA=864e5;
// nombre, días que dura desde la última vez que alguien la vio (los mismos que DIAS en el servidor), cómo se pregunta si sigue, y dibujo
const TIPOS={
 cortado:['Tramo cortado',90,'¿Sigue cortado?','<circle cx="12" cy="12" r="9"/><path d="M7 12h10"/>'],
 arbol:['Árbol caído',60,'¿Sigue el árbol en medio?','<path d="M2 12.500h6M8 6l7 6.500L8 19zM13 8l8 4.500-8 4.500"/>'],
 desprendimiento:['Desprendimiento',90,'¿Siguen las piedras en el camino?','<path d="M3 3l6 6 2 6 4 6H3z"/><circle cx="15" cy="7" r="2"/><circle cx="19" cy="13" r="2.300"/><circle cx="19.500" cy="20" r="1.300"/>'],
 barro:['Mucho barro',14,'¿Sigue con mucho barro?','<path d="M12 3c2.500 3.500 4 5.300 4 7.500a4 4 0 0 1-8 0C8 8.300 9.500 6.500 12 3zM3 18c2-2 4-2 6 0s4 2 6 0 4-2 6 0M5 21.500h14"/>'],
 vado:['Vado o río crecido',7,'¿Sigue crecido?','<path d="M3 9c2-2 4-2 6 0s4 2 6 0 4-2 6 0M3 14c2-2 4-2 6 0s4 2 6 0 4-2 6 0M3 19c2-2 4-2 6 0s4 2 6 0 4-2 6 0M12 2v3"/>'],
 piso:['Piso roto o zanjas',90,'¿Sigue el piso roto?','<path d="M2 9h6l2 4-2 3 4 4 4-5-2-3 2-3h6"/>'],
 gravilla:['Gravilla o aceite',14,'¿Sigue resbalando?','<path d="M8 3c-1 3 3 4 1 7M15 3c-1 3 3 4 1 7"/><circle cx="5" cy="17" r="1.300"/><circle cx="10" cy="15" r="1.300"/><circle cx="14" cy="19" r="1.300"/><circle cx="19" cy="16" r="1.300"/><circle cx="9" cy="20" r="1.300"/>'],
 hielo:['Hielo o nieve',5,'¿Sigue el hielo o la nieve?','<path d="M12 2v20M3.300 7l17.400 10M20.700 7L3.300 17M9.500 4L12 6.500 14.500 4M9.500 20l2.500-2.500 2.500 2.500"/>'],
 animales:['Animales sueltos',30,'¿Siguen los animales sueltos?','<path d="M7 9C4 9 3 7 3 4M17 9c3 0 4-2 4-5M7 9h10l-1 7-2 4h-4l-2-4z"/><path d="M10 13h.01M14 13h.01"/>'],
 prohibido:['Paso prohibido',365,'¿Sigue prohibido el paso?','<circle cx="12" cy="12" r="9"/><path d="M5.600 5.600l12.800 12.800"/>'],
 otra:['Otra cosa',30,'¿Sigue igual?','<path d="M12 3v11M12 19.500v.01"/>']};
const PEND='<path d="M8 8.500a4 4 0 1 1 5.500 3.700c-1 .4-1.500 1-1.500 2.300M12 19.500v.01"/>';
const nom=x=>x.tipo==='otra'?x.nota:TIPOS[x.tipo][0],hoy=()=>new Date(Date.now()-new Date().getTimezoneOffset()*6e4).toISOString().slice(0,10),fecha=s=>dia(Date.parse(s+'T12:00')/1000,{day:'numeric',month:'long'}),iso=t=>{const d=new Date(t*1000);return new Date(t*1000-d.getTimezoneOffset()*6e4).toISOString().slice(0,10)};
const met=(a,b)=>Math.hypot((a[0]-b[0])*Math.cos((a[1]+b[1])*Math.PI/360),a[1]-b[1])*111195;

/* ---------- datos: D lo que dice el servidor; M lo marcado en este móvil (m) y lo contestado que aún no ha llegado (r) ---------- */
let D=null,M=null,viejo=false,yendo=null;
const nuevoD=()=>({yo:yo().id,l:[],pend:[],pasa:[]}),nuevoM=()=>({yo:yo().id,m:{},r:{},leidas:[]}),guarda=()=>K.put(CM,M).catch(()=>{});
const saca=async()=>{if(D?.yo!==yo().id){const d=await K.get1(CL).catch(()=>null);D=d?.yo===yo().id?d:nuevoD()}if(M?.yo!==yo().id){const m=await K.get1(CM).catch(()=>null);M=m?.yo===yo().id?m:nuevoM()}};
/** Las marcas de un GPX, como las numera el servidor, con el trozo de recorrido de alrededor. */
function marcas(id,g){const o=[],c=g.slice(0,g.search(/<trk\b/)>>>0);for(const m of c.matchAll(/<wpt\b([^>]*)>([\s\S]*?)<\/wpt>/g)){if(!/<type>\s*incidencia\s*</.test(m[2]))continue;const q=k=>parseFloat(new RegExp(`\\b${k}="([^"]+)"`).exec(m[1])?.[1]),p=[q('lon'),q('lat')],t=Date.parse(/<time>\s*([^<\s]+)/.exec(m[2])?.[1])/1000,k=/<moto:incident\b[^>]*\bkind="(\w+)"/.exec(m[2])?.[1];if(!p.every(isFinite)||!isFinite(t))continue;
  o.push({clave:`${id}-${o.length+1}`,salida:id,p,t,pista:TIPOS[k]?k:null});if(o.length===60)break}
 if(o.length){const T=[...g.matchAll(/<trkpt\b[^>]*>/g)].map(m=>[+/lon="([^"]+)"/.exec(m[0])?.[1],+/lat="([^"]+)"/.exec(m[0])?.[1]]);for(const x of o){const l=T.filter(q=>met(q,x.p)<450),n=Math.ceil(l.length/60);x.l=l.filter((_,j)=>j%n===0)}}return o}
/** Las salidas que el servidor aún no tiene se leen del móvil, para poder contestar sin cobertura. */
async function lee(){let N=[];try{N=JSON.parse(window.PRNative?.rides?.()||'[]').filter(l=>l.yo===yo().id)}catch{}
 const sabe=id=>!viejo&&D.sal?.includes(id);for(const[k,x]of Object.entries(M.m))if(sabe(x.salida))delete M.m[k];
 for(const l of N)if(!sabe(l.id)&&!M.leidas.includes(l.id))try{for(const x of marcas(l.id,await K.nat('rideGpx',l.id)))if(!Object.values(M.m).some(y=>y.salida!==x.salida&&Math.abs(y.t-x.t)<120&&met(y.p,x.p)<150))M.m[x.clave]=x;M.leidas.push(l.id)}catch{}
 M.leidas=M.leidas.filter(i=>N.some(l=>l.id===i));await guarda()}
const trae=()=>yendo??=(async()=>{try{if(!yo().name)return;await saca();const a=firma();
  if(K.hay())try{const pon=d=>{D={...d,yo:yo().id,sal:D.sal}};pon(await K.http('GET',url('/incidencias')));viejo=false;
    for(const[k,x]of Object.entries(M.r)){const b=JSON.stringify(x.b);try{pon(await K.http('PUT',url('/incidencias/'+encodeURIComponent(k)),b))}catch(e){if(!(e.s>=400&&e.s<500)||e.s===401)throw e}
      if(JSON.stringify(M.r[k]?.b)===b)delete M.r[k];if(M.m[k])M.m[k].x=1}
    // las salidas que ya tiene el servidor: sus marcas vienen de allí
    D.sal=(await K.http('GET','/api/salidas').catch(()=>[])).filter(s=>s.by===yo().id).map(s=>s.id);await K.put(CL,D).catch(()=>{})}catch(e){if(e.s===404)viejo=true}
  await lee();if(firma()!==a)cambia()}catch(e){console.error('incidencias',e)}finally{yendo=null}})();
const firma=()=>JSON.stringify([D,M?.m,M?.r]),cambia=()=>{if(PRN.portada.on)pinta(1);pintaMapa()};

/** Las que están en marcha, contando lo contestado que aún no ha salido del móvil. */
const vivas=()=>{if(!D||!M)return[];const o=D.l.filter(x=>!M.r[x.clave]).map(x=>{const r=M.r[x.n]?.b.e;return r==='no'?null:{...x,id:x.clave||String(x.n),...(r==='si'?{visto:hoy(),fin:iso(Date.now()/1000+TIPOS[x.tipo][1]*86400)}:{})}});
 for(const[k,x]of Object.entries(M.r))if(TIPOS[x.b.tipo])o.push({id:k,clave:k,salida:x.salida,t:x.b.t,p:x.b.p,tipo:x.b.tipo,nota:x.b.nota,dia:iso(x.b.t),visto:iso(x.b.t),fin:iso(x.b.t+TIPOS[x.b.tipo][1]*86400),si:0,sola:true,espera:1,l:x.l});
 return o.filter(x=>x&&TIPOS[x.tipo]&&x.fin>=hoy())};
const pend=()=>{if(!D||!M)return[];const S=new Set([...D.pend,...D.l].map(x=>x.clave));return[...D.pend,...Object.values(M.m).filter(x=>!x.x&&!S.has(x.clave))].filter(x=>!M.r[x.clave]).sort((a,b)=>a.t-b.t)};
const una=id=>vivas().find(x=>x.id===String(id)),pasa=()=>(D?.pasa||[]).filter(q=>!M.r[q.n]).map(q=>({...q,x:vivas().find(x=>x.n===q.n)})).filter(q=>q.x);
const apunta=async(k,x)=>{M.r[k]=x;await guarda();cambia();if(yendo)await yendo;trae()};

/* ---------- la pregunta ---------- */
let hechos=[],otra=false,txt='';
const pueblo=p=>{const t=PRN.nearTowns(A().towns||[],[p]).map(t=>[met([t[1],t[2]],p),t[0]]).sort((a,b)=>a[0]-b[0])[0];return t&&t[0]<12e3?`, cerca de ${t[1]}`:''};
const cuando=t=>`el ${dia(t,{weekday:'long',day:'numeric',month:'long'})} a las ${new Date(t*1000).toLocaleTimeString('es',{hour:'2-digit',minute:'2-digit'})}`;
const dib=(k,c='')=>`<svg class="ii ${c}" viewBox="0 0 24 24" aria-hidden="true"><g fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${k==='pend'?PEND:TIPOS[k][3]}</g></svg>`;
/** Algo menos de un kilómetro alrededor del sitio, con el recorrido si se conoce. */
const senal=(x,y)=>`<path d="M${x} ${y-46}l46 46-46 46-46-46z" fill="#ffcc00" stroke="#14181d" stroke-width="8" stroke-linejoin="round"/><path d="M${x} ${y-20}v20m0 17v1" stroke="#14181d" stroke-width="10" stroke-linecap="round"/>`;
const marco=c=>{const d=.0045/Math.cos(c[1]*Math.PI/180);return[[c[0]-d,c[1]],[c[0]+d,c[1]]]};
const plano=(p,l,c=p)=>{const L=marco(c),[x,y]=xy(L,p),P=(l||[]).map(q=>xy(L,q).map(v=>v.toFixed(0)).join()).join(' ');return mapa(L,'la ruta','wide').replace(/points="[^"]*"/g,`points="${P}"`).replace(/<circle[^>]*>/g,'').replace('</svg>',senal(x,y)+'</svg>')};
const QUE='El grupo lo verá en el mapa. No se dice quién avisó.';
const elige=(k,pi,x,a='incdi',vale=()=>true)=>`<div class="inq">${Object.entries(TIPOS).filter(([,q])=>vale(q)).map(([t,q])=>`<button data-a="${a}" data-v="${t}" data-k="${k}" aria-pressed="${otra?t==='otra':t===pi}">${dib(t)}<span>${q[0]}</span></button>`).join('')}</div>
 ${otra||x.tipo==='otra'?`<label for="inctx">Cuéntalo en pocas palabras</label><input type="text" id="inctx" maxlength="120" placeholder="Por ejemplo: valla sin señalizar" value="${esc(txt||x.nota||'')}"><p class="err" id="ince" role="alert"></p><button class="go w" style="margin-top:12px" data-a="incotra" data-k="${k}">Guardar</button>`:''}`;
V.incid=k=>{const P=pend(),S=pasa(),n=hechos.length,tot=n+P.length+S.length,cab=(x,l,tag,t,tx)=>`<section class="card" style="padding:0;overflow:hidden">${plano(x,l)}<div class="pad">${tag?`<span class="tag" style="margin:0 0 8px">${tag}</span>`:''}<h2>${t}</h2><p class="mut">${tx}</p></div></section>`,num=tot>1?`Punto ${n+1} de ${tot}`:'';
 const o=k&&una(k),x=k?o:P[0],ant=!k&&n?`<p style="text-align:center"><button class="txt" data-a="incant">Cambiar la anterior</button></p>`:'';
 if(x){const pi=x.tipo||x.pista;return bar('Incidencias')+cab(x.p,x.l,num&&!k?num:'','¿Qué pasó aquí?',`Lo marcaste ${esc(cuando(x.t)+pueblo(x.p))}.`)+`<section class="card">${elige(esc(x.clave),pi,x)}
 <p class="mut" style="margin-top:12px">${QUE}</p></section><p style="text-align:center"><button class="txt del" data-a="incdi" data-v="nada" data-k="${esc(x.clave)}">${k?'Quitarla del mapa':'Nada, fue sin querer'}</button></p>${ant}`}
 if(!k&&S.length){const{x:q,t,l,n:id}=S[0];return bar('Incidencias')+cab(q.p,l,num,TIPOS[q.tipo][2],`${q.tipo==='otra'?`Alguien avisó: «${esc(q.nota)}».`:`Hay un aviso de «${TIPOS[q.tipo][0].toLowerCase()}» del ${fecha(q.visto)}.`} Pasaste ${esc(cuando(t)+pueblo(q.p))}.`)+`<section class="card inr"><button class="w" data-a="incsi" data-e="si" data-v="${id}">Sí, sigue</button><button class="w" data-a="incsi" data-e="no" data-v="${id}">Ya no está</button><button class="w" data-a="incsi" data-e="nose" data-v="${id}">No me fijé</button><p class="mut">Si ya no está, se quita del mapa de todos.</p></section>${ant}`}
 return bar('Incidencias')+`<section class="card vac"><h2>${k?'Esta incidencia ya no está':n?'Listo, gracias':'No hay nada que contestar'}</h2><p class="mut">${k?'Ha caducado o alguien ha dicho que ya no sigue.':n?viejo?'Queda guardado en el móvil. Se mandará al grupo cuando se actualice el servidor.':Object.keys(M.r).length?'Está guardado en el móvil. Llega al grupo en cuanto haya conexión.':'El grupo verá los avisos en el mapa de Planificar. Lo que está a menos de un kilómetro de donde alguien empieza o acaba sus salidas solo lo ve quien lo marcó.':'Cuando marques un punto con el botón del GPS, aquí te preguntaré qué pasó.'}</p><button data-a="atras">Volver</button></section>${ant}`};
const otro=()=>{otra=false;txt='';pinta()};
/** Contesta por una marca: la primera vez o para cambiarla. */
const dice=(k,tipo,nota='')=>{const x=pend().find(q=>q.clave===k)||una(k);if(!x)return pinta(2);const ed=act()[1];if(!ed)hechos.push({k,x});apunta(k,{salida:x.salida,l:x.l,b:{tipo,nota,p:x.p,t:x.t}});ed?(otra=false,txt='',X.atras()):otro()};
Object.assign(X,{
 incpreg(){hechos=[];otra=false;txt='';ir('incid')},incver(k){otra=false;txt='';ir('incid',k)},
 incdi(t,e){if(t==='otra'){otra=true;pinta(2);const q=raiz.querySelector('#inctx');q?.focus();return}dice(e.dataset.k,t)},
 incotra(_,e){const q=raiz.querySelector('#inctx').value.replace(/\s+/g,' ').trim();if(!q){raiz.querySelector('#ince').textContent='Escribe qué pasó.';return}e.dataset.k?dice(e.dataset.k,'otra',q):guardaAp('otra',q)},
 incsi(n,e){hechos.push({n});apunta(n,{b:{e:e.dataset.e}});otro()},
 // vuelve a preguntar la última: si aún no ha salido del móvil se borra la respuesta, y si ya salió se manda la nueva encima
 incant(){const h=hechos.pop();if(!h)return;if(h.n){if(M.r[h.n])delete M.r[h.n];else if(una(h.n))return ir('incid1',h.n);guarda();return otro()}
  otra=false;txt='';if(una(h.k))return ir('incid',h.k);if(D.pend.some(q=>q.clave===h.k))delete M.r[h.k];else{M.m[h.k]={...h.x,x:0};delete M.r[h.k]}guarda();otro()}});
V.incid1=n=>{const q=una(n);return bar('Incidencias')+(q?`<section class="card inr"><h2>${TIPOS[q.tipo][2]}</h2><p class="mut">${esc(nom(q))}, aviso del ${fecha(q.visto)}${esc(pueblo(q.p))}.</p>${[['si','Sí, sigue'],['no','Ya no está']].map(([e,t])=>`<button class="w" data-a="incre" data-e="${e}" data-v="${n}">${t}</button>`).join('')}</section>`:'<section class="card vac"><p>Esta incidencia ya no está.</p></section>')};
X.incre=(n,e)=>{hechos.push({n});apunta(n,{b:{e:e.dataset.e}});X.atras()};

/* ---------- apuntarla después: se toca en el mapa de la salida dónde fue ---------- */
let ap=null;
/** El recorrido con horas: [lon, lat, segundos, km]. */
const puntos=g=>{const o=[];let k=0;for(const m of g.matchAll(/<trkpt\b([^>]*)>([\s\S]*?)<\/trkpt>/g)){const p=[+/lon="([^"]+)"/.exec(m[1])?.[1],+/lat="([^"]+)"/.exec(m[1])?.[1]],t=Date.parse(/<time>([^<]+)/.exec(m[2])?.[1])/1000,a=o.at(-1);if(!p.every(isFinite)||!isFinite(t))continue;if(a){const d=met(a,p);if(d<5)continue;k+=d/1000}o.push([...p,t,k])}return o};
const edad=t=>(Date.now()/1000-t)/86400;
V.incap=()=>{const b=bar('Apuntar una incidencia');if(!ap)return b;if(ap.mal)return b+`<section class="card vac"><h2>No tengo el recorrido</h2><p class="mut">Para apuntarla hace falta bajar la salida una vez. Prueba cuando haya conexión con el servidor.</p><button data-a="atras">Volver</button></section>`;if(!ap.P)return b+'<section class="card vac"><div class="girar"></div><p class="mut">Bajando el recorrido…</p></section>';
 const{P,G,j}=ap,p=P[j],viejos=Object.values(TIPOS).some(q=>q[1]<edad(p?.[2]??P[0][2])),s=p&&xy(G,p),g=mapa(G,'la ruta').replace('</svg>',(s?senal(...s):'')+'</svg>');
 return b+`<section class="card" style="padding:0;overflow:hidden"><div data-apm="g">${g}</div><div class="pad"><h2>${p?'¿Es aquí?':'¿Dónde fue?'}</h2><p class="mut">${p?`Km ${n1(p[3])}, ${esc(cuando(p[2])+pueblo(p))}.`:'Toca en el mapa el sitio, más o menos. Luego lo afinas de cerca.'}</p></div></section>
 ${p?`<section class="card" style="padding:0;overflow:hidden"><div data-apm="c">${plano(p,ap.l,ap.c)}</div><div class="pad"><p class="mut">Toca para moverlo, o usa los botones.</p><div class="two" style="margin-top:10px"><button data-a="incmu" data-v="-.1">100 m antes</button><button data-a="incmu" data-v=".1">100 m después</button></div></div></section>
 <section class="card"><h2 style="margin-bottom:12px">¿Qué pasó?</h2>${elige('','',{},'incapdi',q=>q[1]>=edad(p[2]))}<p class="mut" style="margin-top:12px">${QUE}${viejos?' No salen las que ya habrían caducado.':''}</p></section>`:''}`};
/** Pone la marca en el punto j del recorrido; el mapa de cerca solo se mueve si se sale del centro. */
const pon=j=>{const p=ap.P[ap.j=Math.max(0,Math.min(ap.P.length-1,j))];if(!ap.c||met(ap.c,p)>250)ap.c=[p[0],p[1]];const l=ap.P.filter(q=>met(q,ap.c)<700),n=Math.ceil(l.length/120);ap.l=l.filter((_,i)=>i%n===0);pinta(2)};
raiz.addEventListener('click',e=>{const m=e.target.closest?.('[data-apm]');if(!m||!ap?.P||!es('incap',ap.id))return;const r=m.getBoundingClientRect(),g=m.dataset.apm==='g',F=g?ap.G:marco(ap.c),k=1000/r.width,x=(e.clientX-r.left)*k,y=(e.clientY-r.top)*k+(800-r.height*k)/2;let b=1/0,j=-1;ap.P.forEach((p,i)=>{const[u,v]=xy(F,p),d=(u-x)**2+(v-y)**2;if(d<b){b=d;j=i}});if(j>=0&&b<(g?250:400)**2)pon(j)});
/** Número libre de la salida. Las del botón se numeran desde el 1, así que estas van por el final. */
const libre=id=>{const U=new Set([...D.l,...D.pend,...Object.values(M.m)].map(x=>x.clave).concat(Object.keys(M.r),M.mias||[])),L=[];for(let n=31;n<=60;n++)if(!U.has(`${id}-${n}`))L.push(n);return L.length?`${id}-${L[Math.floor(Math.random()*L.length)]}`:null};
const guardaAp=(tipo,nota='')=>{const p=ap?.P?.[ap.j],k=p&&libre(ap.id);if(!p)return;if(!k)return A().say('Ya no caben más incidencias en esta salida.');const q=[p[0],p[1]],l=ap.P.filter(x=>met(x,q)<450).map(x=>[x[0],x[1]]),n=Math.ceil(l.length/60);(M.mias??=[]).push(k);otra=false;txt='';apunta(k,{salida:ap.id,l:l.filter((_,i)=>i%n===0),b:{tipo,nota,p:q,t:Math.round(p[2])}});ap=null;X.atras()};
Object.assign(X,{async incap(id){const a=ap={id};otra=false;txt='';ir('incap',id);try{await saca();const g=await PRN.portada.gpxLocal(id)??(await K.http('GET',`/api/salidas/${encodeURIComponent(id)}/gpx?yo=${encodeURIComponent(yo().id)}`)).gpx;a.P=puntos(g);if(a.P.length<2)throw Error('corto');const n=Math.ceil(a.P.length/500);a.G=a.P.filter((_,i)=>i%n===0||i===a.P.length-1).map(p=>[p[0],p[1]])}catch(e){a.P=null;a.mal=1}if(es('incap',id))pinta(2)},
 incmu(v){const P=ap.P,h=P[ap.j][3]+ +v;let j=ap.j;while(+v>0?j<P.length-1&&P[j][3]<h:j>0&&P[j][3]>h)j+=Math.sign(v);pon(j)},
 incapdi(t){if(t==='otra'){otra=true;pinta(2);raiz.querySelector('#inctx')?.focus();return}guardaAp(t)}});
const plural=(n,a,b)=>n===1?a:`${n} ${b}`;
const enYo=()=>{const p=pend().length,s=pasa().length;if(!p&&!s)return'';return`<section class="card inc"><div class="hd"><h2>${p?`¿Qué pasó en la ruta?`:'¿Sigue ahí?'}</h2>${dib('pend','am')}</div><p class="mut">${p?`Marcaste ${plural(p,'un punto','puntos')} con el botón de incidencia.${s?` Además, pasaste por ${plural(s,'otro aviso','avisos')} del grupo.`:''}`:`Pasaste por ${plural(s,'un aviso','avisos')} del grupo.`} Son unos segundos.</p><button class="go w" style="margin-top:12px" data-a="incpreg">Contestar</button></section>`};
const salida=(id,ts)=>{if(!id||!M)return'';const P=pend().filter(x=>x.salida===id),L=vivas().filter(x=>x.salida===id);const cabe=edad(ts)<365;if(!P.length&&!L.length&&!cabe)return'';return`<section class="card"><h2>Incidencias</h2>${P.length||L.length?'':'<p class="mut">¿Había algo que avisar y no lo marcaste en el sitio? Apúntalo ahora.</p>'}${L.map(x=>`<button class="it" data-a="incver" data-v="${esc(x.id)}">${dib(x.tipo,'am')}<div><h3>${esc(nom(x))}</h3><p class="mut">Se quita el ${fecha(x.fin)}${x.sola&&!x.espera?'. Solo la ves tú':''}</p></div><span class="ab">Cambiar</span></button>`).join('')}${P.length?`<button class="go w" style="margin-top:12px" data-a="incpreg">${P.length===1?'Falta contar qué pasó en un punto':`Falta contar qué pasó en ${P.length} puntos`}</button>`:''}${cabe?`<button class="w" style="margin-top:12px" data-a="incap" data-v="${esc(id)}">${P.length||L.length?'Apuntar otra':'Apuntar una incidencia'}</button>`:''}</section>`};

/* ---------- en el planificador ---------- */
const linea=()=>A().legs.flatMap(l=>l?.c||[]),RODEO=60;
/** Las que están en la línea de la ruta, con el km en que se pasan. */
const enRuta=(c=linea(),r=40)=>{const o=[];if(c.length<2)return o;let a=1/0,b=1/0,d=-1/0,e=-1/0;for(const[x,y]of c){a=Math.min(a,x);d=Math.max(d,x);b=Math.min(b,y);e=Math.max(e,y)}const L=vivas().filter(x=>x.p[0]>a-.01&&x.p[0]<d+.01&&x.p[1]>b-.01&&x.p[1]<e+.01);if(!L.length)return o;let k=0;const ya=new Set();
 for(let j=1;j<c.length;j++){const p=c[j-1],q=c[j],l=met(p,q);for(const x of L){if(ya.has(x)||Math.abs(x.p[1]-p[1])*111195>l+r)continue;const f=Math.cos(p[1]*Math.PI/180),u=(q[0]-p[0])*f,v=q[1]-p[1],w=u*u+v*v,t=w?Math.max(0,Math.min(1,((x.p[0]-p[0])*f*u+(x.p[1]-p[1])*v)/w)):0;if(met([p[0]+(q[0]-p[0])*t,p[1]+v*t],x.p)<=r){ya.add(x);o.push({x,k:(k+l*t)/1000})}}k+=l}return o};
const rodeo=x=>A().P.inc.findIndex(q=>q.ic&&met([q.lon,q.lat],x.p)<30);
/** Para la ficha de la ruta: por qué avisos pasa y cuáles se están rodeando. */
const aviso=()=>{if(!A())return''; // al abrir con una ruta a medias se dibuja antes de que la aplicación esté lista
 const L=enRuta(),R=vivas().filter(x=>rodeo(x)>=0&&!L.some(l=>l.x.id===x.id)),b=(x,t)=>`<button data-inc="ver" data-v="${esc(x.id)}"><span>${dib(x.tipo)}</span><span>${esc(nom(x))}<small>${t}</small></span></button>`;
 return(L.length?`<div class="warn inw"><b>${L.length===1?'Hay una incidencia en esta ruta':`Hay ${L.length} incidencias en esta ruta`}</b>${L.slice(0,6).map(({x,k})=>b(x,`Km ${n1(k)}, visto el ${fecha(x.visto)}`)).join('')}${L.length>6?`<p>Y ${L.length-6} más, en el mapa.</p>`:''}</div>`:'')+(R.length?`<div class="inw">${R.map(x=>b(x,'La ruta la rodea')).join('')}</div>`:'')};
function ficha(x,seguro){const ruta=linea().length>1,r=rodeo(x)>=0,en=ruta&&enRuta().some(l=>l.x.id===x.id);
 A().tip(`<b class="int">${dib(x.tipo,'am')}${esc(nom(x))}</b><p class="mut">Vista por última vez el ${fecha(x.visto)}${esc(pueblo(x.p))}. Se quita sola el ${fecha(x.fin)} si nadie dice que sigue.</p>${x.espera?'<p class="mut">Aún no ha llegado al grupo: falta conexión.</p>':x.sola?'<p class="mut">Solo la ves tú, porque está cerca de donde alguien empieza o acaba sus salidas.</p>':''}${seguro?`<p>¿Seguro que ya no está? Se quitará del mapa de todos.</p><div class="opts"><button class="go" data-inc="no" data-v="${esc(x.id)}">Sí, quitarla</button><button data-inc="ver" data-v="${esc(x.id)}">No</button></div>`:`<div class="opts">${r?`<button class="go" data-inc="vuelve" data-v="${esc(x.id)}">Volver a pasar por aquí<small style="color:#dce9fa">Ahora la ruta la rodea</small></button>`:en?`<button class="go" data-inc="rodea" data-v="${esc(x.id)}">Rodearla<small style="color:#dce9fa">Busca otro camino</small></button>`:''}${x.clave?`<button data-inc="cambia" data-v="${esc(x.id)}">Cambiarla<small>La marcaste tú</small></button>`:`<button data-inc="si" data-v="${esc(x.id)}">Sigue ahí<small>La he visto hoy</small></button><button data-inc="duda" data-v="${esc(x.id)}">Ya no está</button>`}</div>`}<button data-a="tipx" style="width:100%">Cerrar</button>`)}
const malos=()=>A().legs.some(l=>l?.err&&!l.canc);
const AC={ver(x){ficha(x)},duda(x){ficha(x,1)},
 cambia(x){A().untip();otra=false;txt='';tab('yo');ir('incid',x.id)},
 si(x){apunta(x.n,{b:{e:'si'}});A().untip();A().say('Gracias. Seguirá en el mapa.')},no(x){const k=rodeo(x);apunta(x.n,{b:{e:'no'}});A().untip();A().say('Quitada del mapa.');if(k>=0){PRN.mark();A().P.inc.splice(k,1);A().reroute()}},
 async rodea(x){const a=A(),d=a.total().d,mal=malos();PRN.mark();a.P.inc.push({kind:nom(x),lon:x.p[0],lat:x.p[1],cut:true,r:RODEO,ic:1,fin:x.fin});a.untip();await a.reroute();
  if(malos()&&!mal||enRuta().some(l=>l.x.id===x.id)){const k=rodeo(x);if(k>=0)a.P.inc.splice(k,1);await a.reroute();return a.say('No encuentro otro camino para rodearla. La ruta se queda como estaba.')}
  a.focus();const q=a.total().d-d;a.say(Math.abs(q)<.3?'Ya la rodea, con los mismos kilómetros.':`Ya la rodea. Son ${n1(Math.abs(q))} km ${q>0?'más':'menos'}.`)},
 async vuelve(x){const k=rodeo(x);if(k<0)return;PRN.mark();A().P.inc.splice(k,1);A().untip();await A().reroute();A().focus()}};
document.addEventListener('click',e=>{const b=e.target.closest?.('[data-inc]');if(!b||!A()?.ready)return;const x=una(b.dataset.v);x?AC[b.dataset.inc](x):A().untip()});
/** Rombo amarillo, como las señales de obra. */
const rombo=k=>{const c=document.createElement('canvas');c.width=c.height=68;const x=c.getContext('2d');x.lineJoin=x.lineCap='round';x.beginPath();x.moveTo(34,4);x.lineTo(64,34);x.lineTo(34,64);x.lineTo(4,34);x.closePath();x.fillStyle=k==='pend'?'#fff':'#ffcc00';x.fill();x.lineWidth=5;x.strokeStyle='#14181d';x.stroke();x.translate(18.400,18.400);x.scale(1.300,1.300);x.lineWidth=2.200;
 const e=new DOMParser().parseFromString(`<svg>${k==='pend'?PEND:TIPOS[k][3]}</svg>`,'text/html');for(const q of e.querySelectorAll('path,circle')){x.stroke(q.tagName==='path'?new Path2D(q.getAttribute('d')):(()=>{const r=new Path2D();r.arc(...['cx','cy','r'].map(z=>+q.getAttribute(z)),0,7);return r})())}return x.getImageData(0,0,68,68)};
let visible=true;try{visible=localStorage.getItem('planrutero-incid')!=='0'}catch{}
const pintaMapa=()=>{const m=A()?.map;if(!m||!m.isStyleLoaded()&&!m.getSource('route'))return;const d={type:'FeatureCollection',features:[...vivas(),...pend().map(x=>({id:x.clave,p:x.p,tipo:'pend'}))].map(x=>({type:'Feature',properties:{id:x.id,k:x.tipo},geometry:{type:'Point',coordinates:x.p}}))};
 if(m.getSource('incid'))return m.getSource('incid').setData(d);for(const k of['pend',...Object.keys(TIPOS)])m.addImage('inc-'+k,rombo(k),{pixelRatio:2});
 m.addSource('incid',{type:'geojson',data:d});m.addLayer({id:'incid',type:'symbol',source:'incid',minzoom:6,layout:{visibility:visible?'visible':'none','icon-image':['concat','inc-',['get','k']],'icon-size':['interpolate',['linear'],['zoom'],6,.55,12,1.05],'icon-allow-overlap':true}});
 const l=document.querySelector('#lay label.chk');if(l&&!document.querySelector('#l-incid')){const e=document.createElement('label');e.className='chk';e.innerHTML=`<input type="checkbox" id="l-incid" ${visible?'checked':''}><i style="width:18px;height:18px;margin:0 4px;transform:rotate(45deg);background:#ffcc00;border:2px solid #14181d;border-radius:3px"></i>Incidencias en la ruta`;l.before(e);e.querySelector('input').addEventListener('change',q=>{visible=q.target.checked;try{localStorage.setItem('planrutero-incid',visible?'1':'0')}catch{}m.setLayoutProperty('incid','visibility',visible?'visible':'none')})}};
const tap=e=>{const m=A()?.map;if(!visible||!m?.getLayer('incid'))return false;const p=e.point,f=m.queryRenderedFeatures([[p.x-14,p.y-14],[p.x+14,p.y+14]],{layers:['incid']})[0];if(!f)return false;if(f.properties.k==='pend'){tab('yo');X.incpreg();return true}const x=una(f.properties.id);if(!x)return false;ficha(x);return true};
const antes=PRN.started;PRN.started=()=>{antes?.();pintaMapa()};
PRN.inc={trae,enYo,salida,aviso,tap,vivas,pend};
}
