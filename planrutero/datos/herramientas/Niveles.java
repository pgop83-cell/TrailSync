import java.nio.file.*;import java.util.*;
public class Niveles{public static void main(String[] a)throws Exception{List<String> L=Files.readAllLines(Paths.get(a[2]));int n=Integer.parseInt(a[4]);StringBuilder o=new StringBuilder();long t=System.currentTimeMillis();
 for(int i=0;i<L.size()&&i<n;i+=600){int m=Math.min(L.size(),i+600);double[] p=new double[2*(m-i)];String[] id=new String[m-i];for(int j=i;j<m;j++){String[] q=L.get(j).split(" ");id[j-i]=q[0];p[2*(j-i)]=Double.parseDouble(q[1]);p[2*(j-i)+1]=Double.parseDouble(q[2]);}
  String r=btools.router.Moto.match(a[0],a[1],p);String[] v=r.substring(r.indexOf('[')+1,r.indexOf(']')).split(",");for(int j=0;j<id.length;j++)o.append(id[j]).append(' ').append(v[j]).append('\n');}
 Files.write(Paths.get(a[3]),o.toString().getBytes());System.out.println(Math.min(n,L.size())+" en "+(System.currentTimeMillis()-t)+" ms");}}
