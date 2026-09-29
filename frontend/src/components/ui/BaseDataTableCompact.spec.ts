import { describe, expect, it, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import BaseDataTable from '@/components/ui/BaseDataTable.vue'
import { stubViewport, type ViewportStub } from '@/test/viewport'

/**
 * UX-B83-P1-01 — the "Ações" column was rendered at `left=505..601` inside a 375px viewport: the
 * targets measured 44x44 and were **unreachable** (`elementFromPoint` at the centre returned
 * `null`). A 44x44 target off-screen is the worst of both: the size assertion passed and the user
 * still could not touch the control.
 *
 * The fix is the parecer's chosen alternative: below 768px the table becomes a **card per row**, so
 * every value and every action is on screen with no horizontal scroll. These specs pin the *shape*
 * of that card; the harness (`.spec/frontend/acl-panel/harness/b7-3-ux-b.mjs`, check 14) pins the
 * measured reachability in a real browser, on 4+ screens.
 */

const columns = [
  { key: 'name', label: 'Nome' },
  { key: 'status', label: 'Situação' },
  { key: 'actions', label: 'Ações' },
]

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

let viewport: ViewportStub | null = null

function mountCompact(props: Record<string, unknown> = {}, slots: Record<string, string> = {}) {
  viewport = stubViewport(true)
  return mount(BaseDataTable, {
    props: {
      columns,
      rows: [{ id: '1', name: 'Acme', status: 'ATIVO' }],
      emptyMessage: 'Vazio',
      ...props,
    },
    slots,
    global: { plugins: [buildI18n()] },
  })
}

afterEach(() => {
  viewport?.restore()
  viewport = null
})

describe('BaseDataTable below 768px (UX-B83-P1-01)', () => {
  it('renders no table at all, so nothing is pushed out by a min-width', () => {
    const wrapper = mountCompact()
    expect(wrapper.find('table').exists()).toBe(false)
    expect(wrapper.find('[data-testid="row-card-list"]').exists()).toBe(true)
    // The `overflow-x-auto` scroller existed only to make the 720px table usable; with cards it must
    // not remain, or the page still claims there is something to scroll sideways.
    expect(wrapper.html()).not.toContain('overflow-x-auto')
    expect(wrapper.html()).not.toContain('min-w-[720px]')
  })

  it('renders one card per row, each carrying every column and the action slot', () => {
    const wrapper = mountCompact(
      { columns },
      {
        'cell:name': '<span data-testid="cell-name">nome</span>',
        'cell:actions': '<button data-testid="row-action">Ação</button>',
      },
    )
    const cards = wrapper.findAll('[data-testid="row-card"]')
    expect(cards).toHaveLength(1)
    const card = cards[0]!
    expect(card.find('[data-testid="card-cell-name"]').exists()).toBe(true)
    expect(card.find('[data-testid="card-cell-status"]').exists()).toBe(true)
    // The action slot is what was unreachable: it has to be rendered INSIDE the card.
    const actions = card.find('[data-testid="card-cell-actions"]')
    expect(actions.exists()).toBe(true)
    expect(actions.find('[data-testid="row-action"]').exists()).toBe(true)
  })

  it('labels every cell, so a card is readable without the header row', () => {
    const wrapper = mountCompact()
    const text = wrapper.find('[data-testid="row-card"]').text()
    for (const column of columns) expect(text).toContain(column.label)
  })

  it('wraps instead of truncating, and does not force a horizontal scroller on the card', () => {
    const wrapper = mountCompact({
      rows: [{ id: '1', name: 'Contratos 2026 — revisão final do trimestre com nome propositalmente longo', status: 'ATIVO' }],
    })
    const card = wrapper.find('[data-testid="row-card"]')
    // The cell wraps instead of truncating, and nothing in the card sets a min-width: a card that
    // needed one would be the same off-screen defect in a new shape.
    expect(card.find('[data-testid="card-cell-name"]').classes()).toContain('flex-wrap')
    expect(card.html()).not.toContain('min-w-[720px]')
    expect(card.html()).not.toContain('truncate')
  })

  it('renders the rich empty state inside the narrow layout, with its action slot', () => {
    const wrapper = mountCompact(
      { rows: [], emptyTitle: 'Nada por aqui', emptyHint: 'Crie a primeira pasta.' },
      { 'empty-actions': '<button data-testid="empty-cta">Nova pasta</button>' },
    )
    // Inside the card list, not left behind in a table: below 768 the table is not rendered at all.
    expect(wrapper.find('[data-testid="row-card-list"] [data-testid="table-empty-icon"]').exists()).toBe(true)
    const text = wrapper.text()
    expect(text).toContain('Nada por aqui')
    expect(text).toContain('Crie a primeira pasta.')
    expect(wrapper.find('[data-testid="empty-cta"]').exists()).toBe(true)
    expect(wrapper.findAll('[data-testid="row-card"]')).toHaveLength(0)
  })

  it('renders skeleton cards while loading, never data rows', () => {
    const wrapper = mountCompact({ loading: true, skeletonRows: 3 })
    expect(wrapper.findAll('[data-testid="skeleton-row"]')).toHaveLength(3)
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(0)
    expect(wrapper.findAll('[data-testid="row-card"]')).toHaveLength(0)
    expect(wrapper.find('table').exists()).toBe(false)
  })

  it('keeps the pagination reachable in the narrow layout, with 44px targets', () => {
    const wrapper = mountCompact({ pagination: { current: 2, total: 4 }, pageInfo: 'Página 2 de 4' })
    const footer = wrapper.find('[data-testid="table-pagination"]')
    expect(footer.exists()).toBe(true)
    expect(wrapper.text()).toContain('Página 2 de 4')
    expect(footer.find('[data-testid="table-prev"]').classes()).toContain('min-h-[44px]')
    expect(footer.find('[data-testid="table-next"]').classes()).toContain('min-h-[44px]')
  })

  it('forces the content of every cell to wrap, so a wide action cell cannot overflow the card', () => {
    // Measured in the browser: `/usuarios` and `/grupos` render three actions side by side
    // (`inline-flex` + `gap-1`) and the last one landed at `right=402` inside a 375 viewport — the
    // same "the action exists and is off-screen" defect P1-01 is about, one level down. A cell that
    // only wraps its own text still lets an unsplittable child run off the card.
    const wrapper = mountCompact(
      { columns },
      { 'cell:actions': '<span class="inline-flex items-center gap-1"><button data-testid="a1">A</button><button data-testid="a2">B</button><button data-testid="a3">C</button></span>' },
    )
    const cell = wrapper.find('[data-testid="card-cell-actions"]')
    const value = cell.find('.min-w-0')
    expect(value.classes().join(' ')).toContain('[&>*]:flex-wrap')
  })

  it('swaps layout when the viewport crosses the breakpoint, without duplicating rows', async () => {
    const wrapper = mountCompact()
    expect(wrapper.find('[data-testid="row-card-list"]').exists()).toBe(true)
    viewport!.resize(false)
    await wrapper.vm.$nextTick()
    expect(wrapper.find('table').exists()).toBe(true)
    expect(wrapper.find('[data-testid="row-card-list"]').exists()).toBe(false)
    // Exactly one node per row in each layout: rendering both at once would make the harness measure
    // a `display:none` twin of every action, which is a target that cannot be hit.
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(1)
  })
})

describe('BaseDataTable empty state suppression (UX-B83-P1-02)', () => {
  it('renders no empty text when the listing failed and the host suppresses it', () => {
    viewport = stubViewport(false)
    const wrapper = mount(BaseDataTable, {
      props: {
        columns,
        rows: [],
        emptyMessage: 'Vazio',
        emptyTitle: 'Nenhum item por aqui ainda',
        emptyHint: 'Crie uma pasta ou envie um arquivo para começar.',
        emptySuppressed: true,
      },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.text()).not.toContain('Nenhum item por aqui ainda')
    expect(wrapper.text()).not.toContain('Crie uma pasta ou envie um arquivo para começar.')
    expect(wrapper.find('[data-testid="table-empty-icon"]').exists()).toBe(false)
    // Suppression hides the invitation, not the table: a failed load still renders its frame.
    expect(wrapper.find('table').exists()).toBe(true)
  })

  it('suppresses the empty state in the narrow layout too', () => {
    const wrapper = mountCompact({ rows: [], emptyTitle: 'Nenhum item por aqui ainda', emptySuppressed: true })
    expect(wrapper.text()).not.toContain('Nenhum item por aqui ainda')
    expect(wrapper.find('[data-testid="table-empty-icon"]').exists()).toBe(false)
  })

  it('still renders the empty state when nothing was suppressed', () => {
    viewport = stubViewport(false)
    const wrapper = mount(BaseDataTable, {
      props: { columns, rows: [], emptyMessage: 'Vazio', emptyTitle: 'Nenhum item por aqui ainda' },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.text()).toContain('Nenhum item por aqui ainda')
  })
})
