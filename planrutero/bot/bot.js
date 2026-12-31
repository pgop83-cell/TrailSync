// Lo llama el servidor por cada salida: node bot.js <trabajo.json>. Escribe el documento en la salida, o {"error"}.
// Si el trabajo trae «tramos», solo mide la salida en ellos (tramos.js).
const fs=require('fs'),path=require('path'),zlib=require('zlib'),{execFileSync}=require('child_process'),{analiza}=require('./analisis.js');
const T=JSON.parse(fs.readFileSync(process.argv[2],'utf8')),dat=n=>JSON.parse(zlib.gunzipSync(fs.readFileSync(path.join(__dirname,'datos',n)))),lug={...dat('lugares.json.gz'),legal:dat('legal.json.gz')};
// el tipo de vía de cada punto sale de los mismos mapas que usa la aplicación
const mapa=async P=>{if(!T.java||!T.mapas)return null;const f=process.argv[2]+'.puntos';try{fs.writeFileSync(f,P.map(p=>p[0].toFixed(6)+' '+p[1].toFixed(6)).join('\n'));
  return JSON.parse(execFileSync(T.java,['-Xmx320m','-cp',['brouter.jar','moto.jar'].map(x=>path.join(__dirname,x)).join(path.delimiter),'btools.router.Casar',T.mapas,path.join(__dirname,'mixta.brf'),f],{encoding:'utf8',timeout:240000,maxBuffer:64<<20,windowsHide:true}))}
  catch(e){console.error('mapa',String(e.stderr||e.message).slice(0,400));return null}finally{fs.rmSync(f,{force:true})}};
const buf=fs.readFileSync(T.gpx),gpx=(buf[0]===31&&buf[1]===139?zlib.gunzipSync(buf,{maxOutputLength:200<<20}):buf).toString('utf8');
(T.tramos?require('./tramos.js').mide({...T.o,gpx},T.tramos,mapa,lug.legal):analiza({...T.o,gpx},T.past,mapa,lug)).then(d=>process.stdout.write(JSON.stringify(d)),e=>process.stdout.write(JSON.stringify({error:e.message})));
