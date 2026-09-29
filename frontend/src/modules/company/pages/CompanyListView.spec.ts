import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import CompanyListView from '@/modules/company/pages/CompanyListView.vue'

const company = {
  id: 'c1',
  legalName: 'Acme Ltda',
  tradeName: 'Acme',
  document: '12.345.678/0001-99',
  slug: 'acme',
  status: 'ACTIVE',
  type: 'LEGAL_ENTITY',
  address: { city: 'São Paulo', state: 'SP' },
}

function buildRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/companies', name: 'companies', component: { template: '<div />' } },
      { path: '/companies/new', name: 'company-new', component: { template: '<div />' } },
      { path: '/companies/:id', name: 'company-edit', component: { template: '<div />' } },
    ],
  })
}

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

function mountList(payload = { content: [company], totalElements: 1, totalPages: 1, number: 0, size: 20 }) {
  const i18n = buildI18n()
  const pinia = createPinia()
  setActivePinia(pinia)
  vi.spyOn(http, 'get').mockResolvedValue({ data: payload } as never)
  return mount(CompanyListView, { global: { plugins: [i18n, pinia, buildRouter()] } })
}

async function flush(wrapper: { vm: { $nextTick: () => Promise<void> } }) {
  await new Promise((resolve) => setTimeout(resolve, 0))
  await wrapper.vm.$nextTick()
}

describe('CompanyListView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('renders rows with translated badges and zero literals', async () => {
    const wrapper = mountList()
    await flush(wrapper)
    expect(wrapper.text()).toContain('Acme')
    expect(wrapper.text()).toContain('Ativa')
    expect(wrapper.text()).toContain('Pessoa jurídica')
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(1)
  })

  it('uses lean toolbar: section a11y, 52px header, single CTA', async () => {
    const wrapper = mountList()
    await flush(wrapper)
    expect(wrapper.find('section[aria-label="Empresas"]').exists()).toBe(true)
    expect(wrapper.find('h1.sr-only').exists()).toBe(true)
    const toolbar = wrapper.find('[data-testid="company-toolbar"]')
    expect(toolbar.exists()).toBe(true)
    expect(toolbar.classes()).toContain('h-[52px]')
    expect(wrapper.find('button[aria-label="Nova empresa"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="company-filters-popover"]').exists()).toBe(false)
    await wrapper.find('[data-testid="filter-tags-toggle"]').trigger('click')
    expect(wrapper.find('[data-testid="company-filters-popover"]').exists()).toBe(true)
  })

  it('renders compact density table with h-3.5 icons', async () => {
    const wrapper = mountList()
    await flush(wrapper)
    expect(wrapper.find('table').classes()).toContain('text-[13px]')
    const toggleIcon = wrapper.find('[data-testid="filter-tags-toggle"] svg')
    expect(toggleIcon.classes()).toContain('h-3.5')
  })

  it('quick search filters client-side', async () => {
    const wrapper = mountList()
    await flush(wrapper)
    await wrapper.find('input[name="quick-search"]').setValue('zzz-no-match')
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(0)
    expect(wrapper.text()).toContain('Nenhuma empresa encontrada.')
  })

  it('shows fresh empty state with create CTA when page is empty and no filters', async () => {
    const wrapper = mountList({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 })
    await flush(wrapper)
    expect(wrapper.text()).toContain('Nenhuma empresa cadastrada ainda.')
    expect(wrapper.text()).toContain('Crie a primeira empresa')
    expect(wrapper.find('button[aria-label="Nova empresa"]').exists()).toBe(true)
  })

  it('shows filter hint instead of fresh CTA when quick search has no match', async () => {
    const wrapper = mountList()
    await flush(wrapper)
    await wrapper.find('input[name="quick-search"]').setValue('zzz-no-match')
    expect(wrapper.text()).toContain('Nenhuma empresa encontrada.')
    expect(wrapper.text()).not.toContain('Nenhuma empresa cadastrada ainda.')
  })

  it('renders active filter tags with table pagination', async () => {
    const wrapper = mountList()
    await flush(wrapper)
    await wrapper.find('[data-testid="filter-tags-toggle"]').trigger('click')
    await wrapper.find('select[name="status"]').setValue('ACTIVE')
    const searchButton = wrapper.findAll('button').find((button) => button.text() === 'Buscar')
    await searchButton?.trigger('click')
    await flush(wrapper)
    expect(wrapper.findAll('[data-testid="filter-tag"]')).toHaveLength(1)
    expect(wrapper.find('[data-testid="table-pagination"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Página 1 de 1')
  })

  it('announces result count via aria-live', async () => {
    const wrapper = mountList()
    await flush(wrapper)
    expect(wrapper.text()).toContain('1 de 1 empresas')
  })

  it('suspend flow calls PATCH status endpoint after confirm', async () => {
    const wrapper = mountList()
    await flush(wrapper)
    const patch = vi.spyOn(http, 'patch').mockResolvedValue({ data: { ...company, status: 'SUSPENDED' } } as never)
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [{ ...company, status: 'SUSPENDED' }], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    await wrapper.find('button[aria-label="Suspender: Acme"]').trigger('click')
    expect(wrapper.findComponent({ name: 'ConfirmDialog' }).exists()).toBe(true)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    expect(patch).toHaveBeenCalledWith('/internal/companies/c1/status', { status: 'SUSPENDED' })
  })

  it('shows load error with retry', async () => {
    const i18n = buildI18n()
    const pinia = createPinia()
    setActivePinia(pinia)
    vi.spyOn(http, 'get').mockRejectedValue(new Error('request-failed'))
    const wrapper = mount(CompanyListView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    await flush(wrapper)
    expect(wrapper.text()).toContain('Não foi possível carregar as empresas.')
  })
})
