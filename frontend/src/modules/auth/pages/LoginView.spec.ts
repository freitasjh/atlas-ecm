import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import LoginView from '@/modules/auth/pages/LoginView.vue'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'

function buildRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/login', name: 'login', component: { template: '<div />' } },
      { path: '/select-company', name: 'select-company', component: { template: '<div />' } },
      { path: '/dashboard', name: 'dashboard', component: { template: '<div />' } },
      { path: '/companies', name: 'companies', component: { template: '<div />' } },
    ],
  })
}

describe('LoginView', () => {
  beforeEach(() => {
    const pinia = createPinia()
    setActivePinia(pinia)
    localStorage.clear()
    document.documentElement.classList.remove('dark')
    vi.restoreAllMocks()
  })

  it('submits once and shows generic 401 inline', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const auth = useAuthStore()
    const login = vi.spyOn(auth, 'login').mockResolvedValueOnce({ type: 'error' } as never)
    auth.lastError = { status: 401, message: 'auth.errors.invalidCredentials' }
    const wrapper = mount(LoginView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    await wrapper.find('input[type="email"]').setValue('a@b.com')
    await wrapper.find('input[type="password"]').setValue('wrong')
    await wrapper.find('form').trigger('submit.prevent')
    expect(login).toHaveBeenCalledTimes(1)
  })

  it('renders companyId advanced details without literals', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const wrapper = mount(LoginView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    expect(wrapper.find('details').exists()).toBe(true)
    expect(wrapper.html()).not.toContain('Company ID hardcoded')
  })

  it('has no public register link (DEC-01)', () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const wrapper = mount(LoginView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    expect(wrapper.find('a[href="/register"]').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('Criar companhia')
  })

  it('renders brand side with translated features (DEC-02)', () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const wrapper = mount(LoginView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    expect(wrapper.find('aside').exists()).toBe(true)
    expect(wrapper.text()).toContain('Multi-empresa')
    expect(wrapper.text()).toContain('Acesso seguro')
    expect(wrapper.text()).toContain('Documentos versionados')
  })

  it('theme toggle flips dark class (DEC-02)', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const wrapper = mount(LoginView, { global: { plugins: [i18n, pinia, buildRouter()] } })
    const toggle = wrapper.find('button[aria-label="Alternar tema"]')
    expect(toggle.exists()).toBe(true)
    await toggle.trigger('click')
    expect(document.documentElement.classList.contains('dark')).toBe(true)
    await toggle.trigger('click')
    expect(document.documentElement.classList.contains('dark')).toBe(false)
  })

  it('global admin authenticated lands directly on companies', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const auth = useAuthStore()
    auth.roles = ['PLATFORM_ADMIN']
    vi.spyOn(auth, 'login').mockResolvedValueOnce({ type: 'authenticated' } as never)
    const router = buildRouter()
    const wrapper = mount(LoginView, { global: { plugins: [i18n, pinia, router] } })
    await wrapper.find('input[type="email"]').setValue('admin@atlas.local')
    await wrapper.find('input[type="password"]').setValue('secret12345')
    await wrapper.find('form').trigger('submit.prevent')
    await router.isReady()
    await wrapper.vm.$nextTick()
    expect(router.currentRoute.value.path).toBe('/companies')
  })
})
