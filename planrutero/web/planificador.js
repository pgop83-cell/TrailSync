// Trozo de app.js que adaptar.py mete dentro del planificador, en el sitio de la antigua loop(): usa sus variables (P, legs, map, leg…).
// ---------- la ruta se calcula en segundo plano ----------
// Nada espera a la ruta: se sigue contestando y, si cambia algo, lo que se estaba calculando se tira y se empieza con los datos nuevos.
// SL son las paradas de la ruta que se ve (legs), que mientras se calcula no tienen por qué ser ya las de P. P.pend: falta la propuesta entera.
let calc=0,pend=null,SL=null,tocando=false,debe=false;
const hecha=()=>SL?.length===legs.length+1?SL:seqStops();
function marca(t){let e=$('#calc');if(!e){e=document.createElement('div');e.id='calc';e.setAttribute('role','status');$('#busy').after(e)}e.textContent=t;e.hidden=!t;document.body.classList.toggle('calc',!!t)}
/** Lanza un cálculo y tira el anterior. Lo que devuelve acaba cuando acaba el último que se haya pedido. */
function corre(f,propuesta){const a=document.activeElement;if(a&&a!==body&&body.contains(a))a.blur();if(propuesta)P.pend=1;PRN.para();marca('Calculando la ruta…');const q=f(),my=seq;if(!legs.length&&falta())return q;calc=my;draft();draw();refresca();
  return pend=q.catch(e=>{console.error('ruta',e);if(my===seq)say('No he podido calcular la ruta. Cambia algo o inténtalo otra vez.')}).then(r=>{if(my!==seq)return pend;if(calc===my){lista();refresca()}return r})}
const lista=()=>{calc=0;delete P.pend;marca('')};
const plan=()=>corre(plan0,true),reroute=my=>my?traza0(my):P.pend?plan():corre(traza0);
/** Repinta el panel sin quitarle a nadie el botón que está pulsando ni el campo en el que escribe: si hace falta, espera. */
function refresca(){const a=document.activeElement;if(tocando||a&&body.contains(a)&&a.matches('textarea,select,input:not([type=checkbox]):not([type=range])')){debe=true;pintaOtra();return}debe=false;const y=body.scrollTop;render();body.scrollTop=y}
const suelta=()=>{tocando=false;if(debe)refresca()};
document.addEventListener('pointerdown',e=>{tocando=body.contains(e.target);if(!e.target.closest?.('#lay,#layers')&&!$('#lay').hidden){$('#lay').hidden=true;$('#layers').setAttribute('aria-expanded',false)}},true);
document.addEventListener('click',()=>{tocando=false;setTimeout(suelta)},true);document.addEventListener('pointercancel',()=>setTimeout(suelta),true);document.addEventListener('pointerup',()=>setTimeout(suelta,350),true);document.addEventListener('focusout',()=>setTimeout(()=>{if(debe)refresca()},60),true);
/** Sitio que ocupa ahora en P.stops una parada de la ruta que se ve; -1 si ya no está. */
const sitioDe=s=>P.stops.findIndex(x=>x===s||s.id&&x.id===s.id);

// ---------- la línea de la ruta, en colores ----------
const NIV=[['Autovía','#b9a5ff'],['Carretera','#ffffff'],['Off fácil','#35d95b'],['Off medio','#ff9a1f'],['Off difícil','#ff3131'],['Sendero','#ff4fc3'],['Pista, nivel sin saber','#ffe14d']],ORD=[0,1,2,3,4,6,5];
/** Trozos [nivel, desde, hasta] de un tramo para pintarlo. Los de menos de 120 m se juntan con el anterior: de lejos solo serían ruido. */
function trozos(L){const o=[];if(L.c.length<2)return o;for(const[n,a,b]of L.niv||[[1,0,L.c.length-1]]){if(b<=a)continue;const u=o.at(-1);if(u&&u[0]===n){u[2]=b;continue}let d=0;for(let i=a;i<b&&d<.12;i++)d+=Plan.hav(L.c[i],L.c[i+1]);if(u&&d<.12)u[2]=b;else o.push([n,a,b])}return o}
const suma=(t,L)=>(L.nk||[0,L.d]).forEach((v,i)=>t[i]+=v),MED='<p class="mut">OpenStreetMap no dice cómo están algunas pistas: van en amarillo.</p>';
const mix=t=>{const s=t.n.reduce((a,b)=>a+b,0)||1,c=ORD.filter(i=>t.n[i]>.3);return`<div class="bar" aria-hidden="true">${c.map(i=>`<i style="width:${t.n[i]/s*100}%;background:${NIV[i][1]}"></i>`).join('')}</div><div class="key">${c.map(i=>`<span><i style="background:${NIV[i][1]}"></i>${NIV[i][0]} ${km(t.n[i])} km</span>`).join('')}</div>${t.n[6]>1?MED:''}`};
/** Leyenda sobre el mapa: solo lo que lleva la ruta que se está viendo. */
function leyenda(n,vet){let e=$('#ley');if(!e){e=document.createElement('div');e.id='ley';$('#sheet').append(e)}const c=n?ORD.filter(i=>n[i]>.3):[];e.hidden=!c.length;e.innerHTML=c.map(i=>`<span><i style="background:${NIV[i][1]}"></i>${NIV[i][0].replace('Pista, nivel sin saber','Sin saber')}</span>`).join('')+(vet?'<span><i class="vt"></i>Acceso restringido</span>':'')}
function pintaRuta(D){const f=[],v=[];D.forEach((d,i)=>{const on=day===0||day===i+1;for(const x of d.items){for(const[n,a,b]of trozos(x.L))f.push(ln(x.L.c.slice(a,b+1),{col:x.L.err?'#ff3131':NIV[n][1],on,i}));if(on)for(const[k,a,b]of x.L.runs)if(k===4&&b>a)v.push(ln(x.L.c.slice(a,b+1)))}});
  map.getSource('route').setData(fc(f.sort((a,b)=>a.properties.on-b.properties.on)));map.getSource('vet').setData(fc(v));map.getSource('kinds').setData(fc([]));const t=day?D[day-1]:total();leyenda(t&&t.d?t.n:null,v.length)}
