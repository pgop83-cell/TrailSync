// Ideas para salir cerca de donde estás: rutas del catálogo, cada una con su vista en relieve. Nunca se enseñan como salidas hechas por alguien.
// Salen en Yo, en el muro del Grupo y en «Salidas del grupo» mientras haya poco movimiento. Usa las piezas de portada.js (PRN.casa) y el catálogo de movil.js.
{
const{V,X,K,mapa,ver,A,ir,pinta,bar,fig,i,I,n0,hm,raiz,hecha,rides}=PRN.casa,esc=K.esc;
const LARGA=260,RADIO=120,MAX=6; // km de la ruta más larga que cabe en un día, km a la redonda y cuántas se enseñan
let C=null,pos=null,pide=false,mal='';
Object.assign(I,{sitio:'<path d="M12 21s7-6.300 7-11.500a7 7 0 0 0-14 0C5 14.700 12 21 12 21z"/><circle cx="12" cy="9.500" r="2.500"/>'});
/** Hay poco movimiento: menos de cuatro salidas del grupo en el último mes. */
const pocas=()=>rides().filter(r=>r.ts>Date.now()/1000-30*86400).length<4;
const frio=()=>[10,11,0,1,2,3].includes(new Date().getMonth()),nieve=r=>frio()&&r.top>=1200;
/** Las que pasan más cerca, sin las que ya has hecho. Con frío, las que suben alto van detrás. Las que no nos consta que se puedan hacer enteras en moto, o están cerradas estos días, no se proponen. */
const elige=()=>{if(!C||!pos)return null;const L=C.filter(r=>r.v&&!r.no&&r.km<=LARGA).map(r=>({r,d:PRN.lejos(r,[pos.lon,pos.lat])})).sort((a,b)=>a.d-b.d).slice(0,24).filter(x=>!hecha(x.r.c)),p=x=>x.d+(nieve(x.r)?30:0),c=L.filter(x=>x.d<=RADIO).sort((a,b)=>p(a)-p(b)).slice(0,MAX);return c.length>2?{l:c}:{l:L.slice(0,3),lejos:true}};
let memo=null,mk='';const ideas=()=>{const k=[!!C,pos?.lon.toFixed(2),pos?.lat.toFixed(2),rides().length].join();if(k!==mk){mk=k;memo=elige()}return memo};
const dist=d=>d<2?'Pasa por donde estás':`A ${n0(d)} km de ti`,TIPO={carretera:'Asfalto',trail:'Pistas',mixta:'Mixta'},vista=r=>`rutas/vistas/${r.id}.webp`;
const tarjeta=({r,d},a)=>`<button class="id" ${a}="${esc(r.id)}"><img src="${vista(r)}" alt="" loading="lazy"><span class="idt"><span>${TIPO[r.t]||esc(r.t)}</span>${nieve(r)?'<span>Ojo, nieve</span>':''}</span><span class="idn"><b>${esc(r.n)}</b><small>${n0(r.km)} km, ${hm(r.m/60)} de moto</small><small>${dist(d)}</small></span></button>`;
/** La tira de ideas. a: atributo del botón, distinto dentro del planificador. */
const tira=(a='data-a="idea" data-v')=>{const o=ideas();if(!pos)return `<p class="mut">Te enseño rutas que pasan cerca de donde estás.</p><button class="go w" style="margin-top:12px" ${a.includes('prn')?'data-prn="cgps"':'data-a="idgps"'}${pide?' disabled':''}>${pide?'Buscando tu posición…':'Ver rutas cerca de mí'}</button>${mal?`<p class="err" role="alert">${mal}</p>`:''}`;
 return o?.l.length?`<p class="mut">${o.lejos?'Por aquí tenemos pocas. Estas son las más cercanas.':`Ideas para salir cerca de ${pos.name&&pos.name!=="Mi posición"?esc(pos.name):"ti"}. Son propuestas, no salidas ya hechas.`}</p><div class="ids">${o.l.map(x=>tarjeta(x,a)).join('')}</div>`:''};
const caja=(t,x='')=>{const h=tira();return h?`<section class="card"><div class="hd" style="margin-bottom:4px"><h2>${t}</h2>${x}</div>${h}</section>`:''};

const una=id=>C?.find(r=>r.id===id);
V.idea=id=>{const r=una(id);if(!r)return bar('Ruta')+'<section class="card vac"><p>Esta ruta ya no está.</p></section>';
 const k=Array(7).fill(0);for(const[v,c]of r.tz)for(let j=1;j<c.length;j++)k[v]+=Math.hypot((c[j][0]-c[j-1][0])*.76,c[j][1]-c[j-1][1]);const s=k.filter((v,j,Z)=>v>=.01*Z.reduce((a,b)=>a+b,0)).reduce((a,b)=>a+b,0)||1,N=A().NIV,Q=k.map((v,j)=>[j,v/s]).filter(q=>q[1]>=.01).sort((a,b)=>a[0]-b[0]);
 return bar(r.n)+`<section class="card" style="padding:0;overflow:hidden"><span class="map wide"><img src="${vista(r)}" alt="Vista en relieve de la ruta"><span class="credit">Recreación. PNOA CC-BY 4.0 scne.es</span></span><div class="pad"><span class="tag" style="margin:0">Idea para salir</span>${pos?` <span class="tag" style="margin:0">${dist(PRN.lejos(r,[pos.lon,pos.lat]))}</span>`:''}<div class="figs">${fig(n0(r.km)+' <small>km</small>','Distancia')}${fig(hm(r.m/60),'De moto')}${r.top?fig(n0(r.top)+' <small>m</small>','Lo más alto'):''}</div></div></section>
 ${nieve(r)||r.no?`<section class="card"><h2>Antes de salir</h2>${nieve(r)?`<p style="margin-top:6px">Sube a ${n0(r.top)} m y en esta época puede haber nieve o hielo. Mira el estado de las carreteras.</p>`:''}${r.no?`<p style="margin-top:6px">${PRN.noVa(r)}, así que tal cual no te la proponemos. En el planificador te busco un recorrido parecido solo por donde no consta ninguna prohibición.</p>`:''}</section>`:''}
 <section class="card" style="padding:0;overflow:hidden">${mapa(r.c,r.n)}<div class="pad"><h2>Por dónde va</h2><div class="sue">${Q.map(([j,v])=>`<i style="width:${v*100}%;background:${N[j][1]}"></i>`).join('')}</div><p class="lid">${Q.map(([j,v])=>`<span><span class="cu" style="background:${N[j][1]}"></span>${esc(N[j][0])}, ${n0(v*100)} %</span>`).join('')}</p></div></section>
 ${PRN.sitios?.ruta(r.c)||''}
 <section class="card">${r.no?'':`<button class="w" data-a="idplan" data-v="${esc(id)}">Verla en el planificador</button>`}${PRN.grupo?.hay&&!r.no?`<button class="w" style="margin-top:10px" data-a="idgrupo" data-v="${esc(id)}">Proponérsela al grupo</button>`:''}${/^https:/.test(r.u||'')?`<p class="mut" style="margin-top:12px">${r.at?esc(r.at)+'.':r.pr?'Ruta pensada por nosotros, con lugares que citan los moteros.':'La idea sale de una web de moteros y el trazado lo hemos calculado nosotros.'} <a href="${esc(r.u)}" target="_blank" rel="noopener">Ver la fuente</a></p>`:''}</section>
 <div class="dock">${r.no?`<button class="go w" data-a="idplan" data-v="${esc(id)}">Buscar un recorrido permitido</button>`:`<button class="go w" data-a="gps" data-v="c:${esc(id)}">Hacer esta ruta</button>`}</div>`};

const repinta=()=>{pinta(1);PRN.ideasSal?.()};
async function situa(){if(pide)return;pide=true;mal='';pinta(1);PRN.ideasSal?.();try{pos=await PRN.donde()}catch(e){mal=e?.code===1?'PlanRutero no tiene permiso para usar la ubicación. Actívalo en los ajustes del móvil.':'No encuentro tu posición. Comprueba que la ubicación está encendida.'}pide=false;repinta()}
Object.assign(X,{idea:id=>ir('idea',id),idgps:situa,async idplan(id){ver(false);await PRN.abreRuta(id)},
 idgrupo(id){const r=una(id);PRN.grupo.propone(`¿Quién se apunta a «${r.n}»? Son ${n0(r.km)} km, ${hm(r.m/60)} de moto.`)}});
PRN.cerca={tira,pocas,situa,enYo:x=>pocas()?caja('Salidas del grupo',x):'',enMuro:()=>pocas()?caja('¿Salimos?'):'',
 ruta:id=>{const r=id?.startsWith('c:')&&una(id.slice(2));return r?{id,n:r.n,l:r.c,v:[],p:{km:r.km}}:null},gpx:id=>PRN.gpxRuta(id.slice(2)),
 /** Al abrir: con la última posición conocida salen ya. Si alguna vez se dio permiso, se mira otra vez, sin encender el GPS fino. */
 async arranca(){try{C=await PRN.catalogo()}catch(e){console.error(e);return}pos=PRN.ultima();repinta();if(pos)try{pos=await PRN.donde();repinta()}catch{}}};
}
