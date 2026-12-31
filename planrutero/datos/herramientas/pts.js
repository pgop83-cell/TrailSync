// node pts.js <router.js> <graph.bin>: puntos medios de las pistas del grafo, en p0..p3.txt
const fs=require('fs');const R=require(require('path').resolve(process.argv[2]));const zlib=require('zlib');let b=fs.readFileSync(process.argv[3]);if(b[0]===31)b=zlib.gunzipSync(b);const G=R.parse(b.buffer.slice(b.byteOffset,b.byteOffset+b.length));
const L=[];for(let e=0;e<G.E;e++){const c=G.cs[e]&15,s=G.cs[e]>>4;if(!(c===8||c<8&&s>1))continue;const n=G.off[e+1]-G.off[e],m=G.off[e]+(n>>1),x=n>2?G.xy[2*m]:(G.xy[2*m]+G.xy[2*m-2])/2,y=n>2?G.xy[2*m+1]:(G.xy[2*m+1]+G.xy[2*m-1])/2;L.push([e,x/1e5,y/1e5])}
const cel=p=>Math.floor(p[1]/.03125)*10000+Math.floor(p[2]/.03125);L.sort((a,b)=>cel(a)-cel(b)||a[1]-b[1]);console.log(L.length);
const K=4;for(let k=0;k<K;k++)fs.writeFileSync('p'+k+'.txt',L.slice(L.length*k/K|0,L.length*(k+1)/K|0).map(p=>p.join(' ')).join('\n'));
