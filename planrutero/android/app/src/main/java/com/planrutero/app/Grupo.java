package com.planrutero.app;

import android.content.Context;
import android.content.pm.*;
import android.os.Build;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Cipher;
import javax.crypto.spec.*;

/**
 * Dirección y clave del servidor del grupo, puestas al compilar (build.gradle.kts) y cifradas con la huella de la firma.
 * Evita que se vean a simple vista en la APK; quien tenga la APK y sepa buscar puede sacarlas.
 */
final class Grupo {
    private static String[] v; // dirección, clave

    static synchronized String[] datos(Context c) {
        if (v == null) try { v = BuildConfig.GRUPO.isEmpty() ? new String[0] : abre(Base64.decode(BuildConfig.GRUPO, Base64.DEFAULT), firma(c)); }
        catch (Exception e) { android.util.Log.w("PlanRutero", "grupo", e); v = new String[0]; }
        return v;
    }
    static String[] abre(byte[] b, byte[] cert) throws Exception {
        MessageDigest h = MessageDigest.getInstance("SHA-256"); h.update("PlanRutero grupo".getBytes(StandardCharsets.UTF_8));
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.DECRYPT_MODE, new SecretKeySpec(h.digest(cert), "AES"), new GCMParameterSpec(128, b, 0, 12));
        String[] r = new String(x.doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8).split("\n"); if (r.length != 2) throw new IllegalStateException(); return r;
    }
    @SuppressWarnings("deprecation") private static byte[] firma(Context c) throws Exception {
        PackageManager p = c.getPackageManager();
        Signature[] s = Build.VERSION.SDK_INT >= 28 ? p.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES).signingInfo.getApkContentsSigners() : p.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
        return s[0].toByteArray();
    }
}
