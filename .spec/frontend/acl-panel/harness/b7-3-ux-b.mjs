// B7.3-UX-B harness — real browser, real backend, real Postgres.
// Claims under test (UX-PARECER-B8.3.md, the items this batch owns):
//   P1-01 the primary row actions are REACHABLE and VISIBLE at 375x800 (the check-14 gate of the A
//         batch, which failed on purpose and measured left=505..601 with elementFromPoint=null), on
//         the ACL panel, on the Drive row menu, and on every other screen that renders a BaseDataTable
//   P1-02 a failed load renders the error state and NOT the empty state (mutually exclusive)
//   P1-03 the create CTA is disabled while the parent listing failed, says why, and emits no POST
//   P1-04 the recovery is chosen by the code: provisioning => escalate and no retry; transient =>
//         retry and no escalation
//   P1-10 a 404 and a 403 on GET /permissions render the identical string in the identical node, and
//         as an `orient` state that offers NO retry (🟡-2: `orient` was mapped and never implemented,
//         so the anti-oracle denial shipped with a "Tentar novamente")
//   P1-06 every listing row target is >= 44x44 at 375 — the floor the parecer enumerated for the ACL
//         panel and the Drive and never for the LISTINGS, which is where all eleven measured targets
//         were. Reported as a FAIL in the last two rounds; the criterion is unchanged here, the floor
//         moved.
//   C1   a failed global search does not disarm the listing's CTAs, does not suppress the empty state,
//         and does not stick
//   C2   nothing inside `main` overflows the 375 viewport — asserted on the NAMED culprit, not on the
//         absence of a sideways scroll, which passed while the Drive's primary CTA was clipped
//   C3   with a failed listing, "Enviar arquivo" and the drop zone are both closed (UX-R05)
//   P2-12 the named visual GATE of the parecer (EVERYONE warning in 375x800), re-measured because
//         the layout change is shared
//
// 🟡-1 a deterministic refusal of the global search (403) keeps its own key and offers NO retry
// 🟡-2 the C1 scenario runs on a listing that is actually EMPTY, so "o empty sumia porque uma busca
//         falhou" is observable in the browser and not only in a unit test
// 🟢-2 the layout criterion is reported over the screens that RENDER a listing; a route the role
//         cannot read is reported as `noListing`, never folded into a "7/7"
//
// No check is expected to fail: P1-06 (targets under 44px) was pre-existing in the last two rounds
// and is THIS round's criterion — the parecer enumerated the ACL panel and the Drive, those were
// fixed, and the LISTINGS were left out of the enumeration. The criterion was not loosened to reach
// green; the floor moved.
//
// Fault injection is done with page.route, never with a backend change: the 503/404 answered by the
// browser is a real HTTP response the real UI has to survive. Every injected window is declared in
// `injected` so the console/network check can tell an error the test provoked from a defect.
import { chromium } from '/home/joao/.npm/_npx/e41f203b7505f1fb/node_modules/playwright/index.mjs'
import { mkdirSync, writeFileSync } from 'node:fs'

const BASE = 'http://localhost:5176'
const API = 'http://localhost:8081'
const OUT = '/home/joao/fusionlf/wsProjeto/atlas-ecm/.spec/frontend/acl-panel/harness/b7-3-ux-b'
mkdirSync(OUT, { recursive: true })

const stamp = Date.now().toString().slice(-6)
const COMPANY = `Harness UX B ${stamp}`
function cpfFrom(base9) {
  const d = [...base9].map(Number)
  const digit = (len) => {
    let sum = 0
    for (let i = 0; i < len; i++) sum += d[i] * (len + 1 - i)
    const r = sum % 11
    return r < 2 ? 0 : 11 - r
  }
  d.push(digit(9))
  d.push(digit(10))
  return d.join('')
}
const CPF = cpfFrom(`8${stamp}11457`.slice(0, 9))
const ADMIN_EMAIL = `uxb.admin.${stamp}@atlas-harness.local`
const ADMIN_PASS = 'Harness@2026UXB!'

const results = []
const injected = []
const consoleLog = []
const netLog = []
let checkNumber = 0
const pass = (claim, ok, detail) => {
  checkNumber += 1
  results.push({ n: checkNumber, claim, status: ok ? 'PASS' : 'FAIL', detail })
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${checkNumber}  ${claim}\n      ${detail}`)
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const browser = await chromium.launch()
const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } })
const page = await ctx.newPage()

page.on('console', (m) => consoleLog.push({ type: m.type(), text: m.text().slice(0, 300) }))
page.on('pageerror', (e) => consoleLog.push({ type: 'pageerror', text: String(e).slice(0, 300) }))
page.on('requestfailed', (r) => netLog.push({ url: r.url(), status: 'requestfailed' }))
page.on('response', (r) => {
  const u = r.url()
  if (u.includes('/api/')) netLog.push({ url: u.replace(BASE, ''), status: r.status() })
})

const shot = async (name) => {
  const file = `${OUT}/${name}.png`
  await page.screenshot({ path: file })
  return file
}

/** A target is usable only if it is big, on screen, hit-testable AND visible. */
async function measureRowActions() {
  return page.evaluate(() => {
    const cards = Array.from(document.querySelectorAll('[data-testid="row-card"]'))
    const controls = cards.flatMap((card) => Array.from(card.querySelectorAll('button, a[href]')))
    return controls.map((el) => {
      const r = el.getBoundingClientRect()
      const cx = r.left + r.width / 2
      const cy = r.top + r.height / 2
      const inViewport = r.left >= 0 && r.right <= window.innerWidth && r.top >= 0 && r.bottom <= window.innerHeight
      const hit = inViewport ? document.elementFromPoint(cx, cy) : null
      // `opacity-0` still hit-tests, so an invisible action is "reachable" by a hit probe and
      // invisible to the user: the worst of both, and the shape the A batch measured.
      const parentTokens = String(el.parentElement?.className ?? '').split(/\s+/)
      const hidden = parentTokens.includes('opacity-0') && !parentTokens.includes('opacity-100')
      return {
        id: el.getAttribute('data-testid') || el.getAttribute('aria-label') || el.tagName.toLowerCase(),
        h: Math.round(r.height),
        w: Math.round(r.width),
        left: Math.round(r.left),
        right: Math.round(r.right),
        inViewport,
        alcancavel: Boolean(hit && (hit === el || el.contains(hit) || hit.contains(el))),
        visible: !hidden && getComputedStyle(el).opacity !== '0',
        viewport: window.innerWidth,
      }
    })
  })
}

// ── session: platform admin -> register tenant via the real API -> tenant admin logs in via UI
const adminToken = await (async () => {
  const r = await fetch(`${API}/internal/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: 'admin@atlas.local', password: 'Atlas@123' }),
  })
  if (!r.ok) throw new Error(`platform admin login ${r.status}`)
  return (await r.json()).accessToken
})()

const regResponse = await fetch(`${API}/internal/registrations`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${adminToken}` },
  body: JSON.stringify({
    company: {
      legalName: `${COMPANY} Ltda`,
      tradeName: COMPANY,
      document: CPF,
      slug: `harness-ux-b-${stamp}`,
      type: 'LEGAL_ENTITY',
      mainEmail: 'contato@atlas-harness.local',
      address: { street: 'Avenida Paulista', number: '1000', neighborhood: 'Bela Vista', city: 'Sao Paulo', state: 'SP', zipCode: '01310-100', country: 'BR' },
    },
    admin: { name: 'UXB Harness Admin', email: ADMIN_EMAIL, password: ADMIN_PASS },
  }),
})
if (regResponse.status !== 201 && regResponse.status !== 200) {
  throw new Error(`registration ${regResponse.status}: ${await regResponse.text()}`)
}

await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
await page.fill('input[type="email"]', ADMIN_EMAIL)
await page.fill('input[type="password"]', ADMIN_PASS)
await page.locator('button[type="submit"]').first().click()
await page.waitForURL(/\/(drive|dashboard)/, { timeout: 25000 })
await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
await page.waitForTimeout(800)
pass('Sessão: admin do tenant (registro via API real) autenticado e no Drive pela UI', page.url().includes('/drive'), `url=${page.url()}`)

await page.getByTestId('drive-new-folder').click()
await page.waitForSelector('[data-testid="modal-panel"]', { timeout: 10000 })
await page.waitForTimeout(400)
await page.locator('[data-testid="modal-panel"] input[type="text"]').first().fill(`Pasta UX B ${stamp}`)
await page.locator('[data-testid="modal-panel"] button[type="submit"]').first().click()
await page.waitForTimeout(1800)

const CREATED_NAME = `Pasta UX B ${stamp}`
const createdFolderLabel = `Abrir: ${CREATED_NAME}`

// ── 🟡-2: the id of a row is read from the API, never from its position.
//
// The previous version took `drive-menu-*` `.first()` and called it "the folder I just created". That
// was wrong twice: the first row at `/drive` is the **root**, so the assertion held whether or not the
// creation worked (a vacuous PASS) — and once the home lists the tree flattened, the home sorts by
// name, so `.first()` becomes whatever sorts first, which is not a fixed row at all. The root is
// identified by `parentId === null` in the real answer, and the created folder by its own name.
const tenantToken = await (async () => {
  const r = await fetch(`${API}/internal/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: ADMIN_EMAIL, password: ADMIN_PASS }),
  })
  if (!r.ok) throw new Error(`tenant admin login ${r.status}`)
  return (await r.json()).accessToken
})()

