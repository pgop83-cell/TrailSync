// Prueba en un emulador la actualización de PlanRutero, desde la descarga hasta la versión nueva instalada.
// Uso: node actualiza.mjs <apk 400 debug> <apk 401 debug> <planrutero_servidor.py> <carpeta de capturas> [apk debug con el grupo puesto, para probar los avisos] [Rodybook de mentira que no abre rutas] [otra que sí]. Hace falta adb con un emulador encendido.
import {execFileSync as ex,spawn} from 'node:child_process';import fs from 'node:fs';import http from 'node:http';import crypto from 'node:crypto';
const[v1,v2,srv,out,v3,r1,r2]=process.argv.slice(2),P='com.planrutero.app',K='clave-de-prueba',D=fs.mkdtempSync('/tmp/act-');
const adb=(...a)=>ex('adb',a,{encoding:'utf8',maxBuffer:1e8}),sh=(...a)=>adb('shell',...a),espera=ms=>new Promise(r=>setTimeout(r,ms)),ok=(c,m)=>{if(!c)throw Error('FALLO: '+m);console.log('bien:',m)};
fs.mkdirSync(out,{recursive:true});const foto=n=>fs.writeFileSync(`${out}/${n}.png`,ex('adb',['exec-out','screencap','-p'],{maxBuffer:1e8}));
fs.mkdirSync(D+'/apps');fs.writeFileSync(D+'/clave.txt',K);fs.writeFileSync(D+'/config.json',JSON.stringify({apps:D+'/apps',node:process.execPath,tiempo:false,sitios:false}));fs.copyFileSync(v2,D+'/apps/PlanRutero-0.4.1.apk');
const buf=fs.readFileSync(v2),sha=crypto.createHash('sha256').update(buf).digest('hex'),app={nombre:'PlanRutero',paquete:P,codigo:401,version:'0.4.1',archivo:'PlanRutero-0.4.1.apk',sha256:sha,novedades:''};
fs.writeFileSync(D+'/apps/apps.json',JSON.stringify({planrutero:app}));
const s=spawn('python3',['-u',srv,'--datos',D,'--puerto','8765','--solo-local'],{stdio:'inherit'});
// un intermediario que corta la primera descarga por la mitad
const rangos=[];let corta=true;http.createServer((q,r)=>{const apk=q.url.endsWith('.apk');if(apk)rangos.push(q.headers.range||'');const p=http.request({port:8765,path:q.url,method:q.method,headers:q.headers},x=>{if(apk&&corta){corta=false;r.writeHead(x.statusCode,x.headers);let n=0;x.on('data',b=>{if(n<0)return;n+=b.length;if(n>buf.length/2){n=-1;r.write(b,()=>r.destroy());x.destroy()}else r.write(b)});return}r.writeHead(x.statusCode,x.headers);x.pipe(r)});p.on('error',()=>r.destroy());p.end()}).listen(8766);
const nodos=()=>{for(let i=0;i<4;i++)try{sh('uiautomator','dump','/sdcard/u.xml');return[...sh('cat','/sdcard/u.xml').matchAll(/<node [^>]*>/g)].map(m=>{const g=k=>(m[0].match(new RegExp(`\\b${k}="([^"]*)"`))||[])[1]||'',b=g('bounds').match(/\d+/g).map(Number);return{t:g('text')||g('content-desc'),c:g('class'),x:(b[0]+b[2])>>1,y:(b[1]+b[3])>>1}})}catch{}return[]};
const toca=async(re,seg=30)=>{for(let i=0;i<seg;i+=2){const n=nodos().find(n=>re.test(n.t)||re.test(n.c));if(n){sh('input','tap',String(n.x),String(n.y));console.log('toco',n.t||n.c);return true}await espera(1500)}foto('no-encuentro');console.log(nodos().map(n=>n.t).filter(Boolean));return false};
const version=()=>+(sh('dumpsys','package',P).match(/versionCode=(\d+)/)||[])[1];
// lo que Android tiene abierto delante. No vale mCurrentFocus: si el lanzador del emulador se cuelga al arrancar, se queda apuntando a él aunque delante haya otra aplicación
const foco=()=>(sh('dumpsys','activity','activities').match(/topResumedActivity=.*/)||[''])[0],teclado=()=>(sh('dumpsys','window').match(/mCurrentFocus=.*|mFocusedApp=.*/g)||[]).join(' ');
/** PlanRutero delante de verdad: desde segundo plano, Android no deja abrir otras aplicaciones y no avisa. */
const alFrente=async()=>{for(let i=0;i<4;i++){sh('am','start','-n',P+'/.MainActivity');for(let j=0;j<5;j++){await espera(1500);if(foco().includes(P+'/'))return}console.log('PlanRutero no está delante:',foco())}throw Error('FALLO: PlanRutero no se pone delante')};
const donde=t=>console.log(t,'| delante:',foco(),'| foco:',teclado(),'| proceso:',(()=>{try{return sh('pidof',P).trim()}catch{return'cerrado'}})(),'| permiso:',sh('appops','get',P,'REQUEST_INSTALL_PACKAGES').trim().split('\n')[0]);
let ws,id=0;const res=new Map(),js=e=>new Promise((a,b)=>{const i=++id;setTimeout(b,40000,Error('la aplicación no contesta: '+e.slice(0,60)));res.set(i,m=>m.result?.exceptionDetails?b(Error(JSON.stringify(m.result.exceptionDetails))):a(m.result?.result?.value));ws.send(JSON.stringify({id:i,method:'Runtime.evaluate',params:{expression:e,awaitPromise:true,returnByValue:true}}))});
const conecta=async()=>{for(let i=0;i<30;i++)try{const pid=sh('pidof',P).trim();adb('forward','tcp:9222','localabstract:webview_devtools_remote_'+pid);const l=await(await fetch('http://127.0.0.1:9222/json')).json(),t=l.find(x=>x.type==='page');ws=new WebSocket(t.webSocketDebuggerUrl);await new Promise((a,b)=>{ws.onopen=a;ws.onerror=b});ws.onmessage=m=>{const d=JSON.parse(m.data);res.get(d.id)?.(d);res.delete(d.id)};
  await js(`window.cb={};window.__prcb=(i,e,v)=>cb[i]([e,v]);window.av=[];window.__prapp=(i,h,t)=>av.push(h);window.nat=(m,...a)=>new Promise(r=>{const i='c'+Math.random();cb[i]=r;PRNative[m](i,...a)});1`);return}catch(e){await espera(2000)}throw Error('sin WebView')};
