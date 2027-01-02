// Base de pistas de toda España: qué pistas hay y qué dice la norma de cada una. Los datos salen de datos/pistas.py, en celdas de un grado, y solo se cargan las que hacen falta.
(()=>{
const EST=['','Sin prohibición conocida','Por comprobar','Prohibida'],TIPO=['Camino asfaltado','Pista buena','Pista','Pista mala','Pista muy mala'];
const gun=async b=>new Uint8Array(await new Response(new Blob([b]).stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer());
/** Una celda: por tramo i, sus puntos son xy[2*off[i]]…xy[2*off[i+1]], en 1e-5 grados. */
function abre(u){const n=new DataView(u.buffer,u.byteOffset).getUint32(0,true),at=u.subarray(4,4+n),mo=u.subarray(4+n,4+2*n),id=u.subarray(4+2*n,4+7*n),off=new Uint32Array(n+1);let i=4+7*n,x=0,y=0,p=0,xy=new Int32Array(u.length);
  const rd=()=>{let s=0,r=0,b;do{b=u[i++];r|=(b&127)<<s;s+=7}while(b&128);return(r>>>1)^-(r&1)};
  for(let k=0;k<n;k++){off[k]=p;for(let m=rd();m--;p++){x+=rd();y+=rd();xy[2*p]=x;xy[2*p+1]=y}}off[n]=p;xy=xy.slice(0,2*p);
  // rejilla de unos 500 m con los trozos [tramo, punto] que pasan por cada cuadro
  const R=new Map(),c={n,at,mo,id,off,xy,R};for(let k=0;k<n;k++)for(let q=off[k]+1;q<off[k+1];q++){const X0=Math.floor(Math.min(xy[2*q-2],xy[2*q])/500),X1=Math.floor(Math.max(xy[2*q-2],xy[2*q])/500),Y0=Math.floor(Math.min(xy[2*q-1],xy[2*q+1])/500),Y1=Math.floor(Math.max(xy[2*q-1],xy[2*q+1])/500);for(let a=X0;a<=X1;a++)for(let b=Y0;b<=Y1;b++){const g=a*1e5+b,L=R.get(g);L?L.push(k,q):R.set(g,[k,q])}}
  return c}
const idDe=(c,i)=>{let v=0;for(let j=4;j>=0;j--)v=v*256+c.id[5*i+j];return v.toString(36).padStart(7,'0')};
/** El tramo de la celda más cercano a un punto, hasta m metros. */
function cerca(c,lon,lat,m){const X=lon*1e5,Y=lat*1e5,k=Math.cos(lat*Math.PI/180),gx=Math.floor(X/500),gy=Math.floor(Y/500);let d=m/1.11195,b=-1;const xy=c.xy;
  for(let a=-1;a<=1;a++)for(let e=-1;e<=1;e++){const L=c.R.get((gx+a)*1e5+gy+e);if(L)for(let j=0;j<L.length;j+=2){const q=L[j+1],ax=(xy[2*q-2]-X)*k,ay=xy[2*q-1]-Y,bx=(xy[2*q]-xy[2*q-2])*k,by=xy[2*q+1]-xy[2*q-1],l=bx*bx+by*by,t=l?Math.max(0,Math.min(1,-(ax*bx+ay*by)/l)):0,h=Math.hypot(ax+t*bx,ay+t*by);if(h<d){d=h;b=L[j]}}}
  return b<0?null:{i:b,d:d*1.11195}}
if(typeof module!=='undefined'){module.exports={abre,cerca,idDe};return}

const X=window.PRN,hoyF=()=>new Date().toLocaleDateString('sv');let nor=null,nor1=null;const T=X.pis={},M=new Map(),TOPE=16;let ix=null,motivos=[];
const indice=()=>ix??=fetch('pistas/indice.json').then(r=>r.json()).then(j=>(motivos=j.motivos,j)).catch(e=>{ix=null;throw e});
// se quedan en memoria las últimas usadas: Map guarda el orden
const celda=k=>{let c=M.get(k);if(c)M.delete(k);else c=fetch(`pistas/${k}.bin`).then(r=>r.arrayBuffer()).then(async b=>abre(await gun(b))).catch(e=>{M.delete(k);throw e});M.set(k,c);if(M.size>TOPE)M.delete(M.keys().next().value);return c};
const ks=async(w,s,e,n)=>{const I=await indice();return Object.entries(I.celdas).filter(([,b])=>b[0]<=e&&b[2]>=w&&b[1]<=n&&b[3]>=s).map(([k])=>k)};
/** Buscador para los puntos de un recorrido: f(lon,lat,metros) da {c,k,i,d} o null. Carga antes las celdas por las que pasa. */
async function busca(c){const S=new Set(c.map(p=>Math.floor(p[0]*10)+','+Math.floor(p[1]*10))),K=new Map();for(const q of S){const[a,b]=q.split(',').map(Number);for(const k of await ks(a/10-.001,b/10-.001,a/10+.101,b/10+.101))if(!K.has(k))K.set(k,null)}
  const B=(await indice()).celdas;for(const k of K.keys())K.set(k,await celda(k));
  return(x,y,m=20)=>{let r=null;for(const[k,c]of K){const b=B[k];if(x<b[0]-.001||x>b[2]+.001||y<b[1]-.001||y>b[3]+.001)continue;const h=cerca(c,x,y,r?r.d:m);if(h)r={...h,c,k}}return r}}
const cerrada=(c,i)=>{const p=c.off[i],n=nor1?.(c.xy[2*p]/1e5,c.xy[2*p+1]/1e5)&NORMAS.ley([hoyF()])&~7;return n&&(c.at[i]&7)?` Ahora está cerrada a las motos en ${NORMAS.CIERRES[n&-n][2]} por la época de incendios.`:''};
const texto=(c,i)=>{const a=c.at[i],m=motivos[c.mo[i]];return`${TIPO[a&7]} de nuestra base. ${EST[a>>3&3]}${m?': '+m.replace(/\.$/,''):''}.${cerrada(c,i)}${a&64?' Puede estar en mal estado.':''}`};
const ficha=h=>{const a=h.c.at[h.i];return{id:idDe(h.c,h.i),celda:h.k,e:a>>3&3,estado:EST[a>>3&3],tipo:TIPO[a&7],dudosa:!!(a&64),motivo:motivos[h.c.mo[h.i]],d:h.d}};
/** El tramo de un punto del mapa. Una confirmación se guarda con {id, lon, lat}: si el id ya no está (en la v2 se alargaron 21.821 tramos), vale el que pase por ese sitio. */
T.tramo=async({id,lon,lat},m=25)=>{const f=await busca([[lon,lat]]);if(id){id=id.slice(0,7);for(const k of await ks(lon-.05,lat-.05,lon+.05,lat+.05)){const c=await celda(k);for(let i=0;i<c.n;i++)if(idDe(c,i)===id)return{...ficha({c,k,i,d:0}),por:'id'}}}const h=f(lon,lat,m);return h?{...ficha(h),por:'sitio'}:null};

const km=(a,b)=>{const k=Math.cos((a[1]+b[1])*Math.PI/360);return Math.hypot((a[0]-b[0])*k,a[1]-b[1])*111.195};
/** El mapa de normas: (lon,lat) → normas. */
T.normas=()=>nor??=fetch('normas.bin').then(r=>r.arrayBuffer()).then(async b=>nor1=NORMAS.abre(await gun(b))).catch(e=>{nor=null;throw e});
/** Apunta en un tramo de ruta cuánto va por pistas de la base, con las normas ley (las de NORMAS). Devuelve los sitios que hay que rodear: las prohibidas, las cerradas esos días y, si no se aceptan, las que están por comprobar.
 * El motor ya las esquiva con sus mapas; la base sabe más de cada una. */
T.leg=async(r,ley=0)=>{const V=r.runs.filter(q=>q[0]===2);r.bl=r.bd=0;if(!V.length)return[];const f=await busca(V.flatMap(([,a,b])=>r.c.slice(a,b+1))),en=ley?await T.normas():()=>0,mal=[];
  const N=[],asf=i=>r.niv?.some(q=>q[0]===1&&q[1]<=i&&i<q[2]);for(const q of r.runs){if(q[0]!==2){N.push(q);continue}let u=null;for(let i=q[1];i<q[2];i++){const A=r.c[i],B=r.c[i+1],l=km(A,B),h=f((A[0]+B[0])/2,(A[1]+B[1])/2,18),m=en((A[0]+B[0])/2,(A[1]+B[1])/2)&ley;let e=h?h.c.at[h.i]>>3&3:0;if(h&&m&~7&&!asf(i))e=3;else if(!e&&r.ley)e=1;/* no está en la base, pero el motor ya la ha mirado con las normas */if(e===1)r.bl+=l;else if(e===2)r.bd+=l;const t=e===3?4:e===2&&ley&6?-2:2;if(u&&u[0]===t){u[2]=i+1;u.l+=l}else{u=[t,i,i+1];u.l=l;N.push(u)}}}
  for(const u of N)if(u.l!==undefined&&u[0]!==2){const p=u[0]===4;if(!p||u.l<.03)u[0]=2;if(u.l>=.03){if(p)r.priv+=u.l;let d=0,v=Math.min(u.l/2,.5);for(let i=u[1];i<u[2]&&mal.length<60;i++){const A=r.c[i],B=r.c[i+1];d+=km(A,B);if(d>=v){mal.push([(A[0]+B[0])/2,(A[1]+B[1])/2,25]);v=d+1}}}}
  r.runs=[];for(const[t,a,b]of N){const u=r.runs.at(-1);if(u&&u[0]===t&&u[2]===a)u[2]=b;else r.runs.push([t,a,b])}return mal};
/** Reparte los km de pista de un recorrido grabado: en la base, por comprobar y nueva. */
T.match=async(c,m)=>{if(!m.via||!(m.base>0))return m;const f=await busca(c);let base=0,dud=0,nueva=0;for(let i=1;i<c.length;i++){if(!(m.niv[i]>1&&m.niv[i]!==5))continue;const l=km(c[i-1],c[i]),h=f(c[i][0],c[i][1],30),e=h?h.c.at[h.i]>>3&3:0;if(e===1)base+=l;else if(e)dud+=l;else nueva+=l}
  const s=base+dud+nueva,k=s?m.base/s:0;return s?{...m,base:base*k,dud:dud*k,nueva:nueva*k}:{...m,base:0,nueva:m.base}};

/** Dibuja las pistas de lo que se ve, desde el zoom 11. */
T.mapa=map=>{let v='',n=0;const go=async()=>{await T.normas().catch(()=>{});const s=map.getSource('pis');if(!s||map.getZoom()<11)return;const b=map.getBounds(),w=b.getWest(),e=b.getEast(),S=b.getSouth(),N=b.getNorth();
    if(v){const[a,c,d,f]=v;if(w>=a&&S>=c&&e<=d&&N<=f)return}const mx=Math.min(.15,(e-w)/2),my=Math.min(.12,(N-S)/2),V=[w-mx,S-my,e+mx,N+my],my1=++n,K=await ks(...V).catch(()=>[]),F=[],[a,c,d,f]=V.map(q=>q*1e5);
    for(const k of K){const C=await celda(k).catch(()=>null);if(my1!==n)return;if(!C)continue;const{xy,off,at}=C;
      for(let i=0;i<C.n;i++){let x0=1e9,x1=-1e9,y0=1e9,y1=-1e9;for(let p=off[i];p<off[i+1];p++){const x=xy[2*p],y=xy[2*p+1];if(x<x0)x0=x;if(x>x1)x1=x;if(y<y0)y0=y;if(y>y1)y1=y}if(x0>d||x1<a||y0>f||y1<c)continue;const L=[];for(let p=off[i];p<off[i+1];p++)L.push([xy[2*p]/1e5,xy[2*p+1]/1e5]);F.push({type:'Feature',properties:{e:at[i]>>3&3,x:texto(C,i)},geometry:{type:'LineString',coordinates:L}})}}
    if(my1!==n)return;v=V;s.setData({type:'FeatureCollection',features:F})};
  map.on('moveend',go);go()};
/** Lo que se sabe de la pista que hay en ese punto del mapa. */
T.en=(map,b)=>map.queryRenderedFeatures(b,{layers:['base']})[0]?.properties.x||'';
})();
