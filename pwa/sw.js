/**
 * Network-Only Service Worker (Offline caching deliberately disabled).
 * Deletes all previously cached entries on install/activate and always
 * forwards every request straight to the live network with zero cache fallback.
 */

function purgeAllCaches() {
  return caches.keys().then((keys) => Promise.all(keys.map((key) => caches.delete(key))));
}

self.addEventListener('install', (event) => {
  event.waitUntil(purgeAllCaches().then(() => self.skipWaiting()));
});

self.addEventListener('activate', (event) => {
  event.waitUntil(purgeAllCaches().then(() => self.clients.claim()));
});

self.addEventListener('fetch', (event) => {
  const { request } = event;
  if (request.method !== 'GET') return;

  const url = new URL(request.url);
  if (url.origin !== self.location.origin) {
    return;
  }

  // Strict Network-Only: never read from or write to CacheStorage.
  event.respondWith(
    fetch(new Request(request, { cache: 'no-store' }))
  );
});
