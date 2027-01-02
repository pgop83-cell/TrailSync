package btools.router;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/**
 * El mismo motor del móvil, encendido en el servidor. Uso: Rutas <carpeta .rd5> <carpeta con los .brf y lookups.dat> <rutas a la vez>
 * Cada línea de entrada es «id perfil opciones puntos evitar», separado por tabuladores: opciones son cuatro 0 o 1 (sendero, legal, vetado, sinauto) y las normas que hay que respetar (Ley.java), en un número,
 * y las listas van con comas. Contesta «id json», también con tabulador, según va acabando. Se apaga al cerrarse la entrada.
 */
public final class Rutas {
  /** Milisegundos desde que llega la petición. El servidor espera 19 s y el móvil 20. */
  static final long TOPE=17000;
  static double[] nums(String s){if(s.isEmpty())return new double[0];String[] q=s.split(",");double[] d=new double[q.length];for(int i=0;i<d.length;i++)d[i]=Double.parseDouble(q[i]);return d;}
  public static void main(String[] a) throws Exception {
    PrintStream sal=new PrintStream(new FileOutputStream(FileDescriptor.out),false,"UTF-8");System.setOut(System.err); // BRouter escribe avisos por la salida normal
    int n=Integer.parseInt(a[2]);Moto.hilos(n);ExecutorService x=Executors.newFixedThreadPool(n);BufferedReader e=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
    for(String l;(l=e.readLine())!=null;){String[] q=l.split("\t",-1);long t0=System.nanoTime();x.execute(()->{String r;
      try{boolean[] o=new boolean[4];for(int i=0;i<4;i++)o[i]=q[2].charAt(i)=='1';int ley=q[2].length()>4?Integer.parseInt(q[2].substring(4)):0;
        // lo que lleva demasiado en la cola ya no lo espera nadie: no se calcula
        long queda=TOPE-(System.nanoTime()-t0)/1000000;r=queda<1000?"{\"err\":\"timeout\"}":Moto.route(a[0],new File(a[1],q[1]+".brf").getPath(),o,ley,nums(q[3]),nums(q[4]),Math.min(15000,queda));}
      catch(Throwable t){t.printStackTrace();r="{\"err\":\"motor\"}";}
      synchronized(sal){sal.println(q[0]+"\t"+r);sal.flush();}});}
    System.exit(0); // el servidor se ha cerrado: nadie espera ya ninguna respuesta
  }
}