/** Quita del mapa el GPX importado (la línea blanca discontinua): solo vale mientras se decide qué hacer con él. */
const sinImp=()=>{if(!imported)return;imported=null;map.getSource('imp')?.setData(fc([]))};

// ---------- empezar o acabar donde se diga ----------
/** El punto de la ruta más cercano a q: tramo, punto y distancia en km. */
function pegado(q){let b={d:1e9};legs.forEach((L,i)=>L.c.forEach((p,j)=>{const d=Plan.hav(p,[q.lon,q.lat]);if(d<b.d)b={i,j,d,p}}));return b}
const redonda=()=>Plan.hav([P.start.lon,P.start.lat],[P.end.lon,P.end.lat])<.4;
const nights=L=>L.filter(s=>s.type==='night').length;
/** modo: 'ini' quita lo de antes del punto, 'fin' lo de después, 'giro' (solo circulares) da la vuelta entera desde ahí. */
function corta(q,modo){const h=pegado(q);if(h.d>2)return say('Ese punto queda lejos de la ruta. Toca encima de la línea.');mark();const t0=total().d,o={lon:+h.p[0].toFixed(5),lat:+h.p[1].toFixed(5)};o.name=q.name||near(o)||'Punto de la ruta';
  const lejos=s=>Plan.hav([s.lon,s.lat],[o.lon,o.lat])>.06||s.type==='night',A=P.stops.slice(0,h.i),B=P.stops.slice(h.i),mueve=n=>{for(const k of['dayStyle','dayLunch','levels'])if(P[k]){const r={};for(const[i,v]of Object.entries(P[k]))if(i-n>=0)r[i-n]=v;P[k]=r}};
  if(modo==='giro'){const s={...P.start};delete s.gps;delete s.def;P.stops=[...B,{id:uid(),type:'via',mine:true,...s},...A].filter(lejos);P.start=o;P.end={...o}}
  else if(modo==='fin'){const e=P.stops[h.i]?.style;P.stops=A.filter(lejos);P.end=o;if(e)P.endStyle=e;P.days=Math.max(1,nights(A)+1)}
  else{const n=nights(A);P.stops=B.filter(lejos);P.start=o;mueve(n);P.days=Math.max(1,nights(B)+1)}
  if(P.mode==='dia'&&modo!=='giro'){P.forma='ida';P.dest={...P.end};P.meta='justo'}day=0;P.touched=true;
  return reroute().then(()=>{focus();const d=t0-total().d;tip(`<b>${modo==='fin'?'La ruta acaba':'La ruta empieza'} ahora en ${esc(o.name)}</b><p>${modo==='giro'?'Haces la vuelta entera desde ahí.':d>.5?`He quitado ${km(d)} km. Quedan ${km(total().d)}.`:`Son ${km(total().d)} km.`} Para añadir puntos nuevos, toca el mapa.</p><div class="opts">${modo!=='fin'?'<button data-a="desdeaqui">Ir hasta ahí desde donde estoy</button>':''}<button data-a="undo">Deshacer</button></div><button data-a="tipx" style="width:100%">Seguir</button>`)})}
const cortes=(i='')=>`<div class="opts"><button class="go" data-a="corta" data-v="ini" data-i="${i}">Empezar la ruta aquí<small style="color:#dce9fa">Quita lo que queda antes</small></button><button data-a="corta" data-v="fin" data-i="${i}">Acabar la ruta aquí<small>Quita lo que queda después</small></button>${redonda()&&!nights(P.stops)?`<button data-a="corta" data-v="giro" data-i="${i}" style="grid-column:1/-1">Empezar aquí y dar la vuelta entera</button>`:''}</div>`;
const editaIni=()=>`${PRN.inc?.aviso()||''}${PRN.sitios?.boton()||''}<div class="opts"><button data-a="eligeini">Elegir dónde empieza<small>Toca un punto de la ruta</small></button><button data-a="alreves">Hacerla al revés<small>Del final al principio</small></button></div>`;
/** Cambia la salida o la llegada. Con la ruta ya hecha no se tocan sus puntos: solo se traza hasta el nuevo. */

// ---------- sitios conocidos: picos, miradores, puertos, embalses, cascadas y ermitas ----------
const LK={m:'Pico',v:'Mirador',p:'Puerto o collado',l:'Embalse',w:'Cascada',x:'Ermita o capilla'},LKS=Object.keys(LK);
const lugDe=p=>({lon:p[1],lat:p[2],name:p[3],k:p[0],lug:1}),lugTxt=p=>LK[p[0]]+(p[4]?`, ${p[4].toLocaleString('es')} m`:'');
/** Lo que queda andando desde donde la moto puede llegar, en km y en línea recta. */
const andando=(s,i)=>{const L=legs[i],c=L&&!L.err&&L.c.at(-1);if(!s?.lug||!c)return 0;const d=Plan.hav(c,[s.lon,s.lat]);return d>.12?d:0};
const andTxt=d=>d?`La moto llega hasta ${d<1?Math.round(d*20)*50+' m':km(d)+' km'} del sitio, en línea recta. Lo demás, andando.`:'';
function lugTip(p){const i=PRN.lug.i(p);tip(`<b>${esc(p[3])}</b><p class="mut">${esc(lugTxt(p))}${near({lon:p[1],lat:p[2]})?', cerca de '+esc(near({lon:p[1],lat:p[2]})):''}</p><div class="opts"><button class="go" data-a="lleva" data-i="${i}">Llévame aquí<small style="color:#dce9fa">Ruta nueva desde donde estás</small></button><button data-a="lugadd" data-i="${i}">Añadir a la ruta<small>A la que tienes ahora</small></button>${PRN.visitar({n:p[3],t:near({lon:p[1],lat:p[2]}),lon:p[1],lat:p[2]})}</div><p class="mut">Si no se puede llegar en moto, la ruta para en el camino permitido más cercano.</p><button data-a="tipx">Cerrar</button>`)}
/** Lista para elegir un sitio cerca de la salida. Van primero los más conocidos. */
let lsk='m',lsp='dest';
async function lugLista(){await PRN.lug.carga();const s=P.start,R=PRN.lug.L.map((p,i)=>({p,i})).filter(x=>x.p[0]===lsk&&x.p[3]!=='Mirador').map(x=>({...x,d:Plan.hav([x.p[1],x.p[2]],[s.lon,s.lat])})).filter(x=>x.d>2&&x.d<120).sort((a,b)=>(a.p[5]*14+a.d*.5)-(b.p[5]*14+b.d*.5)).slice(0,25);
  tip(`<b>Sitios conocidos cerca de ${esc(s.name)}</b><div class="seg" style="margin:10px 0">${LKS.map(k=>`<button data-a="lsk" data-v="${k}" aria-pressed="${k===lsk}">${K[k][0]}</button>`).join('')}</div>${R.map(x=>`<div class="place"><div><b>${esc(x.p[3])}</b><small>${esc(lugTxt(x.p))}, a ${km(x.d)} km en línea recta</small></div><button data-a="lsel" data-i="${x.i}">Elegir</button></div>`).join('')||'<p>No hay ninguno a menos de 120 km.</p>'}<button data-a="tipx">Cerrar</button>`)}
