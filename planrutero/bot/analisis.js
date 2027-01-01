// Analiza una salida grabada con las mismas cuentas que la aplicación (rideFile, secMed y rideMed de app.js).
// Si cambian allí los umbrales o las categorías, hay que cambiarlos aquí: prueba.js compara los dos resultados.
const Flow=require('./flow.js');
const hav=(a,b)=>{const r=Math.PI/180,q=Math.sin((b[1]-a[1])*r/2)**2+Math.cos(a[1]*r)*Math.cos(b[1]*r)*Math.sin((b[0]-a[0])*r/2)**2;return 12742*Math.asin(Math.sqrt(q))};
const des=s=>s.replace(/<!\[CDATA\[(.*?)\]\]>/gs,'$1').replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&quot;/g,'"').replace(/&apos;/g,"'").replace(/&#(\d+);/g,(_,n)=>String.fromCodePoint(Math.min(+n,0x10ffff))).replace(/&amp;/g,'&');

/** Puntos de un GPX grabado. montado: el móvil iba fijo a la moto, así que su inclinación vale. */
function leer(x,montado){
  const num=(e,n)=>{const m=new RegExp(`<(?:[\\w-]+:)?${n}>\\s*(-?[\\d.]+)\\s*<`).exec(e);return m&&isFinite(+m[1])?+m[1]:undefined},P=[];
  const rec=/<moto:recording\b[^>]*>/.exec(x)?.[0]||'',est=/lean="yaw-rate"/.test(rec),corte=/interrupted="1"/.test(rec);
  x.split(/<(?:[\w-]+:)?trkseg\b[^>]*>/).slice(1).forEach((g,s)=>{for(const m of g.matchAll(/<(?:[\w-]+:)?trkpt\b([^>]*?)(?:\/>|>([\s\S]*?)<\/(?:[\w-]+:)?trkpt>)/g)){
    const at=n=>parseFloat(new RegExp(`\\b${n}=["']([^"']+)`).exec(m[1])?.[1]),e=m[2]||'',p={lon:at('lon'),lat:at('lat'),t:Date.parse(/<(?:[\w-]+:)?time>\s*([^<]+?)\s*</.exec(e)?.[1])/1000,speed:num(e,'speed'),ele:num(e,'ele'),seg:s};
    p.jumps=[...e.matchAll(/<moto:jump\b([^>]*)>/g)].map(j=>({t:parseFloat(/air="([^"]+)/.exec(j[1])?.[1]),g:parseFloat(/impact="([^"]+)/.exec(j[1])?.[1])})).filter(z=>z.t>0);
    for(const f of['lean','leanMax','yaw','gMax','rough','hAcc','accMin','accMax'])p[f]=num(e,'moto:'+f)??undefined;
    if(isFinite(p.lon)&&isFinite(p.lat)&&!(p.hAcc>35))P.push(p)}});
  if(P.length<30)throw Error('corta');if(P.filter(p=>isFinite(p.t)).length<P.length*.9)throw Error('sin hora');
  P.forEach((p,i)=>{const q=P[i-1];if(q&&p.seg!==q.seg&&hav([q.lon,q.lat],[p.lon,p.lat])>.05)p.gap=true});P.forEach(p=>delete p.seg);
  if(!est&&!montado)P.forEach(p=>{p.lean=p.leanMax=p.yaw=undefined});
  const T=P.filter((p,i,L)=>isFinite(p.t)&&(!i||p.t>=L[i-1].t)),S=Flow.signals(T);if(S.q.length<60)throw Error('corta');
  return{T,S,est,corte,jumps:T.some(p=>p.gMax!=null||p.rough!=null||p.lean!=null||p.jumps.length)?T.flatMap(p=>p.jumps):null}}

