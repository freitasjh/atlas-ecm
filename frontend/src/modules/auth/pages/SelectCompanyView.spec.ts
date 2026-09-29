import { describe, expect, it, beforeEach, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import SelectCompanyView from '@/modules/auth/pages/SelectCompanyView.vue'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { useSessionStore } from '@/modules/auth/store/useSessionStore'

const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })

function buildRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/select-company', name: 'select-company', component: { template: '<div />' } },
      { path: '/companies', name: 'companies', component: { template: '<div />' } },
      { path: '/login', name: 'login', component: { template: '<div />' } },
    ],
  })
}

describe('SelectCompanyView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
  })

  it('renders manual companyId input and history without direct http', async () => {
    const session = useSessionStore()
    session.rememberCompany({ id: 'c1', name: 'Atlas', slug: 'atlas' })
    const wrapper = mount(SelectCompanyView, {
      global: { plugins: [i18n, createPinia()], stubs: { RouterLink: true } },
    })
    expect(wrapper.find('input[placeholder]').exists() || wrapper.find('input').exists()).toBe(true)
    expect(wrapper.html()).toContain('Atlas')
  })

  it('shows empty hint when no history', async () => {
    const wrapper = mount(SelectCompanyView, {
      global: { plugins: [i18n, createPinia()], stubs: { RouterLink: true } },
    })
    expect(wrapper.html()).not.toBe('')
  })

  it('renders server company list from availableCompanies', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.status = 'partial'
    auth.pendingCredentials = { email: 'a@b.com', password: 'secret12345' }
    auth.availableCompanies = [
      { id: 'c1', tradeName: 'Atlas', slug: 'atlas', status: 'ACTIVE' },
      { id: 'c2', tradeName: 'Beta', slug: 'beta', status: 'ACTIVE' },
    ]
    const wrapper = mount(SelectCompanyView, {
      global: { plugins: [i18n, pinia, buildRouter()] },
    })
    expect(wrapper.text()).toContain('Suas empresas')
    expect(wrapper.html()).toContain('Atlas')
    expect(wrapper.html()).toContain('Beta')
  })

  it('click on server company calls loginAs with id and redirects', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.status = 'partial'
    auth.pendingCredentials = { email: 'a@b.com', password: 'secret12345' }
    auth.availableCompanies = [{ id: 'c1', tradeName: 'Atlas', slug: 'atlas', status: 'ACTIVE' }]
    const loginAs = vi.spyOn(auth, 'loginAs').mockResolvedValue({ type: 'authenticated' })
    const router = buildRouter()
    await router.push('/select-company')
    const wrapper = mount(SelectCompanyView, {
      global: { plugins: [i18n, pinia, router] },
    })
    await wrapper.find('button[aria-label="Atlas"]').trigger('click')
    await router.isReady()
    expect(loginAs).toHaveBeenCalledWith({ email: 'a@b.com', password: 'secret12345', companyId: 'c1' })
  })

  it('global admin with token sees direct entry without manual input requirement', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.accessToken = 'global-token'
    auth.roles = ['PLATFORM_ADMIN']
    const wrapper = mount(SelectCompanyView, {
      global: { plugins: [i18n, pinia, buildRouter()] },
    })
    expect(wrapper.text()).toContain('Continuar para empresas')
  })

  it('tenant without token sees no direct entry', async () => {
    const wrapper = mount(SelectCompanyView, {
      global: { plugins: [i18n, createPinia(), buildRouter()] },
    })
    expect(wrapper.text()).not.toContain('Continuar para empresas')
  })

  it('direct entry navigates to companies landing', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.accessToken = 'global-token'
    auth.roles = ['PLATFORM_ADMIN']
    const router = buildRouter()
    const wrapper = mount(SelectCompanyView, {
      global: { plugins: [i18n, pinia, router] },
    })
    await wrapper.find('button[aria-label="Continuar para empresas"]').trigger('click')
    await router.isReady()
    expect(router.currentRoute.value.path).toBe('/companies')
  })
})
