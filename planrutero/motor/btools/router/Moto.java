package btools.router;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import btools.mapaccess.*;

/** Ruta en moto con BRouter dentro del móvil. Devuelve el mismo JSON que router.js. Está en este paquete para leer las etiquetas de cada tramo. */
public final class Moto {
  // mismas velocidades medias que router.js
  static final double[] KMH={100,80,64,52,43,33,20,15,20,8};
  /** Rutas que se están calculando. Cada una recuerda el turno en que empezó: cancel() las corta todas sin tocar las que vengan después. */
  private static final Set<RoutingEngine> EN=java.util.concurrent.ConcurrentHashMap.newKeySet();
  private static final java.util.concurrent.atomic.AtomicInteger TURNO=new java.util.concurrent.atomic.AtomicInteger();
  private static final ThreadLocal<Integer> MIO=new ThreadLocal<>();
  /** Cuándo se acaba el tiempo de toda la ruta, también con los intentos de alrededor: antes cada intento tenía el suyo entero. */
  private static final ThreadLocal<Long> FIN=new ThreadLocal<>();
  private static long queda(){return FIN.get()-System.nanoTime()/1000000;}
  private static boolean stop(){return !MIO.get().equals(TURNO.get())||queda()<=0;}
  public static void cancel(){TURNO.incrementAndGet();for(RoutingEngine e:EN)e.terminate();}
  static OsmNodeNamed node(double lon,double lat,String n){OsmNodeNamed o=new OsmNodeNamed();o.name=n;o.ilon=(int)Math.round((lon+180)*1e6);o.ilat=(int)Math.round((lat+90)*1e6);return o;}
  static Map<String,String> tags(String s){Map<String,String> m=new HashMap<>();if(s!=null)for(String p:s.split(" ")){int i=p.indexOf('=');if(i>0)m.put(p.substring(0,i),p.substring(i+1));}return m;}
  static int cls(Map<String,String> t){String h=t.get("highway");if(h==null)return 5;h=h.replace("_link","");
    switch(h){case"motorway":return 0;case"trunk":return 1;case"primary":return 2;case"secondary":return 3;case"tertiary":return 4;case"unclassified":case"road":return 5;case"residential":case"living_street":return 6;case"service":return 7;case"track":return 8;default:return 9;}}
  static int surf(Map<String,String> t,int c){String s=t.get("surface");if(s==null)return c<=6||"grade1".equals(t.get("tracktype"))?1:0;
    switch(s){case"asphalt":case"paved":case"concrete":case"paving_stones":case"cobblestone":case"sett":case"metal":case"wood":return 1;case"gravel":case"fine_gravel":case"compacted":case"pebblestone":return 2;case"unpaved":return 3;default:return 4;}}
  static boolean priv(Map<String,String> t){for(String k:new String[]{"motorcycle","motor_vehicle","vehicle","access"}){String v=t.get(k);if(v!=null)return v.matches("private|permit|customers|delivery|military|agricultural|forestry|destination|psv|hov|emergency");}return false;}
  /** Para saber qué cuenta como off. 0 asfalto, 1 vía sin asfaltar abierta, 2 pista sin nada en contra en el mapa, 3 pista abierta a motos según el mapa, 4 prohibido, privado o sendero. */
  static int via(Map<String,String> t,int c,int s){for(String k:new String[]{"motorcycle","motor_vehicle","vehicle","access"}){String v=t.get(k);if(v==null)continue;if(v.matches("no|private|permit|customers|delivery|military|agricultural|forestry"))return 4;if(k.startsWith("moto")&&v.matches("yes|designated|permissive"))return s==1?0:c<8?1:3;break;}
    return c==9?4:s==1?0:c==8?2:s>1?1:0;}
  /** Color de la línea: 0 autopista o autovía, 1 asfalto, 2 pista fácil, 3 media, 4 difícil, 5 sendero, 6 pista de la que OpenStreetMap no dice cómo es (los perfiles la tratan como media). */
  static int nivel(Map<String,String> t,int c,int s){if(c==0||c==1&&"yes".equals(t.get("motorroad")))return 0;if(c==9)return 5;if(s==1||c<=7&&s==0)return 1;
    String g=t.get("tracktype"),m=t.get("smoothness"),u=t.get("surface");if(g==null)g="";if(m==null)m="";if(u==null)u="";
    if(m.matches("very_bad|horrible|very_horrible|impassable")||g.equals("grade5")||g.isEmpty()&&u.matches("rock|stone|mud|sand"))return 4;
    if(!m.equals("bad")&&(g.matches("grade[12]")||g.isEmpty()&&(s==2||c<=7)))return 2;return g.isEmpty()&&m.isEmpty()&&u.isEmpty()?6:3;}
  static double dist(double[] a,double[] b){double k=Math.cos((a[1]+b[1])*Math.PI/360),x=(b[0]-a[0])*k,y=b[1]-a[1];return Math.sqrt(x*x+y*y)*111.195;}
  /** nogos: lon,lat,radio en metros, de tres en tres. */
  /** Perfiles en memoria: uno por ruta que se calcule a la vez. */
  public static void hilos(int n){ProfileCache.setSize(n+1);}
  /** Si un punto cae lejos de un camino, prueba alrededor (hasta 4 km) antes de rendirse. */
  public static String route(String segDir,String profile,boolean sen,boolean legal,double[] pts,double[] nogos,long maxMs){return route(segDir,profile,new boolean[]{sen,legal,false,false},pts,nogos,maxMs);}
  /** op: senderos, solo legal, vetado (nada restringido), sin autovías. */
  public static String route(String segDir,String profile,boolean[] op,double[] pts,double[] nogos,long maxMs){return route(segDir,profile,op,0,pts,nogos,maxMs);}
  /** ley: las normas de Ley.java que hay que respetar, sumadas. Con 0 no se mira ninguna. */
  public static String route(String segDir,String profile,boolean[] op,int ley,double[] pts,double[] nogos,long maxMs){
    if(ley!=0)try{Ley.carga(new File(new File(profile).getParentFile(),"normas.bin"));}catch(IOException e){return "{\"err\":\"normas\"}";}
    MIO.set(TURNO.get());FIN.set(System.nanoTime()/1000000+maxMs);double[] p=pts.clone();String r="";
    if(ley!=0){for(int w=0;w<p.length;w+=2){double[] z=llega(segDir,profile,op,ley,p[w],p[w+1]);if(z==null){return falta(segDir,pts[w],pts[w+1])?one(segDir,profile,op,0,pts,nogos,maxMs):"{\"err\":\""+(stop()?"timeout":"sin camino permitido cerca")+"\"}";}p[w]=z[0];p[w+1]=z[1];}return one(segDir,profile,op,ley,p,nogos,maxMs);}
    for(int side=0;side<=p.length/2;side++){r=one(segDir,profile,op,ley,p,nogos,maxMs);int w=r.contains("from-position not")?0:r.contains("to-position not")?p.length-2:-1;if(w<0||stop())return r;
      boolean ok=false;double[] z=cerca(segDir,profile,op,pts[w],pts[w+1]);if(z!=null){p[w]=z[0];p[w+1]=z[1];String q=one(segDir,profile,op,ley,p,nogos,maxMs);if(q.startsWith("{\"c\"")){r=q;ok=true;}}
      if(!ok&&!stop())for(double km:new double[]{.35,.7,1.2,2,3,4}){for(int a=0;a<8&&!stop();a++){double b=a*Math.PI/4;p[w]=pts[w]+Math.sin(b)*km/111.2/Math.cos(Math.toRadians(pts[w+1]));p[w+1]=pts[w+1]+Math.cos(b)*km/111.2;
        String q=one(segDir,profile,op,ley,p,nogos,maxMs);boolean same=w==0?q.contains("from-position not"):q.contains("to-position not");if(!same){r=q;ok=true;break;}}if(ok||stop())break;}
      if(!ok||r.startsWith("{\"c\""))return r;}
    return r;}
  /** No está el mapa de ese sitio: que lo diga BRouter, con el nombre del archivo. */
  private static boolean falta(String segDir,double lon,double lat){int x=(int)Math.floor(lon/5)*5,y=(int)Math.floor(lat/5)*5;return !new File(segDir,(x<0?"W"+-x:"E"+x)+"_"+(y<0?"S"+-y:"N"+y)+".rd5").exists();}
  static final Map<String,String> HECHOS=new HashMap<>();
  /** Solo escribe si cambia: otra ruta puede estar leyendo el archivo, y Windows no deja reemplazar uno abierto. */
  private static void pon(File o,byte[] b) throws IOException{if(o.isFile()&&Arrays.equals(Files.readAllBytes(o.toPath()),b))return;File t=File.createTempFile("perfil",".tmp",o.getParentFile());try{Files.write(t.toPath(),b);Files.move(t.toPath(),o.toPath(),StandardCopyOption.REPLACE_EXISTING);}finally{t.delete();}}
  /** BRouter 1.6.1 no pasa opciones al perfil (keyValues solo le sirve a otro modelo): se escribe una copia del perfil con ellas puestas. */
  static synchronized String perfil(String base,boolean[] op){
    StringBuilder k=new StringBuilder();for(int i=0;i<4;i++)k.append(op[i]?'1':'0');if(k.indexOf("1")<0)return base;
    String h=HECHOS.get(base+k);if(h!=null&&new File(h).exists())return h;
    try{File f=new File(base),d=new File(f.getParentFile(),"op");d.mkdirs();pon(new File(d,"lookups.dat"),Files.readAllBytes(new File(f.getParentFile(),"lookups.dat").toPath()));
      String t=new String(Files.readAllBytes(f.toPath()),"UTF-8");String[] n={"sendero","legal","vetado","sinauto"};
      for(int i=0;i<4;i++){String v="assign "+n[i]+" = false";if(!t.contains(v))throw new IOException("al perfil le falta "+n[i]);if(op[i])t=t.replace(v,"assign "+n[i]+" = true");}
      File o=new File(d,f.getName().replace(".brf","-"+k+".brf"));pon(o,t.getBytes("UTF-8"));HECHOS.put(base+k,o.getPath());return o.getPath();
    }catch(IOException e){throw new RuntimeException(e);}}
  /** El punto más cercano, hasta 1,4 km, por el que este perfil deja pasar. Null si no hay. */
  static double[] cerca(String segDir,String profile,boolean[] op,double lon,double lat){
    RoutingContext rc=new RoutingContext();rc.localFunction=perfil(profile,op);rc.memoryclass=128;ProfileCache.parseProfile(rc);
    try{NodesCache nc=new NodesCache(segDir,rc.expctxWay,false,128L*1024*1024/3,null,false);
      try{MatchedWaypoint m=new MatchedWaypoint();m.waypoint=node(lon,lat,"p");m.name="p";List<MatchedWaypoint> L=new ArrayList<>();L.add(m);nc.matchWaypointsToNodes(L,1400,new OsmNodePairSet(1));
        return m.crosspoint==null?null:new double[]{m.crosspoint.ilon/1e6-180,m.crosspoint.ilat/1e6-90};}catch(IllegalArgumentException nada){return null;}finally{nc.close();}}finally{ProfileCache.releaseProfile(rc);}}
  /** Un camino abierto de verdad: a menos de unos 6 km, pegado al punto más cercano por el que se puede pasar y unido a la red. Con ley, BRouter solo no sirve: engancha el punto a la pista más cercana, aunque esté cerrada. Null si no hay. */
  static double[] llega(String segDir,String profile,boolean[] op,int ley,double lon,double lat){
    RoutingContext rc=new RoutingContext();rc.localFunction=perfil(profile,op);rc.memoryclass=128;ProfileCache.parseProfile(rc);OsmNodePairSet no=new OsmNodePairSet(4000);
    try{double[] yo={lon,lat},r=null;
      // BRouter solo mira en los cuadros de alrededor: si ahí no hay nada abierto, se pregunta en anillos cada vez más lejos
      for(double km:new double[]{0,1.2,2.4,3.6,5}){for(int a=0;a<(km==0?1:km<2?8:12)&&!stop();a++){double w=a*Math.PI/(km<2?4:6);
          double[] z=junto(segDir,rc,ley,no,lon+Math.sin(w)*km/111.2/Math.cos(Math.toRadians(lat)),lat+Math.cos(w)*km/111.2);if(z!=null&&(r==null||dist(z,yo)<dist(r,yo)))r=z;}
        if(r!=null)return r;}
      return null;}finally{ProfileCache.releaseProfile(rc);}}
  private static double[] junto(String segDir,RoutingContext rc,int ley,OsmNodePairSet no,double lon,double lat){
    for(int i=0;i<80&&!stop();i++){
      MatchedWaypoint m=new MatchedWaypoint();m.waypoint=node(lon,lat,"p");m.name="p";List<MatchedWaypoint> L=new ArrayList<>();L.add(m);NodesCache nc=new NodesCache(segDir,rc.expctxWay,false,128L*1024*1024/3,null,false);
      try{nc.matchWaypointsToNodes(L,1400,no);}catch(IllegalArgumentException nada){return null;}finally{nc.close();}
      if(m.crosspoint==null||m.node1==null)return null;
      nc=new NodesCache(segDir,rc.expctxWay,false,128L*1024*1024/3,null,false);
      try{double[] r=unido(nc,rc,m,ley,no);if(r!=null)return r;}finally{nc.close();}no.freezeTempPairs();}
    return null;}
  private static boolean pasa(RoutingContext rc,OsmNode a,OsmNode b,OsmLink l,int ley){if(l.descriptionBitmap==null)return false;
    for(boolean inv:new boolean[]{false,true}){rc.expctxWay.evaluate(inv,l.descriptionBitmap);int v=(int)rc.expctxWay.getTrafficSourceDensity();if(rc.expctxWay.getCostfactor()<9999&&!Ley.cierra(v,Ley.en(a.ilon,a.ilat)|Ley.en(b.ilon,b.ilat),ley))return true;}return false;}
  /** El punto casado, si por su camino se llega a 300 cruces más. Si no, apunta en no los caminos de ese trozo suelto para no volver a casarlo ahí. */
  private static double[] unido(NodesCache nc,RoutingContext rc,MatchedWaypoint m,int ley,OsmNodePairSet no){
    no.addTempPair(m.node1.getIdFromPos(),m.node2.getIdFromPos());OsmNode s=nc.getStartNode(m.node1.getIdFromPos()),fin=null;OsmLink mio=null;if(s==null)return null;
    for(OsmLink l=s.firstlink;l!=null;l=l.getNext(s)){OsmNode t=l.getTarget(s);if(t!=null&&t.ilon==m.node2.ilon&&t.ilat==m.node2.ilat&&nc.obtainNonHollowNode(t)&&pasa(rc,s,t,l,ley)){mio=l;fin=t;break;}}
    if(mio==null)return null;double[][] g=geometria(nc,rc,s,fin,mio);
    Set<Long> ya=new HashSet<>();ArrayDeque<OsmNode> Q=new ArrayDeque<>();for(OsmNode q:new OsmNode[]{s,fin})if(ya.add(q.getIdFromPos()))Q.add(q);
    // hay que cargar el otro extremo antes de mirar un camino: los que cruzan de un cuadro del mapa a otro no traen antes sus datos
    while(!Q.isEmpty()&&ya.size()<300){OsmNode u=Q.poll();if(u.isHollow()&&!nc.obtainNonHollowNode(u))continue;
      if(u.nodeDescription!=null){rc.expctxNode.evaluate(false,u.nodeDescription);if(rc.expctxNode.getInitialcost()>=1000000)continue;} // una barrera
      for(OsmLink l=u.firstlink;l!=null;l=l.getNext(u)){OsmNode t=l.getTarget(u);if(t==null||!nc.obtainNonHollowNode(t)||!pasa(rc,u,t,l,ley))continue;no.addTempPair(u.getIdFromPos(),t.getIdFromPos());if(ya.add(t.getIdFromPos()))Q.add(t);}}
    if(ya.size()<300)return null;no.clearTempPairs();
    // ni en la punta: en un cruce, BRouter podría engancharlo al camino cerrado que sale de ahí
    double[] c={m.crosspoint.ilon/1e6-180,m.crosspoint.ilat/1e6-90};double D=0,en=0,mejor=9e9;for(int i=1;i<g.length;i++){double l=dist(g[i-1],g[i]);for(int k=0;k<=10;k++){double[] p={g[i-1][0]+(g[i][0]-g[i-1][0])*k/10,g[i-1][1]+(g[i][1]-g[i-1][1])*k/10};double d=dist(p,c);if(d<mejor){mejor=d;en=D+l*k/10;}}D+=l;}
    double mar=Math.min(.015,D/2);en=Math.max(mar,Math.min(D-mar,en));for(int i=1;i<g.length;i++){double l=dist(g[i-1],g[i]);if(en<=l||i==g.length-1){double f=l>0?Math.min(1,en/l):0;return new double[]{g[i-1][0]+(g[i][0]-g[i-1][0])*f,g[i-1][1]+(g[i][1]-g[i-1][1])*f};}en-=l;}
    return c;}
  static String one(String segDir,String profile,boolean[] op,int ley,double[] pts,double[] nogos,long maxMs){
    RoutingContext rc=new RoutingContext();rc.localFunction=perfil(profile,op);rc.memoryclass=128;
    rc.keyValues=new HashMap<>();rc.keyValues.put("ley",String.valueOf(ley));
    List<OsmNodeNamed> ng=new ArrayList<>();for(int i=0;i+2<nogos.length;i+=3){OsmNodeNamed n=node(nogos[i],nogos[i+1],"nogo"+Math.round(nogos[i+2]));n.isNogo=true;n.radius=nogos[i+2];n.nogoWeight=Double.NaN;ng.add(n);}
    if(!ng.isEmpty()){RoutingContext.prepareNogoPoints(ng);rc.nogopoints=ng;}
    List<OsmNodeNamed> wp=new ArrayList<>();for(int i=0;i+1<pts.length;i+=2)wp.add(node(pts[i],pts[i+1],i==0?"from":i+3>pts.length?"to":"via"+i));
    RoutingEngine re=new RoutingEngine(null,null,segDir,wp,rc);re.quite=true;EN.add(re);
    try{if(stop())re.terminate();re.doRun(Math.max(1,Math.min(maxMs,queda())));}finally{EN.remove(re);}
    if(re.getErrorMessage()!=null)return "{\"err\":"+q(re.getErrorMessage())+"}";
    OsmTrack t=re.getFoundTrack();if(t==null)return "{\"err\":\"sin camino\"}";
    StringBuilder c=new StringBuilder(),r=new StringBuilder();double[] km=new double[10];double h=0,D=0,pr=0;double[] last=null;int n=0,kind=-1,start=0;Map<String,String> tg=new HashMap<>();String key="";StringBuilder v=new StringBuilder();double[] nk=new double[7];int nv=-1,vs=0;
    for(OsmPathElement e:t.nodes){double[] p={e.getILon()/1e6-180,e.getILat()/1e6-90};
      if(last!=null){double l=dist(last,p);if(l==0)continue;
        if(e.message!=null&&e.message.wayKeyValues!=null&&!e.message.wayKeyValues.equals(key)){key=e.message.wayKeyValues;tg=tags(key);}
        int k=cls(tg),s=surf(tg,k);boolean x=priv(tg);km[k]+=l;D+=l;if(x)pr+=l;h+=l/(k==8?(s==1?30:s==2?25:s==4?16:20):k==5&&s>1?25:KMH[k]);
        int kd=x?4:k<=1?0:k<=7?(s>1?2:1):k==8?2:3;if(kd!=kind){if(kind>=0)r.append(r.length()>0?",":"").append("[").append(kind).append(',').append(start).append(',').append(n-1).append(']');kind=kd;start=n-1;}
        int nn=nivel(tg,k,s);nk[nn]+=l;if(nn!=nv){if(nv>=0)v.append(v.length()>0?",":"").append("[").append(nv).append(',').append(vs).append(',').append(n-1).append(']');nv=nn;vs=n-1;}}
      if(n>0)c.append(',');c.append('[').append(f(p[0])).append(',').append(f(p[1])).append(']');last=p;n++;}
    if(kind>=0)r.append(r.length()>0?",":"").append("[").append(kind).append(',').append(start).append(',').append(n-1).append(']');
    if(nv>=0)v.append(v.length()>0?",":"").append("[").append(nv).append(',').append(vs).append(',').append(n-1).append(']');
    StringBuilder o=new StringBuilder("{\"c\":[").append(c).append("],\"km\":[");for(int i=0;i<10;i++)o.append(i>0?",":"").append(f(km[i]));
    return o.append("],\"h\":").append(f(h)).append(",\"d\":").append(f(D)).append(",\"runs\":[").append(r).append("],\"priv\":").append(f(pr)).append(",\"ley\":").append(ley).append(",\"bl\":0,\"bd\":0,\"niv\":[").append(v).append("],\"nk\":[").append(f(nk[0])).append(',').append(f(nk[1])).append(',').append(f(nk[2])).append(',').append(f(nk[3])).append(',').append(f(nk[4])).append(',').append(f(nk[5])).append(',').append(f(nk[6])).append("]}").toString();}
  /** Vía por la que pasa cada punto de un recorrido grabado. Mismo resultado que match() de router.js. */
  public static String match(String segDir,String profile,double[] pts){
    RoutingContext rc=new RoutingContext();rc.localFunction=profile;rc.memoryclass=128;rc.keyValues=new HashMap<>();ProfileCache.parseProfile(rc);
    double[] top={-9999};int N=pts.length/2;int[] cl=new int[N],sf=new int[N],nv=new int[N];Arrays.fill(nv,-1);char[] vi=new char[N];Arrays.fill(vi,'5');Arrays.fill(cl,-1);double[] al=new double[N];Arrays.fill(al,Double.NaN);Map<String,Map<String,String>> seen=new HashMap<>();Map<String,double[][]> linea=new HashMap<>();
    try{for(int a=0;a<N;a+=60){int b=Math.min(N,a+60);NodesCache nc=new NodesCache(segDir,rc.expctxWay,false,128L*1024*1024/3,null,false);
      try{List<MatchedWaypoint> L=new ArrayList<>();for(int i=a;i<b;i++){MatchedWaypoint m=new MatchedWaypoint();m.waypoint=node(pts[2*i],pts[2*i+1],"p"+i);m.name="p"+i;L.add(m);}
        try{nc.matchWaypointsToNodes(L,40,new OsmNodePairSet(1));}catch(IllegalArgumentException fuera){/* algún punto sin camino: los demás quedan casados */}
        nc.close();nc=new NodesCache(segDir,rc.expctxWay,false,128L*1024*1024/3,null,true); // la que ha casado puntos ya no sirve nodos
        for(int i=a;i<b;i++){MatchedWaypoint m=L.get(i-a);if(m.crosspoint==null||m.node1==null)continue;double[] c={m.crosspoint.ilon/1e6-180,m.crosspoint.ilat/1e6-90},p={pts[2*i],pts[2*i+1]};if(dist(c,p)>.03)continue;
          String id=m.node1.getIdFromPos()+"_"+m.node2.getIdFromPos();Map<String,String> t=seen.get(id);if(t==null&&!seen.containsKey(id)){nc=new NodesCache(segDir,rc.expctxWay,false,128L*1024*1024/3,nc,false);double[][][] g=new double[1][][];t=way(nc,rc,m.node1,m.node2,top,g);seen.put(id,t);linea.put(id,g[0]);}if(t==null)continue;al[i]=altura(linea.get(id),c);cl[i]=cls(t);sf[i]=surf(t,cl[i]);nv[i]=nivel(t,cl[i],sf[i]);vi[i]=(char)('0'+via(t,cl[i],sf[i]));}
      }finally{nc.close();}}}finally{ProfileCache.releaseProfile(rc);}
    double road=0,base=0,send=0,fuera=0;StringBuilder lim=new StringBuilder(),ni=new StringBuilder();for(int i=0;i<N;i++)ni.append(i>0?",":"").append(nv[i]);
    for(int i=1;i<N;i++){double l=dist(new double[]{pts[2*i-2],pts[2*i-1]},new double[]{pts[2*i],pts[2*i+1]});int c=cl[i],s=sf[i];if(c<0)fuera+=l;else if(c==9)send+=l;else if(c==8)base+=l;else road+=l;
      lim.append(i>1?",":"").append(c<0?30:c==0?120:c<=4?90:c==5?(s>1?30:90):c==8&&s==1?90:30);}
    return "{\"via\":\""+new String(vi)+"\",\"niv\":["+ni+"],\"lim\":["+lim+"],\"road\":"+f(road)+",\"base\":"+f(base)+",\"dud\":0,\"nueva\":0,\"send\":"+f(send)+",\"fuera\":"+f(fuera)+alturas(al)+(top[0]>-9999?",\"top\":"+Math.round(top[0]):"")+"}";}
  private static Map<String,String> way(NodesCache nc,RoutingContext rc,OsmNode a,OsmNode b,double[] top,double[][][] g){
    for(int k=0;k<2;k++){OsmNode u=k==0?a:b,v=k==0?b:a;OsmNode s=nc.nodesMap.get(u.ilon,u.ilat);if(s==null)s=nc.getStartNode(u.getIdFromPos());else if(s.isHollow()&&!nc.obtainNonHollowNode(s))s=null;if(s==null)continue;if(s.getSElev()!=Short.MIN_VALUE)top[0]=Math.max(top[0],s.getElev());
      for(OsmLink l=s.firstlink;l!=null;l=l.getNext(s)){OsmNode t=l.getTarget(s);if(t!=null&&t.ilon==v.ilon&&t.ilat==v.ilat&&l.descriptionBitmap!=null){g[0]=geometria(nc,rc,s,t,l);return tags(rc.expctxWay.getKeyValueDescription(l.isReverse(s),l.descriptionBitmap));}}}
    return null;}
  /** El camino entre dos cruces, con la altura del terreno que traen los mapas: lon, lat, metros. NaN si no hay dato. */
  private static double[][] geometria(NodesCache nc,RoutingContext rc,OsmNode s,OsmNode t,OsmLink l){
    List<double[]> L=new ArrayList<>();L.add(punto(s.ilon,s.ilat,s.getSElev()));
    if(l.geometry!=null)for(OsmTransferNode q=rc.geometryDecoder.decodeGeometry(l.geometry,s,t,l.isReverse(s));q!=null;q=q.next)L.add(punto(q.ilon,q.ilat,q.selev));
    if(t.isHollow())nc.obtainNonHollowNode(t);L.add(punto(t.ilon,t.ilat,t.getSElev()));return L.toArray(new double[0][]);}
  private static double[] punto(int x,int y,short e){return new double[]{x/1e6-180,y/1e6-90,e==Short.MIN_VALUE?Double.NaN:e/4.};}
  /** Altura del camino en el punto más cercano a p. */
  private static double altura(double[][] g,double[] p){double m=9e9,h=Double.NaN,k=Math.cos(Math.toRadians(p[1]));if(g==null)return h;
    for(int i=1;i<g.length;i++){double[] a=g[i-1],b=g[i];double x=(b[0]-a[0])*k,y=b[1]-a[1],u=(p[0]-a[0])*k,w=p[1]-a[1],n=x*x+y*y,f=n>0?Math.max(0,Math.min(1,(u*x+w*y)/n)):0,d=(u-f*x)*(u-f*x)+(w-f*y)*(w-f*y);if(d<m){m=d;h=a[2]+(b[2]-a[2])*f;}}
    return h;}
  private static String alturas(double[] al){StringBuilder o=new StringBuilder(",\"alt\":[");for(int i=0;i<al.length;i++)o.append(i>0?",":"").append(Double.isNaN(al[i])?"null":String.format(Locale.ROOT,"%.1f",al[i]));return o.append(']').toString();}
  static String f(double v){return String.format(Locale.ROOT,"%.5f",v);}
  static String q(String s){return "\""+s.replace("\\","\\\\").replace("\"","\\\"").replaceAll("[\\r\\n]+"," ")+"\"";}
  public static void main(String[] a){
    if(a[2].equals("match")){String r=route(a[0],a[1],false,false,new double[]{Double.parseDouble(a[3]),Double.parseDouble(a[4]),Double.parseDouble(a[5]),Double.parseDouble(a[6])},new double[0],60000);String c=r.substring(r.indexOf("[[")+1,r.indexOf("],\"km"));String[] q=c.replaceAll("[\\[\\]]","").split(",");double[] d=new double[q.length];for(int i=0;i<d.length;i++)d[i]=Double.parseDouble(q[i])+(i%2)*3e-5;long t0=System.currentTimeMillis();String m=match(a[0],a[1],d);System.out.println(d.length/2+" puntos "+(System.currentTimeMillis()-t0)+" ms "+m.substring(m.indexOf("]"))+" ruta "+r.substring(r.indexOf("],\"km"),r.indexOf("runs")));return;}long t=System.currentTimeMillis();double[] p=new double[a.length-2];for(int i=2;i<a.length;i++)p[i-2]=Double.parseDouble(a[i]);
    String r=route(a[0],a[1],false,false,p,new double[0],600000);System.err.println((System.currentTimeMillis()-t)+" ms");int i=r.indexOf("],\"km\"");System.out.println(i<0?r:r.substring(0,80)+" … "+r.substring(i).replaceAll("\"runs\".*?\\]\\]","runs"));}
}
