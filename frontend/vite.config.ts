import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { defineConfig } from 'vite';

const publicShell = ['/relay.svg', '/manifest.webmanifest', '/icon-192.png', '/icon-512.png'];
const worker = ({ cacheName, shell }: { cacheName: string; shell: string[] }) => `
const cacheName = ${JSON.stringify(cacheName)};
const paths = new Set(${JSON.stringify(shell)});
self.addEventListener('install', event => {
  event.waitUntil(caches.open(cacheName).then(cache => cache.addAll([...paths])));
});
self.addEventListener('activate', event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(keys
    .filter(key => key.startsWith('relay-shell-') && key !== cacheName)
    .map(key => caches.delete(key)))).then(() => self.clients.claim()));
});
self.addEventListener('fetch', event => {
  const { request } = event;
  const url = new URL(request.url);
  if (request.method !== 'GET' || url.origin !== self.location.origin ||
      url.search || !paths.has(url.pathname)) return;
  const cached = () => caches.open(cacheName).then(cache => cache.match(url.pathname));
  if (request.mode === 'navigate' && url.pathname === '/') {
    event.respondWith(fetch(request).catch(async () => (await cached()) || Response.error()));
  } else {
    event.respondWith(cached().then(response => response || fetch(request)));
  }
});
`;

export default defineConfig({
  build: { target: 'safari17' },
  plugins: [{
    name: 'relay-offline-shell',
    generateBundle(_options, bundle) {
      const assets = Object.keys(bundle).filter(name => name.startsWith('assets/') && !name.endsWith('.map')).sort();
      const fingerprint = createHash('sha256').update(assets.join('\n'));
      for (const asset of publicShell) fingerprint.update(readFileSync(`public${asset}`));
      fingerprint.update(readFileSync('index.html')).update(worker.toString());
      const cacheName = `relay-shell-${fingerprint.digest('hex').slice(0, 20)}`;
      const shell = ['/', ...publicShell, ...assets.map(name => `/${name}`)];
      this.emitFile({ type: 'asset', fileName: 'sw.js', source: worker({ cacheName, shell }) });
    },
  }],
});
