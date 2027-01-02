package com.planrutero.app;

import android.annotation.SuppressLint;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.*;
import android.webkit.*;
import btools.router.Moto;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.json.*;

/**
 * Salidas grabadas en este móvil. Entran por Entrada.java, se analizan aquí mismo sin conexión y, cuando la hay, van al servidor el análisis y el GPX.
 * Cada una son dos archivos en files/salidas, <id>.gpx.gz e <id>.json, y un tercero, <id>.res.gz, cuando está analizada.
 * El análisis es el del bot del servidor (bot/analisis.js) dentro de un navegador sin pantalla (www/analisis). Si no se puede, lo hace el servidor.
 */
public class Salidas extends JobService {
    private static final int ANALIZA = 8, MANDA = 9, INTENTOS = 2;
    private static final long TOPE = 200L << 20, ESPERA = 8 * 60000L;
    private static final String CANAL = "salidas", PAGINA = "https://" + MainActivity.HOST + "/analisis/index.html";
    private static final Object LLAVE = new Object();
    private final Handler h = new Handler(Looper.getMainLooper());
    private WebView w; private volatile Thread hilo;

    // ---- la cola ----
    private static File dir(Context c) { File d = new File(c.getFilesDir(), "salidas"); d.mkdirs(); return d; }
    private static void id(String s) { if (s == null || !s.matches("[A-Za-z0-9_-]{8,80}")) throw new IllegalArgumentException("id"); }
    private static SharedPreferences p(Context c) { return c.getSharedPreferences("yo", MODE_PRIVATE); }
    static void soy(Context c, String id, String n) { if (id.matches("[A-Za-z0-9_.-]{1,120}") && !n.trim().isEmpty()) p(c).edit().putString("id", id).putString("nombre", n.trim()).apply(); }
    static String[] yo(Context c) { return new String[]{p(c).getString("id", ""), p(c).getString("nombre", "")}; }

