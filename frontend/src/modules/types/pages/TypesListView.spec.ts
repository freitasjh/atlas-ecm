import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { createPinia, setActivePinia } from 'pinia'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import TypesListView from '@/modules/types/pages/TypesListView.vue'
import { http } from '@/lib/axios'

function mountList() {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  setActivePinia(createPinia())
  return mount(TypesListView, {
    global: {
      plugins: [i18n],
      stubs: {
        ConfirmDialog: { template: '<div />', props: ['open', 'title', 'message', 'confirmLabel', 'danger', 'loading'] },
        TypeFormModal: { template: '<div />', props: ['open', 'editing'] },
      },
    },
  })
}

describe('TypesListView', () => {
  it('renders title and triggers filter fetch', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const wrapper = mountList()
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Tipos documentais')
    expect(get).toHaveBeenCalled()
    get.mockRestore()
  })

  it('shows empty state when no rows', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(wrapper.text()).toContain('Nenhum tipo')
    vi.restoreAllMocks()
  })

  it('renders filter tags toggle with table pagination and empty CTA', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="filter-tags-toggle"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="table-pagination"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Nenhum tipo cadastrado ainda.')
    expect(wrapper.find('[data-testid="table-empty-icon"]').exists()).toBe(true)
    vi.restoreAllMocks()
  })

  it('uses lean Drive toolbar with compact density table', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const toolbar = wrapper.find('[data-testid="types-toolbar"]')
    expect(toolbar.exists()).toBe(true)
    expect(toolbar.classes()).toContain('h-[52px]')
    expect(wrapper.find('table').classes()).toContain('text-[13px]')
    expect(wrapper.find('[data-testid="types-filters-popover"]').exists()).toBe(false)
    await wrapper.find('[data-testid="filter-tags-toggle"]').trigger('click')
    expect(wrapper.find('[data-testid="types-filters-popover"]').exists()).toBe(true)
    vi.restoreAllMocks()
  })
})
