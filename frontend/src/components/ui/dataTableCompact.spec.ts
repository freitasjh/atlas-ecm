import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import { http } from '@/lib/axios'
import { stubViewport, type ViewportStub } from '@/test/viewport'
import UserListView from '@/modules/users/pages/UserListView.vue'
import GroupListView from '@/modules/groups/pages/GroupListView.vue'
import TypesListView from '@/modules/types/pages/TypesListView.vue'
import DocListView from '@/modules/documents/pages/DocListView.vue'
import CompanyListView from '@/modules/company/pages/CompanyListView.vue'
import BrowseView from '@/modules/drive/pages/BrowseView.vue'
import { DATA_TABLE_WIDE_QUERY, ROW_ACTION_TARGET_SIZE } from '@/components/ui/dataTableCompact'

/**
 * The narrow layout is only half of UX-B83-P1-01. The other half is **visibility**: five listings
 * revealed their row actions on `group-hover:opacity-100`, and a card has no `group` and a touch
 * screen has no hover. The action would sit in the card at full width, hit-testable, and **invisible**
 * — the "looks fixed and stays unreachable" shape. The browser harness found this on `/grupos`; these
 * specs pin it on all of them, because the defect is the pattern, not the screen where it was seen.
 */
function i18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
}

function router(...routes: Array<{ path: string; name: string }>) {
  return createRouter({
    history: createMemoryHistory(),
    routes: routes.map((r) => ({ ...r, component: { template: '<div />' } })),
  })
}

const page = <T>(content: T[]) => ({ content, totalElements: content.length, totalPages: 1, number: 0, size: 20 })

const user = { id: 'u1', name: 'Ana', email: 'ana@atlas.local', status: 'ACTIVE', roleIds: [], companyId: 'c1', createdAt: null, updatedAt: null }
const group = { id: 'g1', name: 'Financeiro', description: null, code: 'FIN', status: 'ACTIVE', type: 'CUSTOM', memberCount: 2, createdBy: null, createdAt: null, updatedAt: null }
const docType = { id: 't1', name: 'Contrato', description: null, code: 'CONTRATO', status: 'ACTIVE', createdBy: null, createdAt: null, updatedAt: null }
const doc = { id: 'd1', title: 'Contrato 2026', description: null, status: 'DRAFT', documentTypeId: null, parentFolderId: 'f1', typeCode: null, typeName: null, currentVersion: 1, metadata: null }
const company = { id: 'c1', legalName: 'Acme Ltda', tradeName: 'Acme', document: '123', slug: 'acme', type: 'LEGAL_ENTITY', status: 'ACTIVE', plan: 'FREE', createdBy: null, createdAt: null, updatedAt: null }

const hosts = [
  {
    label: 'UserListView',
    component: UserListView,
    router: () => router({ path: '/users', name: 'users' }),
    payload: page([user]),
  },
  {
    label: 'GroupListView',
    component: GroupListView,
    router: () => router({ path: '/groups', name: 'groups' }),
    payload: page([group]),
  },
  {
    label: 'TypesListView',
    component: TypesListView,
    router: () => router({ path: '/types', name: 'types' }),
    payload: page([docType]),
  },
  {
    label: 'DocListView',
    component: DocListView,
    router: () => router({ path: '/documents', name: 'documents' }),
    payload: page([doc]),
  },
  {
    label: 'CompanyListView',
    component: CompanyListView,
    router: () => router({ path: '/companies', name: 'companies' }),
    payload: page([company]),
  },
  {
    label: 'BrowseView',
    component: BrowseView,
    router: () =>
      router(
        { path: '/drive', name: 'drive' },
        { path: '/drive/:id', name: 'drive-detail' },
        { path: '/documents/:id', name: 'document-detail' },
      ),
    payload: page([{ id: 'f1', parentId: null, code: 'CUSTOM', name: 'Planos', path: '/Planos', depth: 1, updatedAt: null }]),
  },
]

let viewport: ViewportStub | null = null

