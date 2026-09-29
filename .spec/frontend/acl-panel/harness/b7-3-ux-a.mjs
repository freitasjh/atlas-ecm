// B7.3-UX-A harness — real browser, real backend, real Postgres.
// Claims under test (UX-PARECER-B8.3.md):
//   P1-09 Escape in the grant modal must not close the panel; exactly one aria-modal layer
//   P1-05 a write refusal is rendered once, inside the layer that owns it, and is readable
//   P1-07 the EVERYONE notice does not re-announce on every mount
//   P1-06 primary-path touch targets measure >= 44x44 in the DOM
//   P2-06 initial focus lands on the panel title
//   P1-08 the raw identifier sits behind a closed disclosure
//   P2-05 a labelled X exists in the panel header
//   P2-12 the named visual GATE: the EVERYONE warning captured in 375x800, the densest state
// Viewports: 1280x800 and 375x800. Screenshots + console + network evidence.
//
// 2nd round: three of these checks were measuring something weaker than the parecer they claim, so
// they were corrected rather than trusted:
//   #7  was `document.querySelectorAll('[aria-live]') >= 1` — counts `aria-live="off"` as a
//       destination and accepts 4, 5, 40. Now the parecer's selector, the parecer's scope, `=== 1`.
//   #14 was size only. A 44x44 target clipped out of a 375px screen passes it and is unreachable, so
//       reachability is now part of the criterion. UX-B83-P1-01 is expected to FAIL and is reported
//       as open, not tuned away.
//   #17 is the capture the parecer names as a gate of any visual approval, which the 1st round never
//       produced — it only ever captured the modal in its initial state.
// A FAIL below is a measurement, not a broken test. Do not loosen a criterion to reach 18/18.
import { chromium } from '/home/joao/.npm/_npx/e41f203b7505f1fb/node_modules/playwright/index.mjs'
import { mkdirSync, writeFileSync } from 'node:fs'

const BASE = 'http://localhost:5176'
const API = 'http://localhost:8081'
const OUT = '/home/joao/fusionlf/wsProjeto/atlas-ecm/.spec/frontend/acl-panel/harness/b7-3-ux-a'
mkdirSync(OUT, { recursive: true })

const stamp = Date.now().toString().slice(-6)
const COMPANY = `Harness UX A ${stamp}`
// The backend validates the document (checksummed CPF, or the alphanumeric CNPJ form), so this
// computes a real CPF rather than a made-up one: nine digits from the run stamp plus both check
// digits. A hardcoded value would collide with the tenants earlier harness runs already created.
function cpfFrom(base9) {
  const d = [...base9].map(Number)
  const digit = (len) => {
    let sum = 0
    for (let i = 0; i < len; i++) sum += d[i] * (len + 1 - i)
    const r = sum % 11
    return r < 2 ? 0 : 11 - r
  }
  const d1 = digit(9)
  d.push(d1)
  const d2 = digit(10)
  d.push(d2)
  return d.join('')
}
const CPF = cpfFrom(`9${stamp}33445`.slice(0, 9))
// Unique per run: the users are global, so a fixed address collides on the second run.
const ADMIN_EMAIL = `uxa.admin.${stamp}@atlas-harness.local`
const ADMIN_PASS = 'Harness@2026UXA!'

const results = []
/**
 * Windows in which a 4xx/5xx and its console line are the ones the test provoked on purpose.
 * The refusal path (P1-05) cannot be exercised without a rejected write, and a rejected write
 * logs a console error. Counting that as a defect would make the test unable to prove the thing it
 * exists to prove — the same reason the B8.3 harness kept a `consoleNoise` list.
 */