/** Puntos que hay que casar con el mapa, y lo que contesta puesto en la salida. */
const casar=S=>{const I=[];S.q.forEach((p,i)=>{if(i%2===0&&!p.gap)I.push(i)});return I};
function limites(S,I,m){S.lim=[];if(m?.lim)for(let k=1;k<I.length;k++)for(let i=I[k-1]+1;i<=I[k];i++)S.lim[i]=m.lim[k-1]}

// Qué cuenta como off: pista o camino donde no consta que esté prohibido ir en moto. a asfalto, o off que cuenta, n off que no cuenta, x prohibido, ? sin camino en el mapa, - corte.
// En las regiones de «abiertas» se puede ir por las pistas; en las demás, y dentro de «cerradas», solo valen las que el mapa marca como abiertas a motos.
const dentroDe=(p,L)=>L.some(c=>{const b=c.caja??=c[0].reduce((q,[x,y])=>[Math.min(q[0],x),Math.min(q[1],y),Math.max(q[2],x),Math.max(q[3],y)],[180,90,-180,-90]);if(p[0]<b[0]||p[1]<b[1]||p[0]>b[2]||p[1]>b[3])return false;
  let d=false;for(const r of c)for(let i=0,j=r.length-1;i<r.length;j=i++)if((r[i][1]>p[1])!==(r[j][1]>p[1])&&p[0]<(r[j][0]-r[i][0])*(p[1]-r[i][1])/(r[j][1]-r[i][1])+r[i][0])d=!d;return d});
// Cantabria cierra las pistas a las motos de ocio en época de incendios (Orden DES/44/2007 y plan de 2026: se toman las fechas más amplias)
const cierre=(p,t)=>{const d=new Date(t*1000),m=(d.getMonth()+1)*100+d.getDate();return m>=115&&m<=430||m>=801&&m<=1015&&(p[0]<-4.4||p[0]<-3.8&&p[1]<43.13)};
function permiso(v,p,t,L){if(v==='0')return'a';if(v==='1'||v==='3')return'o';if(v==='4')return'x';if(v!=='2')return'?';
  if(!L||Object.values(L.cerradas).some(z=>dentroDe(p,z)))return'n';const r=Object.keys(L.abiertas).find(k=>dentroDe(p,L.abiertas[k]));return!r||r==='cantabria'&&cierre(p,t)?'n':'o'}
/** El recorrido cada 50 m, [lon, lat, hora, tipo, altitud], para los retos. No sale del servidor: lleva la salida y la llegada. */
function traza(S,I,m,L,T){const V=[],E=T.filter(p=>p.ele!=null).length>T.length*.9?Flow.smooth(T.map(p=>p.ele??0),5):null;let e=0;if(m?.via)I.forEach((i,k)=>{V[i]=m.via[k]});const o=[];for(let i=0;i<S.q.length;i+=5){const q=S.q[i],c=[+q.lon.toFixed(5),+q.lat.toFixed(5)];let j=i;while(j<i+3&&V[j]===undefined)j++;if(E)while(e<T.length-1&&T[e+1].t<=q.t)e++;o.push([...c,Math.round(q.t),q.gap?'-':m?.via?permiso(V[j],c,q.t,L):'?',...(E?[Math.round(E[e])]:[])])}return o}
/** Metros de subida, sin contar los vaivenes del GPS. */
const sube=T=>{const E=T.map(p=>p.ele).filter(v=>v!=null);if(E.length<T.length*.9)return null;const A=Flow.smooth(E,5);let up=0,b=A[0];for(const v of A){if(v>b+12){up+=v-b;b=v}else if(v<b)b=v}return Math.round(up)};

