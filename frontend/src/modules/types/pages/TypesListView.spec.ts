import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { createPinia, setActivePinia } from 'pinia'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import TypesListView from '@/modules/types/pages/TypesListView.vue'
import { useTypeStore } from '@/modules/types/store/useDocumentTypeStore'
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

  it('keeps list rows visible and the edit button disabled while detail loads', async () => {
    const row = { id: 'type-qa', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE', documentCount: 0, fields: null }
    let resolveDetail: (value: unknown) => void = () => {}
    vi.spyOn(http, 'get').mockImplementation(((url: string) => {
      if (url.includes('/filter')) return Promise.resolve({ data: { content: [row], totalElements: 1, totalPages: 1, number: 0, size: 20 } })
      if (url === '/internal/types/type-qa') return new Promise((resolve) => { resolveDetail = resolve })
      return Promise.resolve({ data: {} })
    }) as never)

    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const store = useTypeStore()
    expect(store.isLoading).toBe(false)
    const editButton = wrapper.findAll('button').find((button) => button.attributes('aria-label')?.startsWith('Editar'))!
    await editButton.trigger('click')
    await wrapper.vm.$nextTick()

    expect(store.isLoading).toBe(false)
    expect(wrapper.findAll('[data-testid="skeleton-row"]')).toHaveLength(0)
    expect(wrapper.find('[data-testid="data-row"]').exists()).toBe(true)
    expect(editButton.attributes('disabled')).toBeDefined()
    expect(wrapper.findComponent({ name: 'TypeFormModal' }).props('open')).toBe(false)

    resolveDetail({ data: { ...row, fields: [{ key: 'departamento', label: 'Departamento', fieldType: 'TEXT', required: true }] } })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.findComponent({ name: 'TypeFormModal' }).props('open')).toBe(true)
    vi.restoreAllMocks()
  })

  it('does not open the modal when the returned detail id differs from the row', async () => {
    const row = { id: 'type-qa', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE', documentCount: 0, fields: null }
    vi.spyOn(http, 'get').mockImplementation(((url: string) => {
      if (url.includes('/filter')) return Promise.resolve({ data: { content: [row], totalElements: 1, totalPages: 1, number: 0, size: 20 } })
      if (url === '/internal/types/type-qa') return Promise.resolve({ data: { ...row, id: 'other-id', fields: [{ key: 'k', label: 'K', fieldType: 'TEXT', required: false }] } })
      return Promise.resolve({ data: {} })
    }) as never)

    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const editButton = wrapper.findAll('button').find((button) => button.attributes('aria-label')?.startsWith('Editar'))!
    await editButton.trigger('click')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    const modal = wrapper.findComponent({ name: 'TypeFormModal' })
    expect(modal.props('open')).toBe(false)
    expect(modal.props('editing')).toBeNull()
    expect(wrapper.text()).toContain('Não foi possível carregar os detalhes do tipo.')
    vi.restoreAllMocks()
  })

  it('retries the detail GET (not the list filter) and exposes the detail error code', async () => {
    const row = { id: 'type-qa', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE', documentCount: 0, fields: null }
    const get = vi.spyOn(http, 'get').mockImplementation(((url: string) => {
      if (url.includes('/filter')) return Promise.resolve({ data: { content: [row], totalElements: 1, totalPages: 1, number: 0, size: 20 } })
      return Promise.reject({ response: { status: 500, data: { message: 'detail failed', code: 'DETAIL_LOAD_FAILED' } } })
    }) as never)

    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const editButton = wrapper.findAll('button').find((button) => button.attributes('aria-label')?.startsWith('Editar'))!
    await editButton.trigger('click')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    const modal = wrapper.findComponent({ name: 'TypeFormModal' })
    expect(modal.props('open')).toBe(false)
    expect(modal.props('editing')).toBeNull()
    expect(useTypeStore().error).toBe('DETAIL_LOAD_FAILED')
    expect(wrapper.text()).not.toContain('Não foi possível carregar os tipos.')
    expect(wrapper.text()).toContain('Não foi possível carregar os detalhes do tipo.')

    const countCalls = (suffix: string) => get.mock.calls.filter((call) => String(call[0]).includes(suffix)).length
    const filterBefore = countCalls('/filter')
    const detailBefore = countCalls('/internal/types/type-qa')
    const retry = wrapper.findAll('button').find((button) => button.text() === 'Tentar novamente')!
    await retry.trigger('click')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    expect(countCalls('/internal/types/type-qa')).toBe(detailBefore + 1)
    expect(countCalls('/filter')).toBe(filterBefore)
    vi.restoreAllMocks()
  })

  it('shows only actionError when deleting fails', async () => {
    const row = { id: 'type-qa', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE', documentCount: 0, fields: null }
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [row], totalElements: 1, totalPages: 1, number: 0, size: 20 } } as never)
    const del = vi.spyOn(http, 'delete').mockRejectedValue({ response: { status: 409, data: { message: 'in use', code: 'TYPE_IN_USE' } } })

    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const vm = wrapper.vm as unknown as { deleteTarget: Record<string, unknown> | null; confirmDelete: () => Promise<void>; listError: string | null; actionError: string | null }
    vm.deleteTarget = row
    await vm.confirmDelete()
    await wrapper.vm.$nextTick()

    expect(vm.listError).toBeNull()
    expect(vm.actionError).toBe('types.errors.TYPE_IN_USE')
    expect(del).toHaveBeenCalledWith('/internal/types/type-qa')
    expect(wrapper.text()).not.toContain('Não foi possível carregar os tipos.')
    expect(wrapper.text()).toContain('O tipo está em uso por documentos.')
    vi.restoreAllMocks()
  })

  it('ignores concurrent retries and disables retry while detail is loading', async () => {
    const row = { id: 'type-qa', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE', documentCount: 0, fields: null }
    let failDetail = true
    let resolveDetail: (value: unknown) => void = () => {}
    const get = vi.spyOn(http, 'get').mockImplementation(((url: string) => {
      if (url.includes('/filter')) return Promise.resolve({ data: { content: [row], totalElements: 1, totalPages: 1, number: 0, size: 20 } })
      if (failDetail) return Promise.reject({ response: { status: 500, data: { message: 'detail failed', code: 'DETAIL_LOAD_FAILED' } } })
      return new Promise((resolve) => { resolveDetail = resolve })
    }) as never)

    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const editButton = wrapper.findAll('button').find((button) => button.attributes('aria-label')?.startsWith('Editar'))!
    await editButton.trigger('click')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    failDetail = false
    const detailCalls = () => get.mock.calls.filter((call) => String(call[0]).includes('/internal/types/type-qa')).length
    const before = detailCalls()
    const retry = () => wrapper.findAll('button').find((button) => button.text() === 'Tentar novamente')!
    await retry().trigger('click')
    await wrapper.vm.$nextTick()
    expect(retry().attributes('disabled')).toBeDefined()
    await retry().trigger('click')
    await wrapper.vm.$nextTick()
    expect(detailCalls()).toBe(before + 1)

    resolveDetail({ data: { ...row, fields: [{ key: 'departamento', label: 'Departamento', fieldType: 'TEXT', required: true }] } })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.findComponent({ name: 'TypeFormModal' }).props('open')).toBe(true)
    vi.restoreAllMocks()
  })

  it('surfaces a failed refetch after a successful delete as listError', async () => {
    const row = { id: 'type-qa', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE', documentCount: 0, fields: null }
    let filterCalls = 0
    vi.spyOn(http, 'get').mockImplementation(((url: string) => {
      if (url.includes('/filter')) {
        filterCalls += 1
        if (filterCalls === 1) return Promise.resolve({ data: { content: [row], totalElements: 1, totalPages: 1, number: 0, size: 20 } })
        return Promise.reject({ response: { status: 500, data: { message: 'refetch failed', code: 'RELOAD_FAILED' } } })
      }
      return Promise.resolve({ data: {} })
    }) as never)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)

    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const vm = wrapper.vm as unknown as { deleteTarget: Record<string, unknown> | null; confirmDelete: () => Promise<void>; listError: string | null; actionError: string | null }
    vm.deleteTarget = row
    await vm.confirmDelete()
    await wrapper.vm.$nextTick()

    expect(vm.listError).toBe('RELOAD_FAILED')
    expect(vm.actionError).toBeNull()
    expect(wrapper.text()).toContain('Não foi possível carregar os tipos.')
    vi.restoreAllMocks()
  })

  it('clears the detail error when opening the create modal', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const wrapper = mountList()
    const vm = wrapper.vm as unknown as { detailErrorRow: Record<string, unknown> | null; openCreate: () => void }
    vm.detailErrorRow = { id: 'type-qa' }
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Não foi possível carregar os detalhes do tipo.')

    vm.openCreate()
    await wrapper.vm.$nextTick()
    expect(vm.detailErrorRow).toBeNull()
    expect(wrapper.text()).not.toContain('Não foi possível carregar os detalhes do tipo.')
    expect(wrapper.findComponent({ name: 'TypeFormModal' }).props('open')).toBe(true)
    vi.restoreAllMocks()
  })
})
