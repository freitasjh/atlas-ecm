import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import BaseDataTable from '@/components/ui/BaseDataTable.vue'

const columns = [
  { key: 'tradeName', label: 'Name' },
  { key: 'status', label: 'Status' },
]

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

describe('BaseDataTable extras', () => {
  it('renders linear loader with progressbar role when loading', () => {
    const wrapper = mount(BaseDataTable, {
      props: { columns, rows: [{ id: '1' }], loading: true, emptyMessage: 'Empty' },
      global: { plugins: [buildI18n()] },
    })
    const bar = wrapper.find('[role="progressbar"]')
    expect(bar.exists()).toBe(true)
    expect(bar.attributes('aria-label')).toBe('Carregando dados...')
  })

  it('renders skeleton shimmer rows instead of data rows when loading', () => {
    const wrapper = mount(BaseDataTable, {
      props: { columns, rows: [{ id: '1' }], loading: true, emptyMessage: 'Empty', skeletonRows: 3 },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(0)
    expect(wrapper.findAll('[data-testid="skeleton-row"]')).toHaveLength(3)
    expect(wrapper.find('[data-testid="skeleton-row"] .animate-pulse').exists()).toBe(true)
  })

  it('renders rich empty state with title, hint and actions slot', () => {
    const wrapper = mount(BaseDataTable, {
      props: {
        columns,
        rows: [],
        emptyMessage: 'Fallback',
        emptyTitle: 'Nada por aqui',
        emptyHint: 'Ajuste os filtros.',
      },
      slots: { 'empty-actions': '<button>Novo</button>' },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.text()).toContain('Nada por aqui')
    expect(wrapper.text()).toContain('Ajuste os filtros.')
    expect(wrapper.text()).toContain('Novo')
    expect(wrapper.find('[data-testid="table-empty-icon"]').exists()).toBe(true)
  })

  it('falls back to emptyMessage when no rich empty props', () => {
    const wrapper = mount(BaseDataTable, {
      props: { columns, rows: [], emptyMessage: 'Fallback' },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.text()).toContain('Fallback')
  })

  it('renders pagination footer with info and emits prev/next', async () => {
    const wrapper = mount(BaseDataTable, {
      props: {
        columns,
        rows: [{ id: '1', tradeName: 'Acme', status: 'ACTIVE' }],
        emptyMessage: 'Empty',
        pagination: { current: 2, total: 4 },
        pageInfo: 'Página 2 de 4',
      },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.text()).toContain('Página 2 de 4')
    await wrapper.find('[data-testid="table-prev"]').trigger('click')
    await wrapper.find('[data-testid="table-next"]').trigger('click')
    expect(wrapper.emitted('prev')).toHaveLength(1)
    expect(wrapper.emitted('next')).toHaveLength(1)
  })

  it('omits pagination footer when pagination prop absent', () => {
    const wrapper = mount(BaseDataTable, {
      props: { columns, rows: [], emptyMessage: 'Empty' },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.find('[data-testid="table-pagination"]').exists()).toBe(false)
  })
})