    private static void escribe(File f, byte[] b) throws IOException {
        File t = new File(f.getPath() + ".parte");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(b); o.getFD().sync(); }
        if (!t.renameTo(f)) { t.delete(); throw new IOException("no se pudo guardar"); }
    }
    private static byte[] bytes(File f) throws IOException { try (InputStream i = new FileInputStream(f)) { ByteArrayOutputStream o = new ByteArrayOutputStream(); Puente.copia(i, o); return o.toByteArray(); } }
    private static byte[] gz(byte[] b) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); try (OutputStream g = new GZIPOutputStream(o)) { g.write(b); } return o.toByteArray(); }

    /** Todas, de la más antigua a la más nueva. */
    private static List<JSONObject> todas(Context c) {
        List<JSONObject> l = new ArrayList<>(); File[] v = dir(c).listFiles((d, n) -> n.endsWith(".json"));
        if (v != null) for (File f : v) try { JSONObject o = new JSONObject(new String(bytes(f), StandardCharsets.UTF_8)); if (new File(dir(c), o.getString("id") + ".gpx.gz").exists()) l.add(o); else f.delete(); } catch (IOException | JSONException e) { android.util.Log.w("PlanRutero", "salida", e); }
        l.sort((a, b) -> Long.compare(a.optLong("t"), b.optLong("t"))); return l;
    }
    /** Cambia lo apuntado de una salida, si sigue ahí. */
    private static void apunta(Context c, String id, Object... kv) { synchronized (LLAVE) {
        File f = new File(dir(c), id + ".json"); if (!f.exists()) return;
        try { JSONObject o = new JSONObject(new String(bytes(f), StandardCharsets.UTF_8)); for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]); escribe(f, o.toString().getBytes(StandardCharsets.UTF_8)); } catch (IOException | JSONException e) { android.util.Log.w("PlanRutero", "apunta", e); }
    } }

    static void guarda(Context c, String id, String app, ParcelFileDescriptor g, Bundle x) throws Exception {
        id(id); String nombre = corta(x.getString("nombre"), 80), quien = corta(x.getString("quien"), 30), yo = corta(x.getString("yo"), 120); String[] m = yo(c);
        if (Grupo.datos(c).length != 2) throw new IOException("sin grupo");
        if (quien.isEmpty()) { quien = m[1]; yo = m[0]; } else if (quien.equalsIgnoreCase(m[1])) yo = m[0]; // el nombre es lo que une las tres aplicaciones
        if (quien.isEmpty() || !yo.matches("[A-Za-z0-9_.-]{1,120}")) throw new IOException("quien");
        synchronized (LLAVE) {
            File d = dir(c), f = new File(d, id + ".gpx.gz"), t = new File(d, id + ".parte"); if (new File(d, id + ".json").exists()) { sigue(c); return; }
            try {
                try (InputStream i = new BufferedInputStream(new ParcelFileDescriptor.AutoCloseInputStream(g.dup())); FileOutputStream s = new FileOutputStream(t)) {
                    i.mark(2); boolean z = i.read() == 0x1f && i.read() == 0x8b; i.reset();
                    InputStream e = z ? new GZIPInputStream(i) : i; GZIPOutputStream o = new GZIPOutputStream(s); byte[] b = new byte[65536]; long n = 0; int k; StringBuilder ini = new StringBuilder();
                    while ((k = e.read(b)) > 0) { if ((n += k) > TOPE) throw new IOException("tamaño"); if (ini.length() < 65536) ini.append(new String(b, 0, k, StandardCharsets.ISO_8859_1)); o.write(b, 0, k); }
                    o.finish(); s.getFD().sync(); if (!ini.toString().contains("trkpt")) throw new IOException("gpx");
                }
                if (!t.renameTo(f)) throw new IOException("no se pudo guardar");
            } finally { t.delete(); }
            escribe(new File(d, id + ".json"), new JSONObject().put("id", id).put("nombre", nombre.isEmpty() ? "Salida" : nombre).put("quien", quien).put("yo", yo).put("app", app).put("montado", x.getBoolean("montado")).put("t", System.currentTimeMillis()).put("estado", "nueva").toString().getBytes(StandardCharsets.UTF_8));
        }
        sigue(c);
    }
    private static String corta(String s, int n) { s = s == null ? "" : s.trim(); return s.length() > n ? s.substring(0, n).trim() : s; }

    static String lista(Context c) {
        JSONArray l = new JSONArray(); for (JSONObject o : todas(c)) { if (o.optLong("t") < System.currentTimeMillis() - 90 * 86400000L && o.optBoolean("enviada")) { olvida(c, o.optString("id")); continue; } l.put(o); } return l.toString();
    }
    static String gpx(Context c, String s) throws IOException { id(s); ByteArrayOutputStream o = new ByteArrayOutputStream(); try (InputStream i = new GZIPInputStream(new FileInputStream(new File(dir(c), s + ".gpx.gz")))) { Puente.copia(i, o); } return new String(o.toByteArray(), StandardCharsets.UTF_8); }
    static void olvida(Context c, String s) { id(s); synchronized (LLAVE) { for (String x : new String[]{".json", ".res.gz", ".gpx.gz"}) new File(dir(c), s + x).delete(); } }

    /** Pone en marcha lo que falte: analizar, mandar, o nada. */
    static void sigue(Context c) {
        boolean a = false, m = false, otra = false; for (JSONObject o : todas(c)) { if (o.optString("estado").equals("nueva")) { a = true; otra |= o.optInt("intentos") > 0; } else if (!o.optBoolean("enviada") && !o.optBoolean("rechazada")) m = true; }
        JobScheduler j = c.getSystemService(JobScheduler.class); ComponentName n = new ComponentName(c, Salidas.class);
        if (a && j.getPendingJob(ANALIZA) == null) {
            boolean r = false; if (Build.VERSION.SDK_INT >= 31 && !otra) r = j.schedule(new JobInfo.Builder(ANALIZA, n).setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS; // en cuanto se pueda, aunque PlanRutero lleve días sin abrirse
            if (!r) j.schedule(new JobInfo.Builder(ANALIZA, n).setOverrideDeadline(0).setPersisted(true).build());
        }
        if (m && j.getPendingJob(MANDA) == null && Grupo.datos(c).length == 2) j.schedule(new JobInfo.Builder(MANDA, n).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setBackoffCriteria(60000, JobInfo.BACKOFF_POLICY_EXPONENTIAL).setPersisted(true).build());
    }

    @Override public boolean onStartJob(JobParameters q) {
        if (q.getJobId() == ANALIZA) { analiza(q); return true; }
        hilo = new Thread(() -> { boolean mas = true; try { mas = manda(); } catch (Exception e) { android.util.Log.w("PlanRutero", "manda", e); } hilo = null; jobFinished(q, mas); h.post(() -> sigue(this)); }); // por si ha entrado otra mientras mandaba
        hilo.start(); return true;
    }
    @Override public boolean onStopJob(JobParameters q) { if (q.getJobId() == ANALIZA) { cierra(); if (Build.VERSION.SDK_INT >= 31 && q.isExpeditedJob()) { h.post(() -> sigue(this)); return false; } } else { // las urgentes duran poco: la siguiente va con calma
             Thread t = hilo; if (t != null) t.interrupt(); } return true; }
    @Override public void onDestroy() { cierra(); super.onDestroy(); }

    // ---- analizar ----
    private void cierra() { h.removeCallbacksAndMessages(null); WebView v = w; w = null; if (v != null) { v.stopLoading(); v.destroy(); } }

    /** La más antigua sin analizar. Cuando no queda ninguna, acaba la tarea y pone a mandar. */
    @SuppressLint("SetJavaScriptEnabled") private void analiza(JobParameters q) {
        cierra(); JSONObject s = null; for (JSONObject o : todas(this)) if (o.optString("estado").equals("nueva")) { s = o; break; }
        if (s == null) { jobFinished(q, false); sigue(this); return; }
        String id = s.optString("id"); int n = s.optInt("intentos"); if (n >= INTENTOS) { apunta(this, id, "estado", "servidor"); h.post(() -> analiza(q)); return; }
        apunta(this, id, "intentos", n + 1); // antes de empezar: si se cierra la aplicación a la mitad, no se queda dando vueltas
        try {
            w = new WebView(this); w.getSettings().setJavaScriptEnabled(true); w.getSettings().setDomStorageEnabled(true); w.getSettings().setAllowFileAccess(false); w.getSettings().setAllowContentAccess(false); Moto.hilos(2); w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
            w.addJavascriptInterface(new Mesa(q, w, s), "PRMesa");
            w.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                    String c = r.getUrl().getPath(); if (!MainActivity.HOST.equals(r.getUrl().getHost())) return new WebResourceResponse("text/plain", "utf-8", 404, "No existe", new HashMap<>(), new ByteArrayInputStream(new byte[0]));
                    if ("/analisis/salida.gpx".equals(c)) try { return new WebResourceResponse("application/xml", "utf-8", new GZIPInputStream(new FileInputStream(new File(dir(Salidas.this), id + ".gpx.gz")))); } catch (IOException e) { android.util.Log.w("PlanRutero", "gpx", e); }
                    return MainActivity.local(Salidas.this, c);
                }
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
                @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { if (v == w) h.post(() -> analiza(q)); return true; }
            });
            w.setWebChromeClient(new WebChromeClient() { @Override public boolean onConsoleMessage(ConsoleMessage m) { android.util.Log.i("PlanRutero", "análisis: " + m.message()); return true; } });
            h.postDelayed(() -> analiza(q), ESPERA); w.loadUrl(PAGINA);
        } catch (RuntimeException e) { android.util.Log.w("PlanRutero", "sin navegador interno", e); h.post(() -> analiza(q)); } // Android lo está actualizando
    }

    /** Lo que la página del análisis le pide al móvil. */
    private final class Mesa {
        private final JobParameters q; private final WebView v; private final JSONObject s;
        Mesa(JobParameters q, WebView v, JSONObject s) { this.q = q; this.v = v; this.s = s; }
        @JavascriptInterface public String trabajo() { return s.toString(); }
        /** Tipo de vía de cada punto. Vacío si falta el mapa de alguna zona: a medias no vale. */
        @JavascriptInterface public void casa(String j) {
            new Thread(() -> {
                String r = ""; try {
                    double[] p = Puente.nums(new JSONArray(j)); File m = mapas(p);
                    if (m != null) r = Moto.match(m.getPath(), new File(Puente.perfiles(Salidas.this), "mixta.brf").getPath(), p);
                } catch (Throwable e) { android.util.Log.w("PlanRutero", "casa", e); }
                String t = JSONObject.quote(r); h.post(() -> { if (v == w) v.evaluateJavascript("casado(" + t + ")", null); });
            }).start();
        }
        @JavascriptInterface public void hecho(String doc, String todo) {
            String id = s.optString("id"); boolean bien = false; JSONObject d = null;
            try { d = new JSONObject(doc); synchronized (LLAVE) { if (new File(dir(Salidas.this), id + ".json").exists()) escribe(new File(dir(Salidas.this), id + ".res.gz"), gz(todo.getBytes(StandardCharsets.UTF_8))); } bien = true; }
            catch (IOException | JSONException e) { android.util.Log.w("PlanRutero", "hecho", e); }
            if (bien) { apunta(Salidas.this, id, "estado", "lista", "doc", d); avisa(s, d); } else apunta(Salidas.this, id, "estado", "servidor");
            sigue(Salidas.this); h.post(() -> { if (v == w) analiza(q); });
        }
        /** No se puede analizar (corta, sin hora…): se manda igual y que lo diga el servidor. */
        @JavascriptInterface public void no(String motivo) { android.util.Log.i("PlanRutero", "sin análisis: " + motivo); apunta(Salidas.this, s.optString("id"), "estado", "servidor", "motivo", motivo); h.post(() -> { if (v == w) analiza(q); }); }
    }

    /** La carpeta de mapas, si están los de todos los puntos. */
    private File mapas(double[] p) {
        Mapas m = new Mapas(this); try { m.prepara(); } catch (IOException e) { android.util.Log.w("PlanRutero", "mapas", e); }
        File d = m.dir(); Set<String> z = new HashSet<>(); for (int i = 0; i + 1 < p.length; i += 2) { int x = (int) Math.floor(p[i] / 5) * 5, y = (int) Math.floor(p[i + 1] / 5) * 5; z.add((x < 0 ? "W" + -x : "E" + x) + "_" + (y < 0 ? "S" + -y : "N" + y)); }
        for (String n : z) if (new File(d, n + ".rd5").length() == 0) return null; return z.isEmpty() ? null : d;
    }

    /** Si en marcha se marcó alguna incidencia, el aviso lo recuerda: al entrar se pregunta qué pasó. */
    private String pregunta(String id) {
        int n = 0; try { String g = gpx(this, id); int f = g.indexOf("<trk>"); g = f < 0 ? "" : g.substring(0, f); for (int i = -1; (i = g.indexOf("<type>incidencia</type>", i + 1)) >= 0; ) n++; } catch (IOException | RuntimeException e) { android.util.Log.w("PlanRutero", "incidencias", e); }
        return n == 0 ? "" : n == 1 ? ". Marcaste una incidencia: cuenta qué pasó" : ". Marcaste " + n + " incidencias: cuenta qué pasó";
    }
    private void avisa(JSONObject s, JSONObject d) {
        NotificationManager m = getSystemService(NotificationManager.class); if (MainActivity.delante || !m.areNotificationsEnabled()) return;
        m.createNotificationChannel(new NotificationChannel(CANAL, "Mis salidas analizadas", NotificationManager.IMPORTANCE_DEFAULT));
        JSONArray v = d.optJSONArray("med"); String[] t = {"de oro", "de plata", "de bronce"}; StringBuilder b = new StringBuilder(); for (int i = 0; i < 3; i++) if (v != null && v.optInt(i) > 0) b.append(b.length() > 0 ? ", " : "").append(v.optInt(i)).append(' ').append(t[i]);
        int n = s.optString("id").hashCode() | 1 << 30; Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        m.notify(n, new Notification.Builder(this, CANAL).setSmallIcon(R.drawable.aviso).setColor(0xFF0B4EA2).setContentTitle("Salida analizada: flow " + d.optInt("flow")).setContentText(s.optString("nombre") + ", " + Math.round(d.optDouble("km")) + " km" + (b.length() > 0 ? ". Medallas: " + b : "") + pregunta(s.optString("id")))
            .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(this, n, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }

    // ---- mandar ----
    private static int pon(String[] g, String camino, byte[] b) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(g[0] + camino).openConnection();
        c.setRequestMethod("PUT"); c.setConnectTimeout(15000); c.setReadTimeout(60000); c.setInstanceFollowRedirects(false); c.setDoOutput(true); c.setFixedLengthStreamingMode(b.length); c.setRequestProperty("X-PlanRutero-Key", g[1]); c.setRequestProperty("Content-Type", "application/gzip");
        try { try (OutputStream o = c.getOutputStream()) { o.write(b); } return c.getResponseCode(); } finally { c.disconnect(); }
    }
    /** Primero el análisis y detrás el GPX, que es lo que da la salida por entregada. Devuelve si queda algo por mandar. */
    private boolean manda() throws Exception {
        String[] g = Grupo.datos(this); if (g.length != 2) return false; boolean queda = false;
        for (JSONObject o : todas(this)) {
            if (o.optBoolean("enviada") || o.optBoolean("rechazada") || o.optString("estado").equals("nueva")) continue; if (Thread.interrupted()) return true;
            String id = o.getString("id"); File r = new File(dir(this), id + ".res.gz");
            try {
                // un servidor anterior no conoce el análisis y contesta 404: la analiza él
                if (r.exists()) { int a = pon(g, "/api/salidas/" + id + "/analisis", bytes(r)); if (a >= 500 || a == 401 || a == 403) { queda = true; continue; } }
                StringBuilder q = new StringBuilder(); for (String[] k : new String[][]{{"yo", o.getString("yo")}, {"quien", o.getString("quien")}, {"app", o.getString("app")}, {"montado", o.optBoolean("montado") ? "1" : "0"}, {"nombre", o.getString("nombre")}}) q.append(q.length() == 0 ? '?' : '&').append(k[0]).append('=').append(URLEncoder.encode(k[1], "UTF-8"));
                int a = pon(g, "/api/salidas/" + id + q, bytes(new File(dir(this), id + ".gpx.gz")));
                if (a == 200) { apunta(this, id, "enviada", true); r.delete(); } else if (a == 400 || a == 413) apunta(this, id, "rechazada", true); else queda = true;
            } catch (IOException e) { android.util.Log.w("PlanRutero", "envío", e); queda = true; }
        }
        return queda;
    }
}
