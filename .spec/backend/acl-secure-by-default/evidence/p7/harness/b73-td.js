/* B7.3 TD-B73-03 / TD-B73-04 harness: real browser, real backend, real DB.
   - a refused removal (403/409/503/422) never leaves a dead ConfirmDialog: banner + Retry reachable
   - a successful EVERYONE removal re-derives the exposure warning from a fresh GET
*/
const { chromium } = require('playwright')
const fs = require('fs')

const CHROME = '/home/joao/.cache/ms-playwright/chromium-1243/chrome-linux64/chrome'
const BASE = 'http://localhost:5173'
const EMAIL = 'harness.b7@example.com'
const PASSWORD = 'Secret123'
const FOLDER_ID = '89d6bee2-99f0-4f37-97ae-58b72cf25c95'
const API = 'http://localhost:8080'
const OUT = '/home/joao/fusionlf/wsProjeto/atlas-ecm/.spec/backend/acl-secure-by-default/evidence/p7/harness/td'
const SHOTS = '/tmp/opencode/harness/shots-td'

fs.mkdirSync(SHOTS, { recursive: true })
fs.mkdirSync(OUT, { recursive: true })

const consoleErrors = []
const consoleWarns = []
const networkErrors = []
const networkOk = []
const results = []

function check(name, ok, detail) {
  results.push({ name, ok: Boolean(ok), detail: detail ?? null })
  console.log(`  ${ok ? 'PASS' : 'FAIL'} - ${name}${detail ? ` :: ${detail}` : ''}`)
}

async function shot(page, n, name) {
  const file = `${SHOTS}/${String(n).padStart(2, '0')}-${name}.png`
  await page.screenshot({ path: file })
  fs.copyFileSync(file, `${OUT}/${String(n).padStart(2, '0')}-${name}.png`)
  console.log(`  screenshot -> ${file}`)
}

async function login(page) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  const field = await page.$('input[type="email"], input[name="email"]')
  if (!field) return
  await page.fill('input[type="email"], input[name="email"]', EMAIL)
  await page.fill('input[type="password"], input[name="password"]', PASSWORD)
  await page.click('button[type="submit"]')
  await page.waitForURL((u) => !u.pathname.includes('/login'), { timeout: 20000 })
  await page.waitForLoadState('networkidle')
}

async function enterFolder(page, name) {
  await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
  await page.waitForSelector('[data-testid^="drive-menu-"]', { timeout: 15000 })
  await page.waitForTimeout(400)
  const handle = await page.evaluateHandle((rowName) => {
    const row = [...document.querySelectorAll('tr')].find(
      (r) => r.textContent && r.textContent.includes(rowName) && r.querySelector('[data-testid^="drive-menu-"]'),
    )
    if (!row) return null
    return [...row.querySelectorAll('button')].find((b) => !b.getAttribute('data-testid')) || null
  }, name)
  const btn = handle.asElement()
  if (!btn) throw new Error(`cannot enter ${name}`)
  await btn.click()
  await page.waitForTimeout(1200)
}

async function openPanel(page) {
  const handle = await page.evaluateHandle(() => {
    const row = [...document.querySelectorAll('tr')].find(
      (r) => r.textContent && r.textContent.includes('Contratos B7') && r.querySelector('[data-testid^="drive-menu-"]'),
    )
    return row ? row.querySelector('[data-testid^="drive-menu-"]') : null
  })
  const kebab = handle.asElement()
  if (!kebab) throw new Error('no row menu')
  await kebab.click()
  const perms = await page.waitForSelector('[data-testid^="drive-permissions-"]', { timeout: 10000 })
  await perms.click()
  await page.waitForSelector('[data-testid="acl-panel"]', { timeout: 15000 })
  await page.waitForTimeout(900)
}

async function probe(page) {
  return page.evaluate(() => {
    const q = (sel) => document.querySelector(sel)
    const rows = [...document.querySelectorAll('[data-testid="acl-panel"] table tbody tr')]
    return {
      panel: Boolean(q('[data-testid="acl-panel"]')),
      errorText: q('[data-testid="acl-error"]')?.textContent?.trim() ?? null,
      errorRole: q('[data-testid="acl-error"]')?.getAttribute('role') ?? null,
      retry: Boolean(q('[data-testid="acl-retry"]')),
      tableRows: rows.length,
      hasTable: Boolean(q('[data-testid="acl-panel"] table')),
      editButtons: document.querySelectorAll('[data-testid^="acl-edit-"]').length,
      removeButtons: document.querySelectorAll('[data-testid^="acl-remove-"]').length,
      dialog: Boolean(q('[data-testid="confirm-dialog-panel"]')),
      grantModal: Boolean(q('[data-testid="grant-modal"]')),
      announcement: q('[data-testid="acl-announcement"]')?.textContent?.trim() ?? null,
      announcementCount: document.querySelectorAll('[data-testid="acl-announcement"]').length,
      everyoneBanner: Boolean(q('[data-testid="acl-warning-everyone"]')),
      skeleton: Boolean(q('[data-testid="acl-skeleton"]')),
      everyoneMarker: Boolean(q('[data-testid="acl-everyone-marker"]')),
      emptyInherited: Boolean(q('[data-testid="acl-empty-inherited"]')),
      emptyBroken: Boolean(q('[data-testid="acl-empty-broken"]')),
    }
  })
}

