package btools.router;
import java.nio.file.*;
import java.util.*;

/** Para el bot del servidor: tipo de vía y límite genérico de cada punto. Uso: Casar <carpeta .rd5> <perfil> <archivo con «lon lat» por línea> */
public final class Casar {
  public static void main(String[] a) throws Exception {
    StringTokenizer s=new StringTokenizer(new String(Files.readAllBytes(Paths.get(a[2])),"UTF-8"));double[] p=new double[s.countTokens()/2*2];for(int i=0;i<p.length;i++)p[i]=Double.parseDouble(s.nextToken());
    System.out.println(Moto.match(a[0],a[1],p));
  }
}
