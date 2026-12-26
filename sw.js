// Uygulamayı internetsiz açar ve yürüme bildirimlerini gösterir.
const CACHE = 'nefes-v1';
const FILES = ['./', 'manifest.webmanifest', 'icons/icon-180.png', 'icons/icon-192.png', 'icons/icon-512.png'];

self.addEventListener('install', event => {
    self.skipWaiting();
    event.waitUntil(caches.open(CACHE).then(cache => cache.addAll(FILES)));
});

self.addEventListener('activate', event => event.waitUntil(self.clients.claim()));

// Önce ağ denenir ki güncellemeler hemen gelsin; ağ yoksa veya yavaşsa kayıtlı kopya açılır.
self.addEventListener('fetch', event => {
    const { request } = event;
    if (request.method !== 'GET' || !request.url.startsWith(self.registration.scope)) return;
    event.respondWith((async () => {
        const cache = await caches.open(CACHE);
        const key = request.mode === 'navigate' ? './' : request;
        const cached = await cache.match(key, { ignoreSearch: true });
        try {
            const response = await fetch(request.url, cached ? { signal: AbortSignal.timeout(4000) } : {});
            if (response.ok) await cache.put(key, response.clone());
            return response;
        } catch (e) {
            return cached || Response.error();
        }
    })());
});

self.addEventListener('notificationclick', event => {
    event.notification.close();
    event.waitUntil(
        self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(pages =>
            pages.length ? pages[0].focus() : self.clients.openWindow('./#yurume'))
    );
});
