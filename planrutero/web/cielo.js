// ---------- el tiempo del día de la ruta ----------
// Trozo de app.js que adaptar.py mete dentro del planificador. La previsión la baja tiempo(), en movil.js, y queda en met.
// Umbrales por hora y tramo: lluvia desde 0,15 mm/h, viento desde 40 km/h, nieve si cae algo por debajo de 1,2 °C y hielo bajo cero.
const CIE={nieve:['Nieve','#eaf4ff','M11 2h2v3.600l2.600-1.500 1 1.700L13 8.100v2.200l1.900-1.100V4.900h2v3.100l3.100-1.800 1 1.700-3.100 1.800 2.700 1.600-1 1.700L15.900 11 14 12l1.900 1.100 3.700-2.100 1 1.700-2.700 1.600 3.100 1.800-1 1.700-3.100-1.800v3.100h-2v-4.200L13 13.800V16l3.600 2.100-1 1.700L13 18.400V22h-2v-3.600l-2.600 1.400-1-1.700L11 16v-2.200l-1.900 1.100v4.200h-2V16L4 17.800l-1-1.700 3.100-1.800-2.700-1.600 1-1.700 3.700 2.100L10 12l-1.900-1-3.700 2.100-1-1.700L6.100 9.700 3 7.900l1-1.700 3.100 1.800V4.900h2v4.300l1.900 1.100V8.100L7.400 5.800l1-1.700L11 5.600z'],
 lluvia:['Lluvia','#3d8bff','M12 2.500S5.500 10 5.500 15a6.500 6.500 0 0 0 13 0C18.500 10 12 2.500 12 2.500z'],hielo:['Posible hielo','#7fe3ff','M12 2 3.300 7v10l8.700 5 8.700-5V7L12 2zm0 2.700L17.700 8 12 11.300 6.300 8 12 4.700zM5.500 9.700l5.500 3.200v6.300l-5.500-3.200V9.700zm7.500 9.500v-6.300l5.500-3.200V16L13 19.200z'],
 viento:['Viento fuerte','#d2b0ff','M3 7.500h10.500a1.700 1.700 0 1 0-1.700-1.700H9.600A3.900 3.900 0 1 1 13.500 9.700H3V7.500zm0 4h15.200a3.700 3.700 0 1 1-3.700 3.700h2.200a1.500 1.500 0 1 0 1.500-1.500H3v-2.200zm0 4h7.800a3 3 0 1 1-3 3H10a.8.8 0 1 0 .8-.8H3v-2.200z'],niebla:['Niebla','#c3ccd6','M3 6h18v2H3V6zm2 5h16v2H5v-2zm-2 5h15v2H3v-2z']};
/** Los ratos de mal tiempo de una jornada, sin cortarlos por parar a comer: los más largos primero si hay más de max, y luego por orden. */
function malTiempo(W,max=2){const run=(f,j=.6)=>{const o=[];let u=-2;W.forEach((s,i)=>{if(!f(s))return;const l=o.at(-1);if(l&&(i===u+1||s.t-l[1].t<j))l[1]=s;else o.push([s,s]);u=i});return o.sort((a,b)=>(b[1].t-b[0].t)-(a[1].t-a[0].t)).slice(0,max).sort((a,b)=>a[0].t-b[0].t)};
  return{nieve:run(s=>s.snow),lluvia:run(s=>s.mm>=.15&&!s.snow),hielo:run(s=>s.T<0&&!s.snow),viento:run(s=>s.wind>=40),niebla:run(s=>s.fog)}}
