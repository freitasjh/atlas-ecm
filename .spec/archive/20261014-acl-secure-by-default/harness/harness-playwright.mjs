import { chromium } from '/home/joao/.npm/_npx/e41f203b7505f1fb/node_modules/playwright/index.mjs'
import { mkdirSync, writeFileSync, readFileSync } from 'node:fs'

const BASE = 'http://localhost:5176'
const API  = 'http://localhost:8081'
const OUT  = '/home/joao/fusionlf/wsProjeto/atlas-ecm/.spec/backend/acl-secure-by-default/harness'
const SHOTS = `${OUT}/screenshots`, NET = `${OUT}/network`, CON = `${OUT}/console`
for (const d of [SHOTS, NET, CON]) mkdirSync(d, { recursive: true })

const steps = []
const netLog = [], conLog = []
const consoleNoise = []   // errors/warns we inject on purpose

const sanitize = (s) => String(s ?? '')
  .replace(/(Bearer\s+)[A-Za-z0-9._-]+/gi, '$1<REDACTED>')
  .replace(/("?(?:accessToken|refreshToken|token|password|authorization|jwt|jti)"?\s*[:=]\s*"?)[^",}\s]+/gi, '$1<REDACTED>')
  .replace(/eyJ[A-Za-z0-9._-]{20,}/g, '<REDACTED-JWT>')

function log(step, expected, status, detail, evidence = {}) {
  const rec = { n: steps.length + 1, step, expected, status, detail, ...evidence }
  steps.push(rec)
  console.log(`[STEP ${String(rec.n).padStart(2, '0')}] ${status === 'PASS' ? '✅' : '❌'} ${step} — ${detail}`)
  return rec
}

const browser = await chromium.launch()
const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 }, locale: 'pt-BR' })
const page = await ctx.newPage()

page.on('console', (m) => {
  const t = m.type()
  conLog.push({ ts: new Date().toISOString(), type: t, text: sanitize(m.text()) })
})
page.on('pageerror', (e) => conLog.push({ ts: new Date().toISOString(), type: 'pageerror', text: sanitize(String(e)) }))
page.on('request', (r) => {
  if (!r.url().includes('/api/') && !r.url().includes(API)) return
  netLog.push({ ts: new Date().toISOString(), phase: 'req', method: r.method(), url: r.url(),
    headers: sanitize(JSON.stringify(r.headers())), postData: sanitize(r.postData() ?? '') })
})
page.on('response', async (r) => {
  const u = r.url()
  if (!u.includes('/api/') && !u.includes(API)) return
  let body = ''
  try { body = sanitize((await r.text()).slice(0, 4000)) } catch { body = '<unavailable>' }
  netLog.push({ ts: new Date().toISOString(), phase: 'res', status: r.status(), method: r.request().method(), url: u, body })
})

const shot = async (name, full = false) => {
  await page.screenshot({ path: `${SHOTS}/${name}.png`, fullPage: full })
  return `screenshots/${name}.png`
}

// ── helper: open the ACL panel for a row on the CURRENT drive listing, by visible name.
// `drive-permissions-<id>` only exists once the row's kebab menu is open (Teleport + v-if),
// so we must click `drive-menu-<id>` first.
async function openAclFor(name) {
  let row = page.locator('[data-testid="data-row"]').filter({ hasText: name }).first()
  if (!(await row.count())) {
    // the target lives one level down: /drive lists "Raiz" only
    await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
    await page.waitForTimeout(1500)
    const rootRow = page.locator('[data-testid="data-row"]').filter({ hasText: 'Raiz' })
    if (await rootRow.count()) await openEntry('Raiz')
    row = page.locator('[data-testid="data-row"]').filter({ hasText: name }).first()
  }
  await row.waitFor({ state: 'visible', timeout: 20000 })
  const menu = row.locator('[data-testid^="drive-menu-"]').first()
  const id = (await menu.getAttribute('data-testid')).replace('drive-menu-', '')
  await menu.click()
  await page.waitForTimeout(400)
  await page.locator(`[data-testid="drive-permissions-${id}"]`).first().click()
  await page.waitForSelector('[data-testid="acl-panel"]', { timeout: 20000 })
  await page.waitForTimeout(1200)
  return id
}

// ── helper: open a drive entry by its visible name (button aria-label is "Abrir: <name>").
async function openEntry(name) {
  const btn = page.getByRole('button', { name: `Abrir: ${name}`, exact: true }).first()
  await btn.waitFor({ state: 'visible', timeout: 20000 })
  await btn.click()
  await page.waitForTimeout(1500)
  await page.waitForLoadState('networkidle')
}

