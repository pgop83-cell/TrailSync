package com.planrutero.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.*;
import android.speech.RecognizerIntent;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

public class MainActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net", INICIO = "https://" + HOST + "/index.html"; // dominio reservado por Android para contenido local
    private static final int VOZ = 1, ARCHIVO = 2, CARPETA = 3, SITIO = 4, AVISOS = 5;
    static volatile boolean delante; // con la aplicación abierta no hacen falta avisos
    final AtomicReference<String> pantalla = new AtomicReference<>();
    final AtomicReference<Uri> pendiente = new AtomicReference<>();
    Uri leido; long leidoT; // el último GPX que ha leído la web, por si se cierra antes de usarlo
    private static int caidas; private static long ultima; // cierres seguidos del navegador interno
    private WebView w; private Puente p; private String voz; private GeolocationPermissions.Callback sitio; private ValueCallback<Uri[]> elige;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        WebView.setWebContentsDebuggingEnabled((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0);
        FrameLayout f = new FrameLayout(this); f.setBackgroundColor(Color.parseColor("#0B4EA2")); w = new WebView(this); w.setBackgroundColor(Color.parseColor("#21333D")); f.addView(w); setContentView(f);
        f.setOnApplyWindowInsetsListener((v, i) -> {
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime()); v.setPadding(s.left, s.top, s.right, s.bottom); return WindowInsets.CONSUMED; }
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom()); return i.consumeSystemWindowInsets();
        });
        WebSettings s = w.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setTextZoom(100); s.setSupportMultipleWindows(false); s.setUserAgentString(s.getUserAgentString() + " PlanRutero/0.1");
        p = new Puente(this); w.addJavascriptInterface(p, "PRNative");
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return HOST.equals(r.getUrl().getHost()) ? local(MainActivity.this, r.getUrl().getPath()) : null; }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { Uri u = r.getUrl(); if (HOST.equals(u.getHost())) return false; fuera(u); return true; }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { long t = SystemClock.elapsedRealtime(); if (t - ultima > 120000) caidas = 0; ultima = t; if (leido != null && t - leidoT < 60000) pendiente.compareAndSet(null, leido); if (++caidas < 3) recreate(); else avisaWebView(); return true; }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams q) {
                if (elige != null) elige.onReceiveValue(null); elige = cb; boolean img = Arrays.toString(q.getAcceptTypes()).contains("image");
                // casi ningún gestor de archivos conoce el tipo GPX: se dejan ver todos
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(img ? "image/*" : "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, q.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try { startActivityForResult(i, ARCHIVO); } catch (ActivityNotFoundException e) { elige = null; return false; } return true;
            }
            @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback cb) {
                if (!("https://" + HOST + "/").equals(o) && !("https://" + HOST).equals(o)) { cb.invoke(o, false, false); return; }
                if (hayUbicacion()) { cb.invoke(o, true, false); return; }
                if (sitio != null) sitio.invoke(o, false, false); sitio = cb; requestPermissions(UBICACION, SITIO);
            }
            @Override public boolean onConsoleMessage(ConsoleMessage m) { if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) android.util.Log.w("PlanRutero", m.message() + " " + m.sourceId() + ":" + m.lineNumber()); return true; }
        });
        if (b == null) recibe(getIntent()); else { Uri u = b.getParcelable("pendiente"); if (u != null) pendiente.set(u); pantalla.set(b.getString("pantalla")); }
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::atras);
        w.loadUrl(INICIO);
    }

    private static final String[] UBICACION = {android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION};
    private boolean hayUbicacion() { for (String x : UBICACION) if (checkSelfPermission(x) == PackageManager.PERMISSION_GRANTED) return true; return false; }
    @Override public void onRequestPermissionsResult(int q, String[] n, int[] r) { super.onRequestPermissionsResult(q, n, r); if (q == SITIO && sitio != null) { sitio.invoke("https://" + HOST + "/", hayUbicacion(), false); sitio = null; } }

    private void avisaWebView() {
        TextView t = new TextView(this); t.setText("El navegador interno del móvil (Android System WebView) se cierra solo. Actualízalo en Play Store y vuelve a abrir PlanRutero."); t.setTextColor(Color.WHITE); t.setTextSize(18); t.setPadding(60, 160, 60, 60);
        FrameLayout f = (FrameLayout) w.getParent(); f.removeView(w); f.addView(t); caidas = 0;
    }

    private static final Map<String, String> TIPO = Map.of("html", "text/html", "js", "text/javascript", "css", "text/css", "json", "application/json", "webp", "image/webp", "woff2", "font/woff2");
    static WebResourceResponse local(Context c, String r) {
        String n = r == null || r.equals("/") ? "index.html" : r.substring(1), x = n.substring(n.lastIndexOf('.') + 1); Map<String, String> h = new HashMap<>(); h.put("Cache-Control", "no-cache");
        try { if (n.contains("..")) throw new IOException(); return new WebResourceResponse(TIPO.getOrDefault(x, "application/octet-stream"), x.matches("html|js|css|json") ? "utf-8" : null, 200, "OK", h, c.getAssets().open("www/" + n)); }
        catch (IOException e) { return new WebResourceResponse("text/plain", "utf-8", 404, "No existe", h, new ByteArrayInputStream(new byte[0])); }
    }

    void fuera(Uri u) { String s = u.getScheme(); if (!"https".equals(s) && !"http".equals(s) && !"tel".equals(s)) return; try { startActivity(new Intent("tel".equals(s) ? Intent.ACTION_DIAL : Intent.ACTION_VIEW, u)); } catch (ActivityNotFoundException e) { Toast.makeText(this, "No hay ninguna aplicación para abrirlo", Toast.LENGTH_SHORT).show(); } }
    void eval(String js) { runOnUiThread(() -> { if (!isDestroyed()) w.evaluateJavascript(js, null); }); }
    void js(String id, String err, String v) { eval("__prcb(" + JSONObject.quote(id) + "," + (err == null ? "null" : JSONObject.quote(err)) + "," + (v == null ? "null" : JSONObject.quote(v)) + ")"); }

    private void recibe(Intent i) {
        if (i == null) return; Uri u = null; String q = i.getStringExtra(Avisos.IR); if (q != null && q.matches("[a-z]{1,20}")) pantalla.set(q);
        if (Intent.ACTION_VIEW.equals(i.getAction())) u = i.getData(); else if (Intent.ACTION_SEND.equals(i.getAction())) u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u != null) { pendiente.set(u); eval("window.__printent&&__printent()"); }
    }
    /** Lo que aún no ha recogido la web no se pierde si Android rehace la pantalla. */
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putParcelable("pendiente", pendiente.get()); b.putString("pantalla", pantalla.get()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); recibe(i); }

    void elegir(List<ResolveInfo> r, List<Intent> l, Uri u) {
        runOnUiThread(() -> {
            PackageManager pm = getPackageManager(); int px = (int) (40 * getResources().getDisplayMetrics().density);
            ArrayAdapter<ResolveInfo> ad = new ArrayAdapter<ResolveInfo>(this, android.R.layout.select_dialog_item, r) {
                @Override public View getView(int i, View c, ViewGroup g) { TextView t = (TextView) super.getView(i, c, g); t.setText(getItem(i).loadLabel(pm)); Drawable d = getItem(i).loadIcon(pm); d.setBounds(0, 0, px, px); t.setCompoundDrawables(d, null, null, null); t.setCompoundDrawablePadding(px / 2); t.setTextSize(17); return t; }
            };
            boolean noche = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            new AlertDialog.Builder(this, noche ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Abrir la ruta con").setAdapter(ad, (d, i) -> {
                try { grantUriPermission(r.get(i).activityInfo.packageName, u, Intent.FLAG_GRANT_READ_URI_PERMISSION); startActivity(l.get(i)); } catch (Exception e) { Toast.makeText(this, "Esa aplicación no ha podido abrir la ruta", Toast.LENGTH_LONG).show(); }
            }).setNegativeButton("Cancelar", null).show();
        });
    }

    void dictar(String id) {
        if (voz != null) js(voz, "cancelado", null); voz = id;
        try { startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES").putExtra(RecognizerIntent.EXTRA_PROMPT, "¿Qué cambio en la ruta?"), VOZ); }
        catch (ActivityNotFoundException e) { voz = null; js(id, "sin voz", null); }
    }

    @Override protected void onActivityResult(int q, int r, Intent d) {
        super.onActivityResult(q, r, d);
        if (q == VOZ && voz != null) { ArrayList<String> t = r == RESULT_OK && d != null ? d.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null; js(voz, t == null || t.isEmpty() ? "cancelado" : null, t == null || t.isEmpty() ? null : t.get(0)); voz = null; }
        if (q == ARCHIVO && elige != null) {
            List<Uri> l = new ArrayList<>(); if (r == RESULT_OK && d != null) { if (d.getClipData() != null) for (int i = 0; i < d.getClipData().getItemCount(); i++) l.add(d.getClipData().getItemAt(i).getUri()); else if (d.getData() != null) l.add(d.getData()); }
            elige.onReceiveValue(l.isEmpty() ? null : l.toArray(new Uri[0])); elige = null;
        }
    }

    private void atras() { if (w.getParent() == null) { moveTaskToBack(true); return; } w.evaluateJavascript("!!(window.__prback&&__prback())", v -> { if (!"true".equals(v)) moveTaskToBack(true); }); }
    @Override public void onBackPressed() { atras(); }
    @Override protected void onPause() { super.onPause(); delante = false; w.onPause(); }
    @Override protected void onResume() { super.onResume(); delante = true; w.onResume(); Salidas.sigue(this); if (!p.mapas.esComun()) p.prepara(); }
    void pideAvisos() {
        Avisos.preguntado(this);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, AVISOS);
    }
    @SuppressWarnings("deprecation") void pideCarpeta() {
        if (Build.VERSION.SDK_INT < 30) { requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, CARPETA); return; }
        try { startActivity(Mapas.ajustes(this)); } catch (ActivityNotFoundException e) { try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); } catch (ActivityNotFoundException x) { Toast.makeText(this, "Este móvil no deja dar ese permiso", Toast.LENGTH_LONG).show(); } }
    }
    @Override protected void onDestroy() { p.cerrar(); if (w.getParent() != null) ((ViewGroup) w.getParent()).removeView(w); w.destroy(); super.onDestroy(); }
}