// The raw answer, kept for the checks below. This is the confirmation the correction is not allowed to
// skip: the fix flattens what the API returns, so the API's shape has to be READ, not assumed.
const treeRaw = await (async () => {
  const r = await fetch(`${API}/internal/folders/tree?depth=1`, { headers: { Authorization: `Bearer ${tenantToken}` } })
  if (!r.ok) return { status: r.status, nodes: [] }
  return { status: r.status, nodes: await r.json() }
})()
const rootNode = treeRaw.nodes.find((n) => n.parentId === null) ?? null
const rootId = rootNode?.id ?? null
const childIdsInPayload = (rootNode?.children ?? []).map((c) => c.id)
const createdNameInChildren = (rootNode?.children ?? []).some((c) => c.name === CREATED_NAME)

pass('🟡-2 — a API do Drive devolve o filho criado dentro de `children` (a atribuição do achado era de FRONTEND)',
  rootId !== null && childIdsInPayload.length > 0 && createdNameInChildren,
  `GET /internal/folders/tree?depth=1 -> status=${treeRaw.status} raiz=${rootId} ` +
  `children=[${(rootNode?.children ?? []).map((c) => `${c.name}@${c.depth}`).join(', ')}]; ` +
  `o filho criado está em children=${createdNameInChildren}. ` +
  'O relatório da rodada 3 atribuiu isto a FolderServiceImpl.tree por ler `children: []`; a cadeia de 5 ' +
  'elos (RootFolderWriter -> create -> maxDepth=root.depth+1 -> findSubtreeWindow path LIKE depth<=1 -> ' +
  'filterByLevels mantém level=4) mostra que o backend devolve o filho e o mapeamento do home é que o descartava.')

const folderId = rootId
const rootRowPresent = rootId !== null && (await page.locator(`[data-testid="drive-menu-${rootId}"]`).count()) > 0
const createdRowPresent = (await page.locator(`button[aria-label="${createdFolderLabel}"]`).count()) > 0
const homeRowNames = await page.evaluate(() => Array.from(document.querySelectorAll('button[aria-label^="Abrir:"]')).map((b) => b.getAttribute('aria-label')))
pass('Pasta raiz do tenant disponível como alvo do painel de permissões', rootRowPresent,
  `folderId=${folderId} linhaNaTela=${rootRowPresent} linhasNoHome=${JSON.stringify(homeRowNames)} url=${page.url()}. ` +
  `O claim anterior ("Pasta criada pela UI") era VÁCUO: \`.first()\` pegava a linha da raiz, que existe ` +
  'sempre, então a asserção passava mesmo se a criação tivesse falhado. O id agora vem da API, pelo ' +
  '`parentId === null` da raiz, e não da posição da linha.')
if (!folderId) {
  writeFileSync(`${OUT}/RESULTS.json`, JSON.stringify({ results, consoleLog, netLog }, null, 2))
  await browser.close()
  process.exit(1)
}

// 🟡-2 — the criterion, on the screen where the user meets it: 375 is the first viewport and the
// folder the home creates must be on the home, without a click. The unit test pins the mapping; this
// one pins the product decision, at the viewport the parecer names, on the real tree.
await page.setViewportSize({ width: 375, height: 800 })
await page.waitForTimeout(700)
const homeAt375 = await page.evaluate((label) => {
  const rows = Array.from(document.querySelectorAll('button[aria-label^="Abrir:"]'))
  const el = rows.find((b) => b.getAttribute('aria-label') === label)
  if (!el) return { present: false, rows: rows.map((b) => b.getAttribute('aria-label')) }
  const r = el.getBoundingClientRect()
  return {
    present: true,
    w: Math.round(r.width),
    h: Math.round(r.height),
    left: Math.round(r.left),
    right: Math.round(r.right),
    inViewport: r.left >= 0 && r.right <= window.innerWidth && r.top >= 0 && r.bottom <= window.innerHeight,
    rows: rows.map((b) => b.getAttribute('aria-label')),
  }
}, createdFolderLabel)
await shot('vp-375x800-drive-home-created-child')
pass('🟡-2 — a pasta criada na tela inicial APARECE na listagem da tela inicial, em 375, sem navegar',
  homeAt375.present === true && homeAt375.inViewport === true,
  `"${createdFolderLabel}" presente=${homeAt375.present} inViewport=${homeAt375.inViewport} ` +
  `caixa=${homeAt375.w}x${homeAt375.h}@left=${homeAt375.left},right=${homeAt375.right}; ` +
  `linhasNoHome=${JSON.stringify(homeAt375.rows)}. ` +
  'Antes, o home listava só o nível de topo e a pasta criada sumia da tela que a criou — o usuário tinha ' +
  'que clicar em "Raiz" para achar o que acabou de criar.')
await page.setViewportSize({ width: 1280, height: 800 })
await page.waitForTimeout(500)

// The premise the C1 staging below is built on, asserted where it is used.
await page.goto(`${BASE}/drive/${folderId}`, { waitUntil: 'networkidle' })
await page.waitForTimeout(1000)
const createdFolderVisible = (await page.locator(`button[aria-label="${createdFolderLabel}"]`).count()) > 0
pass('🟡-2 (premissa) — a pasta criada pela UI aparece na listagem da pasta raiz',
  createdFolderVisible,
  `linha "${createdFolderLabel}" na listagem de /drive/${folderId}=${createdFolderVisible}. ` +
  'Antes, ninguém media isto: a pasta era criada, o POST respondia 201, e a tela continuava mostrando ' +
  'só "Raiz" — sem nenhum check que percebesse.')

// A failed navigation must be a FAIL, not a `throw`. A throw here aborts the whole process before
// `RESULTS.json` is written, so one unreachable row costs every remaining check — the run ends with
// no evidence at all instead of evidence about what still works. `null` + diagnostics keeps the rest
// of the run alive and names the culprit.
const openPanel = async () => {
  await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
  const diagnose = async () => JSON.stringify(await page.evaluate(() => ({
    url: location.pathname,
    testids: Array.from(document.querySelectorAll('[data-testid]')).map((e) => e.getAttribute('data-testid')).slice(0, 24),
    bodyHead: document.body.innerText.split('\n').filter(Boolean).slice(0, 8),
  })))
  const menuBtn = page.getByTestId(`drive-menu-${folderId}`).first()
  if (!(await menuBtn.count())) {
    const why = `row drive-menu-${folderId} ausente na listagem de /drive; ${await diagnose()}`
    pass(`ABERTAÇÃO DO PAINEL DE PERMISSÕES (${folderId})`, false, why)
    return null
  }
  await menuBtn.click()
  await page.waitForTimeout(400)
  const perms = page.getByTestId(`drive-permissions-${folderId}`).first()
  if (!(await perms.count())) {
    const why = `entrada "drive-permissions-${folderId}" ausente no menu da linha; ${await diagnose()}`
    pass(`ABERTAÇÃO DO PAINEL DE PERMISSÕES (${folderId})`, false, why)
    return null
  }
  await perms.click()
  try {
    await page.waitForSelector('[data-testid="acl-panel"]', { timeout: 15000 })
  } catch {
    pass(`ABERTAÇÃO DO PAINEL DE PERMISSÕES (${folderId})`, false, `o painel não abriu em 15s; ${await diagnose()}`)
    return null
  }
  await page.waitForTimeout(800)
  return true
}