/** Nueva salida para una ruta ya hecha. En una circular, también se vuelve a ella; la salida de antes queda como punto de paso. */
function saleDe(o,pasa){const v=()=>{const s={id:uid(),type:'via',mine:true,name:P.start.name,lon:P.start.lon,lat:P.start.lat};return s};if(redonda()){P.stops=[v(),...P.stops,v()];P.end={...o}}else if(pasa)P.stops.unshift(v());P.start=o}
/** Pone un sitio como salida, llegada, destino o parada, según de dónde venga la pregunta. */
function coloca(k,o){mark();if(k==='visita'){if(visitas().length>=10)return say('Como mucho, 10 paradas.');const s={id:uid(),type:'poi',mine:true,...o},j=P.stops.findIndex(x=>x.dest);P.stops=P.stops.filter(x=>x.mine);j>=0?P.stops.splice(P.stops.findIndex(x=>x.dest),0,s):P.stops.push(s);if(P.done)return reroute().then(focus);return plan().then(focus)}
  if(k==='dest'){P.dest=o;P.stops=P.stops.filter(x=>x.mine&&!x.dest);P.end=fin()}else if(k==='start'&&P.done)saleDe(o);else{P[k]=o;if(P.mode==='dia'){if(k==='start'&&P.forma!=='ida')P.end={...o};if(k==='end')P.dest={...o}}}
  return P.done?reroute().then(focus):plan().then(focus)}
/** Busca lo escrito: coordenadas, pueblo, sitio conocido o, si no está en el móvil, una calle o dirección en OpenStreetMap. */
async function busca(k,v){v=v.trim();if(!v)return;const m=v.match(/^(-?\d{1,2}[.,]\d+)[ ,;]+(-?\d{1,3}[.,]\d+)$/),n=PRN.norm(v);if(m){const q={lat:+m[1].replace(',','.'),lon:+m[2].replace(',','.')};return coloca(k,{...q,name:near(q)||'Coordenadas'})}
  const s=PRN.lug.sug.get(v);if(s)return coloca(k,lugDe(s));const t=PRN.town(v);if(t&&PRN.norm(t[0]).startsWith(n))return coloca(k,{name:t[0],lon:t[1],lat:t[2]});
  const l=PRN.lug.busca(v,P.start);if(l[0]&&PRN.norm(l[0][3])===n)return coloca(k,lugDe(l[0]));busy('Buscando…');let R=[];try{R=await PRN.direccion(v)}catch{}busy('');busca.R=[...l.slice(0,5).map(p=>[lugDe(p),p[3],lugTxt(p)]),...R.map(r=>[{lon:r.lon,lat:r.lat,name:r.name},r.name,r.txt])];busca.k=k;
  if(!busca.R.length)return say('No encuentro ese sitio. Prueba con otro nombre, escribe las coordenadas o márcalo en el mapa.');
  tip(`<b>¿Cuál es?</b>${busca.R.map((r,i)=>`<div class="place"><div><b>${esc(r[1])}</b><small>${esc(r[2])}</small></div><button data-a="bsel" data-i="${i}">Elegir</button></div>`).join('')}<p class="mut">Direcciones: © colaboradores de OpenStreetMap.</p><button data-a="tipx">Cerrar</button>`)}
/** Para las paradas de sitios.js: ir a un sitio desde donde estás, o meterlo en la ruta que hay. */
PRN.pon={hay:()=>legs.length>0,lleva(o){untip();return llega(o)},suma(t,o){untip();P.mode==='dia'&&!P.done?coloca('visita',o):put(t,o)}};
const llega=o=>{const g=PRN.salida();mark();const e=P.style,l=P.lunch;P={...def(),mode:'dia',forma:'ida',meta:'justo',both:false,style:e,lunch:l,start:g,end:{...o},dest:{...o},days:1,done:true,q:9,name:`${g.name} a ${o.name}`.slice(0,80)};photos=[];day=0;panel=null;return plan().then(()=>{focus();if(!legs.some(x=>x.err)){const t=total();tip(`<b>${esc(o.name)}</b><p>Son ${km(t.d)} km y ${hm(t.h)} de moto. ${andTxt(andando(P.end,legs.length-1))}</p><p class="mut">No paso por donde el mapa marca prohibido o restringido. Puede haber normas del parque o del municipio que no salgan ahí.</p><button data-a="tipx">Ver la ruta</button>`)}})};