async function mountHost(host: (typeof hosts)[number], compact: boolean) {
  viewport = stubViewport(compact)
  const pinia = createPinia()
  setActivePinia(pinia)
  vi.spyOn(http, 'get').mockImplementation((url: string) => {
    if (url.includes('/filter')) return Promise.resolve({ data: host.payload })
    if (url === '/internal/folders/tree') {
      return Promise.resolve({ data: [{ id: 'f1', parentId: 'root-1', name: 'Planos', depth: 1 }] })
    }
    if (url.endsWith('/breadcrumb')) return Promise.resolve({ data: [] })
    if (url.endsWith('/children') || url.endsWith('/documents')) {
      return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
    }
    return Promise.resolve({ data: {} })
  })
  const el = document.createElement('div')
  document.body.appendChild(el)
  const wrapper = mount(host.component, {
    attachTo: el,
    global: { plugins: [pinia, i18n(), host.router()] },
  })
  await new Promise((r) => setTimeout(r, 0))
  await wrapper.vm.$nextTick()
  return wrapper
}

describe('row actions are visible in the narrow layout (UX-B83-P1-01, second half)', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
  })

  afterEach(() => {
    viewport?.restore()
    viewport = null
    document.body.innerHTML = ''
  })

  it('keeps one breakpoint constant for the table and for every host that asks', () => {
    expect(DATA_TABLE_WIDE_QUERY).toBe('(min-width: 768px)')
  })

  it.each(hosts.map((h) => [h.label, h] as const))(
    '%s renders a card row with the actions revealed, in 375',
    async (label, host) => {
      const wrapper = await mountHost(host, true)
      const cards = wrapper.findAll('[data-testid="row-card"]')
      expect(cards.length, `${label}: nenhuma linha em card`).toBeGreaterThan(0)
      expect(wrapper.find('table').exists(), `${label}: ainda renderiza tabela`).toBe(false)
      const actions = wrapper.findAll('[data-testid="row-card"] button, [data-testid="row-card"] a')
      expect(actions.length, `${label}: card sem nenhum controle`).toBeGreaterThan(0)
      for (const action of actions) {
        // The reveal wrapper, not the control: the control never carried the opacity. Compared as
        // class TOKENS, because `group-focus-within:opacity-100` contains "opacity-100" as a
        // substring and a substring test would call a hidden wrapper visible.
        const holder = action.element.closest('span') as HTMLElement | null
        const tokens = (holder?.className ?? '').split(/\s+/)
        const hidden = tokens.includes('opacity-0') && !tokens.includes('opacity-100')
        expect(hidden, `${label}: ação dentro de um wrapper "opacity-0" em card — invisível ao toque (${tokens.join(' ')})`).toBe(false)
      }
      wrapper.unmount()
    },
  )

  it.each(hosts.map((h) => [h.label, h] as const))(
    '%s keeps the hover reveal in the wide layout, so nothing changed on desktop',
    async (label, host) => {
      const wrapper = await mountHost(host, false)
      expect(wrapper.find('table').exists(), `${label}: deveria renderizar a tabela`).toBe(true)
      const actions = wrapper.findAll('[data-testid="data-row"] button, [data-testid="data-row"] a')
      expect(actions.length, `${label}: linha sem nenhum controle`).toBeGreaterThan(0)
      for (const action of actions) {
        const holder = action.element.closest('span') as HTMLElement | null
        const holderClass = holder?.className ?? ''
        // Only the wrapper that is a sibling of the control in the actions cell must keep the hover.
        if (/group-hover:opacity-100/.test(holderClass)) expect(holderClass).toContain('opacity-0')
      }
      wrapper.unmount()
    },
  )
})