/** Lo que piden las medallas y necesita la salida entera: curvas y notas por asfalto (a) y por off que cuenta (o). */
function extra(S,z){const n=S.q.length,cod=i=>z[Math.min(z.length-1,i/5|0)][3],C=Flow.curves(S,0,n-1),x={ca:0,co:0,horq:0,eses:0,seg:0,lim:0,limo:0,sf:0,sfo:0};let r=0,l=0,lo=0,p=null;
  for(const[i,j]of C){let g=0,k=i,tv=0;for(let q=i;q<=j;q++){g+=S.k[q]*Flow.STEP;if(Math.abs(S.lean[q])>Math.abs(S.lean[k]))k=q;if(q>i)tv+=Math.abs(S.lean[q]-S.lean[q-1])}
    const c=cod((i+j)>>1),pk=Math.abs(S.lean[k]),ok=tv-Math.abs(S.lean[k]-S.lean[i])-Math.abs(S.lean[k]-S.lean[j])<.25*Math.max(6,pk);
    if(c==='a')x.ca++;if(c==='o')x.co++;if(Math.abs(g)*180/Math.PI>=150)x.horq++;if(p&&i-p[1]<6&&Math.sign(S.k[i])!==Math.sign(S.k[p[0]]))x.eses++;
    r=p&&i-p[1]<=20?r+1:1;l=ok?l+1:0;lo=ok&&c==='o'?lo+1:0;x.seg=Math.max(x.seg,r);x.lim=Math.max(x.lim,l);x.limo=Math.max(x.limo,lo);p=[i,j]}
  let a=0,b=0;for(let i=0;i<n;i++){if((S.q[i].brk!=null?S.q[i].brk<-3.5:S.acc[i]<-1.8)||S.q[i].gap)a=b=0;else{a++;b=cod(i)==='o'?b+1:0}x.sf=Math.max(x.sf,a);x.sfo=Math.max(x.sfo,b)}x.sf=Math.round(x.sf/10)/10;x.sfo=Math.round(x.sfo/10)/10;
  for(const c of'ao'){let s=0,m=0;for(let i=0;i<n;){let j=i;while(j<n&&cod(j)===c)j++;if(j-i>=50){const f=Flow.score(S,i,j-1);if(f){s+=f.flow*(j-i);m+=j-i}}i=Math.max(j,i+1)}x['f'+c]=m*Flow.STEP>=(c==='a'?30000:10000)?Math.round(s/m):null}return x}

const CAT={flow:['flow',(x,e)=>e.flow,1],t:['tiempo',(x,e)=>x.closed?e.raw:e.t,0],traz:['trazada',(x,e)=>e.traz,1],suave:['suavidad',(x,e)=>e.suave,1],reg:['frenada',(x,e)=>e.reg,1],imp:['mejora',(x,e)=>e.imp>0?e.imp:null,1]};
const mio=x=>({...x.e,me:1,imp:x.prev!=null?x.r.flow-x.prev:null});
const tabla=(x,k)=>Flow.rank([mio(x),...x.group],e=>CAT[k][1](x,e),CAT[k][2],k==='t'?e=>e.flow:null);
const marcas=(x,k)=>x.hist.length?Flow.rank([mio(x),...x.hist],e=>CAT[k][1](x,e),CAT[k][2]):[];
const medTramo=x=>(x.group.length?Object.keys(CAT).map(k=>[tabla(x,k).find(z=>z.e.me)?.med,k,'grupo']):['flow','t'].map(k=>[marcas(x,k).find(z=>z.e.me)?.med,k,'yo'])).filter(z=>z[0]);

