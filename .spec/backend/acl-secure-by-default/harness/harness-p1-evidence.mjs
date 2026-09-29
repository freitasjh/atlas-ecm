import { chromium } from '/home/joao/.npm/_npx/e41f203b7505f1fb/node_modules/playwright/index.mjs'
const BASE='http://localhost:5176'
const SHOTS='/home/joao/fusionlf/wsProjeto/atlas-ecm/.spec/backend/acl-secure-by-default/harness/screenshots'
const b=await chromium.launch(); const p=await (await b.newContext({viewport:{width:1280,height:800},locale:'pt-BR'})).newPage()
const con=[]; p.on('console',m=>con.push({type:m.type(),text:m.text().slice(0,200)}))
const res=[]; p.on('response',r=>{ if(r.url().includes('/api/')) res.push({s:r.status(),m:r.request().method(),u:r.url().replace('http://localhost:5176','')}) })
await p.goto(`${BASE}/login`,{waitUntil:'networkidle'})
await p.fill('input[type="email"]','admin@atlas-demo.local'); await p.fill('input[type="password"]','Atlas@123')
await p.getByRole('button',{name:/Entrar/i}).first().click(); await p.waitForURL(/\/(dashboard|drive|select-company)/,{timeout:20000})
await p.goto(`${BASE}/drive`,{waitUntil:'networkidle'}); await p.waitForTimeout(2500)
await p.screenshot({path:`${SHOTS}/p1-atlas-demo-drive-503-1280x800.png`})
const body=(await p.locator('body').innerText()).replace(/\s+/g,' ').slice(0,400)
await p.setViewportSize({width:375,height:800}); await p.waitForTimeout(800)
await p.screenshot({path:`${SHOTS}/p1-atlas-demo-drive-503-375x800.png`})
console.log('URL:',p.url())
console.log('FOLDER REQUESTS:',JSON.stringify(res.filter(r=>r.u.includes('/folders')),null,1))
console.log('CONSOLE:',JSON.stringify(con))
console.log('VISIBLE:',body)
await b.close()
