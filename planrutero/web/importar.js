// Abrir un GPX como ruta. Va dentro de app.js: lo mete adaptar.py. Un archivo puede traer varias rutas: cada una se dibuja suelta, sin unirlas con rectas.
const CORTE=.3; // km. Un hueco menor dentro de la misma ruta es un corte del GPS, no otra ruta
/** Las rutas de un GPX: [{name,c}]. De cada <trk>, sus <trkseg>; si no hay, las <rte>. */
function lineas(x,nom){const pt=(e,t)=>[...e.getElementsByTagNameNS('*',t)].map(p=>[+p.getAttribute('lon'),+p.getAttribute('lat')]).filter(p=>isFinite(p[0])&&isFinite(p[1])),L=[];
  const de=(e,t,S)=>{const n=[...e.children].find(q=>q.localName==='name')?.textContent.trim()||'',J=[];for(const c of S){const u=J.at(-1);if(!c.length)continue;if(u&&Plan.hav(u.at(-1),c[0])<=CORTE)u.push(...c);else J.push([...c])}const V=J.filter(c=>c.length>1);V.forEach((c,k)=>L.push({name:n&&V.length>1?`${n}, tramo ${k+1}`:n,c}))};
  for(const e of x.getElementsByTagNameNS('*','trk'))de(e,'trk',[...e.getElementsByTagNameNS('*','trkseg')].map(s=>pt(s,'trkpt')));
  if(!L.length)for(const e of x.getElementsByTagNameNS('*','rte'))de(e,'rte',[pt(e,'rtept')]);
  return L.map((l,k)=>({...l,name:l.name||(L.length>1?`${nom}, ruta ${k+1}`:nom)}))}
const cabeAqui=c=>c.every(p=>p[0]>Z.w&&p[0]<Z.e&&p[1]>Z.s&&p[1]<Z.n);
async function imp(f){const x=new DOMParser().parseFromString(await f.text(),'application/xml'),nom=[...(x.documentElement?.children||[])].find(e=>e.localName==='metadata')?.getElementsByTagNameNS('*','name')[0]?.textContent.trim()||x.getElementsByTagNameNS('*','name')[0]?.textContent.trim()||f.name.replace(/\.gpx$/i,''),L=lineas(x,nom);if(!L.length)return say('Ese archivo no trae ninguna ruta que pueda leer.');
  for(const l of L)l.km=Plan.cum(l.c).at(-1);const una=L.length===1,T=L.reduce((a,l)=>a+l.km,0);imported={...L[0],name:una?nom:L[0].name,l:L};map.getSource('imp').setData(fc(L.map(l=>ln(l.c))));fit(L.flatMap(l=>l.c));
  const fuera='<p class="mut">Queda fuera de España y Portugal, así que aquí solo se puede ver.</p>';
  tip(una?`<b>${esc(nom)}</b><p>${km(T)} km. Está dibujada en blanco discontinuo.</p>${cabeAqui(L[0].c)?'<button class="go" data-a="useimp">Editarla como ruta</button>':fuera} <button data-a="tipx">Cerrar</button>`
    :`<b>${esc(nom)}</b><p>Trae ${L.length} rutas, ${km(T)} km en total. Están dibujadas en blanco discontinuo. ${L.some(l=>cabeAqui(l.c))?'Elige cuál quieres editar.':''}</p>${L.some(l=>cabeAqui(l.c))?'':fuera}<div style="max-height:36vh;overflow:auto;margin-bottom:10px">${L.map((l,i)=>`<div class="place"><div><b>${esc(l.name)}</b><small>${km(l.km)} km</small></div>${cabeAqui(l.c)?`<button data-a="useimp" data-i="${i}" aria-label="Editar ${esc(l.name)}">Editar</button>`:''}</div>`).join('')}</div><button data-a="tipx">Cerrar</button>`)}