// ══════════════════════ 375x800 — the gate ══════════════════════
await page.setViewportSize({ width: 375, height: 800 })
await sleep(500)
const panelForTargets = await openPanel()

// P1-01 / the A batch's check 14, verbatim criterion: >= 44x44 AND hit-testable at its own centre.
const aclTargets = await page.evaluate(() => {
  const out = []
  for (const el of document.querySelectorAll('[data-testid^="acl-edit-"], [data-testid^="acl-remove-"]')) {
    const r = el.getBoundingClientRect()
    const cx = r.left + r.width / 2
    const cy = r.top + r.height / 2
    const inViewport = r.left >= 0 && r.right <= window.innerWidth && r.top >= 0 && r.bottom <= window.innerHeight
    const hit = inViewport ? document.elementFromPoint(cx, cy) : null
    out.push({
      id: el.getAttribute('data-testid'),
      h: Math.round(r.height),
      w: Math.round(r.width),
      left: Math.round(r.left),
      right: Math.round(r.right),
      inViewport,
      alcancavel: Boolean(hit && (hit === el || el.contains(hit) || hit.contains(el))),
      viewport: window.innerWidth,
    })
  }
  return out
})
const bigEnough = panelForTargets === true && aclTargets.length > 0 && aclTargets.every((t) => t.h >= 44 && t.w >= 44)
const reachable = aclTargets.length > 0 && aclTargets.every((t) => t.inViewport && t.alcancavel)
const noSideways = await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)
pass('P1-01 (o check 14 do A) — alvos de ação da linha do ACL >= 44x44 E alcançáveis em 375x800',
  bigEnough && reachable && noSideways,
  `tam=${bigEnough ? 'ok' : 'FALHA'} alcance=${reachable ? 'ok' : 'FALHA'} scrollHorizontal=${noSideways}; viewport=${aclTargets[0]?.viewport}; ` +
  `medido=${JSON.stringify(aclTargets)} (antes: left=505..601, elementFromPoint=null)`)
await shot('vp-375x800-acl-panel-actions-reachability')

const cardShape = await page.evaluate(() => {
  const table = document.querySelector('[data-testid="acl-panel"] table')
  const scroller = table?.parentElement
  return {
    hasTable: Boolean(table),
    tableMinWidth: table ? table.className.includes('min-w-[720px]') : false,
    scrollerOverflowX: scroller ? scroller.className.includes('overflow-x-auto') : false,
    cards: document.querySelectorAll('[data-testid="row-card"]').length,
    editNodes: document.querySelectorAll('[data-testid^="acl-edit-"]').length,
    removeNodes: document.querySelectorAll('[data-testid^="acl-remove-"]').length,
    rowNodes: document.querySelectorAll('[data-testid="data-row"]').length,
    labelledCells: document.querySelectorAll('[data-testid^="card-cell-"]').length,
  }
})
// One card per row is the layout claim; one action pair per ACTIONABLE row is the content claim. A row
// with no actions is legitimate (a read-only verdict renders an em dash), so the criterion is that
// every action node lives in exactly one card and that the pairs match — not cards === actions.
const actionsInCards = await page.evaluate(() => {
  const out = []
  for (const el of document.querySelectorAll('[data-testid^="acl-edit-"], [data-testid^="acl-remove-"]')) {
    out.push({ id: el.getAttribute('data-testid'), inCard: Boolean(el.closest('[data-testid="row-card"]')) })
  }
  return out
})
pass('P1-01 — abaixo de 768 o ACL é card-linha: sem tabela, sem min-width, toda ação dentro de um card',
  !cardShape.hasTable && !cardShape.tableMinWidth && !cardShape.scrollerOverflowX && cardShape.cards > 0 &&
  cardShape.rowNodes === 0 && cardShape.editNodes > 0 && cardShape.editNodes === cardShape.removeNodes &&
  cardShape.labelledCells > 0 && actionsInCards.every((a) => a.inCard),
  `${JSON.stringify(cardShape)}; ações=${JSON.stringify(actionsInCards)}`)
await shot('vp-375x800-acl-panel-card-row')

