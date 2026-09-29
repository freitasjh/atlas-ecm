import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { createPinia, setActivePinia } from 'pinia'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import DocListView from '@/modules/documents/pages/DocListView.vue'
import { http } from '@/lib/axios'

function mountList() {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  setActivePinia(createPinia())
  return mount(DocListView, {
    global: {
      plugins: [i18n],
      stubs: {
        ConfirmDialog: { template: '<div />', props: ['open', 'title', 'message', 'confirmLabel', 'danger', 'loading'] },
        DocumentFormModal: { template: '<div />', props: ['open', 'editing'] },
        RouterLink: { template: '<a><slot /></a>', props: ['to'] },
      },
    },
  })
}

describe('DocListView', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
  })

  it('renders title and fetches page', async () => {
    const wrapper = mountList()
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Documentos')
    expect(http.get).toHaveBeenCalled()
  })

  it('shows empty state with date filters present', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.find('[data-testid="filter-tags-toggle"]').trigger('click')
    expect(wrapper.find('input[name="dateFrom"]').exists()).toBe(true)
    expect(wrapper.find('input[name="dateTo"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Nenhum documento')
  })

  it('renders status filter options', async () => {
    const wrapper = mountList()
    await wrapper.vm.$nextTick()
    await wrapper.find('[data-testid="filter-tags-toggle"]').trigger('click')
    const options = wrapper.find('select[name="status"]').findAll('option')
    expect(options.length).toBeGreaterThanOrEqual(4)
  })

  it('renders filter tags with table pagination and empty CTA', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="filter-tags-toggle"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="table-pagination"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Nenhum documento cadastrado ainda.')
    expect(wrapper.find('[data-testid="table-empty-icon"]').exists()).toBe(true)
  })

  it('uses lean Drive toolbar with compact density table', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const toolbar = wrapper.find('[data-testid="docs-toolbar"]')
    expect(toolbar.exists()).toBe(true)
    expect(toolbar.classes()).toContain('h-[52px]')
    expect(wrapper.find('table').classes()).toContain('text-[13px]')
    expect(wrapper.find('[data-testid="docs-filters-popover"]').exists()).toBe(false)
    await wrapper.find('[data-testid="filter-tags-toggle"]').trigger('click')
    expect(wrapper.find('[data-testid="docs-filters-popover"]').exists()).toBe(true)
  })
})
