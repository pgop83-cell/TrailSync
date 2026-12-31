// Mide una salida en los tramos del grupo: una marca por cada pasada, y la ficha del tramo (pendiente, perfil y terreno).
// Las notas y el tiempo salen de flow.js, como en el análisis de la salida.
const Flow=require('./flow.js'),{leer,casar,limites,permiso}=require('./analisis.js');
const D=(p,c)=>Math.hypot((p.lon-c[0])*Math.cos(c[1]*Math.PI/180),p.lat-c[1])*111195;

/** Todas las pasadas de la salida por un tramo, en su sentido: [[desde, hasta], …]. Flow.find solo encuentra la primera, y falla si el final se pisa dos veces. */
function pasadas(S,q){
  // cada vez que se pasa a menos de 60 m de un punto, su momento más cercano
  const veces=c=>{const o=[];let j=-1,b=60;S.q.forEach((p,i)=>{const d=D(p,c);if(d<b){b=d;j=i}else if(j>=0&&d>150){o.push(j);j=-1;b=60}});if(j>=0)o.push(j);return o};
  const A=veces(q.a),M=A.length?veces(q.m):[],B=M.length?veces(q.b):[],o=[],mal=(a,b)=>Math.abs((b-a)*Flow.STEP-q.len);let fin=0;
  for(const a of A){if(a<fin)continue;const b=B.filter(b=>b>a&&mal(a,b)<q.len*.15&&M.some(m=>m>a&&m<b)).sort((x,y)=>mal(a,x)-mal(a,y))[0];if(b){o.push([a,b]);fin=b}}
  return o}

/** Pendiente y terreno entre dos puntos de la salida. La altura es la del terreno en los mapas, no la del GPS, que baila demasiado. */
function ficha(S,I,m,[a,b]){
  if(!m?.niv)return null;const K=[];I.forEach((i,k)=>{if(i>=a&&i<=b)K.push(k)});if(K.length<10)return null;
  const ni=Array(7).fill(0);let sin=0;for(const k of K)m.niv[k]<0?sin++:ni[m.niv[k]]++;
  const o={niv:ni.map(v=>Math.round(v/K.length*100)),sin:Math.round(sin/K.length*100),curvas:Flow.curves(S,a,b).length};
  const H=K.map(k=>m.alt?.[k]??null);if(H.filter(v=>v==null).length>H.length*.2)return o;
  for(let i=0;i<H.length;i++)if(H[i]==null){let j=i;while(j<H.length&&H[j]==null)j++;const x=H[i-1]??H[j],y=H[j]??x;for(let k=i;k<j;k++)H[k]=x+(y-x)*(k-i+1)/(j-i+1)}
  // cada punto son 20 m: se alisa en 200 y la pendiente máxima es la de 200 seguidos
  const A=Flow.smooth(H,5),n=A.length,L=(n-1)*20;let up=0,down=0,b0=A[0],t0=A[0],mx=0;
  for(const v of A){if(v>b0+3){up+=v-b0;b0=v}else if(v<b0)b0=v;if(v<t0-3){down+=t0-v;t0=v}else if(v>t0)t0=v}
  for(let i=10;i<n;i++){const p=(A[i]-A[i-10])/2;if(Math.abs(p)>Math.abs(mx))mx=p}
  const N=Math.min(60,n);return{...o,up:Math.round(up),down:Math.round(down),media:+((A[n-1]-A[0])/L*100).toFixed(1),max:+mx.toFixed(1),alto:Math.round(Math.max(...A)),bajo:Math.round(Math.min(...A)),perfil:Array.from({length:N},(_,i)=>Math.round(A[Math.round(i*(n-1)/(N-1))]))}}

/** o: {gpx, montado}; L: tramos {id, a, m, b, len}. */
async function mide(o,L,mapa,legal){
  const{S}=leer(o.gpx,o.montado),P=L.map(q=>[q,pasadas(S,q)]).filter(x=>x[1].length),marcas=[],fichas={};if(!P.length)return{marcas,fichas};
  const I=casar(S),m=await mapa(I.map(i=>[S.q[i].lon,S.q[i].lat]));limites(S,I,m);const n=S.q.length,c=i=>[S.q[i].lon,S.q[i].lat];
  for(const[q,Z]of P)for(const[a,b]of Z){const r=Flow.score(S,a,b);if(!r)continue;const e=Flow.entry(S,[a,b],r),igual=Math.abs((b-a)*Flow.STEP-q.len)<=q.len*.03;
    let tope=0,no=0,k=0,v=0,d=0;for(let i=a;i<b;i++)tope+=Flow.STEP*3.6/(S.lim[i+1]||30);
    for(let i=a;i<=b;i++)if(!S.q[i].gap&&S.v[i]>=1.5){v++;if(S.v[i]*3.6<=(S.lim[i]||30)+5)d++}
    I.forEach((i,j)=>{if(i>=a&&i<=b){k++;if('nx'.includes(permiso(m?.via?.[j],c(i),S.q[i].t,legal)))no++}});
    marcas.push({id:q.id,t0:Math.round(S.q[a].t),flow:e.flow,suave:e.suave,traz:e.traz,reg:e.reg,l:r.l,r:r.r,t:m&&igual?e.t:null,raw:m&&igual?e.raw:null,tope:m?Math.round(tope):null,
      dentro:m?Math.round(d/Math.max(v,1)*100):null,no:m?Math.round(no/Math.max(k,1)*100):0,
      // empieza o acaba junto a la salida o la llegada: solo la ve quien la hizo
      casa:[a,b].some(i=>D(S.q[i],c(0))<300||D(S.q[i],c(n-1))<300)});
    fichas[q.id]??=ficha(S,I,m,[a,b])}
  return{marcas,fichas}}
module.exports={mide,pasadas};