// ── UX-B83-P1-06 / UX-R04: the size floor for a listing row target.
//
// The parecer's own prescription is `min-h-11 md:min-h-8` — 44px is the **touch** floor, and the
// compact desktop table keeps the 32px row it already had. This block exists because the item was
// reported for the ACL panel and the Drive, measured on both, closed on both, and then the
// **listings** were never enumerated: the same incompleteness that left `TD-ACL-B73-08` (a 36px
// input) out of P1-06's scope. What P1-06 enumerates is now derived — the harness measures every
// `button, a` inside a row card, so this measures every `button, a` inside a row card too. A row
// added tomorrow without the shared size class fails here instead of waiting for the next harness.
describe('listing row targets carry the shared 44px floor (UX-B83-P1-06)', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
  })

  afterEach(() => {
    viewport?.restore()
    viewport = null
    document.body.innerHTML = ''
  })

  it('declares the floor once, as pixels rather than as tokens somebody can rename', () => {
    const tokens = ROW_ACTION_TARGET_SIZE.split(/\s+/)
    expect(minSizeIn(ROW_ACTION_TARGET_SIZE, 'h', 'base')).toBe(44)
    expect(minSizeIn(ROW_ACTION_TARGET_SIZE, 'w', 'base')).toBe(44)
    // Desktop keeps the compact 32px row; a flat 44 here is the density regression the parecer's
    // `min-h-11 md:min-h-8` exists to avoid.
    expect(minSizeIn(ROW_ACTION_TARGET_SIZE, 'h', 'md')).toBe(32)
    expect(minSizeIn(ROW_ACTION_TARGET_SIZE, 'w', 'md')).toBe(32)
    expect(tokens.every((t) => /^(min-[hw]-\S+|md:min-[hw]-\S+)$/.test(t))).toBe(true)
  })

  it.each(hosts.map((h) => [h.label, h] as const))(
    '%s gives every row target >= 44x44 in the narrow layout',
    async (label, host) => {
      const wrapper = await mountHost(host, true)
      const targets = wrapper.findAll('[data-testid="row-card"] button, [data-testid="row-card"] a')
      expect(targets.length, `${label}: card sem nenhum controle`).toBeGreaterThan(0)
      for (const target of targets) {
        const failure = sizeFailure(target.element, 'base', 44)
        expect(failure, `${label}: alvo de listagem abaixo de 44x44 — ${failure}`).toBeNull()
      }
      wrapper.unmount()
    },
  )

  it.each(hosts.map((h) => [h.label, h] as const))(
    '%s keeps every row target >= 32x32 in the compact desktop table',
    async (label, host) => {
      const wrapper = await mountHost(host, false)
      const targets = wrapper.findAll('[data-testid="data-row"] button, [data-testid="data-row"] a')
      expect(targets.length, `${label}: linha sem nenhum controle`).toBeGreaterThan(0)
      for (const target of targets) {
        const failure = sizeFailure(target.element, 'md', 32)
        expect(failure, `${label}: alvo de listagem abaixo de 32x32 no desktop — ${failure}`).toBeNull()
      }
      wrapper.unmount()
    },
  )
})

/**
 * Sentinel for "this parser does not know how to read that token". It is deliberately **negative**,
 * so it can never satisfy a floor: the previous `Number('full') * 4` was `NaN`, and every caller
 * compared with `< floor` or `=== null`, so `NaN` passed **both** — an unreadable token let the target
 * pass. A check that cannot fail is worse than no check (the same `parseInt` → `NaN` class this batch
 * already fixed in the harness: it reported 61px while filtering on a number that did not exist).
 *
 * The limit of this parser, for whoever extends it: it reads the bare Tailwind scale (`4` per step) and
 * the arbitrary values `[<n>px]` and `[<n>rem]`. It does **not** read fractional `rem` inside a
 * bracket with a calc/expression, nor `ch`, `em`, `vw`, `vh`, `%`, or `min()`/`max()`/`clamp()`. Those
 * return the sentinel and the assertion fails with the offending token printed in the reason — that is
 * the intended direction. Widening the parser is fine; returning `0` or `NaN` is not.
 */
const PX_UNREADABLE = -1

function pxOf(raw: string): number {
  if (raw.startsWith('[')) {
    const body = raw.slice(1, -1)
    const px = /^(\d+(?:\.\d+)?)px$/.exec(body)
    if (px) return Number(px[1])
    const rem = /^(\d+(?:\.\d+)?)rem$/.exec(body)
    if (rem) return Number(rem[1]) * 16
    return PX_UNREADABLE
  }
  const steps = Number(raw)
  // Fails high: an unreadable token is not "small", it is "unknown", and unknown must not pass a floor.
  if (!Number.isFinite(steps)) return PX_UNREADABLE
  return steps * 4
}

/**
 * The `min-h-*`/`min-w-*` that applies at `at`. At `md` a responsive variant overrides its base and
 * an element with no `md:` variant keeps the base — a target that is flat 44px on desktop is
 * conforming, not undeclared.
 */
function minSizeIn(className: string, axis: 'h' | 'w', at: 'base' | 'md'): number | null {
  let base: number | null = null
  let md: number | null = null
  for (const token of className.split(/\s+/)) {
    const match = /^(?:(md):)?min-([hw])-(\S+)$/.exec(token)
    if (match === null || match[2] !== axis) continue
    if (match[1] === 'md') md = pxOf(match[3] as string)
    else base = pxOf(match[3] as string)
  }
  return at === 'md' ? (md ?? base) : base
}

