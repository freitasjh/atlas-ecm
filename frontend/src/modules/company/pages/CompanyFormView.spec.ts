import { describe, expect, it, vi, beforeEach } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import CompanyFormView from '@/modules/company/pages/CompanyFormView.vue'

const company = {
  id: 'c1',
  legalName: 'Acme Ltda',
  tradeName: 'Acme',
  document: '12345678000199',
  slug: 'acme',
  status: 'ACTIVE',
  type: 'LEGAL_ENTITY',
  mainEmail: 'contato@acme.com',
  phone: '',
  cellPhone: '',
  website: '',
  address: { street: 'Rua A', city: 'São Paulo', state: 'SP', zipCode: '01310000' },
}

function buildRouter(path: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/companies', name: 'companies', component: { template: '<div />' } },
      { path: '/companies/new', name: 'company-new', component: CompanyFormView },
      { path: '/companies/:id', name: 'company-edit', component: CompanyFormView },
    ],
  })
  void router.push(path)
  return router
}

describe('CompanyFormView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('create mode renders all four sections without wizard stepper', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = buildRouter('/companies/new')
    await router.isReady()
    const wrapper = mount(CompanyFormView, { global: { plugins: [i18n, pinia, router] } })
    expect(wrapper.text()).toContain('Nova empresa')
    expect(wrapper.text()).toContain('Identificação')
    expect(wrapper.text()).toContain('Contato')
    expect(wrapper.text()).toContain('Endereço')
    expect(wrapper.text()).toContain('Acesso')
  })

  it('create mode blocks submit on validation without http call', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = buildRouter('/companies/new')
    await router.isReady()
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: {} } as never)
    const wrapper = mount(CompanyFormView, { global: { plugins: [i18n, pinia, router] } })
    await wrapper.find('form').trigger('submit.prevent')
    await wrapper.vm.$nextTick()
    expect(post).not.toHaveBeenCalled()
  })

  it('edit mode loads company and hides admin section', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    vi.spyOn(http, 'get').mockResolvedValue({ data: company } as never)
    const router = buildRouter('/companies/c1')
    await router.isReady()
    const wrapper = mount(CompanyFormView, { global: { plugins: [i18n, pinia, router] } })
    await flushPromises()
    await flushPromises()
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Editar empresa')
    expect(wrapper.text()).not.toContain('Acesso')
    expect((wrapper.find('input[name="tradeName"]').element as HTMLInputElement).value).toBe('Acme')
  })

  it('create mode renders section anchor nav and full-width mobile actions', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = buildRouter('/companies/new')
    await router.isReady()
    const wrapper = mount(CompanyFormView, { global: { plugins: [i18n, pinia, router] } })
    expect(wrapper.find('a[href="#company-section-identification"]').exists()).toBe(true)
    expect(wrapper.find('a[href="#company-section-address"]').exists()).toBe(true)
    expect(wrapper.find('#company-section-identification').exists()).toBe(true)
    const save = wrapper.find('button[type="submit"]')
    expect(save.classes()).toContain('w-full')
    expect(save.classes()).toContain('min-h-[44px]')
  })
})
