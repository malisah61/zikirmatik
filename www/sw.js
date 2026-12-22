// Bu uygulama mağazadan (Google Play / App Store) güncelleniyor, çevrimdışı önbelleğe gerek yok.
// Eski sürümlerin önbelleği yeni sürümün görünmesini engelliyordu: bu dosya eski önbelleği
// temizler, kendini kaldırır ve sayfayı yeni sürümle yeniden açar.
self.addEventListener('install', () => self.skipWaiting());

self.addEventListener('activate', event => {
  event.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys.map(key => caches.delete(key)));
    await self.registration.unregister();
    const clients = await self.clients.matchAll({ type: 'window' });
    clients.forEach(client => client.navigate(client.url));
  })());
});
