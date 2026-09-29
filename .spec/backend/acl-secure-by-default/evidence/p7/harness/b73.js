/* B7.3 Y-A/Y-B/Y-C/Y-D harness: real browser, real backend, real DB. */
const { chromium } = require('playwright')
const fs = require('fs')

const CHROME = '/home/joao/.cache/ms-playwright/chromium-1243/chrome-linux64/chrome'
const BASE = 'http://localhost:5173'
const EMAIL = 'harness.b7@example.com'
const PASSWORD = 'Secret123'
const SHOTS = '/tmp/opencode/harness/shots'
const consoleErrors = []
const consoleWarns = []
const networkErrors = []
const networkOk = []

fs.mkdirSync(SHOTS, { recursive: true })

function step(n, name) {
  return `${SHOTS}/${String(n).padStart(2, '0')}-${name}.png`
}

async function shot(page, n, name) {
  await page.screenshot({ path: step(n, name), fullPage: false })
  console.log(`  screenshot -> ${step(n, name)}`)
}

async function login(page) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  const field = await page.$('input[type="email"], input[name="email"]')
  if (!field) {
    console.log('  already authenticated, skipping the form')
    await page.waitForLoadState('networkidle')
    return
  }
  await page.fill('input[type="email"], input[name="email"]', EMAIL)
  await page.fill('input[type="password"], input[name="password"]', PASSWORD)
  await page.click('button[type="submit"]')
  await page.waitForURL((u) => !u.pathname.includes('/login'), { timeout: 20000 })
  await page.waitForLoadState('networkidle')
  console.log('  logged in ->', page.url())
}

async function openAclPanel(page, testid) {
  await page.click(testid)
  await page.waitForSelector('[data-testid="acl-panel"]', { timeout: 15000 })
  await page.waitForTimeout(600)
}

/** Structural probe of the panel: table rows, buttons, banner role, live region. */
async function probe(page) {
  return page.evaluate(() => {
    const q = (sel) => document.querySelector(sel)
    const rows = [...document.querySelectorAll('[data-testid="acl-panel"] table tbody tr')]
    return {
      panel: Boolean(q('[data-testid="acl-panel"]')),
      errorText: q('[data-testid="acl-error"]')?.textContent?.trim() ?? null,
      errorRole: q('[data-testid="acl-error"]')?.getAttribute('role') ?? null,
      errorAriaLive: q('[data-testid="acl-error"]')?.getAttribute('aria-live') ?? null,
      retry: Boolean(q('[data-testid="acl-retry"]')),
      tableRows: rows.length,
      hasTable: Boolean(q('[data-testid="acl-panel"] table')),
      editButtons: document.querySelectorAll('[data-testid^="acl-edit-"]').length,
      removeButtons: document.querySelectorAll('[data-testid^="acl-remove-"]').length,
      addDisabled: q('[data-testid="acl-add"]')?.hasAttribute('disabled') ?? null,
      announcement: q('[data-testid="acl-announcement"]')?.textContent?.trim() ?? null,
      announcementCount: document.querySelectorAll('[data-testid="acl-announcement"]').length,
      liveRegion: q('[data-testid="acl-toast-region"]')?.getAttribute('aria-live') ?? null,
      liveRegionText: q('[data-testid="acl-toast-region"]')?.textContent?.trim() ?? null,
      everyoneBanner: Boolean(q('[data-testid="acl-warning-everyone"]')),
      everyoneBannerLive: q('[data-testid="acl-warning-everyone"]')?.getAttribute('aria-live') ?? null,
      emptyBroken: Boolean(q('[data-testid="acl-empty-broken"]')),
      emptyInherited: Boolean(q('[data-testid="acl-empty-inherited"]')),
      skeleton: Boolean(q('[data-testid="acl-skeleton"]')),
      inheritedBadge: Boolean(q('[data-testid="acl-inherited-badge"]')),
    }
  })
}


/** Re-queries the drive row menu every time: the panel unmounts its whole subtree on close. */
/** The seeded folder lives one level down: enter the root before looking for its row. */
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

async function openPanelFromDrive(page, name = 'Contratos B7') {
  const handle = await page.evaluateHandle((rowName) => {
    const row = [...document.querySelectorAll('tr')].find(
      (r) => r.textContent && r.textContent.includes(rowName) && r.querySelector('[data-testid^="drive-menu-"]'),
    )
    return row ? row.querySelector('[data-testid^="drive-menu-"]') : null
  }, name)
  const kebab = handle.asElement()
  if (!kebab) throw new Error(`no row menu for ${name}`)
  await kebab.click()
  const perms = await page.waitForSelector('[data-testid^="drive-permissions-"]', { timeout: 10000 })
  await perms.click()
  await page.waitForSelector('[data-testid="acl-panel"]', { timeout: 15000 })
  await page.waitForTimeout(900)
}