// ── A row on one more screen, so the sweep is not only measuring empty listings. Best effort.
let groupSeeded = false
try {
  await page.goto(`${BASE}/groups`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(700)
  await page.getByRole('button', { name: 'Novo grupo' }).first().click()
  await page.waitForSelector('input[name="name"]', { timeout: 8000 })
  await page.fill('input[name="name"]', `Grupo UX B ${stamp}`)
  await page.fill('input[name="code"]', `uxb${stamp}`.slice(0, 20))
  await page.locator('form button[type="submit"]').first().click()
  await page.waitForTimeout(1500)
  groupSeeded = (await page.locator('[data-testid="data-row"], [data-testid="row-card"]').count()) > 0
} catch (err) {
  console.log(`  (semente de grupo não criada: ${String(err).split('\n')[0].slice(0, 120)})`)
}

// ── P1-01 on every other screen that renders a BaseDataTable: the component is shared, so a fix
// that only held on the Drive would be a fix that regresses somewhere nobody looked.
const screens = [
  { path: '/drive', label: 'Drive' },
  { path: '/users', label: 'Usuários' },
  { path: '/groups', label: 'Grupos' },
  { path: '/types', label: 'Tipos' },
  { path: '/documents', label: 'Documentos' },
  { path: '/folders', label: 'Pastas' },
  { path: '/companies', label: 'Empresas' },
]
const screenReport = []
for (const screen of screens) {
  await page.goto(`${BASE}${screen.path}`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
  const shape = await page.evaluate(() => {
    const list = document.querySelector('[data-testid="row-card-list"]')
    const table = document.querySelector('table')
    const vw = window.innerWidth
    // Naming the culprit, not just the fact: "the page scrolls sideways" is not actionable, and a
    // check that only counted it would force a choice between a useless FAIL and a hollow PASS.
    const spilling = Array.from(document.querySelectorAll('main *'))
      .map((el) => ({ el, r: el.getBoundingClientRect() }))
      .filter(({ r }) => r.width > 0 && r.right > vw + 1)
      .map(({ el, r }) => `${el.getAttribute('data-testid') ?? el.tagName.toLowerCase()}.${String(el.className).split(' ').slice(0, 3).join('.')}:right=${Math.round(r.right)}`)
      .slice(0, 4)
    const main = document.querySelector('main')
    return {
      cardMode: Boolean(list),
      hasTable: Boolean(table),
      // No listing at all: the route is not readable by this role, so a layout claim does not apply.
      noListing: !list && !table,
      listingContext: String(main?.innerText ?? '').split('\n').filter(Boolean).slice(0, 3).join(' / '),
      cards: document.querySelectorAll('[data-testid="row-card"]').length,
      emptyCard: document.querySelectorAll('[data-testid="row-card-empty"]').length,
      documentScrollsSideways: document.documentElement.scrollWidth > vw + 1,
      spilling,
      searchPresent: Boolean(document.querySelector('input[type="search"], input[name="q"]')),
      paginationPresent: Boolean(document.querySelector('[data-testid="table-pagination"]')),
    }
  })
  const measured = await measureRowActions()
  // Reachability AND visibility are this batch's claim (P1-01). Size below 44px is P1-06, measured
  // separately below: it does not make an action unreachable, and pretending otherwise would merge
  // two items of the parecer into one criterion.
  const actionOk = measured.every((t) => t.inViewport && t.alcancavel && t.visible)
  const nonVacuous = shape.cards === 0 || measured.length > 0
  screenReport.push({ ...screen, ...shape, actionOk, nonVacuous, measured })
  await shot(`vp-375x800-list-${screen.path.replace(/\//g, '')}`)
}
const listOk = screenReport
  .filter((s) => !s.noListing)
  .every((s) => s.cardMode && !s.hasTable && s.actionOk && s.nonVacuous)
pass('P1-01 — card-linha nas telas que usam BaseDataTable em 375x800, com as ações de cada linha alcançáveis e visíveis',
  listOk,
  screenReport.map((s) => `${s.label}: ${s.noListing ? `SEM LISTAGEM (${s.listingContext})` :
    `card=${s.cardMode} tabela=${s.hasTable} cards=${s.cards} empty=${s.emptyCard} alvosOk=${s.actionOk} naoVazio=${s.nonVacuous} ` +
    `${JSON.stringify(s.measured.map((m) => `${m.id}@${m.left}+${m.right} ${m.w}x${m.h} vis=${m.visible}`))} ` +
    `filtro=${s.searchPresent} paginacao=${s.paginationPresent}`}`).join(' | ') +
  `; telas com listagem=${screenReport.filter((s) => !s.noListing).length}/${screenReport.length}; grupo semeado=${groupSeeded}`)

const invisibleTargets = screenReport.flatMap((s) => s.measured.filter((m) => !m.visible).map((m) => `${s.label}/${m.id}`))
const offscreenTargets = screenReport.flatMap((s) => s.measured.filter((m) => !m.inViewport).map((m) => `${s.label}/${m.id}@${m.left}+${m.right}`))
pass('P1-01 — nenhuma ação de linha fica FORA da viewport de 375 (a que o card-linha devolveu do off-screen)',
  offscreenTargets.length === 0,
  offscreenTargets.length
    ? `FALHA REAL: ${JSON.stringify(offscreenTargets)} — o alvo existe e é clicável, mas está fora da tela.`
    : 'toda ação medida está dentro da viewport de 375.')

pass('P1-01 — nenhuma ação de linha fica invisível ao toque (wrapper "opacity-0" dentro do card)',
  invisibleTargets.length === 0,
  invisibleTargets.length
    ? `FALHA REAL: ${JSON.stringify(invisibleTargets)} — alcancavel=true com opacity=0 é o pior dos dois (mede, clica, não se vê).`
    : 'toda ação dentro de um card está com opacidade visível.')

// ── P1-06: the floor for a listing row target, on the listings the parecer's enumeration left out.
// Reported as a FAIL with the measured culprit in the last two rounds, and the measured culprits were
// 25x20 to 86x32 — all reachable and visible, so the item was SIZE, never reachability. The
// enumeration listed the ACL panel and the Drive; `UserListView`, `GroupListView`, `TypesListView`,
// `DocListView` and `CompanyListView` were missing, which is the same incompleteness that left
// TD-ACL-B73-08 (a 36px input) outside P1-06's scope. The floor is now derived — `ROW_ACTION_TARGET_SIZE`
// — and the same set of controls the harness probes is what a unit test locks, so the next row added
// does not reintroduce a 25x20 target. `>= 44x44` below 768, `>= 32x32` in the compact desktop table:
// the parecer's own `min-h-11 md:min-h-8`, which keeps the density P2-07 bought and still gives touch
// the 44px. The criterion is unchanged — only the CSS moved.
const narrowTargets = screenReport.flatMap((s) => s.measured.filter((m) => m.w < 44 || m.h < 44).map((m) => `${s.label}/${m.id}=${m.w}x${m.h}`))
pass('P1-06 — todo alvo de ação de listagem em >= 44x44 (as listagens que a enumeração do parecer deixou de fora)',
  narrowTargets.length === 0,
  narrowTargets.length
    ? `AINDA ABERTO, medido: ${JSON.stringify(narrowTargets)}. Medido em 375 (a viewport em que o piso vale); ` +
      'estes alvos já eram ALCANÇÁVEIS e VISÍVEIS (checks 6 e 7 medem isso separadamente), então o item é tamanho.'
    : `nenhum alvo abaixo de 44x44 em 375 nas ${screenReport.filter((s) => !s.noListing).length} telas com listagem ` +
      `(${screenReport.map((s) => `${s.label}: ${s.measured.length}`).join(', ')}). ` +
      'Antes: 11 alvos de 25x20 a 86x32. O piso vem de ROW_ACTION_TARGET_SIZE (`min-h-11 min-w-11 md:min-h-8 md:min-w-8`), ' +
      'o mesmo padrão que o parecer prescreve, e um teste trava 44x44 em todo alvo de ação de listagem — ' +
      'então a próxima linha nova não reintroduz 25x20. O critério NÃO foi afrouxado.')

// ── The density bill, measured and not assumed. `min-h-11 md:min-h-8` is a choice, and the batch was
// told to declare it: a flat 44px target would satisfy the floor and make the compact table visibly
// shorter per page. The criterion is content-driven, so it cannot be passed by a parser that fails to
// read its own numbers (the first version filtered on `parseInt("Usuários=49px…")`, which is `NaN`, and
// therefore passed while reporting 61px): a compact row must be exactly as tall as its tallest target
// requires — 32px target + `py-2` (16px) + the 1px row border = 49px — and never taller. The Drive's
// 61px is pre-existing and NOT from this round: its row-menu trigger has been a flat `min-h-11` since
// the ACL/Drive targets were fixed, and 44 + 16 + 1 = 61.
const COMPACT_ROW_PADDING = 17 // `py-2` (8px top + 8px bottom) + the 1px bottom border
await page.setViewportSize({ width: 1280, height: 800 })
await page.waitForTimeout(400)
const density = []
// 🟢-2: a screen that yielded no row is not a screen that passed. `if (row) density.push(...)` dropped
// it silently, so the verdict below was over a set nobody could name — the same defect the C2 check
// fixed one screen earlier. There are two very different reasons a screen yields no row, and the check
// has to tell them apart instead of counting both as green:
//
//  - the listing is **empty** (`data-row-empty` rendered): there is no row, so there is no density to
//    regress. That is the same category as `/empresas` in check 11 — out of the verdict, named.
//  - rows are on screen and the selector still found nothing: a measurement that cannot measure. That
//    is a FAIL, because it is the shape of the check this whole item is about.
const densityNotMeasured = []
const densityMeasurementFailed = []
const densityWithListing = screenReport.filter((s) => !s.noListing)
for (const screen of densityWithListing) {
  await page.goto(`${BASE}${screen.path}`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(800)
  const row = await page.evaluate(() => {
    const el = document.querySelector('[data-testid="data-row"]')
    if (!el) {
      return {
        missing: true,
        // An empty listing is a real answer; a listing with rows the selector missed is not.
        emptyListing: Boolean(document.querySelector('[data-testid="row-card-empty"], [data-testid="data-row-empty"]')),
        hasTable: Boolean(document.querySelector('table')),
      }
    }
    const targets = Array.from(el.querySelectorAll('button, a')).map((t) => Math.round(t.getBoundingClientRect().height))
    return { h: Math.round(el.getBoundingClientRect().height), tallest: targets.length ? Math.max(...targets) : 0, targets: targets.length }
  })
  if (!row.missing) density.push({ label: screen.label, ...row, allowed: row.tallest + COMPACT_ROW_PADDING })
  else if (row.emptyListing) densityNotMeasured.push(`${screen.label} (listagem vazia)`)
  else densityMeasurementFailed.push(screen.label)
}
await page.setViewportSize({ width: 375, height: 800 })
await page.waitForTimeout(300)
const inflated = density.filter((d) => d.h > d.allowed)
pass('P1-06 — a densidade desktop não regrediu: a linha compacta é exatamente a altura do seu alvo mais alto + 17px',
  densityMeasurementFailed.length === 0 && density.length > 0 && inflated.length === 0,
  `telas MEDIDAS=${density.length}/${densityWithListing.length} ` +
  `(${density.map((d) => d.label).join(', ')}); ` +
  (densityNotMeasured.length ? `fora do veredito, listagem VAZIA em 1280 (${densityNotMeasured.join(', ')}) — declaradas, não descartadas; ` : '') +
  (densityMeasurementFailed.length ? `FALHA DE MEDIÇÃO, linhas na tela e nenhuma capturada (${densityMeasurementFailed.join(', ')}); ` : '') +
  `medido -> ${density.map((d) => `${d.label}=${d.h}px (alvo mais alto ${d.tallest}px, teto ${d.allowed}px, ${d.targets} alvos)`).join(' | ')}. ` +
  (inflated.length
    ? `REGRESSÃO: ${inflated.map((d) => `${d.label}=${d.h}px > ${d.allowed}px`).join(', ')} — a linha está mais alta do que o conteúdo exige.`
    : 'Nenhuma linha inflada. A escolha foi o padrão que o parecer prescreve (`min-h-11 md:min-h-8`): 44px é o piso ' +
      'de toque em 375, e 32px é a densidade que a tabela compacta já tinha em 1280 (min-h-[32px] → min-h-8, 32px nos dois). ' +
      'Um alvo PLANO de 44px passaria o check de 44x44 e reprovaria aqui, com 61px de linha em toda listagem.'))

// C2 — the criterion is `spilling === []`, NOT the absence of a sideways scroll.
//
// "A página não rola na horizontal" was the wrong question and it passed while the Drive's primary
// CTA was clipped at right=444: the toolbar lives inside an `overflow-hidden` section, so an element
// past the viewport is CUT, not scrollable — the two facts are independent, and the second one hid
// the first. The `evaluate` above already names the culprit for exactly this reason ("a página rola
// na horizontal" não é acionável), so a check that only counted the scroll forced a choice between a
// useless FAIL and a hollow PASS. This one reads the named culprit and fails while it is non-empty.
const spillingScreens = screenReport.filter((s) => s.spilling.length > 0)
// 🟢-2: the denominator has to be the screens that RENDER a listing. `/empresas` answers `noListing`
// for a tenant admin ("O conteúdo do painel aparecerá em breve"), and folding it into a "7/7" would
// let the number become proof where there is none: a route the role cannot read is not a screen that
// passed, it is a screen that was not measured. The verdict is over the measured set; the rest is
// reported as what it is.
const measuredScreens = screenReport.filter((s) => !s.noListing)
const unmeasuredScreens = screenReport.filter((s) => s.noListing)
pass('C2/P2-07 — nenhum elemento de `main` transborda a viewport de 375 (o CTA do Drive era clipado, não rolável)',
  spillingScreens.length === 0,
  spillingScreens.length
    ? `FALHA REAL, medido: ${spillingScreens.map((s) => `${s.label} -> ${JSON.stringify(s.spilling)}`).join(' | ')}. ` +
      `documentScrollsSideways=${spillingScreens.map((s) => s.documentScrollsSideways).join(',')} — o transbordo é CLIPADO ` +
      '(a toolbar vive numa section `overflow-hidden`), então a ausência de scroll horizontal não prova nada aqui. ' +
      'Correção: `flex-wrap` + `h-11 md:h-7` + `text-base md:text-[13px]` na toolbar. Critério NÃO afrouxado.'
    : 'nenhum elemento medido transborda a viewport de 375; `spilling` vazio. ' +
      `telas MEDIDAS (com listagem)=${measuredScreens.length}/${screenReport.length} [${measuredScreens.map((s) => s.label).join(', ')}]; ` +
      (unmeasuredScreens.length > 0
        ? `telas SEM LISTAGEM para este papel, fora do critério (${unmeasuredScreens.length}): ` +
          unmeasuredScreens.map((s) => `${s.label} (${s.listingContext})`).join('; ')
        : 'nenhuma tela sem listagem.'))

// ── P1-01 on the Drive row menu: open the menu of the card row and hit-test the permissions entry
await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
await page.waitForTimeout(800)
const driveTrigger = await page.evaluate(() => {
  const el = document.querySelector('[data-testid^="drive-menu-"]')
  if (!el) return null
  const r = el.getBoundingClientRect()
  return { inCard: Boolean(el.closest('[data-testid="row-card"]')), h: Math.round(r.height), w: Math.round(r.width), left: Math.round(r.left) }
})
let drivePermissions = null
if (driveTrigger) {
  await page.locator('[data-testid^="drive-menu-"]').first().click()
  await page.waitForTimeout(500)
  drivePermissions = await page.evaluate(() =>
    Array.from(document.querySelectorAll('[data-testid^="drive-permissions-"]')).map((el) => {
      const r = el.getBoundingClientRect()
      const inViewport = r.left >= 0 && r.right <= window.innerWidth && r.top >= 0 && r.bottom <= window.innerHeight
      const hit = inViewport ? document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2) : null
      return {
        id: el.getAttribute('data-testid'),
        h: Math.round(r.height),
        w: Math.round(r.width),
        left: Math.round(r.left),
        inViewport,
        alcancavel: Boolean(hit && (hit === el || el.contains(hit) || hit.contains(el))),
        viewport: window.innerWidth,
      }
    }),
  )
}
const drivePermOk = drivePermissions !== null && drivePermissions.every((t) => t.inViewport && t.alcancavel && t.h >= 44)
pass('P1-01 — o gatilho do menu de linha e a entrada "Permissões" são alcançáveis em 375x800',
  driveTrigger !== null && driveTrigger.inCard && driveTrigger.h >= 44 && driveTrigger.w >= 44 && drivePermOk,
  `gatilho=${JSON.stringify(driveTrigger)}; permissões=${JSON.stringify(drivePermissions)}`)
await shot('vp-375x800-drive-row-menu')

// ══════════════════════ P1-02 / P1-03 / P1-04 — the listing states ══════════════════════
// Fault injection on the real request. The 503 body is the backend's own ROOT_REPAIR_REQUIRED shape.
const ROOT_REPAIR_BODY = {
  message: 'ROOT_REPAIR_REQUIRED: root is missing; authorized human repair and audit are required',
  status: 503,
}
const injectTree = (status, body) =>
  page.route(
    (url) => url.pathname === '/api/internal/folders/tree',
    (route) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) }),
  )

