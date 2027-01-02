package btools.router;
import btools.expressions.*;
import btools.mapaccess.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/**
 * Las normas dentro del motor: una pista cerrada por el sitio en el que está (parque, comunidad o época de incendios) no existe para la ruta.
 * Las etiquetas del mapa las mira el perfil, que dice en trafficsourcedensity qué es cada vía: 0 no es pista, 1 pista asfaltada, 2 pista abierta a motos según el mapa, 3 pista sin más.
 * Lo que cuesta cada camino es lo mismo que en StdPath sin cuestas, que es como están los perfiles.
 */
public final class Ley extends OsmPathModel {
  private static File de;private static int an,al,x0,y0,paso;private static char[][] X;private static byte[][] V;
  /** Lee normas.bin (datos/normas.py) una vez. */
  static synchronized void carga(File f) throws IOException{if(f.equals(de))return;
    try(DataInputStream d=new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(f))))){an=u2(d);al=u2(d);x0=i4(d);y0=i4(d);paso=i4(d);char[][] x=new char[al][];byte[][] v=new byte[al][];
      for(int j=0;j<al;j++){int n=u2(d);x[j]=new char[n];v[j]=new byte[n];for(int i=0;i<n;i++){x[j][i]=(char)u2(d);v[j][i]=d.readByte();}}X=x;V=v;de=f;}}
  private static int u2(DataInputStream d) throws IOException{return Short.reverseBytes(d.readShort())&65535;}
  private static int i4(DataInputStream d) throws IOException{return Integer.reverseBytes(d.readInt());}
  /** Qué normas hay en un punto (coordenadas de BRouter). Fuera del mapa, como una comunidad sin norma consultada. */
  static int en(int ilon,int ilat){int x=Math.floorDiv(ilon-180000000-x0,paso),y=Math.floorDiv(ilat-90000000-y0,paso);if(x<0||y<0||x>=an||y>=al)return 4;int i=Arrays.binarySearch(X[y],(char)x);return V[y][i<0?-i-2:i];}
  /** ley: las normas que cuentan, sumadas. Una pista abierta a motos según el mapa no necesita la autorización de la comunidad, pero sí respeta parques y cierres. */
  static boolean cierra(int via,int normas,int ley){return (normas&ley&(via<=0?0:via==1?1:via==2?~4:~0))!=0;}
  int ley;
  public void init(BExpressionContextWay w,BExpressionContextNode n,Map<String,String> k){String s=k==null?null:k.get("ley");ley=s==null?0:Integer.parseInt(s);}
  public OsmPrePath createPrePath(){return null;}
  public OsmPath createPath(){return new Paso(ley);}

  static final class Paso extends OsmPath {
    private final int ley;
    Paso(int ley){this.ley=ley;}
    protected void init(OsmPath o){}
    protected void resetState(){}
    protected double processWaySection(RoutingContext rc,double dist,double dh,double ele,double ang,double cos,boolean start,int n,int lp){
      int via=ley==0?0:(int)rc.expctxWay.getTrafficSourceDensity();
      if(via>0&&(cierra(via,en(sourceNode.getILon(),sourceNode.getILat()),ley)||cierra(via,en(targetNode.getILon(),targetNode.getILat()),ley)))return -1;
      float c=rc.expctxWay.getCostfactor();if(message!=null)message.costfactor=c;return (int)dist*c+.5f;}
    protected double processTargetNode(RoutingContext rc){
      if(targetNode.nodeDescription==null)return 0;
      boolean acc=rc.expctxWay.getNodeAccessGranted()!=0.;rc.expctxNode.evaluate(acc,targetNode.nodeDescription);float c=rc.expctxNode.getInitialcost();
      if(c>=1000000.)return -1;
      if(message!=null){message.linknodecost+=(int)c;message.nodeKeyValues=rc.expctxNode.getKeyValueDescription(acc,targetNode.nodeDescription);}
      return c;}
    public int elevationCorrection(RoutingContext rc){return 0;}
    public boolean definitlyWorseThan(OsmPath p,RoutingContext rc){return cost>p.cost;}
  }
}
