// TrailSync Service Worker v23.1.3
const APP_CACHE = 'trailsync-app-shell-v23-1-3';
const OFM_CACHE = 'trailsync-ofm-v1';
const OFM_FONT_CACHE = 'trailsync-ofm-fonts-v1'; // aparte: el recorte de teselas no debe borrar las tipografías
const OFM_TRIM_BATCH = 100;
let ofmTileCount = null; // se cuenta una vez por vida del service worker, no en cada tesela
const OFM_MAX_TILES = 3000; // límite de la licencia de OpenFreeMap para uso offline de teselas
const APP_ASSETS = [
  './',
  './index.html',
  './manifest.json',
  './icon-192.png',
  './icon-512.png',
  './icono_motorista.glb',
  './badge_road_fast.png',
  './badge_road_fun.png',
  './badge_road_curvy.png',
  './badge_trail_easy.png',
  './badge_trail_medium.png',
  './badge_trail_hard.png',
  './badge_fuel_stop.png'
];

// Mantiene la caché de teselas por debajo de OFM_MAX_TILES borrando las más antiguas por lotes
async function trimOfmTiles(cache) {
  if (ofmTileCount === null) ofmTileCount = (await cache.keys()).length;
  else ofmTileCount++;
  if (ofmTileCount <= OFM_MAX_TILES) return;
  const keys = await cache.keys();
  const excess = keys.length - OFM_MAX_TILES + OFM_TRIM_BATCH;
  if (excess > 0) await Promise.all(keys.slice(0, excess).map(k => cache.delete(k)));
  ofmTileCount = keys.length - Math.max(0, excess);
}

self.addEventListener('install', event => {
  event.waitUntil(caches.open(APP_CACHE).then(cache => cache.addAll(APP_ASSETS)));
  self.skipWaiting();
});

self.addEventListener('message', event => {
  if (event.data && event.data.type === 'SKIP_WAITING') {
    self.skipWaiting();
  }
});

self.addEventListener('activate', event => {
  event.waitUntil(
    caches.keys().then(keys =>
      Promise.all(keys.filter(k => k !== APP_CACHE && k !== OFM_CACHE && k !== OFM_FONT_CACHE && k !== 'trailsync-shared-gpx-v1').map(k => caches.delete(k)))
    )
  );
  self.clients.claim();
});

self.addEventListener('fetch', event => {
  const reqUrl = new URL(event.request.url);
  if (event.request.method === 'POST' && reqUrl.searchParams.has('share_gpx')) {
    // v18: solo se aceptan POST del propio origen (la Web Share Target los genera localmente)
    if (reqUrl.origin !== self.location.origin) return;
    event.respondWith((async () => {
      try {
        const formData = await event.request.formData();
        const sharedFile = formData.get('gpx_file');
        if (sharedFile && typeof sharedFile.text === 'function' && sharedFile.size <= 15 * 1024 * 1024) {
          const gpxText = await sharedFile.text();
          const gpxName = String(sharedFile.name || 'ruta-compartida.gpx').slice(0, 120);
          const cache = await caches.open('trailsync-shared-gpx-v1');
          await cache.put('/_shared_gpx_payload', new Response(JSON.stringify({ name: gpxName, text: gpxText, ts: Date.now() }), {
            headers: { 'Content-Type': 'application/json' }
          }));
        }
      } catch (e) {}
      return Response.redirect('./?load_shared_gpx=1', 303);
    })());
    return;
  }

  const url = event.request.url;

  if (url.includes('manifest.json')) {
    event.respondWith(
      fetch(event.request, { cache: 'no-store' }).catch(() => caches.match('./manifest.json'))
    );
    return;
  }

  // OpenFreeMap: tipografías y teselas ya vistas (cache-first, máx. OFM_MAX_TILES); TileJSON/estilo red primero
  if (url.startsWith('https://tiles.openfreemap.org/')) {
    event.respondWith((async () => {
      const isFont = url.includes('/fonts/');
      const isTile = /\/planet\/[^/]+\/\d+\/\d+\/\d+/.test(url) || /\.(pbf|mvt)(\?|$)/.test(url);
      const cache = await caches.open(isFont ? OFM_FONT_CACHE : OFM_CACHE);
      if (isFont || isTile) {
        const hit = await cache.match(event.request);
        if (hit) return hit;
      }
      try {
        const resp = await fetch(event.request);
        if (resp && resp.ok) {
          await cache.put(event.request, resp.clone());
          if (isTile) event.waitUntil(trimOfmTiles(cache));
        }
        return resp;
      } catch (e) {
        const hit = await cache.match(event.request);
        if (hit) return hit;
        throw e;
      }
    })());
    return;
  }

  // No interceptar ni guardar teselas de mapas en caché del navegador
  if (
    url.includes('tile.openstreetmap.org') ||
    url.includes('tile-cyclosm.openstreetmap.fr') ||
    url.includes('opentopomap.org') ||
    url.includes('arcgisonline.com') ||
    url.includes('ign.es') ||
    url.includes('basemaps.cartocdn.com') ||
    url.includes('google.com/vt') ||
    url.includes('elevation-tiles-prod') ||
    url.includes('overpass-api.de')
  ) {
    return;
  }

  event.respondWith(
    caches.match(event.request).then(cached => {
      return cached || fetch(event.request).then(resp => {
        if (resp && resp.ok && /^https:\/\/(cdn\.jsdelivr\.net|unpkg\.com)\//.test(url) && (url.includes('leaflet') || url.includes('mqtt') || url.includes('maplibre') || url.includes('pmtiles') || url.includes('qrcode') || url.includes('jsqr'))) {
          const clone = resp.clone();
          caches.open(APP_CACHE).then(c => c.put(event.request, clone));
        }
        return resp;
      }).catch(() => cached);
    })
  );
});