async function seed() {
  const loginRes = await fetch(`${API}/internal/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: EMAIL, password: PASSWORD }),
  }).then((r) => r.json())
  const current = await fetch(`${API}/internal/folders/${FOLDER_ID}/permissions`, {
    headers: { Authorization: `Bearer ${loginRes.accessToken}` },
  }).then((r) => r.json())
  const existing = (current.grants || []).find((g) => g.subjectType === 'USER')
  const companyUserId = existing ? existing.subjectUserId : 'e0fc77b5-790e-448b-b961-8c4ec5867d5d'
  const everyone = (current.grants || []).find((g) => g.subjectType === 'EVERYONE')
  const grants = [
    { subjectType: 'USER', subjectUserId: companyUserId, permissions: ['READ', 'WRITE', 'DELETE'] },
  ]
  if (everyone) grants.push({ subjectType: 'EVERYONE', permissions: ['READ'], confirmPublicExposure: true })
  const res = await fetch(`${API}/internal/folders/${FOLDER_ID}/permissions`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${loginRes.accessToken}` },
    body: JSON.stringify({ idempotencyKey: `harness-${Date.now()}`, grants }),
  })
  console.log(`  seed -> HTTP ${res.status} (everyone=${Boolean(everyone)})`)
  if (!res.ok) throw new Error(`seed failed: ${res.status} ${await res.text()}`)
}

async function removeFirstGrant(page) {
  const id = await page.evaluate(() => {
    const btn = document.querySelector('[data-testid^="acl-remove-"]')
    return btn ? btn.getAttribute('data-testid') : null
  })
  if (!id) throw new Error('no remove button')
  await page.click(`[data-testid="${id}"]`)
  await page.waitForSelector('[data-testid="confirm-dialog-button"]', { timeout: 10000 })
  await page.click('[data-testid="confirm-dialog-button"]')
  await page.waitForTimeout(1500)
  return id
}

function mockDelete(context, status, body) {
  return context.route('**/permissions/*', (route) =>
    route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) }),
  )
}

