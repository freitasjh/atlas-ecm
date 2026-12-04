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
        ConfirmDialog: { name: 'ConfirmDialog', template: '<div />', props: ['open', 'title', 'message', 'confirmLabel', 'danger', 'loading'] },
        TypeFormModal: { name: 'TypeFormModal', template: '<div />', props: ['open', 'editing'] },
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

  it('loads full type by id on edit so modal receives existing schema fields', async () => {
    const row = { id: 'type-qa', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE', documentCount: 0, fields: null }
    const detail = {
      ...row,
      fields: [
        { key: 'departamento', label: 'Departamento', fieldType: 'TEXT', required: true },
        { key: 'projeto', label: 'Projeto', fieldType: 'TEXT', required: false },
      ],
    }
    const get = vi.spyOn(http, 'get').mockImplementation(((url: string) => {
      if (url.includes('/filter')) {
        return Promise.resolve({ data: { content: [row], totalElements: 1, totalPages: 1, number: 0, size: 20 } })
      }
      if (url === '/internal/types/type-qa') return Promise.resolve({ data: detail })
      return Promise.resolve({ data: {} })
    }) as never)

    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    const editButton = wrapper.findAll('button').find((button) => button.attributes('aria-label')?.startsWith('Editar'))
    expect(editButton).toBeDefined()
    await editButton!.trigger('click')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    expect(get.mock.calls.some((call) => String(call[0]).endsWith('/internal/types/type-qa'))).toBe(true)
    const modal = wrapper.findComponent({ name: 'TypeFormModal' })
    const editing = modal.props('editing') as { schema: { fields: unknown[] } } | null
    expect(editing).not.toBeNull()
    expect(editing!.schema.fields).toHaveLength(2)
    expect(editing!.schema.fields.map((field) => (field as { key: string }).key)).toEqual(['departamento', 'projeto'])
    expect(modal.props('open')).toBe(true)
    vi.restoreAllMocks()
  })

  it('keeps edit modal closed and surfaces error when detail load fails', async () => {
    const row = { id: 'type-qa', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE', documentCount: 0, fields: null }
    vi.spyOn(http, 'get').mockImplementation(((url: string) => {
      if (url.includes('/filter')) {
        return Promise.resolve({ data: { content: [row], totalElements: 1, totalPages: 1, number: 0, size: 20 } })
      }
      return Promise.reject(new Error('detail-load-failed'))
    }) as never)

    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const editButton = wrapper.findAll('button').find((button) => button.attributes('aria-label')?.startsWith('Editar'))
    await editButton!.trigger('click')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    const modal = wrapper.findComponent({ name: 'TypeFormModal' })
    expect(modal.props('open')).toBe(false)
    expect(modal.props('editing')).toBeNull()
    expect(wrapper.text()).toContain('Não foi possível carregar os tipos.')
    vi.restoreAllMocks()
  })
})
