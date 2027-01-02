package com.planrutero.app;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import java.util.*;

/**
 * La puerta por la que TrailSync y Rodybook avisan de que hay una salida grabada. Se llama con ContentResolver.call:
 *   «yo»: quién es el dueño de este móvil para el grupo. Devuelve id y nombre, o nada si aún no lo ha dicho.
 *   «nueva»: el id de la salida en arg y, en extras, gpx (ParcelFileDescriptor del GPX, con gzip o sin él), nombre, quien, yo, montado.
 * Devuelve ok=true cuando la salida ya está guardada aquí: desde ese momento la analiza y la manda PlanRutero. Si no, la aplicación la manda por su cuenta.
 */
public class Entrada extends ContentProvider {
    private static final Map<String, String> APPS = Map.of("com.trailsync.nativo", "trailsync", "app.rodybook", "rodybook");

    @Override public Bundle call(String m, String arg, Bundle x) {
        Bundle r = new Bundle(); String app = APPS.get(String.valueOf(getCallingPackage())); Context c = getContext();
        try (ParcelFileDescriptor f = x == null ? null : gpx(x)) {
            if (app == null) { r.putString("error", "aplicación"); return r; }
            if (m.equals("yo")) { String[] y = Salidas.yo(c); r.putString("id", y[0]); r.putString("nombre", y[1]); r.putBoolean("ok", !y[1].isEmpty() && Grupo.datos(c).length == 2); }
            else if (m.equals("nueva") && f != null) { Salidas.guarda(c, arg, app, f, x); r.putBoolean("ok", true); }
            else r.putString("error", "petición");
        } catch (Exception e) { android.util.Log.w("PlanRutero", "entrada", e); r.putBoolean("ok", false); r.putString("error", String.valueOf(e.getMessage())); }
        return r;
    }
    @SuppressWarnings("deprecation") private static ParcelFileDescriptor gpx(Bundle x) { x.setClassLoader(ParcelFileDescriptor.class.getClassLoader()); return x.getParcelable("gpx"); }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
