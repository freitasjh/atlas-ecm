import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import UserListView from '@/modules/users/pages/UserListView.vue'

const member = {
  id: 'm1',
  companyId: 'c1',
  userId: 'u1',
  status: 'ACTIVE',
  mustChangePassword: false,
  name: 'Ana Souza',
  email: 'ana@example.com',
  inviteExpiresAt: null,
  createdAt: null,
}

function buildRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/users', name: 'users', component: { template: '<div />' } }],
  })
}

function mountList() {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
  const pinia = createPinia()
  setActivePinia(pinia)
  vi.spyOn(http, 'get').mockResolvedValue({
    data: { content: [member], totalElements: 1, totalPages: 1, number: 0, size: 20 },
  } as never)
  return mount(UserListView, { global: { plugins: [i18n, pinia, buildRouter()] } })
}

describe('UserListView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('renders rows with translated status and no literals', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Ana Souza')
    expect(wrapper.text()).toContain('ana@example.com')
    expect(wrapper.text()).toContain('Ativo')
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(1)
  })

  it('quick search filters client-side by name and email', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    await wrapper.find('input[type="search"]').setValue('zzz-no-match')
    await new Promise((resolve) => setTimeout(resolve, 350))
    await wrapper.vm.$nextTick()
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(0)
    expect(wrapper.text()).toContain('Nenhum usuário encontrado.')
  })

  it('shows fresh empty state with create CTA when page is empty and no filters', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 },
    } as never)
    const wrapper = mount(UserListView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Nenhum usuário cadastrado ainda.')
    expect(wrapper.find('button[aria-label="Novo usuário"]').exists()).toBe(true)
  })

  it('shows load error with retry action', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    const get = vi.spyOn(http, 'get').mockRejectedValue(new Error('request-failed'))
    const wrapper = mount(UserListView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Não foi possível carregar os usuários.')
    expect(get).toHaveBeenCalledTimes(1)
    await wrapper.find('button').trigger('click')
  })

  it('renders lean Drive toolbar: 52px, inline search, popover filters, single md CTA', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const toolbar = wrapper.find('[data-testid="users-toolbar"]')
    expect(toolbar.exists()).toBe(true)
    expect(toolbar.classes()).toContain('h-[52px]')
    const cta = wrapper.find('button[aria-label="Novo usuário"]')
    expect(cta.exists()).toBe(true)
    expect(wrapper.find('[data-testid="filter-tags-toggle"]').attributes('aria-expanded')).toBe('false')
    expect(wrapper.find('table').classes()).toContain('min-w-[720px]')
    expect(wrapper.find('table').classes()).toContain('text-[13px]')
  })

  it('renders active filter tags and removes one on pill remove', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    await wrapper.find('[data-testid="filter-tags-toggle"]').trigger('click')
    await wrapper.find('select[name="status"]').setValue('ACTIVE')
    const searchButton = wrapper.findAll('button').find((button) => button.text() === 'Buscar')
    expect(searchButton).toBeTruthy()
    await searchButton?.trigger('click')
    await wrapper.vm.$nextTick()
    expect(wrapper.findAll('[data-testid="filter-tag"]')).toHaveLength(1)
    expect(wrapper.text()).toContain('Filtros ativos')
    await wrapper.find('[data-testid="filter-tag-remove"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(wrapper.findAll('[data-testid="filter-tag"]')).toHaveLength(0)
  })

  it('renders table pagination with page info', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="table-pagination"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Página 1 de 1')
    expect(wrapper.find('[data-testid="table-prev"]').attributes('disabled')).toBeDefined()
    expect(wrapper.find('[data-testid="table-next"]').attributes('disabled')).toBeDefined()
  })

  it('block action calls endpoint without company selector', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { ...member, status: 'BLOCKED' } } as never)
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [{ ...member, status: 'BLOCKED' }], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    await wrapper.find('button[aria-label="Bloquear: Ana Souza"]').trigger('click')
    expect(post).toHaveBeenCalledWith('/internal/company-users/m1/block', { reason: undefined })
  })
})