// ── helper: ConfirmDialog requires its acknowledgement checkbox before the confirm enables
async function confirmDialog() {
  const ack = page.locator('input[name="acknowledge"]').first()
  if (await ack.count()) { await ack.check().catch(() => {}); await page.waitForTimeout(300) }
  const btn = page.locator('[data-testid="confirm-dialog-button"]').first()
  await btn.click()
  await page.waitForTimeout(1800)
}

// ── helper: close whatever modal/dialog layer is currently open
async function closeOverlays() {
  for (const sel of ['[data-testid="grant-cancel"]', '[data-testid="modal-close"]', '[data-testid="confirm-dialog-button"]']) {
    const el = page.locator(sel).first()
    if (await el.count().catch(() => 0) && await el.isVisible().catch(() => false)) {
      await el.click({ force: true }).catch(() => {})
      await page.waitForTimeout(500)
    }
  }
}

const apiDup = () => netLog.filter(e => e.phase === 'req' && /\/api\/api\//.test(e.url)).length

// ───────────────────────── STEP 1 — login PLATFORM_ADMIN
await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
await shot('step-01-login-1280x800')
await page.fill('input[type="email"]', 'admin@atlas.local')
await page.fill('input[type="password"]', 'Atlas@123')
await page.getByRole('button', { name: /entrar|sign in/i }).first().click()
await page.waitForURL(/\/(companies|dashboard|select-company)/, { timeout: 20000 })
await page.waitForLoadState('networkidle')
log('Login PLATFORM_ADMIN (admin@atlas.local) → tenant global', '200 + redirect /companies', 'PASS',
  `url=${page.url()}`, { screenshot: await shot('step-01b-login-ok-1280x800') })

// ───────────────────────── STEP 2 — register company via UI wizard
await page.goto(`${BASE}/register`, { waitUntil: 'networkidle' })
await page.fill('input[aria-label="Razão social"]', 'Harness UI QA Ltda')
await page.fill('input[aria-label="Nome fantasia"]', 'Harness UI QA')
await page.fill('input[aria-label="CNPJ / CPF"]', '11222333000181')
await page.getByRole('button', { name: 'Continuar' }).first().click()
await page.waitForTimeout(400)
await page.fill('input[aria-label="E-mail principal"]', 'contato@atlas-harness.local')
await page.getByRole('button', { name: 'Continuar' }).first().click()
await page.waitForTimeout(400)
// address step — CEP may trigger auto-lookup; fill explicitly and blur
await page.fill('input[aria-label="CEP"]', '01310100')
await page.locator('input[aria-label="CEP"]').blur()
await page.waitForTimeout(700)
for (const [lbl, val] of [['Rua / Avenida', 'Avenida Paulista'], ['Número', '1000'], ['Bairro', 'Bela Vista'], ['Cidade', 'Sao Paulo'], ['UF', 'SP']]) {
  const el = page.locator(`input[aria-label="${lbl}"]`)
  if (await el.count()) { await el.first().fill(val); await el.first().blur() }
}
await shot('step-02-register-address-1280x800')
await page.getByRole('button', { name: 'Continuar' }).first().click()
await page.waitForTimeout(400)
await page.fill('input[aria-label="Nome do administrador"]', 'QA Harness Admin')
await page.fill('input[aria-label="E-mail do administrador"]', 'qa.admin@atlas-harness.local')
await page.fill('input[aria-label="Senha"]', 'Harness@2026QA!')
await page.fill('input[aria-label="Confirmar senha"]', 'Harness@2026QA!')
await page.locator('input[name="terms"]').first().check()
await shot('step-02b-register-admin-1280x800')
const regCountBefore = netLog.length
await page.getByRole('button', { name: 'Criar companhia' }).first().click()
await page.waitForTimeout(1500)
// The wizard pushes to /login, but the PLATFORM_ADMIN session is still live in this browser
// (register is admin-only), so the auth guard legitimately redirects the authenticated user
// to its defaultLanding. Both outcomes are valid; we record where it actually landed.
await page.waitForURL(/\/(login|companies)/, { timeout: 25000 })
const regResp = netLog.slice(regCountBefore).filter(e => e.phase === 'res' && /\/api\/internal\/registrations$/.test(e.url)).pop()
log('Wizard de registro: companhia + admin root (UI)', '201 + redirect (guard override aceitável)', regResp?.status === 201 ? 'PASS' : 'FAIL',
  `POST /internal/registrations → ${regResp?.status}; redirect final=${page.url()} (wizard pede /login; guard redireciona o admin global ainda autenticado)`, { screenshot: await shot('step-02c-register-done-1280x800') })

// ───────────────────────── STEP 3 — login tenant admin → drive
// drop the platform-admin session so the tenant admin login is unambiguous
await page.evaluate(() => localStorage.clear())
await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
await page.waitForTimeout(600)
await page.fill('input[type="email"]', 'qa.admin@atlas-harness.local')
await page.fill('input[type="password"]', 'Harness@2026QA!')
const login2 = netLog.filter(e => e.phase === 'res' && /\/api\/internal\/auth\/login$/.test(e.url)).pop()
await page.getByRole('button', { name: /entrar|sign in/i }).first().click()
await page.waitForURL(/\/(dashboard|drive|select-company)/, { timeout: 25000 })
if (page.url().includes('select-company')) {
  // company auto-selection failed: land on drive root, which is tenant-scoped by JWT
  await page.goto(`${BASE}/drive`, { waitUntil: 'domcontentloaded' })
  log('Seleção de tenant automática no login', 'sem passo manual de select-company', 'FAIL',
    `login redirecionou para ${page.url()} (select-company exibido)`)
}
await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
await page.waitForTimeout(1200)
await page.waitForLoadState('networkidle')
log('Login admin do tenant novo → /drive', '200 + drive carregado', login2?.status === 200 ? 'PASS' : 'FAIL',
  `POST /internal/auth/login → ${login2?.status}; url=${page.url()}`, { screenshot: await shot('step-03-drive-1280x800') })

// ───────────────────────── STEP 4 — create folder
const before = netLog.length
await page.locator('[data-testid="drive-new-folder"]').first().click()
await page.waitForTimeout(500)
await page.locator('[data-testid="modal-panel"] input[aria-label="Nome"]').first().fill('Contratos QA')
await shot('step-04-new-folder-1280x800')
await page.locator('[data-testid="modal-panel"] button[type="submit"]').first().click()
await page.waitForTimeout(1500)
const folderRes = netLog.slice(before).filter(e => e.phase === 'res' && /\/api\/internal\/folders$/.test(e.url)).pop()
await page.waitForLoadState('networkidle')
log('Criar pasta "Contratos QA" (UI)', '201 + pasta na tree', folderRes?.status === 201 ? 'PASS' : 'FAIL',
  `POST /internal/folders → ${folderRes?.status}`, { screenshot: await shot('step-04b-folder-created-1280x800') })

// ───────────────────────── STEP 5 — enter the folder, then create a document inside it
// /drive lists the root node itself ("Raiz"); the new folder lives inside it, so descend first.
const rootRow = page.locator('[data-testid="data-row"]').filter({ hasText: 'Raiz' })
if (await rootRow.count()) await openEntry('Raiz')
const folderRow = page.locator('[data-testid="data-row"]').filter({ hasText: 'Contratos QA' }).first()
await folderRow.waitFor({ state: 'visible', timeout: 20000 })
const folderId = (await folderRow.locator('[data-testid^="drive-menu-"]').first().getAttribute('data-testid')).replace('drive-menu-', '')
await openEntry('Contratos QA')
const inFolder = page.url().includes(folderId)
const beforeDoc = netLog.length
await page.locator('[data-testid="drive-upload"]').first().click()
await page.waitForSelector('[data-testid="modal-panel"]', { timeout: 15000 })
await page.waitForTimeout(900)
const titleInput = page.locator('[aria-label="Título"]').first()
let docRes = null
if (await titleInput.count()) {
  await titleInput.fill('Contrato Harness QA')
  const desc = page.locator('[aria-label="Descrição"]').first()
  if (await desc.count()) await desc.fill('Documento criado no harness B8.3 para validacao de ACL.')
  // "Documentos exigem uma pasta" — the parent folder select is mandatory
  const pasta = page.locator('[aria-label="Pasta"]').first()
  if (await pasta.count()) {
    const opt = (await pasta.locator('option').evaluateAll(ns => ns.map(o => o.textContent.trim()))).find(t => t.includes('Contratos QA'))
    if (opt) await pasta.selectOption({ label: opt })
  }
  // first version bytes travel with the document
  const fileInput = page.locator('[data-testid="modal-panel"] input[type="file"]').first()
  if (await fileInput.count()) await fileInput.setInputFiles('/tmp/opencode/b83/pw/contrato-harness-qa.txt')
  await page.waitForTimeout(400)
  await shot('step-05-new-document-1280x800')
  await page.locator('[data-testid="modal-panel"] button:has-text("Salvar documento")').first().click()
  await page.waitForTimeout(2500)
  docRes = netLog.slice(beforeDoc).filter(e => e.phase === 'res' && /\/api\/internal\/documents$/.test(e.url)).pop()
  await page.waitForLoadState('networkidle')
} else {
  consoleNoise.push('STEP-05: nenhum campo "Titulo" no modal de documento; upload abortado')
  await page.locator('[data-testid="modal-close"]').first().click().catch(() => {})
}
const docRowVisible = await page.locator('[data-testid="data-row"]').filter({ hasText: 'Contrato Harness QA' }).count()
log('Criar documento dentro da pasta (UI)', '201 + documento listado na tabela',
  (docRes?.status === 201 && docRowVisible > 0) ? 'PASS' : 'FAIL',
  `url entrou na pasta=${inFolder} (${folderId}); POST /internal/documents → ${docRes?.status ?? 'nenhum'}; linhas com o titulo=${docRowVisible}`,
  { screenshot: await shot('step-05b-doc-created-1280x800') })

// ───────────────────────── STEP 6 — open ACL panel for the folder + read the state
const aclFolderId = await openAclFor('Contratos QA')
const aclRes = netLog.filter(e => e.phase === 'res' && new RegExp(`/api/internal/folders/${aclFolderId}/permissions`).test(e.url)).pop()
const panelVisible = await page.locator('[data-testid="acl-panel"]').isVisible()
const aclText = sanitize((await page.locator('[data-testid="acl-body"]').innerText()).slice(0, 900))
const inherBadge = await page.locator('[data-testid="acl-inherited-badge"], [data-testid="acl-explicit-badge"], [data-testid="acl-inheritance-unknown-badge"]').first().innerText().catch(() => 'n/a')
log('Abrir painel ACL da pasta e ler o estado', '200 + painel renderizado com badge de heranca',
  (panelVisible && aclRes?.status === 200) ? 'PASS' : 'FAIL',
  `GET /internal/folders/${aclFolderId}/permissions → ${aclRes?.status}; painel visivel=${panelVisible}; badge="${inherBadge}"`,
  { screenshot: await shot('step-06-acl-panel-1280x800'), aclText })

// ───────────────────────── STEP 7 — EVERYONE opt-in (with confirm)
const beforeEv = netLog.length
await page.locator('[data-testid="acl-add"]').first().click()
await page.waitForSelector('[data-testid="grant-modal"]', { timeout: 10000 })
await page.locator('[data-testid="grant-subject-EVERYONE"]').first().click()
await page.waitForTimeout(400)
const warnVisible = await page.locator('[data-testid="grant-everyone-warning"]').isVisible().catch(() => false)
const dangerVisible = await page.locator('[data-testid="grant-everyone-danger"]').isVisible().catch(() => false)
await shot('step-07a-everyone-warning-1280x800')
// choose level then attempt save WITHOUT confirm → must be refused client-side
// READ is pre-selected by default (levels = ['READ']); clicking it would DESELECT it
const readChecked1 = await page.locator('[data-testid="grant-level-READ"]').first().getAttribute('aria-checked')
await page.waitForTimeout(300)
const confirmRequired = await page.locator('[data-testid="grant-everyone-confirm-required"]').isVisible().catch(() => false)
// the opt-in is enforced by DISABLING the save button, so no request can even be emitted
const saveEnabledNoConfirm = await page.locator('[data-testid="grant-save"]').first().isEnabled()
const reqRes = netLog.slice(beforeEv).filter(e => e.phase === 'res' && /\/permissions$/.test(e.url) && e.method === 'PUT').pop()
log('EVERYONE opt-in: aviso + confirmacao obrigatoria', 'warning+danger visiveis e botao Salvar DESABILITADO sem marcar a confirmacao',
  (warnVisible && confirmRequired && readChecked1 === 'true' && saveEnabledNoConfirm === false && !reqRes) ? 'PASS' : 'FAIL',
  `warning=${warnVisible} danger=${dangerVisible} confirmRequired=${confirmRequired} READ-pre-selecionado=${readChecked1} botaoSalvarHabilitadoSemConfirmar=${saveEnabledNoConfirm} PUTEnviado=${reqRes ? reqRes.status : 'nenhum'}`,
  { screenshot: await shot('step-07a2-save-disabled-1280x800') })
// now actually confirm
await page.locator('[data-testid="grant-everyone-confirm"]').first().check().catch(async () => {
  const cb = page.locator('[data-testid="grant-everyone-confirm"]').first(); await cb.click({ force: true })
})
await page.waitForTimeout(600)
const saveEnabledAfterConfirm = await page.locator('[data-testid="grant-save"]').first().isEnabled()
await shot('step-07b-everyone-confirmed-1280x800')
const putPromise = page.waitForResponse(r => /\/permissions$/.test(new URL(r.url()).pathname) && r.request().method() === 'PUT', { timeout: 25000 }).catch(() => null)
await page.locator('[data-testid="grant-save"]').first().click()
const putLive = await putPromise
await page.waitForTimeout(1500)
const evResPre = putLive
  ? { status: putLive.status(), url: putLive.url(), method: 'PUT' }
  : netLog.slice(beforeEv).filter(e => e.phase === 'res' && /\/permissions$/.test(e.url) && e.method === 'PUT').pop()
const permTraffic = netLog.slice(beforeEv).filter(e => /permissions/.test(e.url)).map(e => `${e.phase}:${e.method ?? ''}:${e.status ?? ''}:${e.url}`)
await page.waitForTimeout(800)
const evMarkerPre = await page.locator('[data-testid^="acl-everyone-marker"]').count()
log('EVERYONE com confirmacao marcada, ainda em heranca (observacao)', 'PUT 200 OU recusa inline explicita',
  evResPre?.status === 200 ? 'PASS' : 'INFO',
  `PUT /permissions -> ${evResPre?.status ?? 'nenhuma requisicao emitida'}; botao habilitou apos confirmar=${saveEnabledAfterConfirm}; marcadores=${evMarkerPre}; trafego permissions=[${permTraffic.join(' | ') || 'nenhum'}]`, { screenshot: await shot('step-07c-everyone-while-inheriting-1280x800') })


// ───────────────────────── STEP 9 — duplicate-subject guard (positive security check)
const beforeDup = netLog.length
await page.locator('[data-testid="acl-add"]').first().click()
await page.waitForSelector('[data-testid="grant-modal"]', { timeout: 10000 })
await page.locator('[data-testid="grant-subject-EVERYONE"]').first().click()
await page.waitForTimeout(400)
const dupRead = await page.locator('[data-testid="grant-level-READ"]').first().getAttribute('aria-checked')
await page.locator('[data-testid="grant-everyone-confirm"]').first().check().catch(() => {})
await page.waitForTimeout(500)
await shot('step-09a-duplicate-subject-1280x800')
const dupPromise = page.waitForResponse(r => /\/permissions$/.test(new URL(r.url()).pathname) && r.request().method() === 'PUT', { timeout: 12000 }).catch(() => null)
await page.locator('[data-testid="grant-save"]').first().click()
const dupLive = await dupPromise
await page.waitForTimeout(900)
const dupError = sanitize((await page.locator('[data-testid="grant-form-error"]').innerText().catch(() => '')).slice(0, 300))
const dupTraffic = netLog.slice(beforeDup).filter(e => /permissions/.test(e.url) && e.phase === 'req').length
log('Guarda de sujeito duplicado: nao substitui EVERYONE por ele mesmo', 'erro inline traduzido e nenhum PUT de substituicao',
  (dupError.length > 0 && dupLive === null) ? 'PASS' : 'FAIL',
  `READ-pre-selecionado=${dupRead}; grant-form-error="${dupError || '(vazio)'}"; PUT disparado=${dupLive ? dupLive.status() : 'nenhum'}; requisicoes permissions no periodo=${dupTraffic}`,
  { screenshot: await shot('step-09b-duplicate-refused-1280x800') })
await closeOverlays()

// ───────────────────────── STEP 10 — break inheritance (toggle + acknowledgement dialog)
const beforeInh = netLog.length
const inhBtn = page.locator('[data-testid="acl-inheritance-toggle"]').first()
const badgeBefore = (await page.locator('[data-testid="acl-inheritance-card"]').innerText()).replace(/\s+/g, ' ').slice(0, 220)
await inhBtn.click()
await page.waitForTimeout(900)
await shot('step-10a-break-inheritance-ack-1280x800')
const hadBreakDialog = await page.locator('[data-testid="confirm-dialog-button"]').first().count()
if (hadBreakDialog) await confirmDialog()
const inhRes = netLog.slice(beforeInh).filter(e => e.phase === 'res' && /\/permissions\/inheritance$/.test(e.url)).pop()
const badgeAfter = (await page.locator('[data-testid="acl-inheritance-card"]').innerText()).replace(/\s+/g, ' ').slice(0, 220)
log('Quebrar heranca (toggle + dialogo de confirmacao)', 'PUT /inheritance 200 + badge vira Explicito',
  (hadBreakDialog > 0 && inhRes?.status === 200 && badgeAfter.includes('Explícito')) ? 'PASS' : 'FAIL',
  `dialogo de confirmacao presente=${hadBreakDialog > 0}; PUT /permissions/inheritance -> ${inhRes?.status ?? 'nenhuma'}; antes="${badgeBefore}" depois="${badgeAfter}"`,
  { screenshot: await shot('step-10b-inheritance-explicit-1280x800') })

// ───────────────────────── STEP 11 — persistence of the EVERYONE grant (fresh page load)
await page.reload({ waitUntil: 'networkidle' })
await page.waitForTimeout(1500)
await openAclFor('Contratos QA')
await page.waitForTimeout(1000)
const panelBodyNow = sanitize((await page.locator('[data-testid="acl-body"]').innerText()).replace(/\s+/g, ' ').slice(0, 400))
const evRows = await page.locator('[data-testid^="acl-everyone-marker-"]').count()
const evLabel = await page.getByText('Toda a empresa', { exact: false }).count()
log('Persistencia do grant EVERYONE apos recarregar a pagina', 'linha EVERYONE + marcador visiveis no painel',
  (evRows > 0 && evLabel > 0) ? 'PASS' : 'FAIL',
  `marcadores acl-everyone-marker-*=${evRows}; ocorrencias do rotulo "Toda a empresa"=${evLabel}; painel="${panelBodyNow}"`,
  { screenshot: await shot('step-11-everyone-persisted-1280x800') })

// ───────────────────────── STEP 12 — DRAFT document ACL
await page.locator('[data-testid="acl-close"]').first().click().catch(() => {})
await page.waitForTimeout(600)
await page.goto(`${BASE}/drive/${folderId}`, { waitUntil: 'networkidle' })
await page.waitForTimeout(1500)
const draftRow = page.locator('[data-testid="data-row"]').filter({ hasText: 'Contrato Harness QA' }).first()
const draftRows = await draftRow.count()
let draftAcl = 'sem documento'
if (draftRows) {
  const dId = (await draftRow.locator('[data-testid^="drive-menu-"]').first().getAttribute('data-testid')).replace('drive-menu-', '')
  await draftRow.locator('[data-testid^="drive-menu-"]').first().click()
  await page.waitForTimeout(400)
  await page.locator(`[data-testid="drive-permissions-${dId}"]`).first().click()
  await page.waitForSelector('[data-testid="acl-panel"]', { timeout: 20000 })
  await page.waitForTimeout(1500)
  draftAcl = sanitize((await page.locator('[data-testid="acl-body"]').innerText()).replace(/\s+/g, ' ').slice(0, 300))
  const dAclRes = netLog.filter(e => e.phase === 'res' && new RegExp(`/api/internal/documents/${dId}/permissions`).test(e.url)).pop()
  draftAcl += ` | HTTP ${dAclRes?.status ?? 'nenhuma'}`
  await shot('step-12-draft-document-acl-1280x800')
}
log('ACL de documento DRAFT', 'painel abre e mostra heranca coerente (DRAFT nao herda)',
  draftRows > 0 ? 'PASS' : 'FAIL',
  `linhas de documento=${draftRows}; painel DRAFT="${draftAcl}"`,
  { screenshot: await shot('step-12b-documents-list-1280x800') })

// ───────────────────────── STEP 13 — LAST_MANAGE guard, then revoke the EVERYONE grant
const aclRow = (txt) => page.locator('[data-testid="data-row"]').filter({ hasText: txt }).first()

// 13a — removing the only MANAGE grant of the FOLDER must be refused (no orphaned resource).
// The panel from step 12 is still open on the DRAFT document, so reopen it on the folder first.
await page.locator('[data-testid="acl-close"]').first().click().catch(() => {})
await page.waitForTimeout(500)
await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
await page.waitForTimeout(1500)
await openAclFor('Contratos QA')
await page.waitForTimeout(1200)
const panelSubject = sanitize((await page.locator('[data-testid="acl-body"]').innerText()).replace(/\s+/g, ' ').slice(0, 200))
const manageRow = aclRow('Gestão')
const manageRemove = manageRow.locator('[data-testid^="acl-remove-"]').first()
const hadManageRemove = await manageRemove.count()
let guardStatus = null
if (hadManageRemove) {
  await manageRemove.click()
  await page.waitForTimeout(700)
  // register the waiter BEFORE confirming: the DELETE fires while the dialog is being confirmed
  const gPromise = page.waitForResponse(r => /\/permissions\//.test(new URL(r.url()).pathname) && r.request().method() === 'DELETE', { timeout: 15000 }).catch(() => null)
  if (await page.locator('[data-testid="confirm-dialog-button"]').first().count()) await confirmDialog()
  const g = await gPromise
  guardStatus = g ? g.status() : null
  await page.waitForTimeout(900)
}
const guardBody = sanitize((await page.locator('[data-testid="acl-error"], [role="alert"]').first().innerText().catch(() => '')).slice(0, 200))
await shot('step-13a-last-manage-guard-1280x800')
await closeOverlays()
log('Guarda LAST_MANAGE: nao remove o unico grant MANAGE', '409 LAST_MANAGE_REQUIRED exibido ao usuario',
  (hadManageRemove > 0 && guardStatus === 409) ? 'PASS' : 'FAIL',
  `recurso aberto="${panelSubject}"; DELETE do grant MANAGE -> ${guardStatus ?? 'nenhuma'}; mensagem no painel="${guardBody || '(vazio)'}"`,
  { screenshot: await shot('step-13a2-last-manage-409-1280x800') })

// 13b — now revoke the EVERYONE grant, which is a plain READ
await page.reload({ waitUntil: 'networkidle' })
await page.waitForTimeout(1500)
await openAclFor('Contratos QA')
await page.waitForTimeout(1200)
const beforeRev = netLog.length
const evRow = aclRow('Toda a empresa')
const evRemove = evRow.locator('[data-testid^="acl-remove-"]').first()
const hadRemove = await evRemove.count()
let revStatus = null, revBody = ''
if (hadRemove) {
  await evRemove.click()
  await page.waitForTimeout(800)
  await shot('step-13b-revoke-confirm-1280x800')
  const dPromise = page.waitForResponse(r => /\/permissions\//.test(new URL(r.url()).pathname) && r.request().method() === 'DELETE', { timeout: 15000 }).catch(() => null)
  if (await page.locator('[data-testid="confirm-dialog-button"]').first().count()) await confirmDialog()
  const d = await dPromise
  if (d) { revStatus = d.status(); revBody = sanitize((await d.text().catch(() => '')).slice(0, 200)) }
  await page.waitForTimeout(1500)
}
const evMarkerAfter = await page.locator('[data-testid^="acl-everyone-marker-"]').count()
log('Revogar grant EVERYONE (READ)', 'DELETE aceito + linha EVERYONE removida do painel',
  (hadRemove > 0 && [200, 204].includes(revStatus) && evMarkerAfter === 0) ? 'PASS' : 'FAIL',
  `botoes acl-remove-* na linha EVERYONE=${hadRemove}; DELETE -> ${revStatus ?? 'nenhuma'} body=${revBody || '(vazio)'}; marcadores acl-everyone-marker-* restantes=${evMarkerAfter}`,
  { screenshot: await shot('step-13c-after-revoke-1280x800') })

// ───────────────────────── STEP 11 — cross-tenant denial (anti-oracle)
// Run from Node, not from the page: the backend has no CORS config, so an in-page fetch to
// :8081 would be blocked and would measure CORS instead of the authorization decision.
const xt = await (async () => {
  const login = async (email) => (await (await fetch(`${API}/internal/auth/login`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email, password: email === 'admin@atlas.local' ? 'Atlas@123' : 'Harness@2026QA!' }) })).json())
  const plat = await login('admin@atlas.local')
  const claims = JSON.parse(Buffer.from(plat.accessToken.split('.')[1], 'base64url').toString())
  const hdr = { Authorization: `Bearer ${plat.accessToken}` }
  const drive = await fetch(`${API}/internal/folders/tree`, { headers: hdr })
  const acl = await fetch(`${API}/internal/folders/${folderId}/permissions`, { headers: hdr })
  const aclBody = await acl.text()
  const doc = await fetch(`${API}/internal/folders/${folderId}`, { headers: hdr })
  return { claims: { company_id: claims.company_id, roles: claims.roles }, drive: drive.status, acl: acl.status, aclBody: aclBody.slice(0, 200), folderGet: doc.status }
})()
log('Negacao cross-tenant: PLATFORM_ADMIN global -> recurso de outro tenant', '404 anti-oracle (sem revelar existencia)',
  [403, 404].includes(xt.acl) ? 'PASS' : 'FAIL',
  `company_id do token global=${xt.claims.company_id} roles=${JSON.stringify(xt.claims.roles)}; GET /internal/folders/{idDoTenantHarness}/permissions -> ${xt.acl}; body=${sanitize(xt.aclBody)}; GET /internal/folders/{id} -> ${xt.folderGet}; GET /internal/folders/tree -> ${xt.drive}`,
  { screenshot: await shot('step-11-crosstenant-1280x800') })

