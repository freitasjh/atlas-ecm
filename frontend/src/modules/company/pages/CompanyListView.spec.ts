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

describe('CompanyListView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  function mountList() {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [company], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    return mount(CompanyListView, { global: { plugins: [i18n, pinia, buildRouter()] } })
  }

  it('renders rows and translated status without literals', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Acme')
    expect(wrapper.text()).toContain('Ativa')
    expect(wrapper.text()).toContain('Pessoa jurídica')
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(1)
  })

  it('quick search filters client-side', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    await wrapper.find('input[name="quick"]').setValue('zzz-no-match')
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(0)
    expect(wrapper.text()).toContain('Nenhuma empresa encontrada.')
  })

  it('shows empty state when page is empty', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 },
    } as never)
    const wrapper = mount(CompanyListView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Nenhuma empresa encontrada.')
  })

  it('renders mobile affordances: full-width CTA, collapsible filters, scrollable table', async () => {
    const wrapper = mountList()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const cta = wrapper.find('button[aria-label="Nova empresa"]')
    expect(cta.exists()).toBe(true)
    expect(cta.classes()).toContain('min-h-[44px]')
    expect(cta.classes()).toContain('w-full')
    const toggle = wrapper.find('button[aria-expanded]')
    expect(toggle.exists()).toBe(true)
    expect(wrapper.find('table').classes()).toContain('min-w-[720px]')
  })
})
