package com.planrutero.app;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import java.io.*;

/**
 * Dónde están los caminos (.rd5). Con permiso, en MapasMoto/rd5, a la vista de otras aplicaciones y a salvo de
 * actualizaciones y desinstalaciones. Sin permiso, en la carpeta privada, que se borra al desinstalar.
 */
final class Mapas {
    static final String NOMBRE = "MapasMoto/rd5";
    private final Context c; private final File privada, comun; private volatile boolean usaComun;

    Mapas(Context c) { this.c = c; privada = new File(c.getFilesDir(), "zonas"); privada.mkdirs(); comun = new File(Environment.getExternalStorageDirectory(), NOMBRE); if (permiso()) try { pasa(false); } catch (IOException e) { /* lo reintenta prepara() */ } }

    boolean permiso() { return Build.VERSION.SDK_INT >= 30 ? Environment.isExternalStorageManager() : c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED; }
    boolean esComun() { return usaComun; }
    File dir() { return usaComun ? comun : privada; }

    /** Se llama desde el hilo de descargas: lleva a la carpeta común lo que hubiera en la privada. Devuelve si ha cambiado algo. */
    boolean prepara() throws IOException { if (!permiso()) return false; boolean antes = usaComun; return pasa(true) | !antes; }

    private boolean pasa(boolean mover) throws IOException {
        File[] l = zonas(privada); if (l.length > 0 && !mover) return false; // copiar tarda: no en el arranque
        if (!comun.isDirectory() && !comun.mkdirs()) throw new IOException("no se pudo crear " + NOMBRE);
        for (File f : l) copia(f, comun);
        usaComun = true; File[] v = privada.listFiles(); if (v != null) for (File f : v) f.delete(); return l.length > 0;
    }
    static void copia(File f, File d) throws IOException {
        File fin = new File(d, f.getName()), t = new File(d, f.getName() + ".planrutero.parte"); if (fin.length() > 0) return;
        if (d.getUsableSpace() < f.length() + (64L << 20)) throw new IOException("no queda espacio");
        try (InputStream i = new FileInputStream(f); FileOutputStream o = new FileOutputStream(t)) { Puente.copia(i, o); o.getFD().sync(); }
        if (t.length() != f.length() || !t.renameTo(fin)) { t.delete(); throw new IOException("no se pudo guardar"); }
    }
    static File[] zonas(File d) { File[] f = d.listFiles((x, n) -> n.matches("[EW]\\d{1,3}_[NS]\\d{1,2}\\.rd5")); return f == null ? new File[0] : f; }

    static Intent ajustes(Context c) { return new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + c.getPackageName())); }
}
