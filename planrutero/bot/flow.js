// Telemetría de una salida: de puntos con hora a flow, curvas, inclinación y sectores.
const Flow={
  R:6371000,G:9.81,STEP:10,
  // remuestrea cada 10 m. Puntos: {lon,lat,t(s)} y, si se midieron, lean y leanMax (grados, derecha +), speed (m/s), yaw (grados/s, derecha +)
  sample(P){const k=Math.cos(P[0].lat*Math.PI/180)*111195,xy=P.map(p=>[p.lon*k,p.lat*111195]),d=[0];for(let i=1;i<P.length;i++)d.push(d[i-1]+Math.hypot(xy[i][0]-xy[i-1][0],xy[i][1]-xy[i-1][1]));
    const D=d.at(-1),n=Math.floor(D/Flow.STEP),o=[],mix=(j,q,f)=>P[j][f]==null?null:q(P[j][f],P[j+1][f]??P[j][f]);let j=0;for(let i=0;i<=n;i++){const s=i*Flow.STEP;while(j<d.length-2&&d[j+1]<s)j++;const f=(s-d[j])/((d[j+1]-d[j])||1),q=(a,b)=>a+(b-a)*Math.min(1,Math.max(0,f));o.push({s,x:q(xy[j][0],xy[j+1][0]),y:q(xy[j][1],xy[j+1][1]),t:q(P[j].t,P[j+1].t),lon:q(P[j].lon,P[j+1].lon),lat:q(P[j].lat,P[j+1].lat),lean:mix(j,q,'lean'),speed:mix(j,q,'speed'),yaw:mix(j,q,'yaw')})}
    P.forEach((p,i)=>{if(p.gap)for(let z=Math.max(0,Math.floor(d[i-1]/Flow.STEP)-2);z<=Math.min(n,Math.ceil(d[i]/Flow.STEP)+2);z++)o[z].gap=1;if(p.leanMax!=null){const z=o[Math.min(n,Math.round(d[i]/Flow.STEP))];if(z&&Math.abs(p.leanMax)>Math.abs(z.peak??0))z.peak=p.leanMax}if(p.accMin!=null){const z=o[Math.min(n,Math.round(d[i]/Flow.STEP))];if(z)z.brk=Math.min(z.brk??9,p.accMin)}});return o},
  smooth(a,w){const o=new Array(a.length);let s=0,n=0,l=0,r=-1;for(let i=0;i<a.length;i++){while(r<Math.min(a.length-1,i+w)){s+=a[++r];n++}while(l<i-w){s-=a[l++];n--}o[i]=s/n}return o},
  signals(P){const q=Flow.sample(P),n=q.length,X=Flow.smooth(q.map(p=>p.x),2),Y=Flow.smooth(q.map(p=>p.y),2);
    let v=q.map((p,i)=>{const a=q[Math.max(0,i-2)],b=q[Math.min(n-1,i+2)],dt=b.t-a.t;return dt>0?(b.s-a.s)/dt:0});v=Flow.smooth(v.map((z,i)=>Math.min(q[i].speed??z,60)),1);
    let k=q.map((_,i)=>{const a=Math.max(0,i-2),b=Math.min(n-1,i+2),h1=Math.atan2(Y[i]-Y[a],X[i]-X[a]),h2=Math.atan2(Y[b]-Y[i],X[b]-X[i]);let h=h2-h1;h=Math.atan2(Math.sin(h),Math.cos(h));return i-a&&b-i?h/((b-a)/2*Flow.STEP):0});k=Flow.smooth(k.map((z,i)=>q[i].yaw!=null&&v[i]>3?-q[i].yaw*Math.PI/180/v[i]:z),1);
    const acc=v.map((z,i)=>{const a=v[Math.max(0,i-1)],b=v[Math.min(n-1,i+1)];return z*(b-a)/((Math.min(n-1,i+1)-Math.max(0,i-1))*Flow.STEP)});
    const lean=q.map((p,i)=>p.lean!=null?p.lean:Math.max(-55,Math.min(55,-Math.atan(v[i]*v[i]*k[i]/Flow.G)*180/Math.PI))); // positivo = derecha
    q.forEach((p,i)=>{if(p.gap)v[i]=k[i]=acc[i]=lean[i]=0});const m=q.filter(p=>p.lean!=null).length;return{q,v,k,acc,lean,real:m>n*.8,part:m>0&&m<=n*.8}},
  curves(S,a,b){const o=[];let i=a;while(i<=b){if(Math.abs(S.k[i])<1/120){i++;continue}const sg=Math.sign(S.k[i]);let j=i;while(j<b&&Math.sign(S.k[j+1])===sg&&Math.abs(S.k[j+1])>=1/120)j++;if(j-i>=2)o.push([i,j]);i=j+1}return o},
  // 0-100. No premia ir más rápido: mide aceleraciones respecto a la velocidad propia, frenazos y correcciones en curva
  score(S,a=0,b=S.v.length-1){let sum=0,m=0,vm=0,hard=0,was=false;for(let i=a;i<=b;i++){if(S.v[i]<1.5)continue;sum+=S.acc[i]**2;vm+=S.v[i];m++;const h=S.q[i].brk!=null?S.q[i].brk<-3.5:S.acc[i]<-1.8;if(h&&!was)hard++;was=h}if(m<5)return null;vm/=m;
    const km=(b-a)*Flow.STEP/1000,cl=x=>Math.max(0,Math.min(100,x)),suave=cl(112-48*Math.sqrt(sum/m)/(.045*vm+.18)),reg=cl(100-14*hard/Math.max(km,.5));
    const C=Flow.curves(S,a,b);let ex=0;for(const[i,j]of C){let pk=i,tv=0;for(let z=i;z<=j;z++)if(Math.abs(S.lean[z])>Math.abs(S.lean[pk]))pk=z;for(let z=i+1;z<=j;z++)tv+=Math.abs(S.lean[z]-S.lean[z-1]);const base=Math.abs(S.lean[pk]-S.lean[i])+Math.abs(S.lean[pk]-S.lean[j]);ex+=Math.min(1.5,Math.max(0,tv-base)/Math.max(6,Math.abs(S.lean[pk])))}
    const traz=C.length>=2?cl(100-110*ex/C.length):suave;let l=0,r=0;for(let i=a;i<=b;i++){const w=S.q[i].peak??S.lean[i];l=Math.max(l,-w,-S.lean[i]);r=Math.max(r,w,S.lean[i])}
    return{flow:Math.round(suave*.4+reg*.25+traz*.35),suave:Math.round(suave),reg:Math.round(reg),traz:Math.round(traz),hard,curvas:C.length,l:Math.round(l),r:Math.round(r),v:vm*3.6}},
  // tiempo de un tramo. raw: el real. t: por encima del límite de la vía cuenta como si fueras justo al límite, así correr más no da ventaja
  time(S,a,b){let raw=0,t=0;for(let i=a;i<b;i++){if(S.q[i].gap||S.q[i+1].gap)return null;const d=S.q[i+1].t-S.q[i].t;raw+=d;t+=Math.max(d,Flow.STEP*3.6/(S.lim?.[i+1]||30))}return{raw,t}},
  // parte del recorrido dentro del límite, con 5 km/h de margen por el error del GPS
  inside(S){let n=0,k=0;S.v.forEach((v,i)=>{if(S.q[i].gap||v<1.5)return;n++;if(v*3.6<=(S.lim?.[i]||30)+5)k++});return n?k/n*100:0},
  // resultado comparable de un tramo
  entry(S,[a,b],r=Flow.score(S,a,b)){if(!r)return null;const z=Flow.time(S,a,b);return{flow:r.flow,suave:r.suave,traz:r.traz,reg:r.reg,hard:r.hard,t:z?Math.round(z.t):null,raw:z?Math.round(z.raw):null}},
  // clasificación: mismo valor, mismo puesto. Medallas para los tres primeros, nunca para el último ni si empatan todos
  rank(L,val,up=1,tie){const V=L.map(e=>({e,v:val(e)})).filter(x=>x.v!=null&&isFinite(x.v)),better=(a,b)=>a.v!==b.v?(up?a.v>b.v:a.v<b.v):tie?tie(a.e)>tie(b.e):false;V.forEach(x=>x.pos=1+V.filter(y=>better(y,x)).length);const top=Math.min(3,V.length-1),flat=V.every(x=>x.pos===1);V.forEach(x=>x.med=!flat&&x.pos<=top?x.pos:0);return V.sort((a,b)=>a.pos-b.pos)},
  stars(f){return f>=90?5:f>=80?4:f>=65?3:f>=50?2:1},
  // los tramos con más curvas, de 2 a 3 km, sin solaparse
  sectors(S,max=6){const L=250,n=S.k.length;if(n<L)return n>60?[[0,n-1]]:[];const c=[0];for(const x of S.k)c.push(c.at(-1)+Math.abs(x)*Flow.STEP);const W=[];for(let i=0;i+L<n;i+=10)W.push([c[i+L]-c[i],i]);W.sort((a,b)=>b[0]-a[0]);const o=[];for(const[,i]of W){if(o.length>=max)break;if(o.every(z=>Math.abs(z[0]-i)>L+20))o.push([i,i+L])}return o.sort((a,b)=>a[0]-b[0])},
  // busca un sector guardado dentro de esta salida
  find(S,sec){const near=(p,from)=>{let b=60,j=-1;for(let i=from;i<S.q.length;i++){const d=Math.hypot((S.q[i].lon-p[0])*Math.cos(p[1]*Math.PI/180),S.q[i].lat-p[1])*111195;if(d<b){b=d;j=i}else if(j>=0&&d>150)break}return j},a=near(sec.a,0);if(a<0)return null;const m=near(sec.m,a);if(m<0)return null;const b=near(sec.b,m);if(b<0)return null;const len=(b-a)*Flow.STEP;return Math.abs(len-sec.len)<sec.len*.15?[a,b]:null},
  // salida simulada sobre un trazado real, solo para el ejemplo. q: 0 suave, 1 brusco
  sim(line,q,seed,pace=1){let s=seed;const rnd=()=>(s=(s*16807)%2147483647)/2147483647-.5,P=line.map(c=>({lon:c[0],lat:c[1],t:0}));P.forEach((p,i)=>p.t=i);const S=Flow.signals(P),n=S.k.length,v=new Array(n);let w=0,w2=0;
    for(let i=0;i<n;i++){w=w*.93+rnd()*.5*q;v[i]=Math.min(15*pace,Math.sqrt(2.1/Math.max(Math.abs(S.k[i]),.004)))*(1+w);v[i]=Math.max(3.5,v[i])}
    const am=.55+q*1.5;for(let i=1;i<n;i++)v[i]=Math.min(v[i],Math.sqrt(v[i-1]**2+2*am*.8*Flow.STEP));for(let i=n-2;i>=0;i--)v[i]=Math.min(v[i],Math.sqrt(v[i+1]**2+2*am*1.25*Flow.STEP));const vs=Flow.smooth(v,q<.35?3:1);let t=0;
    return S.q.map((p,i)=>{if(i)t+=Flow.STEP/vs[i];w2=w2*.6+rnd()*16*q;return{lon:p.lon,lat:p.lat,t,lean:-Math.atan(vs[i]**2*S.k[i]/Flow.G)*180/Math.PI+(Math.abs(S.k[i])>1/160?w2:0)}})}
};
if(typeof module!=='undefined')module.exports=Flow;
