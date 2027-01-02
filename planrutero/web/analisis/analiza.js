// El bot del servidor dentro del móvil. Lo abre Salidas.java sin pantalla por cada salida grabada; bot.js es bot/flow.js y bot/analisis.js tal cual (los junta adaptar.py).
let pend=null;window.casado=t=>{const f=pend;pend=null;f?.(t)};
const norm=s=>String(s||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').trim().toLowerCase();
const gun=async f=>new Response((await fetch(f)).body.pipeThrough(new DecompressionStream('gzip'))).json();
/** Las salidas del grupo que ya conoce este móvil: la misma base de datos que usa la aplicación. */
const guardadas=()=>new Promise(ok=>{const r=indexedDB.open('planrutero',1);r.onupgradeneeded=()=>r.result.createObjectStore('d');r.onerror=()=>ok([]);r.onsuccess=()=>{try{const q=r.result.transaction('d').objectStore('d').getAll(IDBKeyRange.bound('rides/','rides/\uffff'));q.onsuccess=()=>ok(q.result.map(x=>x.v));q.onerror=()=>ok([])}catch{ok([])}}});
(async()=>{const s=JSON.parse(PRMesa.trabajo());
  const[gpx,past,lug,legal,huella]=await Promise.all([fetch('salida.gpx').then(r=>{if(!r.ok)throw Error('gpx');return r.text()}),guardadas(),gun('lugares.bin'),gun('legal.bin'),fetch('huella.txt').then(r=>r.text())]);
  const mapa=P=>new Promise(ok=>{pend=t=>ok(t?JSON.parse(t):null);PRMesa.casa(JSON.stringify(P.flat().map(v=>+v.toFixed(6))))});
  const d=await BOT.analiza({gpx,montado:s.montado,by:s.yo,who:s.quien,name:s.nombre,app:s.app},past,mapa,{...lug,legal});
  const{traza,...doc}=d;doc.bot.movil=true;PRMesa.hecho(JSON.stringify(doc),JSON.stringify({huella,vistos:Object.fromEntries(past.map(r=>[r.id,r.saved??null])),d}))
})().catch(e=>PRMesa.no(String(e.message||e)));
