// TDMH Calls: shows call notifications while the page is closed or the phone is locked. Caches nothing.
self.addEventListener('install',()=>self.skipWaiting())
self.addEventListener('activate',e=>e.waitUntil(self.clients.claim()))
self.addEventListener('push',e=>{
  let d={};try{d=e.data.json()}catch{}
  e.waitUntil((async()=>{
    const pages=await self.clients.matchAll({type:'window',includeUncontrolled:true})
    const open=pages.some(c=>c.visibilityState==='visible'&&new URL(c.url).pathname.startsWith('/calls'))
    const ring=d.kind==='ring'
    await self.registration.showNotification(d.title||'TDMH Calls',{
      body:d.body||'Open TDMH Calls.',tag:'tdmh-call',icon:'calls-icon-192.png',badge:'calls-icon-192.png',
      renotify:true,requireInteraction:ring,silent:open||d.kind==='taken',
      ...(ring&&!open?{vibrate:[900,300,900,300,900,300,900,300,900]}:{})
    })
  })())
})
self.addEventListener('notificationclick',e=>{
  e.notification.close()
  e.waitUntil((async()=>{
    const pages=await self.clients.matchAll({type:'window',includeUncontrolled:true})
    const p=pages.find(c=>new URL(c.url).pathname.startsWith('/calls'))
    if(p)return p.focus()
    return self.clients.openWindow('calls')
  })())
})