// ---------- ruta de un día ----------
const FORMA={circ:['Circular','Salís y volvéis al mismo sitio'],ida:['Ir a un sitio','Solo la ida'],iv:['Ida y vuelta','Vais a un sitio y volvéis por otro camino']};
const fin=()=>P.forma==='ida'&&P.dest?{...P.dest}:{...P.start},visitas=()=>P.stops.filter(s=>s.mine&&!s.dest),falta=()=>P.mode==='dia'&&P.forma!=='circ'&&!P.dest;
const MODE=()=>`${pCard()}<h2>¿Qué queréis planificar?</h2><div class="opts"><button data-a="mode" data-v="multi" aria-pressed="${P.mode==='multi'}">Viaje de varios días<small>De un sitio a otro, durmiendo por el camino</small></button><button data-a="mode" data-v="dia" aria-pressed="${P.mode==='dia'}">Ruta de un día<small>Circular, a un sitio o ida y vuelta, por horas o por km</small></button><button data-a="ride" style="grid-column:1/-1">Analizar una salida ya hecha<small>Flow, inclinación y sectores para picaros con el grupo</small></button></div>`;
const campo=(k,l,v)=>`<label for="in-${k}">${l}</label><div class="row"><input type="search" class="grow" style="width:auto" id="in-${k}" data-town="${k}" list="tl" placeholder="Pueblo, pico, calle o coordenadas" value="${esc(v)}"><button data-a="pick" data-k="${k}">En el mapa</button></div>`;
const avisoIni=()=>P.start.def?'<div class="warn">No sé dónde estás, así que la ruta sale de Santander. Elige de dónde salís.</div>':'';
const ends=(w=['start','end'])=>w.map(k=>campo(k,k==='start'?'Salida':'Llegada',P[k].name)+(k==='start'?(P.start.gps?'<p class="mut">Es donde estás ahora.</p>':avisoIni()+'<button data-prn="aqui" style="width:100%;margin-top:8px">Salir desde donde estoy</button>'):'')).join('')+'<datalist id="tl"></datalist>';
const FROM=()=>`<h2>¿Qué ruta queréis hacer?</h2><div class="opts">${Object.entries(FORMA).map(([k,[a,b]])=>`<button data-a="forma" data-v="${k}" aria-pressed="${P.forma===k}">${a}<small>${b}</small></button>`).join('')}</div>${P.forma==='circ'?'':campo('dest','¿Adónde?',P.dest?.name||'')+'<button data-a="lugs" data-k="dest" style="width:100%;margin-top:8px">Elegir un pico, mirador o sitio conocido</button>'}${ends(['start'])}`;
const HOURS=()=>{const j=P.meta==='justo',o={horas:'Por horas',kms:'Por km',...(P.forma!=='circ'||visitas().length?{justo:'Lo justo'}:{})};return`<h2>¿Cuánto queréis andar?</h2>${seg('meta',o,P.meta)}<div style="margin-top:10px">${j?`<p class="mut">El camino que pide ${P.forma==='circ'?'pasar por vuestras paradas':'el sitio'}, sin añadir vueltas.</p>`:P.meta==='kms'?`<div class="seg">${[25,50,75,100,150,200,300].map(n=>`<button data-a="set" data-k="kms" data-v="${n}" aria-pressed="${P.kms===n}">${n} km</button>`).join('')}</div><label for="kn">Otra distancia, en km</label><input type="number" id="kn" data-in="kms" inputmode="numeric" min="10" max="600" value="${P.kms}">`:`<div class="seg">${[1,2,3,4,5,6,7,8,9,10].map(n=>`<button data-a="set" data-k="hours" data-v="${n}" aria-pressed="${P.hours===n}">${n} h</button>`).join('')}</div><p class="mut">${P.forma==='ida'?'Desde que salís hasta que llegáis':'Desde que salís hasta que volvéis'}, con paradas incluidas.</p>`}</div>
 <div class="opts"><div><label for="hh">Hora de salida</label><input type="time" id="hh" data-in="hour" value="${P.hour}"></div><div><label>¿Paráis a comer?</label><div class="seg">${[['true','Sí'],['false','No']].map(([v,t])=>`<button data-a="set" data-k="both" data-v="${v}" aria-pressed="${String(P.both)===v}">${t}</button>`).join('')}</div></div></div>${fits()}`};
const TIPO=()=>`<h2>¿Por dónde queréis ir?</h2><div class="opts">${Object.entries(STY).map(([k,[a,b]])=>`<button data-a="set" data-k="style" data-v="${k}" aria-pressed="${P.style===k}">${a}<small>${b}</small></button>`).join('')}</div><label class="chk"><input type="checkbox" id="sau" data-chk="sinauto" ${P.sinauto?'checked':''}>Evitar autopistas y autovías</label>${P.mode==='dia'?`<label>Ritmo del grupo</label>${seg('ritmo',Object.fromEntries(Object.entries(RIT).map(([k,v])=>[k,v[0]])),P.ritmo)}`:''}${mix(total())}`;
const PASAR=()=>{const V=visitas();return`<h2>¿Queréis pasar por algún sitio?</h2><p class="mut">Si no, sigue adelante. Caben 10 paradas, en este orden.</p>${V.map((s,i)=>`<div class="place"><div><b>${i+1}. ${esc(s.name||'Punto del mapa')}</b>${s.k&&LK[s.k]?`<small>${LK[s.k]}</small>`:''}</div><div class="row" style="flex-wrap:nowrap">${i?`<button data-a="vsube" data-v="${esc(s.id)}" aria-label="Subir ${esc(s.name)}">↑</button>`:''}<button data-a="vquita" data-v="${esc(s.id)}" aria-label="Quitar ${esc(s.name)}">×</button></div></div>`).join('')}${V.length>2?'<button data-a="vorden" style="width:100%;margin:8px 0">Ponerlas en el mejor orden</button>':''}${V.length<10?campo('visita','Añadir una parada','')+'<button data-a="lugs" data-k="visita" style="width:100%;margin-top:8px">Elegir un pico, mirador o sitio conocido</button><datalist id="tl"></datalist>':''}${PRN.sitios?.boton()||''}`};
const dayTime=()=>{const D=days()[0];return D?D.t1-D.t0:0};
/** Si lo que sale se aparta de lo pedido, se dice. */
const fits=()=>{if(calc)return'<p class="mut">Calculando la ruta con lo que has puesto. Puedes seguir contestando.</p>';if(falta()||!legs.length||legs.some(l=>l.err))return'';const t=dayTime(),d=total().d,q=P.meta==='kms'?[d,P.kms,v=>km(v)+' km']:[t,P.hours,hm],r=P.meta==='justo'?1:q[0]/q[1];if(!t)return'';
  const n=total().n,malo=n[3]+n[4],av=P.style==='facil'&&malo>d*.1?`<div class="warn">Por aquí no hay bastante pista fácil enlazada: lleva ${km(malo)} km más difíciles. Prueba «Otra ruta».</div>`:'';
  return(PRN.inc?.aviso()||'')+av+(r>(P.meta==='kms'?1.25:1.06)||r<.75?`<div class="warn">Pedíais ${q[2](q[1])} y esta sale a ${q[2](q[0])}. ${r>1&&(P.forma!=='circ'||visitas().length)?'Solo para llegar ya hace falta eso.':'Pide otra o cambia el tipo de camino.'}</div>`:`<p>Esta ruta son <b>${km(d)} km</b> y <b>${hm(t)}</b> con paradas.</p>`)};

