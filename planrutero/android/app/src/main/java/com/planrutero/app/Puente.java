package com.planrutero.app;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import btools.router.Moto;

/** Lo que la web puede pedirle al móvil. Cada llamada lleva un id y contesta con __prcb(id, error, valor). */
public class Puente {
    static final String SEG = "https://brouter.de/brouter/segments4/";
    private final MainActivity a;
    private final ExecutorService ruta = Executors.newFixedThreadPool(2), io = Executors.newFixedThreadPool(8), baja = Executors.newSingleThreadExecutor();
    private final File perfiles; final Mapas mapas;
    private static final Object UNA = new Object(); // una descarga de mapa a la vez, también con la pantalla recién rehecha
    private volatile boolean cerrado;

    interface Tarea { String hacer() throws Exception; }

    Puente(MainActivity a) { this.a = a; mapas = new Mapas(a); Moto.hilos(2); perfiles = perfiles(a); prepara(); }

    void cerrar() { cerrado = true; Moto.cancel(); ruta.shutdownNow(); io.shutdownNow(); baja.shutdownNow(); }

    private static File puestos;
    /** La carpeta con los perfiles del motor de rutas, copiados de la APK una vez por arranque. */
    static synchronized File perfiles(Context a) {
        if (puestos != null) return puestos; File perfiles = new File(a.getFilesDir(), "perfiles");
        try {
            perfiles.mkdirs();
            for (String n : a.getAssets().list("perfiles")) try (InputStream i = a.getAssets().open("perfiles/" + n); OutputStream o = new FileOutputStream(new File(perfiles, n))) { copia(i, o); }
        } catch (IOException e) { android.util.Log.e("PlanRutero", "perfiles", e); }
        return puestos = perfiles;
    }

