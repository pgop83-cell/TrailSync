package com.planrutero.app;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/** Presta a otras aplicaciones los GPX e imágenes que genera PlanRutero, y al instalador las APK descargadas. Solo lectura y solo la carpeta de compartir. */
public class Archivos extends ContentProvider {
    static final String AUT = "com.planrutero.app.archivos", APK = "application/vnd.android.package-archive";
    static File dir(Context c) { File d = new File(c.getCacheDir(), "compartir"); d.mkdirs(); return d; }
    static Uri uri(String n) { return new Uri.Builder().scheme("content").authority(AUT).appendPath(n).build(); }
    /** Quita rutas y caracteres raros del nombre. */
    static String limpio(String n) { String s = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "").replaceAll("^\\.+", "").trim(); return s.isEmpty() ? "ruta.gpx" : s; }
    private File f(Uri u) throws FileNotFoundException { File x = new File(dir(getContext()), limpio(String.valueOf(u.getLastPathSegment()))); if (!x.isFile()) throw new FileNotFoundException(); return x; }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { String n = String.valueOf(u.getLastPathSegment()).toLowerCase(); return n.endsWith(".gpx") ? "application/gpx+xml" : n.endsWith(".jpg") ? "image/jpeg" : n.endsWith(".apk") ? APK : "application/octet-stream"; }
    @Override public ParcelFileDescriptor openFile(Uri u, String m) throws FileNotFoundException { if (!"r".equals(m)) throw new FileNotFoundException("solo lectura"); return ParcelFileDescriptor.open(f(u), ParcelFileDescriptor.MODE_READ_ONLY); }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        String[] c = p == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : p; MatrixCursor r = new MatrixCursor(c, 1);
        try { File x = f(u); Object[] v = new Object[c.length]; for (int i = 0; i < c.length; i++) v[i] = OpenableColumns.DISPLAY_NAME.equals(c[i]) ? x.getName() : OpenableColumns.SIZE.equals(c[i]) ? (Object) x.length() : null; r.addRow(v); } catch (FileNotFoundException e) { /* vacío */ }
        return r;
    }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
