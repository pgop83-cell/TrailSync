// TrailSync - adaptaciones para la app Android (Capacitor).
// Solo actúa dentro del APK; en el navegador (PWA) no hace nada.
// Cubre lo que el WebView de Android no trae de serie:
//  - Descargas de ficheros generados (GPX, logs, fotos, paquetes): se guardan en Documentos/TrailSync
//    y se ofrece el menú de compartir de Android.
//  - navigator.share con ficheros (el WebView no lo implementa).
//  - Pantalla siempre encendida (navigator.wakeLock sobre el plugin nativo KeepAwake).
//  - GPX abiertos o compartidos desde otras apps ("Abrir con" / "Compartir" -> TrailSync).
//  - Enlaces de grupo/familia: apuntan a la web pública, no a https://localhost.
(function () {
  'use strict';
  var Cap = window.Capacitor;
  if (!Cap || typeof Cap.isNativePlatform !== 'function' || !Cap.isNativePlatform()) return;

  var P = Cap.Plugins || {};
  var Filesystem = P.Filesystem;
  var Share = P.Share;
  var KeepAwake = P.KeepAwake;
  var GpxIntent = P.GpxIntent;

  // Dirección pública de la versión web. Los enlaces de invitación al grupo y de seguimiento familiar
  // se generan con ella para que funcionen en el móvil de quien los recibe.
  window.TRAILSYNC_NATIVE = true;
  window.TRAILSYNC_PUBLIC_URL = window.TRAILSYNC_PUBLIC_URL || 'https://pgop83-cell.github.io/TrailSync/';

  var CHUNK = 3 * 1024 * 1024; // múltiplo de 3 para que cada trozo en base64 sea independiente

  function blobToBase64(blob) {
    return new Promise(function (resolve, reject) {
      var r = new FileReader();
      r.onload = function () {
        var s = String(r.result || '');
        resolve(s.slice(s.indexOf(',') + 1));
      };
      r.onerror = function () { reject(r.error); };
      r.readAsDataURL(blob);
    });
  }

  function safeName(name) {
    return String(name || 'archivo').replace(/[\\/:*?"<>|]+/g, '_').slice(0, 120) || 'archivo';
  }

  async function writeBlob(blob, name, directory) {
    var path = 'TrailSync/' + safeName(name);
    var first = true;
    for (var off = 0; off < Math.max(blob.size, 1); off += CHUNK) {
      var data = await blobToBase64(blob.slice(off, off + CHUNK));
      if (first) {
        await Filesystem.writeFile({ path: path, data: data, directory: directory, recursive: true });
        first = false;
      } else {
        await Filesystem.appendFile({ path: path, data: data, directory: directory });
      }
    }
    var res = await Filesystem.getUri({ path: path, directory: directory });
    return res.uri;
  }

  // Guarda en Documentos/TrailSync si se puede; si no, en la caché de la app (solo para compartir).
  async function saveBlob(blob, name) {
    try {
      return { uri: await writeBlob(blob, name, 'DOCUMENTS'), visible: true };
    } catch (e) {
      return { uri: await writeBlob(blob, name, 'CACHE'), visible: false };
    }
  }

  function banner(text, actionLabel, action) {
    var old = document.getElementById('ts-native-banner');
    if (old) old.remove();
    var el = document.createElement('div');
    el.id = 'ts-native-banner';
    el.style.cssText = 'position:fixed;left:12px;right:12px;bottom:calc(16px + env(safe-area-inset-bottom));z-index:2147483647;' +
      'background:#1f2937;color:#f9fafb;border-radius:10px;padding:10px 12px;font:14px system-ui,sans-serif;' +
      'display:flex;gap:10px;align-items:center;box-shadow:0 6px 20px rgba(0,0,0,.35)';
    var span = document.createElement('span');
    span.style.flex = '1';
    span.textContent = text;
    el.appendChild(span);
    if (actionLabel) {
      var b = document.createElement('button');
      b.type = 'button';
      b.textContent = actionLabel;
      b.style.cssText = 'background:#eab308;color:#111827;border:0;border-radius:8px;padding:6px 10px;font-weight:700';
      b.onclick = function () { el.remove(); action(); };
      el.appendChild(b);
    }
    (document.body || document.documentElement).appendChild(el);
    setTimeout(function () { el.remove(); }, 8000);
  }

  async function shareUris(uris, title, text) {
    if (!Share) return;
    try {
      await Share.share({ title: title || 'TrailSync', text: text || undefined, files: uris, dialogTitle: title || 'Compartir' });
    } catch (e) { /* el usuario cerró el menú */ }
  }

  async function handleDownload(href, name) {
    try {
      var blob = await (await fetch(href)).blob();
      var saved = await saveBlob(blob, name);
      banner(saved.visible ? ('Guardado en Documentos/TrailSync: ' + name) : ('Archivo listo: ' + name), 'Compartir', function () {
        shareUris([saved.uri], name);
      });
      if (!saved.visible) shareUris([saved.uri], name);
    } catch (e) {
      banner('No se pudo guardar ' + name + ': ' + (e && e.message ? e.message : e));
    }
  }

  // 1) Descargas <a download href="blob:|data:">
  if (Filesystem) {
    var origClick = HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click = function () {
      var href = this.getAttribute('href') || '';
      if (this.hasAttribute('download') && /^(blob|data):/i.test(href)) {
        handleDownload(this.href, this.getAttribute('download') || 'archivo');
        return;
      }
      return origClick.apply(this, arguments);
    };
    document.addEventListener('click', function (ev) {
      var a = ev.target && ev.target.closest ? ev.target.closest('a[download]') : null;
      if (!a || !/^(blob|data):/i.test(a.getAttribute('href') || '')) return;
      ev.preventDefault();
      handleDownload(a.href, a.getAttribute('download') || 'archivo');
    }, true);
  }

  // 2) navigator.share / canShare con ficheros
  if (Share) {
    navigator.canShare = function (data) {
      return !!data && (!!data.url || !!data.text || !!data.title || (Array.isArray(data.files) && data.files.length > 0));
    };
    navigator.share = async function (data) {
      data = data || {};
      var uris = [];
      if (Filesystem && Array.isArray(data.files)) {
        for (var i = 0; i < data.files.length; i++) {
          var f = data.files[i];
          uris.push((await writeBlob(f, f.name || ('archivo_' + (i + 1)), 'CACHE')));
        }
      }
      var opts = { title: data.title, text: data.text, url: data.url, dialogTitle: data.title || 'Compartir' };
      if (uris.length) opts.files = uris;
      await Share.share(opts);
    };
  }

  // 3) Pantalla siempre encendida
  if (KeepAwake) {
    var active = null;
    var wl = {
      request: async function () {
        await KeepAwake.keepAwake();
        var listeners = [];
        var s = {
          type: 'screen',
          released: false,
          onrelease: null,
          addEventListener: function (t, fn) { if (t === 'release') listeners.push(fn); },
          removeEventListener: function (t, fn) { listeners = listeners.filter(function (x) { return x !== fn; }); },
          release: async function () {
            if (s.released) return;
            s.released = true;
            if (active === s) { active = null; try { await KeepAwake.allowSleep(); } catch (e) {} }
            var ev = { type: 'release', target: s };
            if (typeof s.onrelease === 'function') s.onrelease(ev);
            listeners.forEach(function (fn) { try { fn(ev); } catch (e) {} });
          }
        };
        active = s;
        return s;
      }
    };
    try {
      Object.defineProperty(navigator, 'wakeLock', { value: wl, configurable: true });
    } catch (e) {
      try { navigator.wakeLock = wl; } catch (e2) {}
    }
  }

  // 4) GPX recibidos desde otras apps. index.html los recoge con el evento 'trailsync-native-gpx'
  //    o, si llegan antes de que la app esté lista, desde window.__trailsyncPendingGpx.
  function deliverGpx(payload) {
    if (!payload || !payload.text) return;
    if (window.__trailsyncGpxReady) {
      window.dispatchEvent(new CustomEvent('trailsync-native-gpx', { detail: payload }));
    } else {
      window.__trailsyncPendingGpx = payload;
    }
  }
  if (GpxIntent) {
    GpxIntent.addListener('gpx', deliverGpx);
    GpxIntent.getPending().then(deliverGpx).catch(function () {});
  }
})();
