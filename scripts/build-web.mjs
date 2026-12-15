// Copia la PWA (index.html + recursos) a www/ para empaquetarla en el APK con Capacitor.
// En la copia se inserta native/trailsync-native.js justo antes del primer <script> de la app,
// que adapta a Android lo que el WebView no trae (descargas, compartir, pantalla encendida, GPX "Abrir con").
import { cpSync, mkdirSync, readFileSync, rmSync, writeFileSync, existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const out = join(root, 'www');
const files = [
  'index.html', 'manifest.json', 'sw.js', 'icon-192.png', 'icon-512.png', 'icono_motorista.glb',
  'badge_road_fast.png', 'badge_road_fun.png', 'badge_road_curvy.png',
  'badge_trail_easy.png', 'badge_trail_medium.png', 'badge_trail_hard.png', 'badge_fuel_stop.png'
];

rmSync(out, { recursive: true, force: true });
mkdirSync(out, { recursive: true });
for (const f of files) {
  if (!existsSync(join(root, f))) throw new Error(`Falta ${f}`);
  cpSync(join(root, f), join(out, f));
}
cpSync(join(root, 'native', 'trailsync-native.js'), join(out, 'trailsync-native.js'));

const htmlPath = join(out, 'index.html');
let html = readFileSync(htmlPath, 'utf8');
const tag = '<script src="trailsync-native.js"></script>\n';
const at = html.indexOf('<script');
if (at < 0) throw new Error('index.html sin <script>');
html = html.slice(0, at) + tag + html.slice(at);
writeFileSync(htmlPath, html);
console.log(`www/ listo (${files.length + 1} ficheros)`);