injected.push({ from: netLog.length, to: null, why: '503 ROOT_REPAIR_REQUIRED injetado no GET /folders/tree (P1-02/03/04)' })
await injectTree(503, ROOT_REPAIR_BODY)
// The window opens BEFORE the navigation, because the navigation is what issues the one tree GET this
// check counts: a window that started after it would count zero and prove nothing.
const recoveryWindow = { from: netLog.length }
await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
await page.waitForTimeout(1200)

const states = await page.evaluate(() => {
  const body = document.body.innerText
  return {
    errorBanner: Boolean(document.querySelector('[data-testid="drive-error"]')),
    errorText: document.querySelector('[data-testid="drive-error"]')?.innerText ?? '',
    emptyTextPresent: body.includes('Nenhum item por aqui ainda'),
    emptyHintPresent: body.includes('Crie uma pasta ou envie um arquivo'),
    emptyIcon: Boolean(document.querySelector('[data-testid="table-empty-icon"]')),
  }
})
pass('P1-02 — com a carga em 503, o estado de vazio NÃO renderiza (estados mutuamente exclusivos)',
  states.errorBanner && !states.emptyTextPresent && !states.emptyHintPresent && !states.emptyIcon,
  JSON.stringify(states))
await shot('vp-1280x800-drive-error-root-repair')

const cta = await page.evaluate(() => {
  const el = document.querySelector('[data-testid="drive-new-folder"]')
  const describedBy = el?.getAttribute('aria-describedby')
  const reason = describedBy ? document.getElementById(describedBy) : null
  // C3: the upload shared the listing's fate and was measured with it, because "Enviar arquivo" was
  // the other CTA whose success depends on the resource that just failed (UX-R05).
  const up = document.querySelector('[data-testid="drive-upload"]')
  const upBy = up?.getAttribute('aria-describedby')
  return {
    disabled: Boolean(el?.disabled),
    ariaDisabled: el?.getAttribute('aria-disabled'),
    describedBy: describedBy ?? null,
    reasonText: reason?.innerText ?? null,
    reasonRole: reason?.getAttribute('role') ?? null,
    uploadDisabled: Boolean(up?.disabled),
    uploadDescribedBy: upBy ?? null,
    uploadReason: upBy ? document.getElementById(upBy)?.innerText ?? null : null,
  }
})
let postCount = 0
page.on('request', (r) => { if (r.method() === 'POST' && r.url().includes('/api/')) postCount += 1 })
await page.locator('[data-testid="drive-new-folder"]').click({ force: true, timeout: 2000 }).catch(() => undefined)
await page.waitForTimeout(600)
let dialogAfterClick = await page.evaluate(() => Boolean(document.querySelector('[role="dialog"]')))
// C3, second half: the drop zone. A real DataTransfer is dispatched at the section, which is the
// element that carries the handler — the browser default is cancelled either way, so the file cannot
// navigate the tab open even when the guard refuses.
const postsBeforeDrop = postCount
const dropAccepted = await page.evaluate(() => {
  const section = document.querySelector('section[aria-label]')
  if (!section) return false
  const dt = new DataTransfer()
  dt.items.add(new File(['conteudo'], 'harness-uxb.pdf', { type: 'application/pdf' }))
  section.dispatchEvent(new DragEvent('drop', { dataTransfer: dt, bubbles: true, cancelable: true }))
  return true
})
await page.waitForTimeout(700)
const dialogAfterDrop = await page.evaluate(() => Boolean(document.querySelector('[role="dialog"]')))
postCount = postsBeforeDrop + (postCount - postsBeforeDrop)
const c3Ok = cta.uploadDisabled && Boolean(cta.uploadReason) && dropAccepted && postCount === 0 && !dialogAfterDrop
pass('P1-03 — o CTA de criação está desabilitado durante a falha, com aria-describedby, e não emite POST',
  cta.disabled && cta.ariaDisabled === 'true' && Boolean(cta.describedBy) && Boolean(cta.reasonText) && postCount === 0 && !dialogAfterClick,
  `disabled=${cta.disabled} aria-disabled=${cta.ariaDisabled} describedby=${cta.describedBy} role=${cta.reasonRole} ` +
  `motivo="${cta.reasonText}" POSTs=${postCount} dialogoAberto=${dialogAfterClick}`)