/** `null` when the element meets the floor on both axes, else the reason it does not. */
function sizeFailure(element: Element, at: 'base' | 'md', floor: number): string | null {
  const className = (element as HTMLElement).className ?? ''
  const height = minSizeIn(className, 'h', at)
  const width = minSizeIn(className, 'w', at)
  const reasons: string[] = []
  if (height === null || height < floor) reasons.push(`min-height=${height ?? 'não declarado'} (piso ${floor})`)
  if (width === null || width < floor) reasons.push(`min-width=${width ?? 'não declarado'} (piso ${floor})`)
  if (reasons.length === 0) return null
  const label = element.getAttribute('aria-label') ?? element.tagName.toLowerCase()
  return `"${label}": ${reasons.join(' e ')} em class="${className}"`
}

/**
 * The floor is only worth having if it can say **no**. This block is about the parser that decides it,
 * because the 44px floor above is otherwise unfalsifiable for a token it cannot read.
 *
 * `pxOf('full')` was `Number('full') * 4 === NaN`, and both consumers compared with `=== null` or
 * `< floor`. `NaN` is neither, so `min-h-full`, `min-h-1/2`, `min-h-px` and `min-h-dynamic` all
 * **passed** the 44px floor — the assertion was reporting a size it had never computed. The same
 * `parseInt` → `NaN` class this batch already had to fix in the harness, in the one place where a
 * number that does not exist must not be allowed to decide the verdict.
 */
describe('the size parser fails high on a token it cannot read (UX-B83-P1-06)', () => {
  const fake = (className: string): Element =>
    ({
      className,
      tagName: 'BUTTON',
      getAttribute: (name: string) => (name === 'aria-label' ? 'Alvo' : null),
    }) as unknown as Element

  it('reads exactly the units it documents, and returns a number for each', () => {
    expect(pxOf('11')).toBe(44)
    expect(pxOf('8')).toBe(32)
    expect(pxOf('0')).toBe(0)
    expect(pxOf('[44px]')).toBe(44)
    expect(pxOf('[2.75rem]')).toBe(44)
    for (const value of [pxOf('11'), pxOf('[44px]'), pxOf('[2.75rem]')]) expect(Number.isFinite(value)).toBe(true)
  })

  it('never returns NaN for a token it cannot read — NaN satisfies both halves of the floor', () => {
    for (const token of ['full', '1/2', 'px', 'dynamic', 'screen']) {
      const value = pxOf(token)
      expect(Number.isNaN(value), `pxOf(${JSON.stringify(token)}) devolveu NaN, e NaN passa o piso`).toBe(false)
      expect(value, `pxOf(${JSON.stringify(token)})`).toBeLessThan(0)
    }
    expect(pxOf('[min(2rem,50%)]')).toBe(PX_UNREADABLE)
    expect(pxOf('[2ch]')).toBe(PX_UNREADABLE)
  })

  it.each(['full', '1/2', 'px', 'dynamic', '[min(2rem,50%)]', '[2ch]'])(
    'reprova o alvo com o token ilegível min-h-%s, em vez de aprová-lo por não saber lê-lo',
    (token) => {
      const failure = sizeFailure(fake(`inline-flex min-h-${token} min-w-11 items-center`), 'base', 44)
      expect(failure, `min-h-${token}: o piso de 44px PASSOU com um token que o parser não lê`).not.toBeNull()
      // The reason names the offending token and the class it came from, so whoever widens the
      // parser knows which one to teach it — and so this cannot be mistaken for a real size.
      expect(failure).toContain(`min-h-${token}`)
      expect(failure).toContain('piso 44')
    },
  )

  it('ainda reprova quando o token ilegível é a LARGURA, e quando é o `md:` que não cabe no desktop', () => {
    expect(sizeFailure(fake('inline-flex min-h-11 min-w-full items-center'), 'base', 44)).toContain('min-width=')
    expect(sizeFailure(fake('inline-flex min-h-11 min-w-11 md:min-w-1/2 items-center'), 'md', 32)).toContain('min-width=')
  })

  it('não confunde "não declarado" com "pequeno demais": os dois reprovam, por motivos distintos', () => {
    const missing = sizeFailure(fake('inline-flex items-center'), 'base', 44)
    const tooSmall = sizeFailure(fake('inline-flex min-h-8 min-w-8 items-center'), 'base', 44)
    expect(missing).toContain('não declarado')
    expect(tooSmall).toContain('min-height=32 (piso 44)')
  })
})
