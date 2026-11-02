const CACHE="kiosko-admin-shell-v1";const FILES=["./","./index.html","./styles.css","./manifest.webmanifest","./src/admin.js","./i18n/fr.json","./i18n/en.json","./config.example.js","./icons/admin-192.png","./icons/admin-512.png"];
self.addEventListener("install",e=>e.waitUntil(caches.open(CACHE).then(c=>c.addAll(FILES))));
self.addEventListener("activate",e=>e.waitUntil(caches.keys().then(keys=>Promise.all(keys.filter(k=>k!==CACHE).map(k=>caches.delete(k))))));
self.addEventListener("fetch",e=>{const u=new URL(e.request.url);if(u.origin===location.origin&&e.request.method==="GET")e.respondWith(caches.match(e.request).then(c=>c||fetch(e.request)));});
