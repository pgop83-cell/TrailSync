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
    private final ExecutorService ruta = Executors.newFixedThreadPool(2), io = Executors.newFixedThreadPool(4), baja = Executors.newSingleThreadExecutor();
    private final File perfiles; final Mapas mapas;

    interface Tarea { String hacer() throws Exception; }

    Puente(MainActivity a) { this.a = a; mapas = new Mapas(a); perfiles = new File(a.getFilesDir(), "perfiles"); Moto.hilos(2); copiaPerfiles(); prepara(); }

    void cerrar() { Moto.cancel(); ruta.shutdownNow(); io.shutdownNow(); baja.shutdownNow(); }

    private void copiaPerfiles() {
        try {
            perfiles.mkdirs();
            for (String n : a.getAssets().list("perfiles")) try (InputStream i = a.getAssets().open("perfiles/" + n); OutputStream o = new FileOutputStream(new File(perfiles, n))) { copia(i, o); }
        } catch (IOException e) { android.util.Log.e("PlanRutero", "perfiles", e); }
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
            return Moto.route(mapas.dir().getPath(), new File(perfiles, p + ".brf").getPath(), o.optBoolean("sen"), o.optBoolean("legal"), nums(o.getJSONArray("p")), nums(o.getJSONArray("av")), 180000);
        });
    }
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
        baja.execute(() -> { for (int i = 0; ; i++) try { baja(z); a.eval("__przona('" + z + "',0,0,'ok')"); return; } catch (Exception e) { android.util.Log.w("PlanRutero", "zona " + z, e); if (i >= 3) { a.eval("__przona('" + z + "',0,0,'err')"); return; } try { Thread.sleep(2000L << i); } catch (InterruptedException x) { return; } } });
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
                while ((n = i.read(b)) > 0) { o.write(b, 0, n); hecho += n; if (SystemClock.elapsedRealtime() - aviso > 500) { aviso = SystemClock.elapsedRealtime(); a.eval("__przona('" + z + "'," + hecho + "," + tot + ",'')"); } }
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

    // ---- archivos ----
    @JavascriptInterface public void saveFile(String id, String n, String mime, String b64) {
        en(io, id, () -> { File d = Archivos.dir(a); File[] v = d.listFiles(); if (v != null) for (File x : v) if (System.currentTimeMillis() - x.lastModified() > 7 * 86400000L) x.delete();
            try (OutputStream o = new FileOutputStream(new File(d, Archivos.limpio(n)))) { o.write(Base64.decode(b64, Base64.DEFAULT)); } return ""; });
    }
    /** Lista de aplicaciones que abren GPX. Se pregunta por varios tipos porque cada una declara uno distinto. */
    @JavascriptInterface public void openWith(String id, String n, String mime) {
        en(io, id, () -> {
            Uri u = Archivos.uri(Archivos.limpio(n)); PackageManager pm = a.getPackageManager(); LinkedHashMap<String, Intent> l = new LinkedHashMap<>(); List<ResolveInfo> r = new ArrayList<>();
            for (String t : new String[]{"application/gpx+xml", "application/gpx", "application/xml", "text/xml", "application/octet-stream"}) {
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
            Uri u = a.pendiente.getAndSet(null); if (u == null) return "null"; if (!"content".equals(u.getScheme())) return "null"; String n = "ruta.gpx";
            try (Cursor c = a.getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst() && c.getString(0) != null) n = c.getString(0); } catch (Exception e) { /* sin nombre */ }
            try { return new JSONObject().put("n", n).put("t", leer(a.getContentResolver().openInputStream(u), 60 << 20)).toString(); } catch (Exception e) { return new JSONObject().put("err", "No he podido abrir ese archivo.").toString(); }
        });
    }
    @JavascriptInterface public void dictate(String id) { a.runOnUiThread(() -> a.dictar(id)); }
}
