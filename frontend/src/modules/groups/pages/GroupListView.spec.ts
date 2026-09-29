import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import GroupListView from '@/modules/groups/pages/GroupListView.vue'

const sysGroup = {
  id: 'g0',
  name: 'Administradores',
  description: null,
  code: 'ADMINISTRADORES',
  status: 'ACTIVE',
  type: 'SYSTEM',
  memberCount: 3,
  createdBy: null,
  createdAt: null,
  updatedAt: null,
}

const customGroup = {
  id: 'g1',
  name: 'Financeiro',
  description: 'Time financeiro',
  code: 'FINANCEIRO',
  status: 'ACTIVE',
  type: 'CUSTOM',
  memberCount: 2,
  createdBy: null,
  createdAt: null,
  updatedAt: null,
}

function buildRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/groups', name: 'groups', component: { template: '<div />' } }],
  })
}

function mountList(payload = { content: [sysGroup, customGroup], totalElements: 2, totalPages: 1, number: 0, size: 20 }) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
  const pinia = createPinia()
  setActivePinia(pinia)
  vi.spyOn(http, 'get').mockResolvedValue({ data: payload } as never)
  return mount(GroupListView, { global: { plugins: [i18n, pinia, buildRouter()] } })
}

describe('GroupListView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('renders groups with badges and memberCount link', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Financeiro')
    expect(wrapper.text()).toContain('FINANCEIRO')
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(2)
    expect(wrapper.find('button[data-testid="members-g1"]').exists()).toBe(true)
  })

  it('hides row actions for SYSTEM groups', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('button[data-testid="members-g0"]').exists()).toBe(true)
    expect(wrapper.find('button[aria-label^="Editar: Administradores"]').exists()).toBe(false)
    expect(wrapper.find('button[aria-label^="Edit: Administradores"]').exists()).toBe(false)
  })

  it('quick search filters client-side', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    await wrapper.find('input[type="search"]').setValue('zzz-no-match')
    await new Promise((resolve) => setTimeout(resolve, 350))
    await wrapper.vm.$nextTick()
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(0)
  })

  it('shows fresh empty state with create CTA', async () => {
    const wrapper = mountList({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Nenhum grupo cadastrado ainda.')
    expect(wrapper.find('button[aria-label="Novo grupo"]').exists()).toBe(true)
  })

  it('shows load error with retry', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    vi.spyOn(http, 'get').mockRejectedValue(new Error('request-failed'))
    const wrapper = mount(GroupListView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Não foi possível carregar os grupos.')
  })

  it('block action calls PATCH status endpoint', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const patch = vi.spyOn(http, 'patch').mockResolvedValue({ data: { ...customGroup, status: 'BLOCKED' } } as never)
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [{ ...customGroup, status: 'BLOCKED' }], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    await wrapper.find('button[aria-label="Bloquear: Financeiro"]').trigger('click')
    expect(patch).toHaveBeenCalledWith('/internal/groups/g1/status', { status: 'BLOCKED' })
  })

  it('delete flow requires force checkbox when group has members', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    await wrapper.find('button[aria-label="Excluir: Financeiro"]').trigger('click')
    expect(wrapper.findComponent({ name: 'ConfirmDialog' }).exists()).toBe(true)
    expect(wrapper.text()).toContain('2')
  })

  it('renders active filter tags with table pagination', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    await wrapper.find('[data-testid="filter-tags-toggle"]').trigger('click')
    await wrapper.find('select[name="status"]').setValue('ACTIVE')
    const searchButton = wrapper.findAll('button').find((button) => button.text() === 'Buscar')
    await searchButton?.trigger('click')
    await wrapper.vm.$nextTick()
    expect(wrapper.findAll('[data-testid="filter-tag"]')).toHaveLength(1)
    expect(wrapper.find('[data-testid="table-pagination"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Página 1 de 1')
  })

  it('uses lean Drive toolbar with compact density table', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const toolbar = wrapper.find('[data-testid="groups-toolbar"]')
    expect(toolbar.exists()).toBe(true)
    expect(toolbar.classes()).toContain('h-[52px]')
    expect(wrapper.find('table').classes()).toContain('text-[13px]')
    expect(wrapper.find('[data-testid="groups-filters-popover"]').exists()).toBe(false)
    await wrapper.find('[data-testid="filter-tags-toggle"]').trigger('click')
    expect(wrapper.find('[data-testid="groups-filters-popover"]').exists()).toBe(true)
  })
})