// ---------- otra ruta ----------
// Las propuestas hechas con las mismas opciones. Cada una guarda sus paradas y por dónde pasa (cuadros de unos 200 m, con los de al lado) para no repetirse.
let VP={k:'',L:[]},buscando=0;
const opciones=()=>JSON.stringify([P.id,P.mode,P.forma,P.meta,P.hours,P.kms,P.days,P.style,P.both,P.lunch,P.sleep,P.ritmo,P.sinauto,leyes(),...[P.start,P.end,P.dest,...P.stops.filter(s=>s.mine)].map(q=>q&&[q.lon,q.lat])]);
const firma=S=>JSON.stringify(S.map(s=>[s.type,s.lon,s.lat])),cuadro=(x,y)=>x*1e5+y,Cx=p=>[Math.floor(p[0]*370),Math.floor(p[1]*500)];
const huella=c=>{const s=new Set();for(const p of c){const[x,y]=Cx(p);for(let i=-1;i<=1;i++)for(let j=-1;j<=1;j++)s.add(cuadro(x+i,y+j))}return s};
/** Parte de la ruta c, de 0 a 1, que va por donde ya iba alguna de las propuestas de L. */
const repite=(c,L)=>{let m=0;for(const v of L){let d=0,r=0;for(let i=1;i<c.length;i++){const l=Plan.hav(c[i-1],c[i]);d+=l;if(v.h.has(cuadro(...Cx(c[i]))))r+=l}m=Math.max(m,r/(d||1))}return m};
const linea=L=>L.flatMap(x=>x.c),actual=()=>VP.k===opciones()?VP.L.findIndex(v=>v.f===firma(P.stops)):-1;
/** Apunta la ruta que hay en pantalla. Si se ha cambiado alguna opción, se empieza de nuevo. */
function apunta(){if(!legs.length||legs.some(l=>l.err))return;const k=opciones();if(VP.k!==k)VP={k,L:[],i:0};const i=actual();if(i>=0){VP.i=i;return}VP.L.push({f:firma(P.stops),S:JSON.parse(JSON.stringify(P.stops)),h:huella(linea(legs))});VP.i=VP.L.length-1}
async function otra(){if(calc||falta())return;apunta();mark();untip();const q=VP,r=corre(()=>P.mode==='dia'?loop(q.L):planOtra(q.L)),n=buscando=seq;pintaOtra();const ok=await r;if(n!==seq)return;if(ok){apunta();pintaOtra();focus()}else if(ok===false)say('No encuentro más rutas distintas con estas opciones. Prueba con más km u horas, otro tipo de camino u otra salida.')}
function vuelve(i){const v=VP.L[i];if(!v)return;if(!calc)apunta();mark();P.stops=JSON.parse(JSON.stringify(v.S));VP.i=i;return reroute().then(()=>{apunta();pintaOtra();focus()})}
/** Barra fija encima del panel, para pedir otra sin buscar el botón. */
function pintaOtra(){let e=$('#otra');if(!e){e=document.createElement('div');e.id='otra';$('#body').before(e)}const on=!panel&&!day&&!P.fija&&(P.done||P.q>0)&&!falta()&&legs.length>0;e.hidden=!on;if(!on)return;
  const a=actual(),n=VP.k===opciones()?VP.L.length:0,i=a<0?VP.i:a;e.innerHTML=(n>1?`<button data-a="prop" data-v="${i-1}" aria-label="Ruta anterior" ${i<1?'disabled':''}>‹</button><span>${i+1} de ${n}</span><button data-a="prop" data-v="${i+1}" aria-label="Ruta siguiente" ${i>=n-1?'disabled':''}>›</button>`:'')+`<button class="go grow" data-a="again" ${calc?'disabled':''}>${calc?calc===buscando?'Buscando otra…':'Calculando la ruta…':'Otra ruta'}</button>`}