function medSalida(a,hora){const S=a.S,t=a.tot,L=S.q.length*Flow.STEP/1000,G=(a.jumps||[]).filter(j=>j.g>0).map(j=>j.g),n=Math.max(0,...a.sec.map(x=>1+x.hist.length)),r1=v=>Math.round(v*10)/10,z=v=>String(v).replace('.',',');
  return[['Fluidez',t.flow,[65,80,90],1,v=>`Flow ${v} en toda la salida`],['Mano fina',L>=5?r1(t.hard/L*10):null,[2,1,.3],0,v=>`${z(v)} frenazos bruscos cada 10 km`],['Curvero',t.curvas,[100,250,500],1,v=>`${v} curvas`],
   ['Dentro del límite',L>=5&&S.lim.length?Math.floor(Flow.inside(S)):null,[80,90,98],1,v=>`${v} % del recorrido sin pasar el límite genérico`],['Ambidiestro',t.curvas>=50?Math.abs(t.l-t.r):null,[6,4,2],0,v=>v?`${v}° de diferencia entre izquierda y derecha`:'Tumbas igual a los dos lados'],
   ['Kilómetros',Math.round(L),[50,150,300],1,v=>`${v} km`],['Cumbre',a.top,[1000,1500,2000],1,v=>`${v.toLocaleString('es',{useGrouping:'always'})} m de altitud máxima`],['Puertos',a.puertos?a.puertos.length:null,[1,3,5],1,v=>`${v} ${v===1?'puerto cruzado':'puertos cruzados'}`],
   ['Madrugón',hora,[9,8,7],0,v=>`Saliste a las ${Math.floor(v+1e-6)}:${String(Math.round(v%1*60)%60).padStart(2,'0')}`],['Fiel al tramo',n>1?n:null,[3,5,10],1,v=>`${v} pasadas por el mismo tramo`],['Aterrizaje suave',G.length?r1(Math.min(...G)):null,[3,2.5,2],0,v=>`Tu mejor caída, a ${z(v)} g`]]
   .filter(m=>m[1]!=null).map(([n,v,T,up,tx])=>{const k=T.filter(q=>up?v>=q:v<=q).length;return{n,med:k?4-k:0,tx:tx(v)}})}

/**
 * o: {gpx, montado, by, who, name, app, tz}; past: documentos «rides» del grupo; m(I puntos) => límites y tipo de vía;
 * lug: {towns, sitios}. Devuelve el documento que guarda la base, el mismo que hace la aplicación más «bot».
 */