/** Cuándo y por dónde cae un rato r de la jornada W. */
const rato=([a,b],W)=>{const A=spot(a.p),B=spot(b.p),m=W.filter(s=>s.t>=a.t&&s.t<=b.t),M=spot(m[m.length>>1].p);return`de ${ck(a.t)} a ${ck(Math.max(b.t,a.t+.25))}, ${W.length>3&&m.length>=W.length*.9?'en toda la ruta':A!==B?`entre ${esc(A)} y ${esc(B)}`:b.k-a.k>12&&M!==A?`entre ${esc(A)} y ${esc(M)}, ida y vuelta`:'cerca de '+esc(A)}`};
/** Los avisos de tiempo de una jornada, con la zona y la hora. */
function avisosTiempo(W,d){const M=malTiempo(W),out=[],max=(f,L=W)=>Math.round(Math.max(...L.map(f))),min=Math.round(Math.min(...W.map(s=>s.T))),di=k=>M[k].map(r=>rato(r,W)).join('; y ');
  if(M.nieve.length)out.push({c:'r',s:'nieve',t:`<b>Nieve</b> ${di('nieve')}.`});
  if(M.lluvia.length)out.push({c:'y',s:'lluvia',t:`<b>Lluvia</b> ${di('lluvia')}. Hasta ${dec(Math.max(...W.filter(s=>!s.snow).map(s=>s.mm)))} mm por hora${d.k[2]>5?', así que cuidado con el barro en las pistas':''}.`});
  if(M.hielo.length)out.push({c:'r',s:'posible hielo',t:`<b>Posible hielo</b> ${di('hielo')}. Hasta ${min} °C.`});
  if(M.viento.length)out.push({c:'y',s:'viento fuerte',t:`<b>Viento fuerte</b> ${di('viento')}. Hasta ${max(s=>s.wind)} km/h.`});
  if(M.niebla.length)out.push({c:'y',s:'niebla',t:`<b>Niebla</b> ${di('niebla')}.`});
  if(W.length&&!M.nieve.length&&!M.lluvia.length&&!M.hielo.length)out.push({c:'g',t:`<b>Sin lluvia prevista</b>, entre ${min} y ${max(s=>s.T)} °C.`});
  return out}
/** Lo que hará a lo largo de una jornada si se hace el día f (AAAA-MM-DD). */
const ratC=new Map();function ratos(d,f){const k=[f,met.t,d.t0,d.t1,d.d,d.c.length,...d.c[0],...d.c.at(-1)].join();let r=ratC.get(k);if(!r){if(ratC.size>60)ratC.clear();ratC.set(k,r=ratos0(d,f))}return r}
async function ratos0(d,f){const S=Avisos.walk(d),hz=PRN.huso(S[0].p),W=[];for(const s of S){const a=Avisos.at(met,s.p,f,s.t-hz,await elev(s.p));if(a)W.push({...s,...a})}return W}
const sePide=()=>!P.done&&P.mode==='dia'&&flow()[P.q]===CUANDO,diaTxt=(f,o={weekday:'long',day:'numeric',month:'long'})=>new Date(f+'T12:00').toLocaleDateString('es',o);
const CUANDO=()=>{const H=today();return`<h2>¿Qué día la vais a hacer?</h2><div class="seg dias">${Array.from({length:9},(_,i)=>addD(H,i)).map((f,i)=>`<button data-a="fecha" data-v="${f}" aria-pressed="${P.date===f}">${i?i===1?'Mañana':diaTxt(f,{weekday:'short',day:'numeric'}):'Hoy'}<small id="fd-${f}"></small></button>`).join('')}</div><label for="dt">Otro día</label><input type="date" id="dt" data-in="date" min="${H}" value="${esc(P.date)}">${P.date?'<button data-a="fecha" data-v="" style="width:100%;margin-top:8px">Todavía no sé qué día</button>':''}<div id="pron"></div>`};
let cieN=0,cieM=[],cieC=[],cieH='',cieK='';
/** Al repintar el panel se deja lo último que se sabía de ese día, para que no parpadee, y se vuelve a mirar. */
const cieDe=()=>[P.id,P.date,calc,legs.length,...legs.map(l=>l.d)].join();
const cieYa=()=>{const e=$('#pron');if(!e)return;e.innerHTML=cieK===cieDe()?cieH:P.date?'<h3>El tiempo en la ruta</h3><p class="mut">Mirando la previsión…</p>':'';cielo()};
const resumen=(W,S)=>{if(W.length<S*.6)return'';const M=malTiempo(W,99),h=k=>M[k].reduce((a,[x,y])=>a+Math.max(.25,y.t-x.t),0),t=Math.round(Math.max(...W.map(s=>s.T)))+' °C';return h('nieve')?'Nieve':h('lluvia')?(h('lluvia')>1.5?'Lluvia':'Algo de lluvia'):h('hielo')?'Hielo':h('viento')?'Viento':h('niebla')?'Niebla':'Seco, '+t};
/** Mira el tiempo de la ruta que se ve: lo pinta en el mapa y rellena #pron y los días de CUANDO. Se llama al dibujar y cuando llega la previsión. */
async function cielo(){const my=++cieN;if(!map?.getSource('cielo'))return;const on=!panel&&legs.length&&!legs.some(l=>l.err)&&(P.date||sePide()),D=on?days():[],R=[];
  if(on&&P.date&&met?.g)for(let n=0;n<D.length;n++){const w=when(n);if(w.wx!=='real')continue;const W=await ratos(D[n],w.d);if(my!==cieN)return;if(W.length)R.push({n,W,d:D[n],f:w.d,S:Avisos.walk(D[n]).length})}
  const F=[];cieM.forEach(m=>m.remove());cieM=[];cieC=[];
  for(const{n,W,d}of R){if(day&&day!==n+1)continue;const c=d.c,cum=Plan.cum(c),M=malTiempo(W,99);Object.entries(M).forEach(([k,L],i)=>{for(const r of L){const a=r[0].k-2,b=r[1].k+2,g=c.filter((_,j)=>cum[j]>=a&&cum[j]<=b);if(g.length<2)continue;cieC.push(...g);F.push(ln(g,{col:CIE[k][1]}));
    const e=document.createElement('button');e.className='cie';e.style.background=CIE[k][1];e.setAttribute('aria-label',CIE[k][0]);e.innerHTML=`<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${CIE[k][2]}"/></svg>`;e.addEventListener('click',ev=>{ev.stopPropagation();const w=W.filter(s=>s.t>=r[0].t&&s.t<=r[1].t),mx=f=>Math.max(...w.map(f));tip(`<b>${CIE[k][0]}</b><p>${diaTxt(R.find(x=>x.n===n).f).replace(/^./,x=>x.toUpperCase())}, ${rato(r,W)}.</p><p class="mut">${k==='viento'?`Hasta ${Math.round(mx(s=>s.wind))} km/h.`:k==='lluvia'||k==='nieve'?`Hasta ${dec(mx(s=>s.mm))} mm por hora, `:''}${k==='viento'?' ':''}${k==='viento'||k==='niebla'?'A':'a'} unos ${Math.round(w.reduce((a,s)=>a+s.T,0)/w.length)} °C.</p><button data-a="tipx">Cerrar</button>`)});
    cieM.push(new maplibregl.Marker({element:e,offset:[(i-1.5)*9,-26]}).setLngLat(g[g.length>>1]).addTo(map))}})}
  map.getSource('cielo').setData(fc(F));pinPron(R);
  if(sePide()&&met?.g&&D.length)for(let i=0;i<9;i++){const f=addD(today(),i),W=await ratos(D[0],f);if(my!==cieN)return;const e=$('#fd-'+f);if(e)e.textContent=resumen(W,Avisos.walk(D[0]).length)}}