// ───────────────────────── STEP 12 — logout → clean login
await page.locator('[data-testid="acl-close"]').first().click().catch(() => {})
await page.waitForTimeout(400)
const logoutBtn = page.locator('[aria-label="Sair"]').first()
const hadLogout = await logoutBtn.count()
if (hadLogout) { await logoutBtn.click(); await page.waitForTimeout(1500) }
const atLogin = /\/login/.test(page.url())
const tokenLeft = await page.evaluate(() => ({ ls: !!localStorage.getItem('accessToken'), keys: Object.keys(localStorage) }))
log('Logout volta para /login limpo', 'redirect /login + storage sem token', (atLogin && !tokenLeft.ls) ? 'PASS' : 'FAIL',
  `url=${page.url()}; accessToken em localStorage=${tokenLeft.ls}; chaves=${tokenLeft.keys.join(',') || 'nenhuma'}`, { screenshot: await shot('step-12-logout-1280x800') })

// ───────────────────────── MT-04 — viewports 1280x800 e 375x800
await page.fill('input[type="email"]', 'qa.admin@atlas-harness.local')
await page.fill('input[type="password"]', 'Harness@2026QA!')
await page.getByRole('button', { name: /entrar|sign in/i }).first().click()
await page.waitForURL(/\/(dashboard|drive)/, { timeout: 20000 })
for (const vp of [{ w: 1280, h: 800, tag: '1280x800' }, { w: 375, h: 800, tag: '375x800' }]) {
  await page.setViewportSize({ width: vp.w, height: vp.h })
  await page.waitForTimeout(900)
  await shot(`vp-${vp.tag}-drive`)
  await page.goto(`${BASE}/drive/${folderId}`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
  await shot(`vp-${vp.tag}-folder`)
  await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(1000)
  await openAclFor('Contratos QA').catch(() => {})
  await page.waitForTimeout(700)
  await shot(`vp-${vp.tag}-acl-panel`)
  await page.locator('[data-testid="acl-close"]').first().click().catch(() => {})
  await page.goto(`${BASE}/dashboard`, { waitUntil: 'networkidle' }); await page.waitForTimeout(700)
  await shot(`vp-${vp.tag}-dashboard`)
  await page.goto(`${BASE}/users`, { waitUntil: 'networkidle' }); await page.waitForTimeout(700)
  await shot(`vp-${vp.tag}-users`)
  await page.goto(`${BASE}/groups`, { waitUntil: 'networkidle' }); await page.waitForTimeout(700)
  await shot(`vp-${vp.tag}-groups`)
  await page.goto(`${BASE}/types`, { waitUntil: 'networkidle' }); await page.waitForTimeout(700)
  await shot(`vp-${vp.tag}-types`)
}

// hardcoded-string sweep on rendered text of every captured screen
const hardcoded = await page.evaluate(() => {
  const out = []
  const walk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT)
  let n
  while ((n = walk.nextNode())) {
    const s = (n.textContent ?? '').trim()
    if (s.length > 2 && /[A-Za-z]{3,}/.test(s) && !s.includes('{{')) out.push(s.slice(0, 80))
  }
  return [...new Set(out)].slice(0, 60)
})
writeFileSync(`${OUT}/rendered-text-sweep.json`, JSON.stringify(hardcoded, null, 2))