const injected = []
const consoleLog = []
const netLog = []
const pass = (n, claim, ok, detail) => {
  results.push({ n, claim, status: ok ? 'PASS' : 'FAIL', detail })
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${n}  ${claim}\n      ${detail}`)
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

// ── session: platform admin -> register tenant via the real API -> tenant admin logs in via UI
// The registration wizard UI is not what this batch is about, and it gates on a step whose
// validation moved; the tenant is created through the same endpoint the wizard calls, against the
// same real backend and Postgres, so the ACL path under test is fully real.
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
      slug: `harness-ux-a-${stamp}`,
      type: 'LEGAL_ENTITY',
      mainEmail: 'contato@atlas-harness.local',
      address: { street: 'Avenida Paulista', number: '1000', neighborhood: 'Bela Vista', city: 'Sao Paulo', state: 'SP', zipCode: '01310-100', country: 'BR' },
    },
    admin: { name: 'UXA Harness Admin', email: ADMIN_EMAIL, password: ADMIN_PASS },
  }),
})
if (regResponse.status !== 201 && regResponse.status !== 200) {
  throw new Error(`registration ${regResponse.status}: ${await regResponse.text()}`)
}

await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
await page.fill('input[type="email"]', ADMIN_EMAIL)
await page.fill('input[type="password"]', ADMIN_PASS)
await page.locator('button[type="submit"]').first().click()
// A fresh tenant admin lands on its own default landing, which is not necessarily /drive.
await page.waitForURL(/\/(drive|dashboard)/, { timeout: 25000 })
await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
await page.waitForTimeout(800)
pass(1, 'Sessão: admin do tenant (registro via API real) autenticado e no Drive pela UI', page.url().includes('/drive'), `url=${page.url()}`)

// ── a folder to own
await page.getByTestId('drive-new-folder').click()
await page.waitForSelector('[data-testid="modal-panel"]', { timeout: 10000 })
await page.waitForTimeout(400)
await page.locator('[data-testid="modal-panel"] input[type="text"]').first().fill(`Pasta UX A ${stamp}`)
await page.locator('[data-testid="modal-panel"] button[type="submit"]').first().click()
await page.waitForTimeout(1800)
const folderId = (await page.locator('[data-testid^="drive-menu-"]').first().getAttribute('data-testid'))
  ?.replace('drive-menu-', '')
pass(2, 'Pasta criada pela UI', Boolean(folderId), `folderId=${folderId} url=${page.url()}`)

if (!folderId) {
  writeFileSync(`${OUT}/RESULTS.json`, JSON.stringify({ results, consoleLog, netLog }, null, 2))
  await browser.close()
  process.exit(1)
}

const openPanel = async () => {
  // The row of the folder THIS run created, never "the first row": the root listing also holds
  // documents, and asking for a document's folder permissions is a 400 that would be counted
  // against this batch as if it were a product error.
  await page.goto(`${BASE}/drive`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(700)
  const menuBtn = page.getByTestId(`drive-menu-${folderId}`).first()
  if (!(await menuBtn.count())) throw new Error(`row drive-menu-${folderId} not in the listing`)
  await menuBtn.click()
  await page.waitForTimeout(400)
  const perms = page.getByTestId(`drive-permissions-${folderId}`).first()
  if (!(await perms.count())) throw new Error(`no permissions entry for ${folderId}`)
  await perms.click()
  await page.waitForSelector('[data-testid="acl-panel"]', { timeout: 15000 })
  await page.waitForTimeout(800)
}

// ══════════════ 1280x800 ══════════════
await page.setViewportSize({ width: 1280, height: 800 })
await openPanel()

// P2-05 — labelled X in the header, near the top
const headerClose = await page.evaluate(() => {
  const btn = document.querySelector('[data-testid="acl-close-header"]')
  if (!btn) return null
  const r = btn.getBoundingClientRect()
  return { top: r.top, height: r.height, width: r.width, ariaLabel: btn.getAttribute('aria-label') }
})
const titleTop = await page.evaluate(() => document.querySelector('#acl-panel-title')?.getBoundingClientRect().top ?? null)
pass(3, 'P2-05 — X rotulado no cabeçalho do painel, no topo',
  Boolean(headerClose && headerClose.top < 100 && headerClose.ariaLabel),
  `X top=${headerClose?.top} (título top=${titleTop}); 44px? ${headerClose?.height}x${headerClose?.width}; aria-label="${headerClose?.ariaLabel}"`)
await shot('vp-1280x800-acl-panel-header-close')

// P2-06 — initial focus on the title
const focusedOnOpen = await page.evaluate(() => document.activeElement?.id ?? '')
pass(4, 'P2-06 — foco inicial no título do painel', focusedOnOpen === 'acl-panel-title', `document.activeElement.id="${focusedOnOpen}"`)

// P1-06 — row action targets measured in the DOM
const targets1280 = await page.evaluate(() => {
  const pick = (sel) => Array.from(document.querySelectorAll(sel)).map((el) => {
    const r = el.getBoundingClientRect()
    return { id: el.getAttribute('data-testid'), h: Math.round(r.height), w: Math.round(r.width) }
  })
  return {
    edit: pick('[data-testid^="acl-edit-"]'),
    remove: pick('[data-testid^="acl-remove-"]'),
  }
})
const allT = [...targets1280.edit, ...targets1280.remove]
pass(5, 'P1-06 — alvos de ação da linha >= 44x44 medidos no DOM (1280x800)',
  allT.length > 0 && allT.every((t) => t.h >= 44 && t.w >= 44),
  JSON.stringify(allT))

// ── open the grant form and measure its targets
await page.getByTestId('acl-add').click()
await page.waitForSelector('[data-testid="grant-modal"]', { timeout: 10000 })
await page.waitForTimeout(600)

// P1-09 — exactly one aria-modal layer
const ariaModalsOpen = await page.evaluate(() => document.querySelectorAll('[aria-modal="true"]').length)
const panelAttrs = await page.evaluate(() => {
  const d = document.querySelector('[data-testid="acl-body"]')
  return { ariaModal: d?.getAttribute('aria-modal'), role: d?.getAttribute('role') }
})
pass(6, 'P1-09 — um único aria-modal="true" com o formulário aberto (1280x800)',
  ariaModalsOpen === 1,
  `count=${ariaModalsOpen}; acl-body role=${panelAttrs.role} aria-modal=${panelAttrs.ariaModal}`)

// P1-07 — single announcement sink in the dialog
// The 1st round counted `document.querySelectorAll('[aria-live]')` and asserted `>= 1`, which is two
// different defects in one line: `aria-live="off"` is the explicit "never announce" marker (the
// panel uses it on the inheritance status line) and it was counted as a destination, and `>= 1`
// accepts 4, 5, 40. UX-PARECER-B8.3 states the criterion as
// `findAll('[aria-live], [role="alert"]').length <= 1`; this probe now uses the SAME selector and the
// SAME scope as the unit spec (AclPanelLayering.spec.ts) and as the parecer, with `=== 1`.
const sinksOpen = await page.evaluate(() => {
  const modal = document.querySelector('[data-testid="grant-modal"]')
  const SEL = '[aria-live]:not([aria-live="off"]), [role="alert"]'
  const name = (el) => el.getAttribute('data-testid') ?? el.getAttribute('role') ?? el.tagName.toLowerCase()
  const scoped = modal ? Array.from(modal.querySelectorAll(SEL)) : []
  const everywhere = Array.from(document.querySelectorAll(SEL))
  return {
    scoped: scoped.length,
    scopedIds: scoped.map(name),
    wholePage: everywhere.length,
    // What the dialog does NOT own, named explicitly: an extra destination elsewhere on the page is
    // not this claim's business, but it must not be swept under the rug either.
    outsideDialog: everywhere.filter((el) => !modal || !modal.contains(el)).map((el) => {
      const inPanel = Boolean(document.querySelector('[data-testid="acl-body"]')?.contains(el))
      return `${name(el)}@${inPanel ? 'dentro-do-painel' : 'fora-do-painel'}`
    }),
    rawAriaLive: document.querySelectorAll('[aria-live]').length,
    rawAriaLiveOff: document.querySelectorAll('[aria-live="off"]').length,
    modalRole: modal?.querySelector('[data-testid="grant-everyone-warning"]')?.getAttribute('role') ?? null,
  }
})
// The parecer's criterion, at the parecer's scope: the dialog holds exactly one destination.
pass(7, 'P1-07 — destino único de anúncio no diálogo (seletor e escopo do parecer)',
  sinksOpen.scoped === 1,
  `[aria-live]:not(off)+[role=alert] dentro de grant-modal=${sinksOpen.scoped} ${JSON.stringify(sinksOpen.scopedIds)}; ` +
  `page inteira=${sinksOpen.wholePage}${sinksOpen.outsideDialog.length ? ' -> fora do diálogo: ' + JSON.stringify(sinksOpen.outsideDialog) + ' (pré-existente, fora do escopo desta afirmação — ver pendências)' : ''}; ` +
  `[role=alert] no cartão EVERYONE=${sinksOpen.modalRole}; ` +
  `(o critério fraco da 1a rodada contaria [aria-live]=${sinksOpen.rawAriaLive}, dos quais ${sinksOpen.rawAriaLiveOff} são aria-live="off", e aceitaria 4, 5, 40)`)

// P1-08 — the identifier is behind a closed disclosure
const disclosure = await page.evaluate(() => {
  const t = document.querySelector('[data-testid="grant-advanced-toggle"]')
  return {
    expanded: t?.getAttribute('aria-expanded'),
    controls: t?.getAttribute('aria-controls'),
    regionPresent: Boolean(document.querySelector('#grant-advanced-region')),
    fieldPresent: Boolean(document.querySelector('[data-testid="grant-subject-id"]')),
    searchVisible: Boolean(document.querySelector('[data-testid="grant-search"]')),
  }
})
pass(8, 'P1-08 — disclosure do UUID fechado por padrão; a busca continua visível',
  disclosure.expanded === 'false' && !disclosure.regionPresent && !disclosure.fieldPresent && disclosure.searchVisible,
  JSON.stringify(disclosure))
await shot('vp-1280x800-grant-modal-advanced-closed')

// P1-06 — EVERYONE checkbox target
await page.getByTestId('grant-subject-EVERYONE').click()
await page.waitForTimeout(500)
const everyoneTargets = await page.evaluate(() => {
  const box = document.querySelector('[data-testid="grant-everyone-confirm"]')
  const label = box?.closest('label')
  if (!label) return null
  const r = label.getBoundingClientRect()
  return { labelH: Math.round(r.height), labelW: Math.round(r.width), boxH: Math.round(box.getBoundingClientRect().height) }
})
pass(9, 'P1-06 — alvo do checkbox EVERYONE >= 44px (o glifo pode ser 16px)',
  Boolean(everyoneTargets && everyoneTargets.labelH >= 44),
  JSON.stringify(everyoneTargets))
await shot('vp-1280x800-grant-modal-everyone-warning')

// ── P1-07: the EVERYONE notice must not re-announce on every mount.
// The old defect was a `role="alert"` card: a live region whose content is INSERTED is announced
// every time it appears, so touching "Toda a empresa" re-spoke the notice. Counting sink mutations
// cannot detect that (an alert fires on insertion, not on text change), so the probe counts
// inserted nodes that carry live-region semantics, and records what the single sink actually says.
const alertInsertions = await page.evaluate(async () => {
  const modal = document.querySelector('[data-testid="grant-modal"]')
  let inserted = 0
  const obs = new MutationObserver((records) => {
    for (const r of records) {
      for (const n of Array.from(r.addedNodes)) {
        if (!(n instanceof Element)) continue
        if (n.getAttribute('role') === 'alert' || n.hasAttribute('aria-live')) inserted += 1
        for (const d of Array.from(n.querySelectorAll('[role="alert"], [aria-live]'))) inserted += 1
      }
    }
  })
  obs.observe(modal, { childList: true, subtree: true })
  const seen = []
  for (const kind of ['USER', 'EVERYONE', 'USER', 'EVERYONE', 'USER', 'EVERYONE']) {
    document.querySelector(`[data-testid="grant-subject-${kind}"]`).click()
    await new Promise((r) => setTimeout(r, 350))
    const live = document.querySelector('[data-testid="grant-modal-live"]')
    seen.push(live?.textContent?.trim() ?? '')
  }
  obs.disconnect()
  return { inserted, seen }
})
pass(10, 'P1-07 — o aviso EVERYONE não é reanunciado a cada montagem (nenhum nó de anúncio inserido)',
  alertInsertions.inserted === 0,
  `nós com semântica de anúncio inseridos ao trocar de tipo de sujeito 6x = ${alertInsertions.inserted}; o sink é o mesmo elemento o tempo todo; textos do sink=${JSON.stringify(alertInsertions.seen)}`)

// ── P1-09: Escape inside the modal
// The probe above left EVERYONE selected, and that disables the search. Back to USER so the
// keydown starts from a real control inside the dialog.
await page.getByTestId('grant-subject-USER').click()
await page.waitForTimeout(400)
await page.getByTestId('grant-search').click()
await page.waitForTimeout(200)
const getCallsBeforeEsc = netLog.filter((e) => /\/permissions(\?|$)/.test(e.url)).length
await page.keyboard.press('Escape')
await page.waitForTimeout(700)
const afterEsc = await page.evaluate(() => ({
  modal: Boolean(document.querySelector('[data-testid="grant-modal"]')),
  panel: Boolean(document.querySelector('[data-testid="acl-panel"]')),
  rows: document.querySelectorAll('[data-testid^="acl-edit-"]').length,
  url: location.href,
}))
const getCallsAfterEsc = netLog.filter((e) => /\/permissions(\?|$)/.test(e.url)).length
pass(11, 'P1-09 — Esc fecha SÓ o modal; o painel fica de pé e não recarrega',
  afterEsc.modal === false && afterEsc.panel === true && afterEsc.rows > 0 && getCallsAfterEsc === getCallsBeforeEsc,
  `modal=${afterEsc.modal} painel=${afterEsc.panel} linhas=${afterEsc.rows} GET /permissions antes=${getCallsBeforeEsc} depois=${getCallsAfterEsc}`)
await shot('vp-1280x800-acl-panel-after-esc')

// ── a second Escape closes the panel.
// No click first: the focus is already back on the trigger that opened the form, which lives inside
// the panel dialog, so the keydown reaches the panel's own trap. (Clicking the inheritance switch
// here would open a confirmation overlay, and Escape would close that one instead.)
const focusBeforeSecondEsc = await page.evaluate(() => document.activeElement?.getAttribute('data-testid') ?? null)
await page.keyboard.press('Escape')
await page.waitForTimeout(700)
const panelAfterSecondEsc = await page.evaluate(() => Boolean(document.querySelector('[data-testid="acl-panel"]')))
pass(12, 'P1-09 — um segundo Esc fecha o painel', panelAfterSecondEsc === false,
  `foco antes do 2o Esc=${focusBeforeSecondEsc}; painel presente=${panelAfterSecondEsc}`)

// ══════════════ P1-05: refusal readable inside the layer that owns it ══════════════
// Everything from here to the end of the refusal probe is an expected-failure window.
injected.push({ from: netLog.length, to: null, why: 'recusa de escrita solicitada pelo teste (P1-05)' })
await openPanel()
await page.getByTestId('acl-add').click()
await page.waitForSelector('[data-testid="grant-modal"]', { timeout: 10000 })
await page.waitForTimeout(500)
// choose an existing subject to force the deterministic duplicate refusal
await page.getByTestId('grant-advanced-toggle').click()
await page.waitForTimeout(300)
await page.fill('[data-testid="grant-subject-id"]', 'u1')
await page.getByTestId('grant-save').click()
await page.waitForTimeout(900)
const refusal = await page.evaluate(async () => {
  const modal = document.querySelector('[data-testid="grant-modal"]')
  const note = modal?.querySelector('[data-testid="grant-form-error"]')
  // The body is a max-h-[60vh] scroller, so the note can sit below the fold. Hit-testing its
  // centre without scrolling measures the scrim, not the text the user has to scroll to.
  note?.scrollIntoView({ block: 'center' })
  await new Promise((r) => setTimeout(r, 250))
  const r = note?.getBoundingClientRect()
  return {
    inModal: Boolean(note),
    role: note?.getAttribute('role') ?? null,
    text: note?.textContent?.trim() ?? '',
    visible: r ? r.width > 0 && r.height > 0 : false,
    // is it actually the topmost thing at its own centre? (i.e. not behind the scrim)
    inViewport: r ? r.top >= 0 && r.bottom <= window.innerHeight : false,
    onTop: r ? (() => {
      const el = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2)
      return Boolean(el && (note === el || note.contains(el)))
    })() : false,
    copiesInPanel: document.querySelectorAll('[data-testid="acl-error"]').length,
    copiesInDom: Array.from(document.querySelectorAll('[data-testid="grant-form-error"]')).length,
    modalStillOpen: Boolean(modal),
  }
})
pass(13, 'P1-05 — recusa dentro do modal, role="note", legível (não atrás do scrim), uma única cópia',
  refusal.inModal && refusal.role === 'note' && refusal.visible && refusal.inViewport && refusal.onTop && refusal.copiesInPanel === 0 && refusal.copiesInDom === 1 && refusal.modalStillOpen,
  `noModal=${refusal.inModal} role=${refusal.role} visivel=${refusal.visible} dentroDaViewport=${refusal.inViewport} noTopo=${refusal.onTop} copiasNoPainel=${refusal.copiesInPanel} copiasNoDom=${refusal.copiesInDom} modalAberto=${refusal.modalStillOpen}; texto="${refusal.text.slice(0, 70)}"`)
await shot('vp-1280x800-refusal-inside-modal')
injected[injected.length - 1].to = netLog.length
await page.keyboard.press('Escape')
await page.waitForTimeout(500)

// ══════════════ 375x800 ══════════════
await page.setViewportSize({ width: 375, height: 800 })
await sleep(600)
await openPanel()

// P1-06 in 375 — a target that is 44x44 but clipped out of the screen is not a 44x44 target: it is
// the worst of both, because the size assertion passes and the user still cannot reach the control.
// So this probe measures reachability as well as size, exactly like check 13 measures `noTopo` for
// the refusal note. UX-B83-P1-01 (the "Ações" column off-screen in 375) is expected to FAIL here.
// That failure is the measurement. Nothing is loosened to make it pass.
const targets375 = await page.evaluate(() => {
  const pick = (sel) => Array.from(document.querySelectorAll(sel)).map((el) => {
    const r = el.getBoundingClientRect()
    const cx = r.left + r.width / 2
    const cy = r.top + r.height / 2
    const hit = (cx >= 0 && cy >= 0 && cx <= window.innerWidth && cy <= window.innerHeight)
      ? document.elementFromPoint(cx, cy)
      : null
    return {
      id: el.getAttribute('data-testid'),
      h: Math.round(r.height),
      w: Math.round(r.width),
      left: Math.round(r.left),
      right: Math.round(r.right),
      dentroDaViewport: r.left >= 0 && r.right <= window.innerWidth && r.top >= 0 && r.bottom <= window.innerHeight,
      // The decisive one: what the tap at the target's own centre would actually hit.
      alcancavel: Boolean(hit && (hit === el || el.contains(hit) || hit.contains(el))),
      atingidoPor: hit ? (hit.getAttribute('data-testid') ?? hit.tagName.toLowerCase()) : null,
    }
  })
  return { edit: pick('[data-testid^="acl-edit-"]'), remove: pick('[data-testid^="acl-remove-"]'), viewport: window.innerWidth }
})
const all375 = [...targets375.edit, ...targets375.remove]
const bigEnough = all375.length > 0 && all375.every((t) => t.h >= 44 && t.w >= 44)
const reachable = all375.length > 0 && all375.every((t) => t.dentroDaViewport && t.alcancavel)
const unreachable = all375.filter((t) => !t.dentroDaViewport || !t.alcancavel).map((t) => t.id)
pass(14, 'P1-06 — alvos de ação >= 44x44 E alcançáveis em 375x800 (UX-B83-P1-01)',
  bigEnough && reachable,
  `tam=${bigEnough ? 'ok' : 'FALHA'} alcance=${reachable ? 'ok' : 'FALHA'}; viewport=${targets375.viewport}; ` +
  `fora da viewport ou inatingíveis=${JSON.stringify(unreachable)} (${unreachable.length}/${all375.length}); ` +
  `medido=${JSON.stringify(all375)}. ` +
  (unreachable.length
    ? '=> UX-B83-P1-01 (Ações fora da tela em 375) permanece ABERTO, medido. Alvo grande e inalcançável é o pior dos dois; o critério NÃO foi afrouxado.'
    : '=> todos os alvos de ação são grandes e alcançáveis em 375.'))
await shot('vp-375x800-acl-panel-actions-reachability')

const headerClose375 = await page.evaluate(() => {
  const b = document.querySelector('[data-testid="acl-close-header"]')
  if (!b) return null
  const r = b.getBoundingClientRect()
  return { top: r.top, h: r.height, w: r.width, inViewport: r.right <= window.innerWidth && r.left >= 0 }
})
pass(15, 'P2-05 — X do cabeçalho presente e dentro da tela em 375x800',
  Boolean(headerClose375 && headerClose375.inViewport && headerClose375.top < 100),
  JSON.stringify(headerClose375))
await shot('vp-375x800-acl-panel')

await page.getByTestId('acl-add').click()
await page.waitForSelector('[data-testid="grant-modal"]', { timeout: 10000 })
await page.waitForTimeout(600)
const aria375 = await page.evaluate(() => document.querySelectorAll('[aria-modal="true"]').length)
const overflow375 = await page.evaluate(() => {
  const modal = document.querySelector('[data-testid="modal-panel"]')
  const r = modal?.getBoundingClientRect()
  return { w: Math.round(r?.width ?? 0), viewport: window.innerWidth, overflows: (r?.right ?? 0) > window.innerWidth + 1 }
})
pass(16, 'P1-09 — um único aria-modal em 375x800; o modal não estoura a viewport',
  aria375 === 1 && !overflow375.overflows,
  `aria-modal=${aria375}; modal w=${overflow375.w} viewport=${overflow375.viewport} overflow=${overflow375.overflows}`)
await shot('vp-375x800-grant-modal')

// ── C-2: the named capture gate of UX-PARECER-B8.3 — `vp-375x800-acl-grant-everyone-warning.png`.
// The parecer makes this screenshot a GATE of any visual approval, and states that P1-07, P2-03 and
// P2-09 on mobile are inferred from the modal in its INITIAL state. The 1st round only ever
// captured the initial state, so those three were never actually observed in the densest state of
// the dialog. This is that capture, in that state, with an overflow assertion to go with it.
await page.getByTestId('grant-subject-EVERYONE').click()
await page.waitForTimeout(700)
const everyone375 = await page.evaluate(async () => {
  const modal = document.querySelector('[data-testid="grant-modal"]')
  const card = document.querySelector('[data-testid="grant-everyone-warning"]')
  // The dialog body is a max-h scroller, so the card can sit below the fold. The overflow question
  // is asked after bringing it into view, which is what the user has to do; measuring it cold would
  // only prove that the fold exists.
  card?.scrollIntoView({ block: 'center' })
  await new Promise((r) => setTimeout(r, 300))
  const vw = window.innerWidth
  const vh = window.innerHeight
  const mRect = modal?.getBoundingClientRect()
  const cRect = card?.getBoundingClientRect()
  // Anything inside the dialog sticking out to the right is horizontal overflow, whatever its size.
  const spilling = Array.from(modal?.querySelectorAll('*') ?? [])
    .map((el) => ({ el, r: el.getBoundingClientRect() }))
    .filter(({ r }) => r.width > 0 && r.right > vw + 1)
    .map(({ el, r }) => `${el.getAttribute('data-testid') ?? el.tagName.toLowerCase()}:right=${Math.round(r.right)}`)
  return {
    cardPresent: Boolean(card),
    // Horizontal: the dialog and the card stay inside the 375px viewport.
    modalOverflowsRight: (mRect?.right ?? 0) > vw + 1,
    cardOverflowsRight: (cRect?.right ?? 0) > vw + 1,
    cardRight: Math.round(cRect?.right ?? 0),
    viewportWidth: vw,
    // Vertical: once scrolled to, the whole card is on screen, not half of it.
    cardWithinViewport: Boolean(cRect) && cRect.top >= 0 && cRect.bottom <= vh,
    cardRect: cRect ? { top: Math.round(cRect.top), bottom: Math.round(cRect.bottom), h: Math.round(cRect.height) } : null,
    documentScrollsSideways: document.documentElement.scrollWidth > vw + 1,
    spilled: spilling.slice(0, 5),
    spilledCount: spilling.length,
    // P1-06 in the state this gate is about: the acknowledgement is the control the user MUST reach
    // to save, and the 16px checkbox is only the glyph - the target is the label that wraps it.
    ackTarget: (() => {
      const box = document.querySelector('[data-testid="grant-everyone-confirm"]')
      const label = box?.closest('label')
      if (!label) return null
      const r = label.getBoundingClientRect()
      return { h: Math.round(r.height), w: Math.round(r.width), dentroDaViewport: r.left >= 0 && r.right <= vw }
    })(),
  }
})
const everyoneGate = everyone375.cardPresent
  && !everyone375.modalOverflowsRight
  && !everyone375.cardOverflowsRight
  && !everyone375.documentScrollsSideways
  && everyone375.spilledCount === 0
  && everyone375.cardWithinViewport
  && everyone375.ackTarget !== null
  && everyone375.ackTarget.h >= 44
  && everyone375.ackTarget.dentroDaViewport
pass(17, 'P2-12 (gate do parecer) — aviso EVERYONE em 375x800: capturado, sem overflow e com alvo >= 44px',
  everyoneGate,
  `card=${everyone375.cardPresent} rect=${JSON.stringify(everyone375.cardRect)} dentroDaViewport=${everyone375.cardWithinViewport}; ` +
  `cardRight=${everyone375.cardRight} viewport=${everyone375.viewportWidth} modalOverflowsRight=${everyone375.modalOverflowsRight} ` +
  `cardOverflowsRight=${everyone375.cardOverflowsRight} paginaRolaNaHorizontal=${everyone375.documentScrollsSideways} ` +
  `elementosEstourando=${everyone375.spilledCount}${everyone375.spilledCount ? ' -> ' + JSON.stringify(everyone375.spilled) : ''}; ` +
  `alvoDaConfirmacao=${JSON.stringify(everyone375.ackTarget)}`)
await shot('vp-375x800-acl-grant-everyone-warning')
await page.keyboard.press('Escape')
await page.waitForTimeout(500)

// ── network / console evidence
const inInjectedWindow = (index) => injected.some((w) => index >= w.from && (w.to === null || index < w.to))
const injectedNet = netLog.filter((e, i) => inInjectedWindow(i) && typeof e.status === 'number' && e.status >= 400)
const badNet = netLog.filter((e, i) => !inInjectedWindow(i) && typeof e.status === 'number' && e.status >= 400)
const errs = consoleLog.filter((c) => c.type === 'error' || c.type === 'pageerror')
const warns = consoleLog.filter((c) => c.type === 'warning')
pass(18, 'Console e rede limpos fora das falhas injetadas de propósito',
  errs.length <= injectedNet.length && badNet.length === 0,
  `respostas >=400 fora da janela injetada=${badNet.length}${badNet.length ? ' -> ' + JSON.stringify(badNet.slice(0, 5)) : ''}; ` +
  `injetadas=${injectedNet.length} (${injected.map((w) => w.why).join('; ')}) -> ${JSON.stringify(injectedNet.map((e) => e.status + ' ' + e.url.replace(/[0-9a-f-]{36}/g, '<id>')))}; ` +
  `console erros=${errs.length} (um por resposta injetada), warns=${warns.length}`)

writeFileSync(`${OUT}/RESULTS.json`, JSON.stringify({
  ranAt: new Date().toISOString(),
  base: BASE, api: API, company: COMPANY, folderId, cpf: CPF,
  counts: { total: results.length, passed: results.filter((r) => r.status === 'PASS').length },
  results, consoleLog, netLog,
}, null, 2))
console.log(`\n${results.filter((r) => r.status === 'PASS').length}/${results.length} PASS  -> ${OUT}/RESULTS.json`)
await browser.close()
