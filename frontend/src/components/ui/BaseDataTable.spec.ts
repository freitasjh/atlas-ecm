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

describe('BaseDataTable', () => {
  it('renders headers and rows with fallback for null cells', () => {
    const wrapper = mount(BaseDataTable, {
      props: {
        columns,
        rows: [{ id: '1', tradeName: 'Acme', status: null }],
        emptyMessage: 'Empty',
        globalFilterFields: ['tradeName', 'status'],
      },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.text()).toContain('Name')
    expect(wrapper.text()).toContain('Acme')
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(1)
  })

  it('renders empty state when no rows', () => {
    const wrapper = mount(BaseDataTable, {
      props: { columns, rows: [], emptyMessage: 'Nothing here' },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.text()).toContain('Nothing here')
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(0)
  })

  it('keeps horizontal scroll on mobile via min-width table', () => {
    const wrapper = mount(BaseDataTable, {
      props: {
        columns,
        rows: [{ id: '1', tradeName: 'Acme', status: 'ACTIVE' }],
        emptyMessage: 'Empty',
        globalFilterFields: ['tradeName', 'status'],
      },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.find('table').classes()).toContain('min-w-[720px]')
    expect(wrapper.find('.overflow-x-auto').exists()).toBe(true)
  })

  it('renders compact density with 40px rows and 13px type', () => {
    const wrapper = mount(BaseDataTable, {
      props: {
        columns,
        rows: [{ id: '1', tradeName: 'Acme', status: 'ACTIVE' }],
        emptyMessage: 'Empty',
        density: 'compact',
      },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.find('table').classes().join(' ')).toContain('text-[13px]')
    expect(wrapper.find('[data-testid="data-row"]').classes().join(' ')).toContain('group')
    const html = wrapper.html()
    expect(html).toContain('min-h-[40px]')
  })

  it('renders loading spinner instead of rows', () => {
    const wrapper = mount(BaseDataTable, {
      props: { columns, rows: [{ id: '1' }], loading: true, emptyMessage: 'Empty' },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(0)
    expect(wrapper.find('[aria-busy="true"]').exists()).toBe(true)
  })
})