/** Viaje de varios días por otro camino: se hace pasar por un punto apartado de la línea recta. Da false si no hay ninguno que no se parezca a los de L. */
async function planOtra(L){const my=++seq,t0=Date.now(),A=P.start,B=P.end,own=P.stops.filter(s=>s.mine),D=Plan.hav([A.lon,A.lat],[B.lon,B.lat]),k=Math.cos((A.lat+B.lat)*Math.PI/360),ux=(B.lon-A.lon)*k*111.2/(D||1),uy=(B.lat-A.lat)*111.2/(D||1);let best=null,d0=0;marca('Buscando otra ruta…');
  const b0=await leg(A,B,P.style);if(my!==seq)return;d0=b0.err?D*1.4:b0.d;
  for(let n=0;n<14&&D>1;n++){const f=.25+Math.random()*.5,o=(n%2?1:-1)*D*(.06+Math.random()*(.1+n*.01)),q={type:'via',name:'',lon:+(A.lon+(ux*D*f-uy*o)/111.2/k).toFixed(5),lat:+(A.lat+(uy*D*f+ux*o)/111.2).toFixed(5)},t=PRN.nearTowns(towns,[[q.lon,q.lat]]).map(t=>[Plan.hav([t[1],t[2]],[q.lon,q.lat]),t]).sort((x,y)=>x[0]-y[0])[0];if(!t||t[0]>12)continue;q.lon=t[1][1];q.lat=t[1][2];
    const R=await Promise.all([leg(A,q,P.style),leg(q,B,P.style)]);if(my!==seq)return;if(R.some(x=>x.err))continue;const c=linea(R),d=R[0].d+R[1].d,r=repite(c,L);if(r<.75&&d<d0*1.5&&(!best||r+d/d0<best.n))best={n:r+d/d0,q,c,m:R[0].c.length};if(best&&(best.n<1.75||Date.now()-t0>15e3)||Date.now()-t0>4e4)break}
  if(!best)return false;
  await PRN.cells(best.c);if(my!==seq)return;const S=Plan.split(best.c,PRN.nearTowns(towns,best.c).map(t=>P.sleep==='c'?[t[0],t[1],t[2],t[3],campNear(t)?t[4]+3:0,t[5],0]:t),P.days,P.both);
  const en=s=>{let b=1e9,i=0;best.c.forEach((p,j)=>{const d=Plan.hav(p,[s.lon,s.lat]);if(d<b){b=d;i=j}});return i};
  P.stops=[...S.map(s=>[en(s),s]),[best.m,best.q]].sort((a,b)=>a[0]-b[0]).map(x=>({...x[1],id:uid()}));for(const s of P.stops)if(s.type==='night'){const b=rank([P.sleep],s,9)[0];if(b&&score(b.p))Object.assign(s,placeOf(b.p,'night'))}
  for(const s of own)insert2(s);await reroute(my);return my===seq?true:undefined}

// ---------- dónde comer ----------
let comD=0,comN=5;
/** Propuestas alrededor de donde toca comer el día d: los sitios moteros del servidor y los del mapa. Bocadillo: miradores y collados. */
function paraComer(d,boc){const it=d.items.find(x=>x.s.type==='lunch'),c=it?.s||(P.both&&d.c.length?(([lon,lat])=>({lon,lat}))(d.c[d.c.length>>1]):d.b),nz=t=>PRN.norm(t||'').replace(/[^a-z0-9]/g,''),M=boc?[]:(PRN.sitios?.comer?.([c.lon,c.lat],14)||[]);
  const R=rank(boc?['v','p']:['r'],c).filter(x=>!M.some(m=>nz(m.n)===nz(x.p[3])&&Plan.hav(m.p,[x.p[1],x.p[2]])<.6));return{it,c,L:[...M.map(m=>({m,d:m.d})),...R]}}
const COMIDA=()=>{const D=days(),n=Math.min(comD,D.length-1),d=D[n],boc=P.lunch==='bocadillo',cab=`<h2>¿Dónde vais a comer?</h2><div class="opts"><button data-a="set" data-k="lunch" data-v="restaurante" aria-pressed="${!boc}">Restaurante o bar</button><button data-a="set" data-k="lunch" data-v="bocadillo" aria-pressed="${boc}">Bocadillo<small>En miradores y collados</small></button></div>`;
  if(P.pend||!d||!d.c.length||legs.some(l=>l.err))return cab+`<p class="mut">${P.pend?'Estoy calculando la ruta. En cuanto esté, aquí salen los sitios de la zona.':'Cuando haya ruta te propongo sitios de la zona.'}</p>`;
  const{it,c,L}=paraComer(d,boc),z=near(c)||c.name||'',e=x=>x.m?x.m.n:x.p[3],on=x=>it?.s.place===e(x);
  return cab+(D.length>1?`<div class="seg">${D.map((_,i)=>`<button data-a="comd" data-v="${i}" aria-pressed="${i===n}">Día ${i+1}</button>`).join('')}</div>`:'')+`<h3>${boc?'Para el bocadillo':'Para comer'}${z?', cerca de '+esc(z):''}</h3><p class="mut">${P.both?it?`Llegaríais sobre las ${ck(it.t-it.stop)}. `:'':'Solo rodáis por la mañana, así que se come al llegar. '}Elige uno y la ruta pasará por él, o sigue adelante y lo decidís allí.</p>`
  +(L.slice(0,comN).map(x=>`<div class="place${on(x)?' on':''}"><div><b>${esc(e(x))}</b><small>${esc([x.m?x.m.mu:x.p[5],'a '+km(x.d)+' km'].filter(Boolean).join(', '))}</small>${x.m?x.m.m?`<small class="rec"><b>${x.m.m===2?'Motero':'Recomendado en foros'}</b></small>`:'':recTxt(x.p)+contact(x.p)+(boc?'':pr(x.p))}</div><button data-a="come" ${x.m?`data-m="${esc(x.m.id)}"`:`data-i="${x.i}"`}>${on(x)?'Elegido':'Elegir'}</button></div>`).join('')||'<p class="mut">No tengo ninguno a menos de 14 km. Mueve la parada de comer en el mapa.</p>')+(L.length>comN?`<button data-a="comm" style="width:100%">Ver más (${L.length-comN})</button>`:'')};
/** Pone un sitio para comer el día que se está mirando. */
function come(o){mark();const d=days()[Math.min(comD,days().length-1)],old=d?.items.find(x=>x.s.type==='lunch')?.s,j=old?sitioDe(old):-1,s={id:uid(),type:'lunch',mine:true,...(old?.style?{style:old.style}:{}),...o};if(j>=0)P.stops[j]=s;else if(d?.b.type==='night'){const k=sitioDe(d.b);P.stops.splice(k<0?P.stops.length:k,0,s)}else insertOnRoute(s);P.done||(P.touched=true);return reroute().then(focus)}

