import { chromium } from '/home/joao/.npm/_npx/e41f203b7505f1fb/node_modules/playwright/index.mjs'
import { mkdirSync, writeFileSync } from 'node:fs'
const BASE='http://localhost:5176'
const SHOTS='/home/joao/fusionlf/wsProjeto/atlas-ecm/.spec/backend/acl-secure-by-default/harness/screenshots'
mkdirSync(SHOTS,{recursive:true})
const b=await chromium.launch(); const ctx=await b.newContext({viewport:{width:1280,height:800},locale:'pt-BR'})
const p=await ctx.newPage()
const con=[]; p.on('console',m=>con.push({ts:new Date().toISOString(),type:m.type(),text:m.text().slice(0,300)}))
const inv=[]
const cap=async(name,route,vp)=>{ await p.goto(`${BASE}${route}`,{waitUntil:'networkidle'}); await p.waitForTimeout(1100)
  const f=`vp-${vp}-${name}.png`; await p.screenshot({path:`${SHOTS}/${f}`})
  const txt=(await p.locator('body').innerText()).replace(/\s+/g,' ').slice(0,180)
  inv.push({file:`screenshots/${f}`,screen:name,route,viewport:vp,renderedTextSample:txt}); console.log('shot',f) }
await p.goto(`${BASE}/login`,{waitUntil:'networkidle'})
await p.fill('input[type="email"]','qa.admin@atlas-harness.local'); await p.fill('input[type="password"]','Harness@2026QA!')
await p.getByRole('button',{name:/Entrar/i}).first().click(); await p.waitForURL(/\/(dashboard|drive)/,{timeout:20000})
for (const vp of [{w:1280,h:800,tag:'1280x800'},{w:375,h:800,tag:'375x800'}]) {
  await p.setViewportSize({width:vp.w,height:vp.h}); await p.waitForTimeout(600)
  await cap('login-logged-in','/drive',vp.tag)
  await cap('dashboard','/dashboard',vp.tag)
  await cap('users','/users',vp.tag)
  await cap('groups','/groups',vp.tag)
  await cap('types','/types',vp.tag)
  await cap('companies','/companies',vp.tag)
  // ACL panel of the harness folder
  await p.goto(`${BASE}/drive`,{waitUntil:'networkidle'}); await p.waitForTimeout(1200)
  const root=p.locator('[data-testid="data-row"]').filter({hasText:'Raiz'})
  if (await root.count()) await p.getByRole('button',{name:'Abrir: Raiz',exact:true}).click()
  await p.waitForTimeout(1300)
  const row=p.locator('[data-testid="data-row"]').filter({hasText:'Contratos QA'}).first()
  const id=(await row.locator('[data-testid^="drive-menu-"]').first().getAttribute('data-testid')).replace('drive-menu-','')
  await row.locator('[data-testid^="drive-menu-"]').first().click(); await p.waitForTimeout(400)
  await p.locator(`[data-testid="drive-permissions-${id}"]`).first().click()
  await p.waitForSelector('[data-testid="acl-panel"]',{timeout:20000}); await p.waitForTimeout(1300)
  const f=`vp-${vp.tag}-acl-panel.png`; await p.screenshot({path:`${SHOTS}/${f}`})
  inv.push({file:`screenshots/${f}`,screen:'acl-panel',route:`/drive (pasta Contratos QA)`,viewport:vp.tag,renderedTextSample:(await p.locator('[data-testid="acl-body"]').innerText()).replace(/\s+/g,' ').slice(0,180)})
  console.log('shot',f)
  // grant modal
  await p.locator('[data-testid="acl-add"]').first().click().catch(()=>{})
  await p.waitForTimeout(900)
  const f2=`vp-${vp.tag}-acl-grant-modal.png`; await p.screenshot({path:`${SHOTS}/${f2}`})
  inv.push({file:`screenshots/${f2}`,screen:'acl-grant-modal',route:`/drive (pasta Contratos QA)`,viewport:vp.tag,renderedTextSample:(await p.locator('[data-testid="grant-modal"]').innerText().catch(()=>'' )).replace(/\s+/g,' ').slice(0,180)})
  console.log('shot',f2)
  await p.locator('[data-testid="grant-cancel"]').first().click().catch(()=>{})
  await p.locator('[data-testid="acl-close"]').first().click().catch(()=>{})
  await p.waitForTimeout(500)
}
writeFileSync('/home/joao/fusionlf/wsProjeto/atlas-ecm/.spec/backend/acl-secure-by-default/harness/screen-inventory.json',JSON.stringify(inv,null,2))
writeFileSync('/home/joao/fusionlf/wsProjeto/atlas-ecm/.spec/backend/acl-secure-by-default/harness/console/viewport-console-log.json',JSON.stringify(con,null,2))
console.log('\ninventory',inv.length,'screens; console entries',con.length)
await b.close()
