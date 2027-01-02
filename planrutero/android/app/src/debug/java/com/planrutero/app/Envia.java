package com.planrutero.app;

import android.app.Activity;
import android.net.Uri;
import android.os.*;
import java.io.*;

/** Solo para las pruebas: entrega files/salida.gpx a PlanRutero como lo hacen TrailSync y Rodybook, y deja la respuesta en files/respuesta.txt. */
public class Envia extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); String r;
        try (ParcelFileDescriptor f = ParcelFileDescriptor.open(new File(getFilesDir(), "salida.gpx"), ParcelFileDescriptor.MODE_READ_ONLY)) {
            Uri u = Uri.parse("content://com.planrutero.app.salidas"); Bundle y = getContentResolver().call(u, "yo", null, new Bundle()), x = new Bundle();
            x.putParcelable("gpx", f); x.putString("nombre", "Vuelta de prueba"); x.putString("quien", y.getString("nombre")); x.putString("yo", y.getString("id")); x.putBoolean("montado", false);
            Bundle z = getContentResolver().call(u, "nueva", getIntent().getStringExtra("id"), x); r = y.getString("nombre") + "|" + z.getBoolean("ok") + "|" + z.getString("error");
        } catch (Exception e) { r = e.toString(); }
        try (FileWriter w = new FileWriter(new File(getFilesDir(), "respuesta.txt"))) { w.write(r); } catch (IOException e) { android.util.Log.w("PlanRutero", "prueba", e); }
        finish();
    }
}