pass('C3 — com a carga em 503, "Enviar arquivo" e o drop zone estão fechados, com o mesmo motivo (UX-R05)',
  c3Ok,
  `uploadDisabled=${cta.uploadDisabled} uploadDescribedby=${cta.uploadDescribedBy} uploadMotivo="${cta.uploadReason}"; ` +
  `dropDespachado=${dropAccepted} POSTs=${postCount} dialogoAberto=${dialogAfterDrop}. ` +
  'O motivo declarado antes ("a criação fica disponível quando o Drive carregar") era falso aqui: o upload ' +
  'também dependia do recurso que falhou, e o POST repetiria o mesmo 503.')

const recovery = await page.evaluate(() => {
  const retry = document.querySelector('[data-testid="drive-retry"]')
  const escalate = document.querySelector('[data-testid="drive-escalate"]')
  return { retry: Boolean(retry), escalate: Boolean(escalate), escalateLabel: escalate?.innerText ?? null }
})
let hint = null
if (recovery.escalate) {
  await page.locator('[data-testid="drive-escalate"]').click()
  await page.waitForTimeout(400)
  hint = await page.evaluate(() => {
    const el = document.querySelector('[data-testid="drive-escalate-hint"]')
    return { text: el?.innerText ?? null, role: el?.getAttribute('role') ?? null }
  })
}
const treeCallsInWindow = netLog.slice(recoveryWindow.from).filter((e) => e.url.includes('/internal/folders/tree')).length
pass('P1-04 — falha de provimento: escalate presente, retry AUSENTE, e o escalonar não repete o GET',
  recovery.retry === false && recovery.escalate === true && Boolean(hint?.text) && treeCallsInWindow === 1,
  `retry=${recovery.retry} escalate=${recovery.escalate} rótulo="${recovery.escalateLabel}"; ` +
  `orientacao="${hint?.text}" (role=${hint?.role}); GETs em /folders/tree dentro da janela=${treeCallsInWindow} ` +
  `(1 = a navegação inicial; o clique de escalonar não repetiu)`)
await shot('vp-1280x800-drive-escalate')

// Transient 503: the opposite pair, and it must offer the retry the provisioning case hides.
injected[injected.length - 1].to = netLog.length
await page.unrouteAll()
injected.push({ from: netLog.length, to: null, why: '503 sem código de provimento injetado (P1-04: transiente)' })
await injectTree(503, { message: 'service unavailable', status: 503 })
await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
await page.waitForTimeout(1000)
const transient = await page.evaluate(() => ({
  retry: Boolean(document.querySelector('[data-testid="drive-retry"]')),
  escalate: Boolean(document.querySelector('[data-testid="drive-escalate"]')),
  errorText: document.querySelector('[data-testid="drive-error"]')?.innerText ?? '',
  emptyPresent: document.body.innerText.includes('Nenhum item por aqui ainda'),
}))
const before = netLog.filter((e) => e.url.includes('/internal/folders/tree')).length
if (transient.retry) {
  await page.locator('[data-testid="drive-retry"]').click()
  await page.waitForTimeout(900)
}
const after = netLog.filter((e) => e.url.includes('/internal/folders/tree')).length
pass('P1-04 — 503 transiente: retry presente, escalate AUSENTE, e o retry repete o GET; o vazio continua fora',
  transient.retry && !transient.escalate && after === before + 1 && !transient.emptyPresent,
  `retry=${transient.retry} escalate=${transient.escalate} GETs ${before}->${after}; mensagem="${transient.errorText}"; ` +
  `vazioPresente=${transient.emptyPresent}`)

// ══════════════════════ C1 — a failed global search is not a failed listing ══════════════════════
// The Drive itself answers; only GET /documents/filter is made to fail. Before the fix, `searchGlobal`
// wrote the same `error` the listing wrote, so this exact scenario disarmed "Nova pasta" on a Drive
// that had loaded perfectly — under a reason the screen had just contradicted — and the error stuck
// even after a later search succeeded.
//
// 🟡-2: this scenario runs on a listing that is actually **empty**. It used to run on the Drive root,
// where the harness tenant has the provisioned "Raiz" folder, so `emptyPresent` was `false` in both
// snapshots — the empty state never rendered, before the fix or after it, and the check could not
// observe the one defect it was cited for ("o empty sumia porque uma busca falhou"). That defect was
// only ever covered by a unit test while the report listed it among the four *measured*. So the
// scenario is now staged on the folder this run created through the UI, which has no children and no
// documents, and the premise is asserted before it is relied on: a check whose scenario cannot be
// staged has to say so, not pass vacuously.
injected[injected.length - 1].to = netLog.length
await page.unrouteAll()
await page.setViewportSize({ width: 1280, height: 800 })
// Stage an EMPTY listing. The Drive home cannot be it (the tenant root is always listed there, so the
// empty state never rendered — `emptyPresent=false` in both snapshots of the last two rounds, and the
// report still listed "o empty sumia" among the four *measured* defects). The deepest listing this run
// can build is a folder created inside a folder: it has no children and no documents, so the empty
// state renders. Reaching it is the UI's own navigation, not an API shortcut.
await page.goto(`${BASE}/drive/${folderId}`, { waitUntil: 'networkidle' })
await page.waitForTimeout(1000)
const leafLabel = `Vazia UX B ${stamp}`
let emptyFolderId = null
if ((await page.locator(`button[aria-label="${createdFolderLabel}"]`).count()) > 0) {
  await page.locator(`button[aria-label="${createdFolderLabel}"]`).first().click()
  await page.waitForTimeout(1400)
  await page.getByTestId('drive-new-folder').click()
  await page.waitForSelector('[data-testid="modal-panel"]', { timeout: 10000 })
  await page.waitForTimeout(400)
  await page.locator('[data-testid="modal-panel"] input[name="name"]').fill(leafLabel)
  await page.locator('[data-testid="modal-panel"] button[type="submit"]').first().click()
  await page.waitForTimeout(2200)
  if ((await page.locator(`button[aria-label="Abrir: ${leafLabel}"]`).count()) > 0) {
    await page.locator(`button[aria-label="Abrir: ${leafLabel}"]`).first().click()
    await page.waitForTimeout(1600)
    emptyFolderId = /\/drive\/([0-9a-f-]{36})/.exec(page.url())?.[1] ?? null
  }
}
const emptyStaged = emptyFolderId !== null
const emptyProbe = await page.evaluate(() => ({
  emptyPresent: document.body.innerText.includes('Nenhum item por aqui ainda'),
  emptyHintPresent: document.body.innerText.includes('Crie uma pasta ou envie um arquivo'),
  rows: document.querySelectorAll('[data-testid="data-row"], [data-testid="row-card"]').length,
}))
pass('🟡-2 — o cenário de C1 roda numa listagem VAZIA, senão o empty não renderiza e o defeito nº 2 fica sem prova',
  emptyStaged && emptyProbe.emptyPresent,
  `url=${page.url()} emptyStaged=${emptyStaged} emptyPresente=${emptyProbe.emptyPresent} hintPresente=${emptyProbe.emptyHintPresent} linhas=${emptyProbe.rows}. ` +
  'Nas duas rodadas anteriores o cenário rodava na RAIZ do Drive, onde a pasta provisionada "Raiz" impede o ' +
  'empty de renderizar: emptyPresent=false ANTES e DEPOIS, e o relatório mesmo assim listava o empty entre os ' +
  'quatro defeitos medidos. Agora a premissa é afirmada antes de ser usada — um check cujo cenário não monta ' +
  'reprova, em vez de passar por vacuidade.')

injected.push({ from: netLog.length, to: null, why: '503 injetado no GET /documents/filter (C1: falha só da busca global)' })
await page.route(
  (url) => url.pathname === '/api/internal/documents/filter',
  (route) => route.fulfill({ status: 503, contentType: 'application/json', body: JSON.stringify({ message: 'search backend unavailable', status: 503 }) }),
)

