package com.planrutero.app;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import java.net.*;
import java.util.*;
import org.json.*;

/**
 * Avisos del grupo: cada cuarto de hora, si hay red, pregunta al servidor si hay algo nuevo y lo enseña.
 * De 22:00 a 8:00 no pregunta; lo de la noche sale por la mañana. No usa servicios de Google ni manda nada más que quién pregunta.
 */
public class Avisos extends JobService {
    static final String IR = "com.planrutero.extra.IR", CANAL = "grupo";
    private static final int TAREA = 7;
    private volatile Thread hilo;

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("avisos", MODE_PRIVATE); }

    static void quien(Context c, String yo) {
        if (!yo.matches("[A-Za-z0-9_.-]{1,120}")) return;
        if (!yo.equals(p(c).getString("yo", ""))) p(c).edit().putString("yo", yo).putLong("n", -1).apply();
        c.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CANAL, "El grupo", NotificationManager.IMPORTANCE_DEFAULT));
        JobScheduler j = c.getSystemService(JobScheduler.class); if (j.getPendingJob(TAREA) != null || Grupo.datos(c).length != 2) return;
        j.schedule(new JobInfo.Builder(TAREA, new ComponentName(c, Avisos.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15 * 60000L).setPersisted(true).build());
    }
    static void preguntado(Context c) { p(c).edit().putBoolean("preguntado", true).apply(); }
    private static boolean puede(Context c) { return (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && c.getSystemService(NotificationManager.class).areNotificationsEnabled(); }
    static String estado(Context c) { return puede(c) ? "si" : Build.VERSION.SDK_INT >= 33 && !p(c).getBoolean("preguntado", false) ? "pide" : "no"; }

    @Override public boolean onStartJob(JobParameters q) {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); if (h >= 22 || h < 8 || !puede(this)) return false;
        hilo = new Thread(() -> { try { mira(); } catch (Exception e) { android.util.Log.w("PlanRutero", "avisos", e); } jobFinished(q, false); }); hilo.start(); return true;
    }
    @Override public boolean onStopJob(JobParameters q) { Thread t = hilo; if (t != null) t.interrupt(); return false; }

    private void mira() throws Exception {
        String[] g = Grupo.datos(this); String yo = p(this).getString("yo", ""); long n = p(this).getLong("n", -1); if (g.length != 2 || yo.isEmpty()) return;
        HttpURLConnection c = (HttpURLConnection) new URL(g[0] + "/api/grupo/avisos?yo=" + URLEncoder.encode(yo, "UTF-8") + (n < 0 ? "" : "&desde=" + n)).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(false); c.setRequestProperty("X-PlanRutero-Key", g[1]); JSONObject r;
        try { if (c.getResponseCode() != 200) return; r = new JSONObject(Puente.leer(c.getInputStream(), 1 << 20)); } finally { c.disconnect(); }
        JSONArray l = r.getJSONArray("l"); if (!MainActivity.delante) for (int i = 0; i < l.length(); i++) ensena(l.getJSONObject(i));
        p(this).edit().putLong("n", r.getLong("u")).apply();
    }

    private void ensena(JSONObject a) throws JSONException {
        int n = (int) a.getLong("n"); String tx = a.getString("tx");
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(IR, a.getString("ir"));
        getSystemService(NotificationManager.class).notify(n, new Notification.Builder(this, CANAL).setSmallIcon(R.drawable.aviso).setColor(0xFF0B4EA2).setContentTitle(a.getString("tit")).setContentText(tx).setStyle(new Notification.BigTextStyle().bigText(tx))
            .setWhen((long) (a.getDouble("t") * 1000)).setShowWhen(true).setAutoCancel(true).setGroup(CANAL).setContentIntent(PendingIntent.getActivity(this, n, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }
}