    private void en(ExecutorService x, String id, Tarea t) {
        x.execute(() -> { try { a.js(id, null, t.hacer()); } catch (Throwable e) { android.util.Log.w("PlanRutero", "tarea", e); a.js(id, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), null); } });
    }

    static void copia(InputStream i, OutputStream o) throws IOException { byte[] b = new byte[65536]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); }
    static double[] nums(JSONArray j) throws JSONException { double[] d = new double[j.length()]; for (int i = 0; i < d.length; i++) d[i] = j.getDouble(i); return d; }
    static String zona(String z) { if (!z.matches("[EW]\\d{1,3}_[NS]\\d{1,2}")) throw new IllegalArgumentException("zona"); return z; }

    // ---- rutas ----
    @JavascriptInterface public void route(String id, String j) {
        en(ruta, id, () -> {
            JSONObject o = new JSONObject(j); String p = o.getString("perfil"); if (!p.matches("[a-z]+")) throw new IllegalArgumentException("perfil");
            return Moto.route(mapas.dir().getPath(), new File(perfiles, p + ".brf").getPath(), new boolean[]{o.optBoolean("sen"), o.optBoolean("legal"), o.optBoolean("vet"), o.optBoolean("sinauto")}, o.optInt("ley"), nums(o.getJSONArray("p")), nums(o.getJSONArray("av")), 180000);
        });
    }
    /** Ha cambiado algo de la ruta: lo que se estaba calculando ya no vale. */
    @JavascriptInterface public void routeStop() { Moto.cancel(); }
    @JavascriptInterface public void match(String id, String j) { en(ruta, id, () -> Moto.match(mapas.dir().getPath(), new File(perfiles, "mixta.brf").getPath(), nums(new JSONArray(j)))); }

    // ---- zonas ----
    @JavascriptInterface public void zones(String id) { en(io, id, () -> { JSONArray l = new JSONArray(); for (File x : Mapas.zonas(mapas.dir())) l.put(x.getName().replace(".rd5", "")); return l.toString(); }); }
    @JavascriptInterface public void zoneSize(String id, String z) { en(io, id, () -> { HttpURLConnection c = (HttpURLConnection) new URL(SEG + zona(z) + ".rd5").openConnection(); c.setRequestMethod("HEAD"); c.setConnectTimeout(10000); c.setReadTimeout(10000); try { return c.getResponseCode() == 200 ? String.valueOf(c.getContentLengthLong()) : "0"; } finally { c.disconnect(); } }); }
    @JavascriptInterface public void zoneDel(String id, String z) { en(ruta, id, () -> { new File(mapas.dir(), zona(z) + ".rd5").delete(); return ""; }); }
    /** «comun», «privada» o «mal» (hay permiso, pero no se pudo pasar lo descargado). */
    @JavascriptInterface public void folder(String id) { en(io, id, () -> mapas.esComun() ? "comun" : mapas.permiso() ? "mal" : "privada"); }
    @JavascriptInterface public void askFolder(String id) { a.runOnUiThread(a::pideCarpeta); a.js(id, null, ""); }
    /** Pasa a la carpeta común en cuanto hay permiso. En el hilo de descargas, para no mover a la vez que se baja. */
    void prepara() {
        if (!mapas.permiso()) return;
        baja.execute(() -> { try { if (mapas.prepara()) a.eval("window.__prcarpeta&&__prcarpeta()"); } catch (Exception e) { android.util.Log.w("PlanRutero", "carpeta", e); a.eval("window.__prcarpeta&&__prcarpeta()"); } });
    }
    @JavascriptInterface public void zoneGet(String id, String z) {
        zona(z); a.js(id, null, "");
        baja.execute(() -> { for (int i = 0; ; i++) try { synchronized (UNA) { baja(z); } a.eval("__przona('" + z + "',0,0,'ok')"); return; } catch (Exception e) { if (cerrado) return; android.util.Log.w("PlanRutero", "zona " + z, e); if (i >= 3) { a.eval("__przona('" + z + "',0,0,'err')"); return; } try { Thread.sleep(2000L << i); } catch (InterruptedException x) { return; } } });
    }
    /** Descarga reanudable: si el fichero del servidor ha cambiado entre medias, empieza de cero. */
    private void baja(String z) throws IOException {
        File d = mapas.dir(), fin = new File(d, z + ".rd5"), tmp = new File(d, z + ".rd5.planrutero.parte"), et = new File(d, z + ".rd5.planrutero.etag");
        if (fin.length() > 0) return;
        String tag = et.exists() && tmp.exists() ? leer(new FileInputStream(et), 1000) : ""; long ya = tag.isEmpty() ? 0 : tmp.length();
        HttpURLConnection c = (HttpURLConnection) new URL(SEG + z + ".rd5").openConnection(); c.setConnectTimeout(20000); c.setReadTimeout(30000); c.setRequestProperty("User-Agent", "PlanRutero"); c.setRequestProperty("Accept-Encoding", "identity");
        if (ya > 0) { c.setRequestProperty("Range", "bytes=" + ya + "-"); c.setRequestProperty("If-Range", tag); }
        try {
            int s = c.getResponseCode(); if (s != 200 && s != 206) { if (s == 416) { tmp.delete(); et.delete(); } throw new IOException("HTTP " + s); }
            if (s == 200) ya = 0; long tot = ya + c.getContentLengthLong(); String e = c.getHeaderField("ETag"); if (e == null || e.startsWith("W/")) e = c.getHeaderField("Last-Modified");
            if (tot - ya + (64L << 20) > d.getUsableSpace()) throw new IOException("no queda espacio");
            try (OutputStream o = new FileOutputStream(et)) { if (e != null) o.write(e.getBytes(StandardCharsets.UTF_8)); }
            long hecho = ya, aviso = 0;
            try (InputStream i = c.getInputStream(); OutputStream o = new FileOutputStream(tmp, ya > 0)) {
                byte[] b = new byte[131072]; int n;
                while ((n = i.read(b)) > 0) { if (cerrado) throw new InterruptedIOException(); o.write(b, 0, n); hecho += n; if (SystemClock.elapsedRealtime() - aviso > 500) { aviso = SystemClock.elapsedRealtime(); a.eval("__przona('" + z + "'," + hecho + "," + tot + ",'')"); } }
            }
            if (hecho != tot) throw new IOException("incompleta"); if (!tmp.renameTo(fin)) throw new IOException("no se pudo guardar"); et.delete();
        } finally { c.disconnect(); }
    }

    // ---- servidor del grupo ----
    /** Si la APK trae el servidor puesto. La web usa «grupo:» como dirección y nunca ve la clave. */
    @JavascriptInterface public boolean hasGroup() { return Grupo.datos(a).length == 2; }
    @JavascriptInterface public void http(String id, String m, String u, String clave, String cuerpo) {
        en(io, id, () -> {
            boolean g = u.startsWith("grupo:"); String[] gr = g ? Grupo.datos(a) : null; if (g && gr.length != 2) throw new IOException("sin grupo");
            String dir = g ? gr[0] + u.substring(6) : u, cl = g ? gr[1] : clave;
            if (!dir.matches("(?i)https?://.+")) throw new IOException("dirección");
            HttpURLConnection c = (HttpURLConnection) new URL(dir).openConnection(); c.setConnectTimeout(6000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(false); c.setRequestMethod(m); c.setRequestProperty("X-PlanRutero-Key", cl);
            try {
                if (!cuerpo.isEmpty()) { c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json"); try (OutputStream o = c.getOutputStream()) { o.write(cuerpo.getBytes(StandardCharsets.UTF_8)); } }
                int s = c.getResponseCode(); InputStream i = s < 400 ? c.getInputStream() : c.getErrorStream();
                return new JSONObject().put("s", s).put("b", i == null || s >= 400 ? "" : leer(i, 40 << 20)).toString();
            } finally { c.disconnect(); }
        });
    }
    static String leer(InputStream i, int max) throws IOException { try (InputStream x = i) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[65536]; int n; while ((n = x.read(b)) > 0) { o.write(b, 0, n); if (o.size() > max) throw new IOException("El archivo es demasiado grande."); } return o.toString("UTF-8"); } }

    // ---- avisos ----
    /** Quién usa la aplicación, para pedir sus avisos. Vacío: nadie todavía. */
    @JavascriptInterface public void who(String yo) { Avisos.quien(a, yo); }
    /** Quién es, para que TrailSync y Rodybook no tengan que preguntarlo. */
    @JavascriptInterface public void me(String yo, String nombre) { Salidas.soy(a, yo, nombre); }
    /** Salidas grabadas en este móvil que el servidor aún no ha dado por buenas, con su análisis si ya está. */
    @JavascriptInterface public String rides() { return Salidas.lista(a); }
    @JavascriptInterface public void rideGpx(String id, String s) { en(io, id, () -> Salidas.gpx(a, s)); }
    /** El servidor ya la tiene analizada: aquí sobra. */
    @JavascriptInterface public void rideSeen(String s) { Salidas.olvida(a, s); }
    /** «si», «no» (los ha quitado en Android) o «pide» (aún no se le ha preguntado). */
    @JavascriptInterface public String notices() { return Avisos.estado(a); }
    @JavascriptInterface public void askNotices() { a.runOnUiThread(a::pideAvisos); }
    /** Pantalla que pide el aviso que se ha tocado, una sola vez. */
    @JavascriptInterface public String goTo() { String q = a.pantalla.getAndSet(null); return q == null ? "" : q; }

    // ---- aplicaciones del grupo: instalar y actualizar desde el servidor ----
    @SuppressWarnings("deprecation") private static long codigo(PackageInfo i) { return Build.VERSION.SDK_INT >= 28 ? i.getLongVersionCode() : i.versionCode; }
    /** {"paquete": versión instalada, o -1 si no está}. */
    @JavascriptInterface public void installed(String id, String j) {
        en(io, id, () -> { JSONArray l = new JSONArray(j); JSONObject r = new JSONObject(); for (int i = 0; i < l.length(); i++) { long v; try { v = codigo(a.getPackageManager().getPackageInfo(l.getString(i), 0)); } catch (PackageManager.NameNotFoundException e) { v = -1; } r.put(l.getString(i), v); } return r.toString(); });
    }
    private final Object unaApk = new Object();
    /** Descarga la APK, comprueba que es la publicada y abre el instalador de Android, que pide confirmar. */
    @JavascriptInterface public void appGet(String id, String j) {
        en(io, id, () -> { synchronized (unaApk) {
            JSONObject o = new JSONObject(j); String n = o.getString("id"), sha = o.getString("sha256"), paq = o.getString("paquete"); long tot = o.getLong("bytes"), cod = o.getLong("codigo");
            if (!n.matches("[a-z0-9-]{1,40}") || !sha.matches("[0-9a-f]{64}")) throw new IOException("datos");
            String[] g = Grupo.datos(a); String u = g.length == 2 ? g[0] : o.optString("u"), cl = g.length == 2 ? g[1] : o.optString("k");
            if (!u.startsWith("https://") && !BuildConfig.DEBUG) throw new IOException("hace falta https"); // sin https cualquiera podría cambiar la APK por el camino
            File d = Archivos.dir(a), fin = new File(d, n + "-" + cod + ".apk"), tmp = new File(d, n + "-" + sha.substring(0, 12) + ".parte");
            File[] v = d.listFiles(); if (v != null) for (File x : v) if (x.getName().matches(".*\\.(apk|parte)") && !x.equals(fin) && !x.equals(tmp)) x.delete();
            if (!fin.isFile() || !sha.equals(huella(fin))) {
                fin.delete();
                for (int i = 0; ; i++) try { bajaApk(u + "/api/apps/" + n + ".apk", cl, sha, tmp, tot, n); break; } catch (IOException e) { if (i >= 3) throw e; Thread.sleep(2000L << i); }
                if (!sha.equals(huella(tmp))) { tmp.delete(); throw new IOException("no coincide con la publicada"); }
                PackageInfo p = a.getPackageManager().getPackageArchiveInfo(tmp.getPath(), 0);
                if (p == null || !paq.equals(p.packageName) || codigo(p) != cod) { tmp.delete(); throw new IOException("no es la aplicación esperada"); }
                if (!tmp.renameTo(fin)) throw new IOException("no se pudo guardar");
            }
            Intent q = new Intent(Intent.ACTION_VIEW).setDataAndType(Archivos.uri(fin.getName()), Archivos.APK).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(q); return "";
        } });
    }
    private void bajaApk(String u, String clave, String sha, File tmp, long tot, String n) throws IOException {
        long ya = tmp.length(); if (ya > tot) { tmp.delete(); ya = 0; } if (ya == tot) return;
        if (tot - ya + (64L << 20) > tmp.getParentFile().getUsableSpace()) throw new IOException("no queda espacio");
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setInstanceFollowRedirects(false); c.setRequestProperty("X-PlanRutero-Key", clave); c.setRequestProperty("Accept-Encoding", "identity");
        if (ya > 0) { c.setRequestProperty("Range", "bytes=" + ya + "-"); c.setRequestProperty("If-Range", "\"" + sha + "\""); }
        try {
            int s = c.getResponseCode(); if (s != 200 && s != 206) throw new IOException("HTTP " + s); if (s == 200) ya = 0; long hecho = ya, aviso = 0;
            try (InputStream i = c.getInputStream(); OutputStream o = new FileOutputStream(tmp, ya > 0)) {
                byte[] b = new byte[131072]; int k;
                while ((k = i.read(b)) > 0) { o.write(b, 0, k); hecho += k; if (hecho > tot) break; if (SystemClock.elapsedRealtime() - aviso > 400) { aviso = SystemClock.elapsedRealtime(); a.eval("window.__prapp&&__prapp('" + n + "'," + hecho + "," + tot + ")"); } }
            }
            if (hecho > tot) tmp.delete(); if (hecho != tot) throw new IOException("incompleta");
        } finally { c.disconnect(); }
    }
    private static String huella(File f) throws Exception {
        java.security.MessageDigest m = java.security.MessageDigest.getInstance("SHA-256"); try (InputStream i = new FileInputStream(f)) { byte[] b = new byte[262144]; int n; while ((n = i.read(b)) > 0) m.update(b, 0, n); }
        StringBuilder s = new StringBuilder(); for (byte b : m.digest()) s.append(String.format("%02x", b)); return s.toString();
    }
    /** Comparte el enlace de la página de descarga. La web solo conoce la parte final, no el servidor. */
    @JavascriptInterface public void invite(String id, String camino) {
        en(io, id, () -> { String[] g = Grupo.datos(a); if (g.length != 2 || !camino.matches("/d/[A-Za-z0-9_-]{20,80}")) throw new IOException("sin enlace");
            a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Instala PlanRutero, la aplicación de rutas del grupo. Es solo para nosotros, no lo reenvíes:\n" + g[0] + camino + "?app=planrutero"), "Invitar al grupo")); return ""; });
    }

    private static final String[] TIPOS = {"application/gpx+xml", "application/gpx", "application/xml", "text/xml", "application/octet-stream"};
    /** Abre una aplicación de navegar, con un GPX o sin él. Le dice quién eres, para que no lo vuelva a preguntar. */
    @JavascriptInterface public void openIn(String id, String paq, String n, String nick, String yo) {
        en(io, id, () -> {
            PackageManager pm = a.getPackageManager(); Intent q;
            if (n.isEmpty()) { q = pm.getLaunchIntentForPackage(paq); if (q == null) throw new IOException("no está"); }
            else {
                Uri u = Archivos.uri(Archivos.limpio(n)); q = null;
                for (String t : TIPOS) { Intent x = new Intent(Intent.ACTION_VIEW).setDataAndType(u, t).addCategory(Intent.CATEGORY_DEFAULT).setPackage(paq).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); if (!pm.queryIntentActivities(x, PackageManager.MATCH_DEFAULT_ONLY).isEmpty()) { q = x; break; } }
                if (q == null) throw new IOException("no abre rutas");
            }
            a.startActivity(q.putExtra("com.planrutero.extra.NICK", nick).putExtra("com.planrutero.extra.MOTERO", yo)); return "";
        });
    }

    // ---- archivos ----
    @JavascriptInterface public void saveFile(String id, String n, String mime, String b64) {
        en(io, id, () -> { File d = Archivos.dir(a); File[] v = d.listFiles(); if (v != null) for (File x : v) if (System.currentTimeMillis() - x.lastModified() > 7 * 86400000L) x.delete();
            try (OutputStream o = new FileOutputStream(new File(d, Archivos.limpio(n)))) { o.write(Base64.decode(b64, Base64.DEFAULT)); } return ""; });
    }
    /** Lista de aplicaciones que abren GPX. Se pregunta por varios tipos porque cada una declara uno distinto. */
    @JavascriptInterface public void openWith(String id, String n, String mime) {
        en(io, id, () -> {
            Uri u = Archivos.uri(Archivos.limpio(n)); PackageManager pm = a.getPackageManager(); LinkedHashMap<String, Intent> l = new LinkedHashMap<>(); List<ResolveInfo> r = new ArrayList<>();
            for (String t : TIPOS) {
                Intent q = new Intent(Intent.ACTION_VIEW).setDataAndType(u, t).addCategory(Intent.CATEGORY_DEFAULT).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                for (ResolveInfo x : pm.queryIntentActivities(q, PackageManager.MATCH_DEFAULT_ONLY)) { String p = x.activityInfo.packageName; if (p.equals(a.getPackageName()) || !x.activityInfo.exported || l.containsKey(p)) continue; l.put(p, new Intent(q).setClassName(p, x.activityInfo.name)); r.add(x); }
            }
            if (r.isEmpty()) throw new IOException("ninguna"); a.elegir(r, new ArrayList<>(l.values()), u); return "";
        });
    }
    @JavascriptInterface public void share(String id, String n, String mime) {
        en(io, id, () -> { Uri u = Archivos.uri(Archivos.limpio(n)); Intent s = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); s.setClipData(ClipData.newRawUri("", u)); a.startActivity(Intent.createChooser(s, "Compartir")); return ""; });
    }
    @JavascriptInterface public void toDownloads(String id, String n, String mime) {
        en(io, id, () -> {
            if (Build.VERSION.SDK_INT < 29) throw new IOException("Android antiguo");
            ContentResolver r = a.getContentResolver(); ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.DISPLAY_NAME, Archivos.limpio(n)); v.put(MediaStore.MediaColumns.MIME_TYPE, mime); v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PlanRutero");
            Uri u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v); if (u == null) throw new IOException("Descargas");
            try (InputStream i = new FileInputStream(new File(Archivos.dir(a), Archivos.limpio(n))); OutputStream o = r.openOutputStream(u)) { copia(i, o); } return "";
        });
    }
    /** GPX recibido con «Abrir con» o «Compartir», una sola vez. */
    @JavascriptInterface public void pending(String id) {
        en(io, id, () -> {
            Uri u = a.pendiente.getAndSet(null); if (u == null) return "null"; if (!"content".equals(u.getScheme())) return "null"; String n = "ruta.gpx"; a.leidoT = SystemClock.elapsedRealtime(); a.leido = u;
            try (Cursor c = a.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst() && c.getString(0) != null) n = c.getString(0); } catch (Exception e) { /* sin nombre */ }
            try { return new JSONObject().put("n", n).put("t", leer(a.getContentResolver().openInputStream(u), 60 << 20)).toString(); } catch (Exception e) { return new JSONObject().put("err", "No he podido abrir ese archivo.").toString(); }
        });
    }
    @JavascriptInterface public void dictate(String id) { a.runOnUiThread(() -> a.dictar(id)); }
}
