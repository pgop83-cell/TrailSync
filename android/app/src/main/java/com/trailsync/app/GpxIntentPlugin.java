package com.trailsync.app;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Recibe ficheros GPX abiertos con "Abrir con" o enviados con "Compartir" desde otras apps
 * y se los pasa a la página (native/trailsync-native.js los entrega a index.html).
 */
@CapacitorPlugin(name = "GpxIntent")
public class GpxIntentPlugin extends Plugin {

    private static final long MAX_BYTES = 30L * 1024 * 1024;
    private static JSObject pending;
    private static GpxIntentPlugin instance;

    @Override
    public void load() {
        instance = this;
    }

    @PluginMethod
    public void getPending(PluginCall call) {
        JSObject p;
        synchronized (GpxIntentPlugin.class) {
            p = pending;
            pending = null;
        }
        call.resolve(p != null ? p : new JSObject());
    }

    static void handleIntent(Context ctx, Intent intent) {
        if (intent == null) return;
        Uri uri = null;
        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
        } else if (Intent.ACTION_SEND.equals(action)) {
            if (Build.VERSION.SDK_INT >= 33) {
                uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            } else {
                uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            }
        }
        if (uri == null) return;
        final Uri target = uri;
        final ContentResolver cr = ctx.getContentResolver();
        new Thread(() -> {
            try {
                String text = readText(cr, target);
                if (text == null || !(text.contains("<gpx") || text.contains("<trkpt") || text.contains("<rtept"))) return;
                JSObject data = new JSObject();
                data.put("text", text);
                data.put("name", displayName(cr, target));
                deliver(data);
            } catch (Exception ignored) {
            }
        }).start();
        // Que un giro de pantalla no vuelva a importar el mismo fichero
        intent.setAction(Intent.ACTION_MAIN);
        intent.setData(null);
        intent.removeExtra(Intent.EXTRA_STREAM);
    }

    private static void deliver(JSObject data) {
        GpxIntentPlugin p = instance;
        if (p != null && p.hasListeners("gpx")) {
            p.notifyListeners("gpx", data, true);
        } else {
            synchronized (GpxIntentPlugin.class) {
                pending = data;
            }
        }
    }

    private static String readText(ContentResolver cr, Uri uri) throws Exception {
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) return null;
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String displayName(ContentResolver cr, Uri uri) {
        String name = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor c = cr.query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
                if (c != null && c.moveToFirst()) name = c.getString(0);
            } catch (Exception ignored) {
            }
        }
        if (name == null) name = uri.getLastPathSegment();
        if (name == null || name.isEmpty()) name = "ruta.gpx";
        return name;
    }
}