async function analiza(o,past,m,lug){
  const{T,S,est,corte,jumps}=leer(o.gpx,o.montado),I=casar(S),km=await m(I.map(i=>[S.q[i].lon,S.q[i].lat]));limites(S,I,km);
  const tot=Flow.score(S);if(!tot)throw Error('parada');
  const ts=T[0].t,fin=T.at(-1).t,me=r=>!r.by||r.by===o.by,prev=past.filter(r=>!(me(r)&&Math.round(r.ts)===Math.round(ts))).sort((a,b)=>b.ts-a.ts);
  const sec=[];
  for(const r of prev)if(!me(r)||r.ts<ts)for(const q of r.sec||[]){const i=Flow.find(S,q);if(!i)continue;
    let x=sec.find(z=>Math.abs(z.i[0]-i[0])<15&&Math.abs(z.i[1]-i[1])<15);
    if(!x&&sec.every(z=>i[1]<z.i[0]+60||i[0]>z.i[1]-60)){const s=Flow.score(S,...i);if(!s)continue;sec.push(x={i,name:q.name,r:s,hist:[],group:[],closed:!!q.closed})}if(!x)continue;
    const e={flow:q.flow,...q.e};if(Math.abs((i[1]-i[0])*Flow.STEP-q.len)>q.len*.03)e.t=e.raw=null;
    if(me(r)){x.hist.push(e);x.prev??=q.flow}else{const g=x.group.find(z=>z.by===r.by);if(!g)x.group.push({...e,by:r.by});else for(const k of['flow','suave','traz','reg','t','raw'])if(e[k]!=null)g[k]=g[k]==null?e[k]:(k==='t'||k==='raw'?Math.min:Math.max)(g[k],e[k])}}
  // el grupo ve dónde empiezan los tramos: ninguno nuevo a menos de 300 m de la salida o la llegada
  const N=S.q.length,lejos=(i,j)=>hav([S.q[i].lon,S.q[i].lat],[S.q[j].lon,S.q[j].lat])>.3,nuevos=Flow.sectors(S).filter(i=>i[0]>=30&&i[1]<N-30&&i.every(j=>lejos(j,0)&&lejos(j,N-1))&&sec.every(z=>i[1]<z.i[0]||i[0]>z.i[1])).slice(0,Math.max(0,6-sec.length)).map(i=>({i,r:Flow.score(S,...i),hist:[],group:[]}));
  const cerca=(L,p,b)=>{let n='';for(const t of L){if(Math.abs(t[2]-p[1])>.25)continue;const d=hav([t[1],t[2]],p);if(d<b){b=d;n=t}}return n},vez={};
  for(const x of nuevos){const p=S.q[(x.i[0]+x.i[1])>>1],s=cerca(lug.sitios,[p.lon,p.lat],5),v=s?null:cerca(lug.towns,[p.lon,p.lat],25),n=s?s[3]:v?'Curvas de '+v[0]:'Curvas del km '+Math.round(p.s/1000);vez[n]=(vez[n]||0)+1;x.name=vez[n]>1?n+' '+vez[n]:n}
  sec.push(...nuevos);const ok=sec.filter(z=>z.r).map(z=>({...z,e:Flow.entry(S,z.i,z.r)})).sort((a,b)=>a.i[0]-b.i[0]);
  const vistos=new Set(),caja=[Infinity,Infinity,-Infinity,-Infinity];for(const p of S.q){caja[0]=Math.min(caja[0],p.lon);caja[1]=Math.min(caja[1],p.lat);caja[2]=Math.max(caja[2],p.lon);caja[3]=Math.max(caja[3],p.lat)}
  const puertos=lug.sitios.filter(p=>p[0]==='p'&&p[1]>caja[0]-.01&&p[1]<caja[2]+.01&&p[2]>caja[1]-.01&&p[2]<caja[3]+.01).filter(p=>S.q.some((q,i)=>i%8===0&&hav([q.lon,q.lat],[p[1],p[2]])<.35)).filter(p=>!vistos.has(p[3])&&vistos.add(p[3]));
  const h=new Date(ts*1000).toLocaleTimeString('es',{timeZone:o.tz||'Europe/Madrid',hour:'2-digit',minute:'2-digit',hour12:false}).split(':').map(Number),a={S,tot,sec:ok,jumps,top:km?.top??null,puertos};
  const M=medSalida(a,h[0]%24+h[1]/60),med=[0,0,0];ok.forEach(x=>{x.med=medTramo(x);x.med.forEach(z=>med[z[0]-1]++)});M.forEach(z=>{if(z.med)med[z.med-1]++});
  const z=traza(S,I,km,lug.legal,T),kms=t=>km?+(z.filter(p=>t.includes(p[3])).length*.05).toFixed(1):null;
  const c=i=>[+S.q[i].lon.toFixed(5),+S.q[i].lat.toFixed(5)];
  return{id:`r${Math.round(ts)}-${o.by.slice(0,6)}`,name:o.name,ts,km:S.q.length*Flow.STEP/1000,flow:tot.flow,by:o.by,who:o.who,med,
    sec:ok.map(x=>({name:x.name,a:c(x.i[0]),m:c((x.i[0]+x.i[1])>>1),b:c(x.i[1]),len:(x.i[1]-x.i[0])*Flow.STEP,flow:x.r.flow,e:x.e,closed:x.closed||false})),saved:Date.now(),
    bot:{v:2,app:o.app,fin,h:(fin-ts)/3600,suave:tot.suave,reg:tot.reg,traz:tot.traz,hard:tot.hard,curvas:tot.curvas,l:tot.l,r:tot.r,saltos:jumps?jumps.length:null,medido:S.real,est,corte,montado:!!o.montado,mapa:!!km,
      med:M,tramos:ok.map(x=>({n:x.name,flow:x.r.flow,prev:x.prev??null,med:x.med})),puertos:puertos.map(p=>p[3]),
      asf:kms('a'),off:kms('o'),offno:kms('nx'),top:km?.top??null,up:sube(T),dentro:S.lim.length?Math.round(Flow.inside(S)):null,x:extra(S,z)},
    traza:z}}
module.exports={analiza,leer,casar,limites,permiso};