/** A failed write leaves its confirm dialog open; close every overlay before touching the table. */
async function dismissOverlays(page) {
  for (let i = 0; i < 3; i += 1) {
    const open = await page.evaluate(
      () => Boolean(document.querySelector('[data-testid="confirm-dialog-panel"]')) || Boolean(document.querySelector('[data-testid="modal-backdrop"]')),
    )
    if (!open) return true
    await page.mouse.click(8, 8)
    await page.waitForTimeout(500)
  }
  return false
}

const FOLDER_ID = '89d6bee2-99f0-4f37-97ae-58b72cf25c95'
const API = 'http://localhost:8080'

/** Idempotent fixture: the harness removes grants, so it re-seeds a MANAGE row before every run. */
async function seed() {
  const login = await fetch(`${API}/internal/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: EMAIL, password: PASSWORD }),
  }).then((r) => r.json())
  const current = await fetch(`${API}/internal/folders/${FOLDER_ID}/permissions`, {
    headers: { Authorization: `Bearer ${login.accessToken}` },
  }).then((r) => r.json())
  const existing = (current.grants || []).find((g) => g.subjectType === 'USER')
  // The creator auto-grant carries the company_user id the backend expects as a subject.
  const companyUserId = existing ? existing.subjectUserId : 'e0fc77b5-790e-448b-b961-8c4ec5867d5d'
  const res = await fetch(`${API}/internal/folders/${FOLDER_ID}/permissions`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${login.accessToken}` },
    body: JSON.stringify({
      idempotencyKey: `harness-${Date.now()}`,
      grants: [
        {
          subjectType: 'USER',
          subjectUserId: companyUserId,
          permissions: ['READ', 'WRITE', 'DELETE'],
        },
      ],
    }),
  })
  console.log(`  seed -> HTTP ${res.status}`)
  if (!res.ok) throw new Error(`seed failed: ${res.status} ${await res.text()}`)
}