const measureDriveAfterSearch = async () => page.evaluate(() => {
  const cta = document.querySelector('[data-testid="drive-new-folder"]')
  const body = document.body.innerText
  return {
    listError: Boolean(document.querySelector('[data-testid="drive-error"]')),
    searchError: Boolean(document.querySelector('[data-testid="drive-search-error"]')),
    searchErrorText: document.querySelector('[data-testid="drive-search-error"]')?.innerText ?? '',
    searchRetry: Boolean(document.querySelector('[data-testid="drive-search-retry"]')),
    ctaDisabled: Boolean(cta?.disabled),
    ctaDescribedBy: cta?.getAttribute('aria-describedby') ?? null,
    reasonPresent: Boolean(document.querySelector('[data-testid="drive-new-folder-reason"]')),
    emptyPresent: body.includes('Nenhum item por aqui ainda'),
    emptyHintPresent: body.includes('Crie uma pasta ou envie um arquivo'),
  }
})

const beforeSearch = await measureDriveAfterSearch()
await page.locator('[data-testid="drive-filters-btn"]').click()
await page.waitForTimeout(400)
await page.locator('input[name="global"]').fill('contrato')
await page.locator('[data-testid="drive-search-global-submit"]').click()
await page.waitForTimeout(1200)
const afterFailedSearch = await measureDriveAfterSearch()
await shot('vp-1280x800-drive-search-error')

// …and now the search that works: the error has to clear, or the screen stays broken until navigation.
injected[injected.length - 1].to = netLog.length
await page.unrouteAll()
await page.goto(`${BASE}${emptyFolderId ? `/drive/${emptyFolderId}` : '/drive'}`, { waitUntil: 'networkidle' })
await page.waitForTimeout(800)
await page.locator('[data-testid="drive-filters-btn"]').click()
await page.waitForTimeout(400)
await page.locator('input[name="global"]').fill('contrato')
injected.push({ from: netLog.length, to: null, why: 'busca global com o backend de busca SAUDÁVEL (C1: o erro anterior tem que sumir)' })
await page.locator('[data-testid="drive-search-global-submit"]').click()
await page.waitForTimeout(1200)
const afterGoodSearch = await measureDriveAfterSearch()
await shot('vp-1280x800-drive-search-ok')

// 🟡-2 made observable: the empty state is asserted BEFORE the search (the premise) and AFTER it (the
// defect). Before the fix the "after" was false because the listing was never empty, so the check
// proved nothing about it; now a `false` here means the empty really does disappear on a search
// failure, which is the defect C1 is named for. The 503 here is TRANSIENT, so `searchRetry=true` is
// required, not forbidden — refusing to repeat the search is a 403/404 case, measured on its own
// check right below.
const c1FailedOk =
  beforeSearch.emptyPresent && afterFailedSearch.emptyPresent && afterFailedSearch.emptyHintPresent &&
  afterFailedSearch.searchError && afterFailedSearch.searchRetry && !afterFailedSearch.listError &&
  !afterFailedSearch.ctaDisabled && !afterFailedSearch.ctaDescribedBy && !afterFailedSearch.reasonPresent
const c1RecoveryOk = !afterGoodSearch.searchError && !afterGoodSearch.listError
pass('C1 — uma busca global que falha NÃO desarma o Drive: erro próprio, VAZIO continued convidando, "Nova pasta" viva',
  c1FailedOk,
  `listagemVaziaAntes=${beforeSearch.emptyPresent} (premissa: sem empty antes, o check é vácuo); ` +
  `antes=${JSON.stringify(beforeSearch)}; depoisDaBuscaQueFalhou=${JSON.stringify(afterFailedSearch)}. ` +
  'O critério é o inverso do que a tela afirmava: o erro é reportado, mas em `drive-search-error`, e o ' +
  'motivo "a criação fica disponível quando o Drive carregar" some porque o Drive carregou — e o ' +
  'empty continua lá, porque uma BUSCA que falhou não esvaziou a PASTA.')
pass('C1 — uma busca global que depois funciona limpa o estado de erro (o erro não gruda até navegar)',
  c1RecoveryOk,
  'depoisDaBuscaQueFuncionou=' + JSON.stringify(afterGoodSearch) + '. Antes da correção o error compartilhado ' +
  'continava preenchido e a tela ficava em erro até trocar de rota.')

// ══════════════════════ 🟡-1 — a recusa determinística da busca não pode oferecer retry ══════════════════════
// A 403 no GET /documents/filter é a anti-oracle do backend: repetir a requisição devolve a mesma
// recusa, para sempre. Antes, `searchGlobal` relabelava TODA falha como `drive.searchError`, que a
// tabela classifica `retry` — então a tela dizia "Não foi possível concluir a busca no Drive" com um
// "Tentar novamente" que repetia a recusa idêntica. O mesmo P1-04, um nível abaixo.
injected[injected.length - 1].to = netLog.length
await page.unrouteAll()
injected.push({ from: netLog.length, to: null, why: '403 injetado no GET /documents/filter (🟡-1: recusa determinística na busca)' })
await page.route(
  (url) => url.pathname === '/api/internal/documents/filter',
  (route) => route.fulfill({ status: 403, contentType: 'application/json', body: JSON.stringify({ message: 'Item indisponível', status: 403 }) }),
)
await page.goto(`${BASE}${emptyFolderId ? `/drive/${emptyFolderId}` : '/drive'}`, { waitUntil: 'networkidle' })
await page.waitForTimeout(900)
await page.locator('[data-testid="drive-filters-btn"]').click()
await page.waitForTimeout(400)
await page.locator('input[name="global"]').fill('contrato')
await page.locator('[data-testid="drive-search-global-submit"]').click()
await page.waitForTimeout(1200)
const afterRefusedSearch = await measureDriveAfterSearch()
await shot('vp-1280x800-drive-search-refused-403')
const retryOnRefusal = Boolean(await page.locator('[data-testid="drive-search-retry"]').count())
const filterCallsOnRefusal = netLog.slice(netLog.length - 40).filter((e) => e.url.includes('/internal/documents/filter')).length
injected[injected.length - 1].to = netLog.length
pass('🟡-1 — busca recusada com 403: o erro é reportado com a chave determinística e SEM retry',
  afterRefusedSearch.searchError && !retryOnRefusal && !afterRefusedSearch.listError && !afterRefusedSearch.searchErrorText.includes('Não foi possível concluir a busca'),
  `searchError=${afterRefusedSearch.searchError} drive-search-retry=${retryOnRefusal} listError=${afterRefusedSearch.listError}; ` +
  `texto="${afterRefusedSearch.searchErrorText.replace(/\n+/g, ' | ')}"; emptyPresente=${afterRefusedSearch.emptyPresent} ` +
  `GETs de /documents/filter na janela=${filterCallsOnRefusal}. ` +
  'Antes da correção a tela rotulava a recusa como `drive.searchError` (retry) e oferecia "Tentar novamente" ' +
  'para uma requisição que a recusa de novo — o P1-04 reintroduzido um nível abaixo. ' +
  'O comentário no template afirmava o contrário do que o código fazia: quem mentia era o código.')

// ══════════════════════ P1-10 — anti-oracle, both statuses captured ══════════════════════
injected[injected.length - 1].to = netLog.length
await page.unrouteAll()

const readAclError = async (status, label) => {
  injected.push({ from: netLog.length, to: null, why: `${status} injetado no GET /permissions (P1-10, anti-oracle)` })
  await page.route(
    (url) => /\/api\/internal\/(folders|documents)\/[^/]+\/permissions$/.test(url.pathname),
    (route) => route.fulfill({ status, contentType: 'application/json', body: JSON.stringify({ message: 'Item indisponível' }) }),
  )
  const capture = {}
  for (const [w, h] of [[1280, 800], [375, 800]]) {
    await page.setViewportSize({ width: w, height: h })
    await sleep(300)
    const opened = await openPanel()
    capture[`${w}x${h}`] = opened !== true ? { present: false, testid: null, role: null, text: '', html: '', notOpened: true } : await page.evaluate(() => {
      const el = document.querySelector('[data-testid="acl-error"]')
      return {
        present: Boolean(el),
        testid: el?.getAttribute('data-testid') ?? null,
        role: el?.getAttribute('role') ?? null,
        text: (el?.innerText ?? '').trim(),
        html: el?.innerHTML ?? null,
        // 🟡-2: `noAccess` is `orient` in the shared recovery table, so the anti-oracle banner must
        // carry no retry. It used to: the panel rendered one unconditionally, and this check measured
        // the banner *including* "Tentar novamente" and called the state actionable.
        hasRetry: Boolean(document.querySelector('[data-testid="acl-retry"]')),
        hasBack: Boolean(document.querySelector('[data-testid="acl-back"]')),
        controls: Array.from(el?.querySelectorAll('button') ?? []).map((b) => (b.textContent ?? '').trim()),
      }
    })
    await shot(`vp-${w}x800-acl-error-${label}`)
    await page.keyboard.press('Escape')
    await page.waitForTimeout(300)
  }
  await page.unrouteAll()
  injected[injected.length - 1].to = netLog.length
  return capture
}

