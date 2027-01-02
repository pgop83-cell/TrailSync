// El mapa de normas (motor/perfiles/normas.bin, hecho con datos/normas.py) en la web. Lo usan la aplicación (PRN.ley) y el motor del pasillo, que lo carga en su worker.
// Cada norma es un número: 1 parque nacional, 2 parque natural, 4 comunidad donde solo valen las pistas autorizadas, 8 y 16 cierres de Cantabria, 32 cierre de Andalucía.
const NORMAS=(()=>{
/** Época de cierre de cada norma: mes y día, [desde, hasta]. Cantabria: Orden DES/44/2007 y Plan de 2026 (del 1 de febrero al 30 de abril y, en Liébana, Campoo y Los Valles, del 1 de agosto al 15 de octubre); se empieza el 15 de enero porque las fechas cambian de un año a otro. Andalucía: Orden de 21/05/2009. */
const CIERRES={8:[115,430,'Cantabria'],16:[801,1015,'Liébana, Campoo y Los Valles'],32:[601,1015,'Andalucía']};
function abre(b){const d=new DataView(b.buffer,b.byteOffset,b.byteLength),an=d.getUint16(0,true),al=d.getUint16(2,true),x0=d.getInt32(4,true),y0=d.getInt32(8,true),p=d.getInt32(12,true),F=new Uint32Array(al+1);let i=16;for(let j=0;j<al;j++){F[j]=i;i+=2+3*d.getUint16(i,true)}
  return(lon,lat)=>{const x=Math.floor((lon*1e6-x0)/p),y=Math.floor((lat*1e6-y0)/p);if(x<0||y<0||x>=an||y>=al)return 4;let a=0,z=d.getUint16(F[y],true)-1;const o=F[y]+2;while(a<z){const m=(a+z+1)>>1;if(d.getUint16(o+3*m,true)<=x)a=m;else z=m-1}return d.getUint8(o+3*a+2)}}
/** ¿Está cerrada una vía? via: 0 no es pista, 1 pista asfaltada, 2 abierta a motos según el mapa, 3 pista sin más. La misma cuenta que Ley.java. */
const cierra=(via,n,ley)=>(n&ley&(via<1?0:via===1?1:via===2?~4:~0))!==0;
/** Las normas que cuentan en unos días (AAAA-MM-DD). dud: se aceptan las pistas por comprobar, pero nunca parques nacionales ni cierres. */
const ley=(F,dud)=>{let l=dud?1:7;for(const f of F){const m=+f.slice(5,7)*100+ +f.slice(8,10);for(const k in CIERRES)if(m>=CIERRES[k][0]&&m<=CIERRES[k][1])l|=+k}return l};
return{abre,cierra,ley,CIERRES}})();
if(typeof module!=='undefined')module.exports=NORMAS;