const caidas=()=>adb('logcat','-b','crash','-d').split('\n').filter(l=>/planrutero|FATAL|Exception|Caused/i.test(l)).slice(-25).join('\n');
const pide=o=>js(`nat('appGet',${JSON.stringify(JSON.stringify({id:'planrutero',paquete:P,codigo:401,sha256:sha,bytes:buf.length,u:'http://10.0.2.2:8766',k:K,...o}))})`);
let mal=0;try{
  adb('install','-r',v1);sh('am','start','-n',P+'/.MainActivity');await espera(6000);await conecta();ok(version()===400,'instalada la 400');await js(`localStorage.setItem('prueba','sigue')`);await espera(1500);
  const inst=JSON.parse((await js(`nat('installed','["${P}","com.trailsync.nativo"]')`))[1]);ok(inst[P]===400&&inst['com.trailsync.nativo']===-1,'sabe qué hay instalado');
  ok(/HTTP 401/.test((await pide({k:'otra'}))[0]),'sin la clave no baja nada');rangos.length=0;corta=true;
  let r=await pide({codigo:402});ok(/no es la aplicación/.test(r[0]),'rechaza una versión distinta de la anunciada');
  ok(rangos.length===2&&/^bytes=\d{5,}-$/.test(rangos[1]),'sigue donde se cortó: '+rangos.join(' | '));
  r=await pide({sha256:'0'.repeat(64)});ok(/no coincide/.test(r[0]),'rechaza una descarga cambiada');
  ok(version()===400,'sigue la 400');
  r=await pide({});ok(!r[0],'descargada y comprobada, abre el instalador');ok(await js('av.length>0'),'ha ido avisando del avance');await espera(4000);foto('1-permiso');
  ok(await toca(/^(settings|ajustes)$/i),'Android pide el permiso la primera vez');await espera(2500);foto('2-ajustes');
  ok(await toca(/Allow from this source/),'se activa');await espera(2500);donde('tras activar');foto('2b-activado');
  for(let i=0;i<3&&/settings/i.test(foco());i++){sh('input','keyevent','KEYCODE_BACK');await espera(3000);donde('tras volver')}foto('3-instalar');
  ok(/allow/.test(sh('appops','get',P,'REQUEST_INSTALL_PACKAGES')),'el permiso queda dado');
  if(!await toca(/^(update|install|actualizar|instalar)$/i,12)){console.log('el instalador no sigue solo: se vuelve a pulsar en la aplicación');sh('am','start','-n',P+'/.MainActivity');await espera(5000);await conecta();const n=rangos.length;r=await pide({});ok(!r[0]&&rangos.length===n,'al pulsar otra vez no descarga de nuevo');ok(await toca(/^(update|install|actualizar|instalar)$/i),'botón de instalar')}
  for(let i=0;i<30&&version()!==401;i++)await espera(2000);foto('4-final');ok(version()===401,'actualizada a la 401');
  await espera(4000); // Android aún está cerrando la versión vieja; si se abre ya, la cierra también
  sh('am','start','-n',P+'/.MainActivity');await espera(5000);await conecta();ok(JSON.parse((await js(`nat('installed','["${P}"]')`))[1])[P]===401,'la nueva arranca');
  ok(await js(`localStorage.getItem('prueba')`)==='sigue','conserva lo guardado en el móvil');
  // abrir otra aplicación desde los botones de abajo
  ok(/no está/.test((await js(`nat('openIn','com.trailsync.nativo','','Ana','ana1')`))[0]),'avisa si la otra aplicación no está');
  await js(`nat('saveFile','ruta.gpx','application/gpx+xml',btoa('<gpx/>'))`);ok(/no abre rutas/.test((await js(`nat('openIn','com.android.settings','ruta.gpx','Ana','ana1')`))[0]),'no manda una ruta a quien no abre rutas');
  // los servicios de Google del emulador recién arrancado se reinician una vez por su cuenta, y Android cierra con ellos las aplicaciones abiertas: solo en ese caso se repite
  const gms=()=>{try{return sh('pidof','com.google.android.gms.persistent').trim()}catch{return''}},viva=()=>{try{return!!sh('pidof',P).trim()}catch{return false}};let del=false;
  for(let v=0;v<3&&!del;v++){const g=gms();await alFrente();await conecta();ok(!(await js(`nat('openIn','com.android.settings','','Ana','ana1')`))[0],'abre otra aplicación');for(let i=0;i<10&&!del;i++){await espera(2000);del=/settings/i.test(foco())}
    if(!del){if(g&&gms()===g)break;console.log('los servicios de Google se han reiniciado: se repite');sh('am','start','-n',P+'/.MainActivity');await espera(6000);await conecta()}}
  ok(del,'y queda delante');
  if(r2){ // Rodybook: la primera no declara que abre rutas, así que solo se ve si está en <queries>
    const RB='app.rodybook',delante=async()=>{for(let i=0;i<10;i++){await espera(2000);if(foco().includes(RB))return true}return false},vuelve=async g=>{sh('am','start','-n',P+'/.MainActivity');await espera(5000);if(!viva()){ok(gms()!==g,'se ha cerrado en segundo plano, y es por el reinicio de los servicios de Google');sh('am','start','-n',P+'/.MainActivity');await espera(6000)}await alFrente();await conecta()};let g0=gms();
    const abre=f=>js(`nat('openIn','${RB}','${f}','Ana','ana1')`),hay=async()=>JSON.parse((await js(`nat('installed','["${RB}"]')`))[1])[RB]>=0;
    await vuelve(g0);ok(!await hay(),'sabe que Rodybook no está');adb('install',r1);ok(await hay(),'ve Rodybook al instalarla');
    ok(/no abre rutas/.test((await abre('ruta.gpx'))[0]),'sabe que esa versión no abre rutas');ok(!(await abre(''))[0]&&await delante(),'abre Rodybook');
    adb('install','-r',r2);await vuelve(g0);ok(!(await abre('ruta.gpx'))[0]&&await delante(),'le manda la ruta a Rodybook');foto('4b-rodybook');g0=gms();adb('uninstall',RB);await vuelve(g0)}
  if(v3){ // avisos del grupo: permiso, tarea en segundo plano, notificación y pantalla a la que lleva
    const pon=async(p,b)=>{const r=await fetch('http://127.0.0.1:8765'+p,{method:'PUT',headers:{'X-PlanRutero-Key':K},body:JSON.stringify(b)});ok(r.ok,'servidor '+p.split('?')[0])},tarea=async()=>{sh('cmd','jobscheduler','run','-f',P,'7');await espera(6000)};
    const h=new Date().getUTCHours(),z=((12-h+36)%24)-12;sh('cmd','alarm','set-timezone',z?`Etc/GMT${z>0?'-':'+'}${Math.abs(z)}`:'Etc/UTC'); // de noche no avisa
    await pon('/api/moteros/ana1',{name:'Ana'});await pon('/api/moteros/beto1',{name:'Beto'});
    adb('uninstall',P);adb('install',v3);sh('am','start','-n',P+'/.MainActivity');await espera(6000);await conecta();
    ok(await js('PRNative.hasGroup()'),'lleva el grupo');ok(await js('PRNative.notices()')==='pide','aún no ha preguntado por los avisos');await js(`PRNative.who('ana1');PRNative.askNotices()`);await espera(2500);foto('5-avisos');ok(await toca(/^(allow|permitir)$/i),'se dan');await espera(1500);ok(await js('PRNative.notices()')==='si','avisos activos');
    sh('input','keyevent','KEYCODE_HOME');await espera(1500);await tarea();await pon('/api/grupo/muro?yo=beto1',{tx:'Mañana a las diez en el puerto'});await tarea();ok(/Mañana a las diez en el puerto/.test(sh('dumpsys','notification','--noredact')),'llega la notificación');
    sh('cmd','statusbar','expand-notifications');await espera(2500);foto('6-notificacion');ok(await toca(/Mañana a las diez/),'se toca');await espera(4000);ok(/planrutero/.test(foco()),'abre la aplicación');await conecta();ok(await js('PRNative.goTo()')==='grupo','y sabe a qué pantalla ir');
    await pon('/api/grupo/muro?yo=ana1',{tx:'esto es mío'});sh('input','keyevent','KEYCODE_HOME');await tarea();ok(!/esto es mío/.test(sh('dumpsys','notification','--noredact')),'de lo propio no avisa');
    // versión nueva: una notificación, una sola vez, y al tocarla la aplicación sabe qué enseñar
    fs.writeFileSync(D+'/apps/apps.json',JSON.stringify({planrutero:{...app,codigo:402,version:'0.4.2',novedades:'Novedad de prueba'}}));const hay=()=>sh('cmd','notification','list').includes(P+'|-1|');
    await tarea();ok(hay(),'avisa de la versión nueva');sh('cmd','statusbar','expand-notifications');await espera(2500);foto('7-version');ok(await toca(/0\.4\.2 ya está disponible/),'se toca');await espera(4000);await conecta();ok(await js('PRNative.goTo()')==='version','y abre la versión nueva');
    sh('input','keyevent','KEYCODE_HOME');await tarea();ok(!hay(),'no repite el aviso de la misma versión')}
  // rutas en el móvil: baja una zona y comprueba que las opciones cambian el camino
  sh('am','start','-n',P+'/.MainActivity');await espera(3000);await conecta();await js(`window.zo='';window.__przona=(z,a,b,s)=>{if(s)zo=s};nat('zoneGet','W5_N40')`);
  for(let i=0;i<60&&!await js('zo');i++)await espera(3000);ok(await js('zo')==='ok','descargada la zona W5_N40');
  const km=async(p,x)=>{await js(`window.ru=null;nat('route',${JSON.stringify(JSON.stringify({perfil:p,p:[-3.8,43.46,-2.93,43.26],av:[],...x}))}).then(r=>ru=r);1`);for(let i=0;i<60;i++){const r=await js('ru');if(r){if(r[0])throw Error(r[0]);const o=JSON.parse(r[1]);if(o.err)throw Error(o.err);return Math.round((o.d>1000?o.d/1000:o.d)*10)/10}await espera(2000)}throw Error('la ruta tarda demasiado')};
  const a1=await km('directa',{}),a2=await km('directa',{sinauto:true});console.log('Santander-Bilbao:',a1,'km; sin autovías:',a2,'km');ok(a1>80&&a1<140&&a2>a1+2,'evitar autovías cambia la ruta');
  for(const p of['facil','divertida','dificil','trail'])ok(await km(p,{sen:true})>80,'perfil '+p);
  if(v3&&r2){ // una salida grabada: la entrega la otra aplicación, se analiza aquí sin conexión y va al servidor cuando la hay
    const RB='app.rodybook';await js(`window.ru=null;nat('route',${JSON.stringify(JSON.stringify({perfil:'divertida',p:[-3.22,43.38,-3.46,43.25],av:[]}))}).then(r=>ru=r);1`);let q=null;for(let i=0;i<90&&!(q=await js('ru'));i++)await espera(1000);if(!q||q[0])throw Error('sin ruta para la salida de prueba');const r=JSON.parse(q[1]);
    let s='',t=Date.UTC(2026,11,20,9),ll=null;const pon=(x,y)=>{s+=`<trkpt lat="${y.toFixed(6)}" lon="${x.toFixed(6)}"><ele>100</ele><time>${new Date(t).toISOString()}</time></trkpt>`;t+=1000};
    for(const c of r.c){if(ll){const n=Math.max(1,Math.round(Math.hypot((c[0]-ll[0])*.727,c[1]-ll[1])*111195/15));for(let i=1;i<=n;i++)pon(ll[0]+(c[0]-ll[0])*i/n,ll[1]+(c[1]-ll[1])*i/n)}ll=c}
    fs.writeFileSync(D+'/s.gpx',`<gpx xmlns:moto="u"><trk><trkseg>${s}</trkseg></trk></gpx>`);console.log('salida de prueba:',r.d,'km');
    await js(`PRNative.me('ana1','Ana')`);ok(!/ok=true|Ana/.test(sh('content','call','--uri','content://com.planrutero.app.salidas','--method','yo')),'a otra aplicación no le dice nada');
    try{adb('uninstall',RB)}catch{}adb('install',r2);adb('push',D+'/s.gpx','/data/local/tmp/salida.gpx');sh('chmod','644','/data/local/tmp/salida.gpx');sh('run-as',RB,'sh','-c',"'mkdir -p files && cp /data/local/tmp/salida.gpx files/'");
    sh('cmd','connectivity','airplane-mode','enable');sh('input','keyevent','KEYCODE_HOME');await espera(3000);const ID='prueba-0001',t0=Date.now();sh('am','start','-n',RB+'/com.planrutero.app.Envia','--es','id',ID);await espera(3000);
    const re=sh('run-as',RB,'cat','files/respuesta.txt');ok(re==='Ana|true|null','PlanRutero se queda la salida: '+re);
    let n='';for(let i=0;i<60&&!/Salida analizada: flow \d+/.test(n);i++){await espera(2000);n=sh('dumpsys','notification','--noredact')}
    ok(/Salida analizada: flow \d+/.test(n),`analizada en el móvil sin conexión en ${Math.round((Date.now()-t0)/1000)} s: ${(n.match(/Salida analizada: flow \d+/)||[''])[0]}`);
    sh('am','start','-n',P+'/.MainActivity');await espera(4000);await conecta();const l=JSON.parse(await js('PRNative.rides()'));ok(l.length===1&&l[0].estado==='lista'&&!l[0].enviada&&l[0].doc.bot.mapa&&l[0].doc.bot.off!=null&&l[0].doc.sec.length>0,'la web la ve con los caminos del mapa: '+JSON.stringify(l[0].doc?.bot).slice(0,300));
    ok((await js(`nat('rideGpx','${ID}')`))[1].length>1000,'y su recorrido');const sirve=async p=>(await fetch('http://127.0.0.1:8765/api/'+p,{headers:{'X-PlanRutero-Key':K}})).json();ok(!(await sirve('salidas')).length,'el servidor aún no la tiene');
    sh('cmd','connectivity','airplane-mode','disable');await espera(8000);let d=[];for(let i=0;i<30&&!d.length;i++){if(i%5===4)try{sh('cmd','jobscheduler','run','-f',P,'9')}catch{}await espera(2000);d=await sirve('rides')}
    console.log('en el servidor:',JSON.stringify(d).slice(0,500),JSON.stringify(await sirve('salidas')));console.log(adb('logcat','-d','-s','PlanRutero').split('\n').slice(-25).join('\n'));
    ok(d.length===1&&d[0].bot.movil&&d[0].bot.mapa&&d[0].by==='ana1'&&d[0].flow===l[0].doc.flow,'llega al servidor, que da por bueno el análisis del móvil');
    await espera(2000);ok(JSON.parse(await js('PRNative.rides()'))[0].enviada,'queda como entregada');await js(`PRNative.rideSeen('${ID}')`);ok(await js('PRNative.rides()')==='[]','y se olvida cuando la web ya la tiene del servidor')}
  ok(!/com\.planrutero/.test(caidas()),'no se ha cerrado sola en ningún momento');
}catch(e){console.error(e);try{donde('al fallar');console.log('CAIDAS\n'+caidas());console.log('CIERRES\n'+adb('logcat','-b','events','-d').split('\n').filter(l=>/am_(kill|proc_died|proc_start|crash|anr|low_memory)|wm_(finish|destroy|task_to_front|set_resumed|create)/.test(l)&&/planrutero|rodybook|gms|settings|launcher/.test(l)).slice(-60).join('\n'));console.log(sh('logcat','-d','-t','20000').split('\n').filter(l=>/planrutero|Background activity|BAL|ActivityManager: (Killing|Start proc|Force)/i.test(l)).slice(-40).join('\n'))}catch{}try{foto('error')}catch{}mal=1}
s.kill();process.exit(mal);