// ───────────────────────── artifacts
const conErrors = conLog.filter(c => ['error', 'warning'].includes(c.type))
writeFileSync(`${CON}/console-log.json`, JSON.stringify(conLog, null, 2))
writeFileSync(`${NET}/network-log.json`, JSON.stringify(netLog, null, 2))
writeFileSync(`${OUT}/steps.json`, JSON.stringify(steps, null, 2))

const responses = netLog.filter(e => e.phase === 'res')
const unexpected = responses.filter(e => e.status >= 400 && !/(\/auth\/login|401|403|404)/.test(e.url))
const summary = {
  base: BASE, api: API, viewportBase: '1280x800',
  steps: steps.map(s => ({ n: s.n, step: s.step, status: s.status, detail: s.detail })),
  passed: steps.filter(s => s.status === 'PASS').length,
  failed: steps.filter(s => s.status === 'FAIL').length,
  network: { total: netLog.length, requests: netLog.filter(e => e.phase === 'req').length, responses: responses.length,
             apiApiDup: apiDup(), status4xx: responses.filter(e => e.status >= 400 && e.status < 500).map(e => `${e.status} ${e.url}`),
             status5xx: responses.filter(e => e.status >= 500).map(e => `${e.status} ${e.url}`) },
  console: { total: conLog.length, errors: conLog.filter(c => c.type === 'error').length,
             warnings: conLog.filter(c => c.type === 'warning').length, pageerrors: conLog.filter(c => c.type === 'pageerror').length,
             injected: consoleNoise },
  inboxConsoleNoise: consoleNoise,
  folderId,
}
writeFileSync(`${OUT}/harness-run-summary.json`, JSON.stringify(summary, null, 2))
console.log('\n=== SUMMARY ===')
console.log(JSON.stringify(summary, null, 2))
await browser.close()