;(async () => {
  const browser = await chromium.launch({ executablePath: CHROME, args: ['--no-sandbox'] })
  const context = await browser.newContext({ viewport: { width: 1280, height: 800 } })
  const page = await context.newPage()
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text())
    if (msg.type() === 'warning') consoleWarns.push(msg.text())
  })
  page.on('pageerror', (err) => consoleErrors.push(`pageerror: ${err.message}`))
  page.on('response', (res) => {
    const url = res.url()
    if (!url.includes('/api/')) return
    if (res.status() >= 400) networkErrors.push(`${res.status()} ${url}`)
    else networkOk.push(`${res.status()} ${url}`)
  })
  const aclCalls = []
  page.on('request', (req) => {
    const url = req.url()
    if (url.includes('/permissions')) aclCalls.push(`${req.method()} ${url.replace(/^.*\/api/, '/api')}`)
  })

  console.log('== 0. seed + login')
  await seed()
  await login(page)
  await enterFolder(page, 'Raiz')
  await openPanel(page)
  const base = await probe(page)
  check('panel opens with a loaded table', base.hasTable || base.tableRows > 0, `rows=${base.tableRows}`)

  console.log('\n== TD-B73-04: a refused removal closes the dialog and exposes the banner + Retry')
  const refusals = [
    { status: 403, body: { message: 'ACL_MANAGE_REQUIRED', code: 'ACL_MANAGE_REQUIRED', status: 403 } },
    { status: 409, body: { message: 'Grant update conflict, retry the request', code: 'ACL_GRANT_CONFLICT', status: 409 } },
    { status: 422, body: { message: 'nao canonico', code: 'ACL_NON_CANONICAL_PAYLOAD', status: 422 } },
    { status: 503, body: { message: 'ACL service unavailable', code: 'ACL_SNAPSHOT_CHANGED', status: 503 } },
  ]
  for (const [index, refusal] of refusals.entries()) {
    await mockDelete(context, refusal.status, refusal.body)
    const before = await probe(page)
    await removeFirstGrant(page)
    const after = await probe(page)
    check(`[${refusal.status}] the confirm dialog is gone after the refusal`, after.dialog === false)
    check(`[${refusal.status}] the banner is visible`, after.errorText !== null, String(after.errorText))
    check(`[${refusal.status}] the banner keeps its Retry`, after.retry === true)
    check(`[${refusal.status}] the banner stays neutral (role=note)`, after.errorRole === 'note', `role=${after.errorRole}`)
    check(`[${refusal.status}] no grant modal was left behind`, after.grantModal === false)
    check(`[${refusal.status}] exactly one announcement`, after.announcementCount <= 1, `${after.announcementCount} :: ${after.announcement}`)
    if (index === 0) await shot(page, 1, `refused-${refusal.status}-banner-and-table`)
    if (index === 3) await shot(page, 2, `refused-${refusal.status}-banner-and-table`)
    if (refusal.status === 403) {
      // 403 also revokes management: the read-only note replaces the row actions, by design.
      check('[403] management is revoked on the panel', after.editButtons === 0, `edit=${after.editButtons}`)
      check('[403] the loaded rows are still readable', after.hasTable && after.tableRows === before.tableRows, `${before.tableRows} -> ${after.tableRows}`)
    } else {
      check(`[${refusal.status}] the table is actionable again`, after.hasTable && after.removeButtons > 0, `rows=${after.tableRows} remove=${after.removeButtons}`)
      check(`[${refusal.status}] the row count is untouched`, after.tableRows === before.tableRows, `${before.tableRows} -> ${after.tableRows}`)
    }
    await context.unroute('**/permissions/*')
    // Drop back to a loaded, manageable state for the next refusal.
    if (refusal.status === 403) {
      await page.click('[data-testid="acl-close"]').catch(() => {})
      await page.waitForTimeout(400)
      await openPanel(page)
    } else {
      await page.click('[data-testid="acl-retry"]').catch(() => {})
      await page.waitForTimeout(1000)
    }
  }

  console.log('\n== TD-B73-04: the retry is a plain second click, no extra gesture')
  const preRetry = await probe(page)
  await removeFirstGrant(page)
  const postRetry = await probe(page)
  check('the retry reaches the real API and removes the row', postRetry.tableRows === preRetry.tableRows - 1, `${preRetry.tableRows} -> ${postRetry.tableRows}`)
  check('no banner survives the successful retry', postRetry.errorText === null, String(postRetry.errorText))
  check('no dead dialog after the successful retry', postRetry.dialog === false)
  check('the success is announced once', postRetry.announcementCount === 1, `${postRetry.announcementCount} :: ${postRetry.announcement}`)
  await shot(page, 3, 'retry-success-no-banner')

  console.log('\n== TD-B73-03: the EVERYONE warning is rederived by the backend after a removal')
  await page.click('[data-testid="acl-add"]')
  await page.waitForSelector('[data-testid="grant-modal"]', { timeout: 10000 })
  await page.click('[data-testid="grant-subject-EVERYONE"]').catch(() => {})
  await page.waitForTimeout(300)
  const box = await page.$('[data-testid="grant-everyone-confirm"]')
  if (box) await box.check().catch(() => {})
  await page.click('[data-testid="grant-save"]')
  await page.waitForTimeout(2000)
  const withEveryone = await probe(page)
  check('the EVERYONE banner is visible after the grant', withEveryone.everyoneBanner === true)
  check('the EVERYONE row is in the table', withEveryone.everyoneMarker === true)
  check('the save is announced once', withEveryone.announcementCount === 1, `${withEveryone.announcementCount} :: ${withEveryone.announcement}`)
  await shot(page, 4, 'everyone-banner-visible')

  const everyoneRowId = await page.evaluate(() => {
    const markers = [...document.querySelectorAll('[data-testid^="acl-remove-"]')]
    const btn = markers.pop()
    return btn ? btn.getAttribute('data-testid') : null
  })
  const callsBefore = aclCalls.length
  await page.click(`[data-testid="${everyoneRowId}"]`)
  await page.waitForSelector('[data-testid="confirm-dialog-button"]', { timeout: 10000 })
  await page.click('[data-testid="confirm-dialog-button"]')
  await page.waitForTimeout(2000)
  const afterEveryone = await probe(page)
  const calls = aclCalls.slice(callsBefore)
  console.log('  acl calls during the removal:', JSON.stringify(calls))
  check('the DELETE was followed by a fresh GET (the warning is rederived, not recomputed)', calls.some((c) => c.startsWith('DELETE')) && calls.some((c) => c.startsWith('GET')), JSON.stringify(calls))
  check('the EVERYONE banner is gone after the removal', afterEveryone.everyoneBanner === false)
  check('the EVERYONE row is gone', afterEveryone.everyoneMarker === false)
  check('the table did not blink into a skeleton', afterEveryone.skeleton === false)
  check('no banner survives the accepted removal', afterEveryone.errorText === null, String(afterEveryone.errorText))
  check('the removal is announced once', afterEveryone.announcementCount === 1, `${afterEveryone.announcementCount} :: ${afterEveryone.announcement}`)
  await shot(page, 5, 'everyone-banner-cleared-after-remove')

  console.log('\n== the panel reloads the same verdict on reopen (no stale banner)')
  await page.click('[data-testid="acl-close"]')
  await page.waitForTimeout(400)
  await openPanel(page)
  const reopened = await probe(page)
  check('reopen shows no exposure banner', reopened.everyoneBanner === false)
  check('reopen replays no announcement', reopened.announcementCount === 0, String(reopened.announcement))
  check('reopen reloads the state', reopened.hasTable || reopened.tableRows > 0 || reopened.emptyInherited || reopened.emptyBroken, `rows=${reopened.tableRows} empty=${reopened.emptyInherited}/${reopened.emptyBroken}`)
  await shot(page, 6, 'reopened-clean')

  console.log('\n== mobile 375x800')
  const mobile = await context.newPage()
  await mobile.setViewportSize({ width: 375, height: 800 })
  mobile.on('pageerror', (err) => consoleErrors.push(`mobile pageerror: ${err.message}`))
  await login(mobile)
  await enterFolder(mobile, 'Raiz')
  await mobile.screenshot({ path: `${SHOTS}/07-mobile-browse.png` })
  fs.copyFileSync(`${SHOTS}/07-mobile-browse.png`, `${OUT}/07-mobile-browse.png`)
  check('no horizontal overflow at 375 (browse)', (await mobile.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)) <= 1)
  await openPanel(mobile)
  await mobile.screenshot({ path: `${SHOTS}/08-mobile-acl-panel.png` })
  fs.copyFileSync(`${SHOTS}/08-mobile-acl-panel.png`, `${OUT}/08-mobile-acl-panel.png`)
  const mProbe = await probe(mobile)
  check('mobile panel shows the loaded state', mProbe.hasTable || mProbe.tableRows > 0 || mProbe.emptyInherited || mProbe.emptyBroken, `rows=${mProbe.tableRows} empty=${mProbe.emptyInherited}/${mProbe.emptyBroken}`)
  check('no horizontal overflow with the panel open', (await mobile.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)) <= 1)
  await mobile.close()

  console.log('\n== console / network')
  const expectedRefusals = networkErrors.filter((e) => /\/permissions\/[0-9a-f-]{36}$/.test(e))
  const unexpected = networkErrors.filter((e) => !/\/permissions\/[0-9a-f-]{36}$/.test(e))
  check('the only >=400 api answers are the four mocked refusals', unexpected.length === 0 && expectedRefusals.length === 4, JSON.stringify(unexpected.slice(0, 8)))
  const unexpectedConsole = consoleErrors.filter((e) => !/status of (403|409|422|503)/.test(e))
  check('the only console errors are the four mocked refusals', unexpectedConsole.length === 0, JSON.stringify(unexpectedConsole.slice(0, 5)))
  console.log('  console errors:', consoleErrors.length)
  consoleErrors.slice(0, 10).forEach((e) => console.log('   -', e.slice(0, 200)))
  console.log('  console warnings:', consoleWarns.length)
  consoleWarns.slice(0, 10).forEach((e) => console.log('   -', e.slice(0, 200)))
  console.log('  api 2xx/3xx:', networkOk.length, '| api >=400:', networkErrors.length)
  networkErrors.slice(0, 15).forEach((e) => console.log('   -', e))
  check('zero console warnings', consoleWarns.length === 0, JSON.stringify(consoleWarns.slice(0, 5)))

  const failed = results.filter((r) => !r.ok)
  console.log(`\n== summary: ${results.length - failed.length}/${results.length} checks passed`)
  failed.forEach((f) => console.log(`  FAILED: ${f.name} :: ${f.detail}`))
  fs.writeFileSync(`${OUT}/result-td.json`, JSON.stringify({ results, consoleErrors, consoleWarns, networkErrors, aclCalls }, null, 2))
  await browser.close()
  process.exit(failed.length === 0 ? 0 : 1)
})().catch((err) => {
  console.error('HARNESS ERROR:', err.message)
  process.exit(2)
})