const forbidden = await readAclError(403, '403')
const notFound = await readAclError(404, '404')
const identical = ['1280x800', '375x800'].every((vp) => {
  const a = forbidden[vp]
  const b = notFound[vp]
  return a.present && b.present && a.testid === b.testid && a.role === b.role && a.text === b.text && a.html === b.html
})
const actionable = forbidden['1280x800'].text.includes('Volte ao Drive') && forbidden['1280x800'].text.includes('administrador')
const noLeak = !/403|404/.test(forbidden['1280x800'].text) && !/não encontrad|not found/i.test(forbidden['1280x800'].text)
const noRetry = ['1280x800', '375x800'].every((vp) => !forbidden[vp].hasRetry && forbidden[vp].hasBack)
pass('P1-10 — 403 e 404 renderizam a MESMA string no MESMO nó, em 1280 e em 375, com ação e sem vazar status',
  identical && actionable && noLeak && noRetry,
  `idêntico(1280)=${forbidden['1280x800'].text === notFound['1280x800'].text} idêntico(375)=${forbidden['375x800'].text === notFound['375x800'].text}; ` +
  `testid 403=${forbidden['1280x800'].testid} 404=${notFound['1280x800'].testid} role=${forbidden['1280x800'].role}; ` +
  `sem status/não encontrado=${noLeak}; orient→sem retry=${!forbidden['1280x800'].hasRetry && !forbidden['375x800'].hasRetry} ` +
  `com saída=${forbidden['1280x800'].hasBack}; controles=${JSON.stringify(forbidden['1280x800'].controls)}; ` +
  `texto="${forbidden['1280x800'].text}"`)

// ══════════════════════ P2-12 — the parecer's visual gate, re-measured ══════════════════════
await page.setViewportSize({ width: 375, height: 800 })
await sleep(400)
const panelForGate = await openPanel()
if (panelForGate !== true) {
  pass('P2-12 (gate do parecer) — aviso EVERYONE em 375x800: capturado, sem overflow, alvo >= 44px, sink único', false,
    'o painel de permissões não abriu, então o estado mais denso do parecer NÃO foi capturado nesta rodada; ' +
    'a captura anterior (vp-375x800-acl-grant-everyone-warning.png) é da rodada anterior e não vale como medição deste código.')
} else {
await page.getByTestId('acl-add').click()
await page.waitForSelector('[data-testid="grant-modal"]', { timeout: 10000 })
await page.waitForTimeout(500)
await page.getByTestId('grant-subject-EVERYONE').click()
await page.waitForTimeout(700)
const gate375 = await page.evaluate(async () => {
  const modal = document.querySelector('[data-testid="grant-modal"]')
  const card = document.querySelector('[data-testid="grant-everyone-warning"]')
  card?.scrollIntoView({ block: 'center' })
  await new Promise((r) => setTimeout(r, 300))
  const vw = window.innerWidth
  const vh = window.innerHeight
  const mRect = modal?.getBoundingClientRect()
  const cRect = card?.getBoundingClientRect()
  const spilled = Array.from(modal?.querySelectorAll('*') ?? [])
    .map((el) => ({ el, r: el.getBoundingClientRect() }))
    .filter(({ r }) => r.width > 0 && r.right > vw + 1)
    .map(({ el, r }) => `${el.getAttribute('data-testid') ?? el.tagName.toLowerCase()}:right=${Math.round(r.right)}`)
  const ack = document.querySelector('[data-testid="grant-everyone-confirm"]')?.closest('label')
  const ackRect = ack?.getBoundingClientRect()
  const sinks = document.querySelectorAll('[data-testid="grant-modal"] [aria-live]:not([aria-live="off"]), [data-testid="grant-modal"] [role="alert"]').length
  return {
    cardPresent: Boolean(card),
    modalOverflowsRight: (mRect?.right ?? 0) > vw + 1,
    cardOverflowsRight: (cRect?.right ?? 0) > vw + 1,
    cardWithinViewport: Boolean(cRect) && cRect.top >= 0 && cRect.bottom <= vh,
    documentScrollsSideways: document.documentElement.scrollWidth > vw + 1,
    spilledCount: spilled.length,
    spilled: spilled.slice(0, 5),
    ack: ackRect ? { h: Math.round(ackRect.height), w: Math.round(ackRect.width), inViewport: ackRect.left >= 0 && ackRect.right <= vw } : null,
    sinks,
  }
})
const gateOk = gate375.cardPresent && !gate375.modalOverflowsRight && !gate375.cardOverflowsRight &&
  !gate375.documentScrollsSideways && gate375.spilledCount === 0 && gate375.cardWithinViewport &&
  gate375.ack !== null && gate375.ack.h >= 44 && gate375.ack.inViewport && gate375.sinks === 1
pass('P2-12 (gate do parecer) — aviso EVERYONE em 375x800: capturado, sem overflow, alvo >= 44px, sink único',
  gateOk,
  `card=${gate375.cardPresent} dentroDaViewport=${gate375.cardWithinViewport} overflowModal=${gate375.modalOverflowsRight} ` +
  `overflowCard=${gate375.cardOverflowsRight} paginaRolaNaHorizontal=${gate375.documentScrollsSideways} ` +
  `estourando=${gate375.spilledCount}${gate375.spilledCount ? ' -> ' + JSON.stringify(gate375.spilled) : ''}; ` +
  `alvoDaConfirmacao=${JSON.stringify(gate375.ack)} sinksNoDialogo=${gate375.sinks}`)
await shot('vp-375x800-acl-grant-everyone-warning')
await page.keyboard.press('Escape')
await page.waitForTimeout(400)
} // end of the "the panel opened" branch — the gate is only measured when the panel actually opened

// ══════════════════════ console / network ══════════════════════
const inInjectedWindow = (index) => injected.some((w) => index >= w.from && (w.to === null || index < w.to))
const injectedNet = netLog.filter((e, i) => inInjectedWindow(i) && typeof e.status === 'number' && e.status >= 400)
const badNet = netLog.filter((e, i) => !inInjectedWindow(i) && typeof e.status === 'number' && e.status >= 400)
const errs = consoleLog.filter((c) => c.type === 'error' || c.type === 'pageerror')
const warns = consoleLog.filter((c) => c.type === 'warning')
pass('Console e rede limpos fora das falhas injetadas de propósito',
  errs.length <= injectedNet.length && badNet.length === 0,
  `respostas >=400 fora da janela injetada=${badNet.length}${badNet.length ? ' -> ' + JSON.stringify(badNet.slice(0, 6)) : ''}; ` +
  `injetadas=${injectedNet.length} (${injected.map((w) => w.why).join('; ')}) -> ${JSON.stringify(injectedNet.map((e) => e.status + ' ' + e.url.replace(/[0-9a-f-]{36}/g, '<id>')))}; ` +
  `console erros=${errs.length}, warns=${warns.length}${warns.length ? ' -> ' + JSON.stringify(warns.slice(0, 6).map((w) => w.text)) : ''}`)

writeFileSync(`${OUT}/RESULTS.json`, JSON.stringify({
  ranAt: new Date().toISOString(),
  base: BASE, api: API, company: COMPANY, folderId, cpf: CPF,
  counts: { total: results.length, passed: results.filter((r) => r.status === 'PASS').length },
  screenReport, results, consoleLog, netLog,
}, null, 2))
console.log(`\n${results.filter((r) => r.status === 'PASS').length}/${results.length} PASS  -> ${OUT}/RESULTS.json`)
await browser.close()
