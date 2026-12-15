# TrailSync para Android (APK)

La app Android es la misma PWA (`index.html` y recursos) empaquetada con [Capacitor](https://capacitorjs.com).
No hay una segunda copia del código: cada compilación copia la web a `www/` y de ahí al proyecto `android/`.

## Descargar e instalar

1. En el móvil, abre la release **apk-latest** del repositorio (pestaña *Releases*) y descarga `TrailSync.apk`.
2. Ábrelo y acepta «Instalar apps de origen desconocido» para el navegador o el gestor de archivos.
3. Las siguientes versiones se instalan encima sin perder datos (todas se firman con la misma clave).

El APK se compila solo con GitHub Actions (`.github/workflows/android-apk.yml`) en cada cambio de `main`
y se puede lanzar a mano desde *Actions → APK Android → Run workflow*.

## Qué cambia respecto a la PWA

`native/trailsync-native.js` se inyecta en el `index.html` del APK y solo actúa dentro de la app:

- **Guardar archivos** (GPX, registros, fotos, paquetes): se guardan en `Documentos/TrailSync` y aparece
  un aviso con el botón «Compartir».
- **Compartir**: usa el menú de compartir de Android, también con archivos.
- **Pantalla siempre encendida**: con el bloqueo nativo de Android.
- **GPX desde otras apps**: TrailSync aparece en «Abrir con» y en «Compartir» para ficheros `.gpx`.
- **Enlaces de grupo y de seguimiento familiar**: apuntan a la web pública (`TRAILSYNC_PUBLIC_URL`
  en `native/trailsync-native.js`), porque dentro del APK la página se sirve desde `https://localhost`.

Permisos que pide Android: ubicación (GPS), micrófono (intercomunicador), cámara (leer QR).

## Compilar en local

Requisitos: Node 24, JDK 21 y el SDK de Android (Android Studio).

```bash
npm ci
npm run apk:release      # -> android/app/build/outputs/apk/release/app-release.apk
# o abrir en Android Studio:
npm run sync && npx cap open android
```

## Versión

`package.json` manda: `versionName` = `23.1.3` y `versionCode` = `230103`. Al subir versión de la PWA,
cambia también `package.json` para que Android acepte el APK como actualización.

## Clave de firma

Si en el repositorio existen los secretos `TRAILSYNC_KEYSTORE_BASE64`, `TRAILSYNC_KEYSTORE_PASSWORD`,
`TRAILSYNC_KEY_ALIAS` y `TRAILSYNC_KEY_PASSWORD`, se firma con ellos. Si no, con
`android/trailsync-sideload.keystore` (contraseña `trailsync`). Esa clave es pública porque está en el
repositorio: vale para instalar la app a mano, no para publicarla en Google Play. Cambiar de clave obliga
a desinstalar la app una vez.