function pinPron(R){const e=$('#pron');if(!e)return;const H=today(),z=P.date?iso(Math.max(0,days().length-1)):'',lej=P.date&&(Date.parse(P.date)-Date.parse(H))/864e5;let h='';
  if(!P.date)h=P.done?'<p class="mut">Pon el día y te digo qué tiempo hará en la ruta.</p><button data-a="ponfecha" style="width:100%">Elegir el día</button>':sePide()?'<p class="mut">Con el día te aviso de dónde habrá lluvia, nieve o viento.</p>':'';
  else if(z<H)h='<p class="mut">Ese día ya ha pasado.</p>';
  else if(calc||!legs.length)h='<p class="mut">En cuanto esté la ruta te digo el tiempo.</p>';
  else if(R.length){const B=R.map(r=>({...r,A:avisosTiempo(r.W,r.d)})),malo=B.some(r=>r.A.some(a=>a.s));
    h=B.map(r=>`${days().length>1?`<p class="gh">Día ${r.n+1}, ${diaTxt(r.f,{weekday:'short',day:'numeric',month:'short'})}</p>`:''}${r.A.map(wl).join('')}${r.W.length<r.S*.9?'<p class="mut">De una parte del recorrido no hay previsión.</p>':''}`).join('')+(malo?'<button data-a="ciever" style="width:100%">Ver en el mapa</button>':'')+`<p class="mut">Previsión de MET Norway del ${metDay()}, a la hora a la que pasaríais por cada sitio.${lej>2?' Con más de dos días por delante, la hora es orientativa.':''}${R.length<days().length?' Los demás días aún no tienen previsión.':''}</p>`}
  else if(lej>8)h='<p class="mut">Para ese día todavía no hay previsión: sale unos nueve días antes. Aparecerá aquí cuando abras el plan.</p>';
  else h=PRN.sinTiempo()?'<p class="mut">No he podido bajar la previsión. Hace falta conexión.</p><button data-a="ciemas" style="width:100%">Volver a intentarlo</button>':'<p class="mut">Mirando la previsión…</p>';
  h=h&&`<h3>El tiempo${P.date&&days().length<2?` el ${diaTxt(P.date)}`:' en la ruta'}</h3>${h}`;cieH=h;cieK=cieDe();e.innerHTML=h}