const results = []
function check(name, ok, detail) {
  results.push({ name, ok, detail })
  console.log(`  ${ok ? 'PASS' : 'FAIL'} — ${name}${detail ? ` :: ${detail}` : ''}`)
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

  console.log('== 0. seed')
  await seed()

  console.log('== 1. login')
  await login(page)
  await shot(page, 1, 'after-login')

  console.log('== 2. browse + open ACL panel (load path)')
  await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(800)
  await shot(page, 2, 'browse-root')
  await enterFolder(page, 'Raiz')
  await shot(page, 2, 'browse-folder')
  // The folder row carries a permissions action; fall back to any acl trigger found.
  // The permissions action lives in the row menu: kebab -> "Permissoes".
  const kebab = await page.$('[data-testid^="drive-menu-"]')
  if (!kebab) {
    console.log('  !! no row menu found in the drive view; aborting UI flow')
  } else {
    await openPanelFromDrive(page)
    const p = await probe(page)
    console.log('  load probe:', JSON.stringify(p))
    check('panel opens with a loaded table', p.hasTable || p.emptyInherited || p.emptyBroken, `rows=${p.tableRows}`)
    check('table rendered with grants', p.tableRows > 0, `rows=${p.tableRows}`)
    check('edit and remove present', p.editButtons > 0 && p.removeButtons > 0, `edit=${p.editButtons} remove=${p.removeButtons}`)
    check('no error banner on a clean load', p.errorText === null, String(p.errorText))
    check('no announcement on a clean load', p.announcementCount === 0, String(p.announcement))
    await shot(page, 3, 'panel-loaded')

    console.log('== 3. load error (blocked GET)')
    await context.route('**/permissions', (route) => route.fulfill({ status: 503, contentType: 'application/json', body: JSON.stringify({ message: 'ACL service unavailable', status: 503 }) }))
    await page.click('[data-testid="acl-close"]').catch(() => {})
    await page.waitForTimeout(400)
    await openPanelFromDrive(page)
    const errProbe = await probe(page)
    console.log('  error probe:', JSON.stringify(errProbe))
    check('load failure shows the banner', errProbe.errorText !== null, String(errProbe.errorText))
    check('load failure hides the grants table', !errProbe.hasTable && errProbe.editButtons === 0, `rows=${errProbe.tableRows}`)
    check('retry stays available', errProbe.retry === true)
    check('load failure is announced once', errProbe.announcementCount === 1, `${errProbe.announcementCount} :: ${errProbe.announcement}`)
    check('banner is neutral, not a second live region', errProbe.errorRole === 'note' && errProbe.errorAriaLive === null, `role=${errProbe.errorRole} live=${errProbe.errorAriaLive}`)
    await shot(page, 4, 'load-error')

    console.log('== 4. save error keeps the table (Y-A)')
    await context.unroute('**/permissions')
    await page.click('[data-testid="acl-retry"]')
    await page.waitForTimeout(1200)
    const recovered = await probe(page)
    check('retry restores the table', recovered.hasTable && recovered.editButtons > 0, `rows=${recovered.tableRows}`)
    // Make every write fail with a 422, then remove a grant.
    await context.route('**/permissions/**', (route) =>
      route.fulfill({ status: 422, contentType: 'application/json', body: JSON.stringify({ message: 'rejeitado', status: 422 }) }),
    )
    await page.route('**/permissions/**', (route) =>
      route.fulfill({ status: 422, contentType: 'application/json', body: JSON.stringify({ message: 'rejeitado', status: 422 }) }),
    )
    await page.click('[data-testid^="acl-remove-"]')
    await page.waitForSelector('[data-testid="confirm-dialog-button"]', { timeout: 10000 })
    await page.click('[data-testid="confirm-dialog-button"]')
    await page.waitForTimeout(1200)
    const saveProbe = await probe(page)
    console.log('  save-error probe:', JSON.stringify(saveProbe))
    check('table survives a write rejection', saveProbe.hasTable && saveProbe.tableRows > 0, `rows=${saveProbe.tableRows}`)
    check('edit survives a write rejection', saveProbe.editButtons > 0, `edit=${saveProbe.editButtons}`)
    check('remove survives a write rejection', saveProbe.removeButtons > 0, `remove=${saveProbe.removeButtons}`)
    check('add stays enabled after a write rejection', saveProbe.addDisabled === false, `disabled=${saveProbe.addDisabled}`)
    check('banner survives a write rejection', saveProbe.errorText !== null, String(saveProbe.errorText))
    check('banner stays neutral after a write rejection', saveProbe.errorRole === 'note', `role=${saveProbe.errorRole}`)
    check('write rejection announced exactly once', saveProbe.announcementCount === 1, `${saveProbe.announcementCount} :: ${saveProbe.announcement}`)
    await shot(page, 5, 'save-error-table-alive')

    console.log('== 5. the write path is live again after the mocked rejection')
    // Drop the write mock: from here every request goes to the real API again.
    await context.unroute('**/permissions/**')
    await page.unroute('**/permissions/**')
    // The rejected delete leaves the confirm dialog open: dismiss it, then retry for real.
    await page.mouse.click(8, 8)
    await page.waitForTimeout(500)
    check('the confirm dialog can be dismissed after a rejected delete', (await page.$('[data-testid="confirm-dialog-panel"]')) === null)
    await page.click('[data-testid^="acl-remove-"]')
    await page.waitForSelector('[data-testid="confirm-dialog-button"]', { timeout: 10000 })
    await page.click('[data-testid="confirm-dialog-button"]')
    await page.waitForTimeout(1800)
    const removedProbe = await probe(page)
    console.log('  real-api probe:', JSON.stringify(removedProbe))
    check('the second attempt reached the real API', removedProbe.announcement !== saveProbe.announcement, `announcement="${removedProbe.announcement}"`)
    check('the real write removed the row it targeted', removedProbe.tableRows < saveProbe.tableRows, `${saveProbe.tableRows} -> ${removedProbe.tableRows}`)
    check('no banner survives a real success', removedProbe.errorText === null, String(removedProbe.errorText))
    check('the success is announced once', removedProbe.announcementCount === 1, `${removedProbe.announcementCount} :: ${removedProbe.announcement}`)
    await shot(page, 6, 'after-server-refusal')

    console.log('== 6. EVERYONE exposure (warning) + a successful remove')
    check('overlays dismissed before the next write', await dismissOverlays(page))
    check('the panel is still open for the next write', (await page.$('[data-testid="acl-panel"]')) !== null)
    await page.click('[data-testid="acl-add"]')
    await page.waitForSelector('[data-testid="grant-modal"]', { timeout: 10000 })
    await page.click('[data-testid="grant-subject-EVERYONE"]').catch(() => {})
    await page.waitForTimeout(300)
    const everyoneBox = await page.$('[data-testid="grant-everyone-confirm"]')
    if (everyoneBox) await everyoneBox.check().catch(() => {})
    await page.click('[data-testid="grant-save"]')
    await page.waitForTimeout(1800)
    const everyoneProbe = await probe(page)
    console.log('  everyone probe:', JSON.stringify(everyoneProbe))
    check('EVERYONE warning banner is visible', everyoneProbe.everyoneBanner === true)
    check('EVERYONE banner is static, not a second live region', everyoneProbe.everyoneBannerLive === null, `live=${everyoneProbe.everyoneBannerLive}`)
    check('one announcement in the live region', everyoneProbe.announcementCount === 1, `${everyoneProbe.announcementCount} :: ${everyoneProbe.announcement}`)
    check('banner and live region are not both speaking', everyoneProbe.liveRegionText === everyoneProbe.announcement, `region="${everyoneProbe.liveRegionText}"`)
    check('EVERYONE row is in the table', everyoneProbe.tableRows > removedProbe.tableRows, `${removedProbe.tableRows} -> ${everyoneProbe.tableRows}`)
    await shot(page, 7, 'everyone-warning')

    console.log('== 6b. remove the EVERYONE grant for real')
    const everyoneRowId = await page.evaluate(() => {
      const btn = [...document.querySelectorAll('[data-testid^="acl-remove-"]')].pop()
      return btn ? btn.getAttribute('data-testid') : null
    })
    if (everyoneRowId) {
      await dismissOverlays(page)
      await page.click(`[data-testid="${everyoneRowId}"]`)
      await page.waitForSelector('[data-testid="confirm-dialog-button"]', { timeout: 10000 })
      await page.click('[data-testid="confirm-dialog-button"]')
      await page.waitForTimeout(1800)
      const afterEveryone = await probe(page)
      check('a real remove works after the rejections', afterEveryone.tableRows < everyoneProbe.tableRows, `${everyoneProbe.tableRows} -> ${afterEveryone.tableRows}`)
      check('the success is announced once', afterEveryone.announcementCount === 1, `${afterEveryone.announcementCount} :: ${afterEveryone.announcement}`)
      check('the EVERYONE banner is gone after the removal', afterEveryone.everyoneBanner === false)
      await shot(page, 8, 'after-everyone-remove')
    }

    console.log('== 7. reopen resets the buffer (Y-D)')
    await dismissOverlays(page)
    await page.waitForTimeout(400)
    await page.click('[data-testid="acl-close"]')
    await page.waitForTimeout(400)
    await openPanelFromDrive(page)
    const reopened = await probe(page)
    check('reopen reloads the table', reopened.hasTable || reopened.emptyInherited || reopened.emptyBroken, `rows=${reopened.tableRows}`)
    check('reopen does not replay the old announcement', reopened.announcement === null || reopened.announcement !== everyoneProbe.announcement, String(reopened.announcement))
    await shot(page, 8, 'reopened')

    console.log('== 9. mobile 375x800')
    const mobile = await context.newPage()
    await mobile.setViewportSize({ width: 375, height: 800 })
    mobile.on('pageerror', (err) => consoleErrors.push(`mobile pageerror: ${err.message}`))
    await login(mobile)
    await mobile.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
    await mobile.waitForTimeout(800)
    await enterFolder(mobile, 'Raiz')
    await mobile.screenshot({ path: step(9, 'mobile-browse') })
    const overflow = await mobile.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
    check('no horizontal overflow at 375', overflow <= 1, `overflow=${overflow}px`)
    const mKebab = await mobile.$('[data-testid^="drive-menu-"]')
    if (mKebab) {
      await openPanelFromDrive(mobile)
      await mobile.screenshot({ path: step(10, 'mobile-acl-panel') })
      const mProbe = await probe(mobile)
      check('mobile panel shows the loaded state', mProbe.hasTable || mProbe.emptyInherited || mProbe.emptyBroken, `rows=${mProbe.tableRows}`)
      const mOverflow = await mobile.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
      check('no horizontal overflow with the panel open', mOverflow <= 1, `overflow=${mOverflow}px`)
    } else {
      check('mobile ACL trigger found', false, 'no row menu')
    }
    await mobile.close()
  }

  console.log('\n== console / network')
  console.log('  console errors:', consoleErrors.length)
  consoleErrors.slice(0, 10).forEach((e) => console.log('   -', e.slice(0, 200)))
  console.log('  console warnings:', consoleWarns.length)
  consoleWarns.slice(0, 10).forEach((e) => console.log('   -', e.slice(0, 200)))
  console.log('  api responses 2xx/3xx:', networkOk.length)
  console.log('  api responses >=400:', networkErrors.length)
  networkErrors.slice(0, 15).forEach((e) => console.log('   -', e))

  console.log('\n== summary')
  const failed = results.filter((r) => !r.ok)
  console.log(`  ${results.length - failed.length}/${results.length} checks passed`)
  failed.forEach((f) => console.log(`  FAILED: ${f.name} :: ${f.detail}`))
  fs.writeFileSync('/tmp/opencode/harness/result.json', JSON.stringify({ results, consoleErrors, consoleWarns, networkErrors }, null, 2))

  await browser.close()
  process.exit(failed.length === 0 && consoleErrors.length === 0 ? 0 : 1)
})().catch(async (err) => {
  console.error('HARNESS ERROR:', err.message)
  try {
    await shot(page, 99, 'error')
  } catch {}
  process.exit(2)
})