const LOOP=()=>`<h2>¿Os convence esta ruta?</h2><div class="fig"><div><b>${km(total().d)}</b><span>km</span></div><div><b>${hm(dayTime())}</b><span>con paradas</span></div></div>${mix(total())}${fits()}<div id="pron"></div>`;
const flow=()=>P.mode==='dia'?[MODE,FROM,HOURS,CUANDO,TIPO,PASAR,LOOP,...(P.both?[COMIDA]:[]),Q[6]]:[MODE,Q[0],Q[1],WHEN,TIPO,Q[3],COMIDA,Q[5],Q[6]];
const flowN=()=>P.mode==='dia'?['Plan','Recorrido','Cuánto','Día','Tipo','Paradas','Otra ruta',...(P.both?['Comida']:[]),'Nombre']:['Plan','Trayecto','Días','Fecha','Tipo','Horario','Comida','Dormir','Nombre'];
const autoDia=()=>P.forma==='ida'?`${P.start.name} a ${P.dest?.name||P.end.name}`:P.forma==='iv'?`${P.start.name}, ${P.dest?.name||''} y vuelta`:`Vuelta desde ${P.start.name}`+(P.meta==='kms'?` de ${P.kms} km`:P.meta==='horas'?` de ${P.hours} h`:'');
const rizo=c=>{const s=new Set();let r=0;for(const p of c){const q=p.join();if(s.has(q))r++;else s.add(q)}return r/(c.length||1)};

/** Con ya (propuestas anteriores), busca una que no se parezca a ninguna; da false si no la hay y deja la que estaba.
    Traza la ruta de un día: circular, de ida o de ida y vuelta, pasando por las paradas y ajustada a las horas o km pedidos. */
