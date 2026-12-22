const CACHE_NAME = 'zikirmatik-v1.2.1';
const ASSETS = [
  './',
  './index.html',
  './manifest.json',
  './icon.png',
  './icon-192.png',
  './icon-512.png'
];

// 1. Kurulum: Uygulama dosyalarını cihazın önbelleğine kaydet
self.addEventListener('install', event => {
  event.waitUntil(
    caches.open(CACHE_NAME).then(cache => {
      console.log('Önbellek açıldı ve dosyalar kaydediliyor...');
      return cache.addAll(ASSETS);
    })
  );
  // Yeni sürüm geldiğinde kullanıcıyı bekletmeden hemen aktif et
  self.skipWaiting();
});

// 2. Kullanım (İnternetsiz Mod): İnternet yoksa veya yavaşsa hafızadaki dosyaları göster
self.addEventListener('fetch', event => {
  event.respondWith(
    caches.match(event.request).then(response => {
      // Hafızada (cache) varsa onu kullan, yoksa internetten (network) çek
      return response || fetch(event.request);
    }).catch(() => {
      // Tamamen internetsiz durumda uygulama sayfalarında gezinmeyi sağla
      if (event.request.mode === 'navigate') {
        return caches.match('./index.html');
      }
    })
  );
});

// 3. Güncelleme: Kodda değişiklik yaptığımızda eski gereksiz dosyaları temizle
self.addEventListener('activate', event => {
  event.waitUntil(
    caches.keys().then(keys => {
      return Promise.all(
        keys.filter(key => key !== CACHE_NAME).map(key => caches.delete(key))
      );
    })
  );
  self.clients.claim();
});