async function loop(ya){sinImp();delete P.fija;P.days=1;
  if(P.forma==='iv'&&P.dest&&!P.stops.some(s=>s.dest))P.stops.push({id:uid(),type:'poi',...P.dest,mine:true,dest:true});if(P.forma!=='iv')P.stops=P.stops.filter(s=>!s.dest);P.end=fin();
  const my=++seq,s=P.start,own=P.stops.filter(x=>x.mine);if(falta()){P.stops=own;legs=[];gaps=[];SL=null;lista();draft();draw();refresca();return}
  const nuevas=ya?.length>0,tope=P.forma==='circ'&&!own.length?.6:.8,ov=L=>nuevas?repite(linea(L),ya):0;marca(nuevas?'Buscando otra ruta…':'Calculando la ruta…');if(P.forma==='circ'&&!own.length&&P.meta==='justo')P.meta='horas';const both=P.both&&(P.meta!=='horas'||P.hours>=4),rest=both?(P.lunch==='bocadillo'?.6:1.25):0,kms=P.meta==='kms',goal=P.meta==='justo'?0:kms?P.kms:(P.hours-rest)*.95,R=RIT[P.ritmo][1],kmh={directa:62,divertida:50,carretera:44,mixta:27,facil:24,trail:21,dificil:18}[P.style]*R;
  await PRN.cells([[s.lon,s.lat]],Math.min(.9,(kms?goal/kmh:goal||2)*.12));await PRN.lug.carga();if(my!==seq)return;
  const cand=PRN.lug.L.filter(p=>'vpl'.includes(p[0])&&p[3]!=='Mirador'&&p[5]<12&&Math.abs(p[2]-s.lat)<1.5&&Math.abs(p[1]-s.lon)<2).map(p=>({...lugDe(p),type:'poi',place:p[3]})),H=Plan.hav,ll=q=>[q.lon,q.lat];
  const at=(o,r,b)=>({lon:+(o.lon+Math.sin(b)*r/111.2/Math.cos(o.lat*Math.PI/180)).toFixed(5),lat:+(o.lat+Math.cos(b)*r/111.2).toFixed(5),name:'',type:'via'});
  const tierra=q=>PRN.nearTowns(towns,[ll(q)]).some(t=>H([t[1],t[2]],ll(q))<7),t0=Date.now(),van=()=>(Date.now()-t0)/1000; // un punto en el mar solo hace perder tiempo
  const sitio=(q,r)=>{const L=Math.random()<.5?[]:cand.map(c=>[H(ll(c),ll(q)),c]).filter(x=>x[0]<Math.max(4,r*.3)).sort((a,b)=>a[0]-b[0]).slice(0,4);return L.length?{...L[Math.floor(Math.random()*L.length)][1]}:q};
  const traza=async S=>{const L=await Promise.all(S.slice(1).map((q,i)=>leg(S[i],q,P.style)));return L.some(x=>x.err)?null:L};
  const val=(S,L)=>kms?L.reduce((a,x)=>a+x.d,0):L.reduce((a,x)=>a+x.h,0)/R*1.12+S.slice(1,-1).filter(q=>q.type==='poi').length*.25;
  // el punto al azar puede caer en un callejón: se recorta la entrada y salida por el mismo camino
  const poda=async(S,L)=>{let c=0;for(let i=1;i<S.length-1;i++){const f=L[i-1].c.at(-1);if(S[i].type==='poi'&&!S[i].mine&&H(ll(S[i]),f)>.6)S[i]={type:'via',name:'',lon:f[0],lat:f[1]}; // un sitio sin acceso permitido no se propone
    if(S[i].type!=='via'||S[i].mine)continue;const I=L[i-1].c,O=L[i].c;let q=0;while(q<I.length-2&&q<O.length-2&&I[I.length-1-q].join()===O[q].join())q++;if(q>1){S[i]={...S[i],lon:O[q-1][0],lat:O[q-1][1]};c=1}}return c?traza(S):L};
  const comer=async(S,L)=>{if(!both||S.some(x=>x.type==='lunch'))return[S,L,0];const c=L.flatMap(x=>x.c),x=Plan.split(c,PRN.nearTowns(towns,c).filter(t=>t[3]>1&&H([t[1],t[2]],ll(s))>4),1,true).find(x=>x.type==='lunch');if(!x)return[S,L,1];let b=1e9,q=0,i=0;c.forEach((p,j)=>{const d=H(p,ll(x));if(d<b){b=d;q=j}});while(i<L.length-1&&q>=L[i].c.length)q-=L[i++].c.length;const S2=[...S.slice(0,i+1),x,...S.slice(i+1)],L2=await traza(S2);return L2?[S2,L2,0]:[S,L,1]};
  const nota=(S,L,no)=>{const h=val(S,L),g=goal||h;return Math.abs(h/g-1)*2+(h>g*1.05?(h/g-1)*6:0)+rizo(linea(L))*4+no+feo(L)+ov(L)};
  const feo=L=>{if(P.style!=='facil')return 0;const d=L.reduce((a,x)=>a+x.d,0)||1;return L.reduce((a,x)=>a+(x.nk?x.nk[3]+x.nk[4]*2+x.nk[6]*.4:0),0)/d*2.5};
  let best=null;const S0=[s,...own,{...P.end}];
  if(own.length||P.forma==='ida'){ // hay adonde ir: primero lo justo y, si sobra, se estira el tramo que mejor se deje
    const L0=await traza(S0);if(my!==seq)return;
    if(!L0){if(nuevas)return false;P.stops=own;await reroute(my);return}
    const v0=val(S0,L0),[S1,L1,n1]=await comer(S0,L0);if(my!==seq)return;if(ov(L1)<=(nuevas?tope:1))best={S:S1,sc:nota(S1,L1,n1)};const iv=P.forma==='iv',air=S0.slice(1).map((q,i)=>H(ll(S0[i]),ll(q))),orden=air.map((_,i)=>i).sort((a,b)=>air[b]-air[a]),sobra=goal&&v0<goal*.9;
    if(sobra||iv||nuevas){const lado=Math.random()<.5?1:-1;let mejor=1e9;
      for(let n=0;n<(nuevas?90:sobra?8:6)&&my===seq;n++){const i0=nuevas&&n>3?orden[(n>>1)%orden.length]:iv||P.forma==='circ'?air.length-1:orden[0],A=S0[i0],B=S0[i0+1],D=Math.max(.5,air[i0]),M={lon:(A.lon+B.lon)/2,lat:(A.lat+B.lat)/2},rum=Math.atan2((B.lon-A.lon)*Math.cos(M.lat*Math.PI/180),B.lat-A.lat),f=Math.min(2,Math.max(1.2,L0[i0].d/D));let ex=sobra?(goal-v0)*(kms?1:kmh/1.12):D*f*(.15+.12*((n>>1)%9)); // km de más que se buscan
        for(let t=0;t<(sobra?3:1);t++){const r=Math.sqrt(Math.max(1,((D+ex/f)/2)**2-(D/2)**2)),q=at(M,r,rum+(n%2?-1:1)*lado*(Math.PI/2+(Math.random()-.5)*.7));if(!tierra(q)){ex*=.7;continue}const V=sitio(q,r),S=[...S0.slice(0,i0+1),V,...S0.slice(i0+1)];if(nuevas&&n>5&&n%3&&air.length>1){const j=(i0+1+Math.floor(Math.random()*(air.length-1)))%air.length,a=S0[j],b=S0[j+1],w=at({lon:(a.lon+b.lon)/2,lat:(a.lat+b.lat)/2},Math.max(1.5,air[j]*(.15+Math.random()*.4)),Math.random()*6.28);if(tierra(w))S.splice(S.indexOf(b),0,w)}let L=await traza(S);if(my!==seq)return;if(!L){ex*=.7;continue}L=await poda(S,L);if(!L)break;
          const h=val(S,L),rep=ov(L),sc=sobra?nota(S,L,0):(h/v0-1)*1.5+rizo(linea(L))*4+feo(L)+rep;if(sc<mejor&&rep<=(nuevas?tope:1)){mejor=sc;best={S,L,sc}}if(!sobra||Math.abs(h/goal-1)<.1)break;ex*=Math.min(1.8,Math.max(.4,(goal-v0)/Math.max(.05,h-v0)))}
        if(mejor<(sobra?.35:.5)+(nuevas?.5:0)&&n>0||van()>12&&mejor<(nuevas?1e9:1)||van()>25)break}
      if(!nuevas&&!sobra&&mejor>rizo(linea(L0))*4)best={S:S0,L:L0};
      if(best?.L&&both){const c=await comer(best.S,best.L);best.S=c[0]}}}
  else for(let n=0,z=0;n<(nuevas?200:18)&&z<(nuevas?2e3:90)&&my===seq;n++){const b=Math.random()*2*Math.PI,w=.45+Math.random()*.45;let r=(kms?goal:goal*kmh)/6;
    for(let i=0;i<4;i++){const a0=at(s,r,b-w),b0=at(s,r,b+w);if(!tierra(a0)||!tierra(b0)){z++;if(!i)n--;break}const A=sitio(a0,r),B=sitio(b0,r);if(A.lon===B.lon)break;let S=[s,A,B,{...P.end}],L=await traza(S);if(my!==seq)return;if(!L){r*=.75;continue}L=await poda(S,L);if(!L||my!==seq)break;
      const h=val(S,L),sc=nota(S,L,0);if((!best||sc<best.sc)&&(!nuevas||sc<2.6&&ov(L)<=tope))best={sc,S,L};if(Math.abs(h/goal-1)<.08)break;r*=Math.min(1.7,Math.max(.5,goal/h))}
    if(best&&(best.sc<(nuevas?.7:.35)||van()>8&&best.sc<(nuevas?1.2:.8)||van()>16)||van()>28)break}
  if(best?.L&&both&&!own.length&&P.forma==='circ')best.S=(await comer(best.S,best.L))[0];
  if(my!==seq)return;if(!best){if(nuevas)return false;return say('Desde ahí no encuentro una ruta así. Prueba con otra salida, otra distancia u otro tipo de camino.')}
  P.stops=best.S.slice(1,-1).map(x=>({...x,id:x.id||uid()}));await reroute(my);return my===seq?true:undefined}
