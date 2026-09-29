import { describe, expect, it, vi, beforeEach } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import DefaultLayout from '@/layouts/DefaultLayout.vue'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { decodeRoles } from '@/modules/auth/service/authService'

function enc(o: unknown): string {
  return btoa(JSON.stringify(o)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

function jwt(roles: string[]): string {
  return `${enc({ alg: 'RS256' })}.${enc({ sub: 'u1', company_id: null, roles, exp: Math.floor(Date.now() / 1000) + 900 })}.sig`
}

function buildRouter() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/login', name: 'login', component: { template: '<div />' } },
      { path: '/dashboard', name: 'dashboard', component: { template: '<div />' } },
      { path: '/companies', name: 'companies', component: { template: '<div />' } },
    ],
  })
  void router.push('/dashboard')
  return router
}

describe('roles (DEC-03/DEC-06)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    document.documentElement.classList.remove('dark')
    vi.restoreAllMocks()
  })

  it('decodeRoles reads roles claim', () => {
    expect(decodeRoles(jwt(['PLATFORM_ADMIN']))).toEqual(['PLATFORM_ADMIN'])
    expect(decodeRoles('not-a-token')).toEqual([])
  })

  it('platform admin lands on /companies by default', async () => {
    vi.spyOn(http, 'post').mockResolvedValueOnce({
      data: { accessToken: jwt(['PLATFORM_ADMIN']), tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: null, roles: ['PLATFORM_ADMIN'] },
    } as never)
    const auth = useAuthStore()
    await auth.login({ email: 'root@atlas.com', password: 'secret12345' })
    expect(auth.isPlatformAdmin).toBe(true)
    expect(auth.defaultLanding).toBe('/companies')
  })

  it('regular user lands on /dashboard by default', async () => {
    vi.spyOn(http, 'post').mockResolvedValueOnce({
      data: { accessToken: jwt(['COMPANY_ADMIN']), tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: 'c1', roles: ['COMPANY_ADMIN'] },
    } as never)
    const auth = useAuthStore()
    await auth.login({ email: 'a@b.com', password: 'secret12345', companyId: 'c1' })
    expect(auth.isPlatformAdmin).toBe(false)
    expect(auth.defaultLanding).toBe('/dashboard')
  })

  it('sidebar shows companies link only for platform admin', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })

    const piniaUser = createPinia()
    setActivePinia(piniaUser)
    const authUser = useAuthStore()
    authUser.accessToken = jwt(['COMPANY_ADMIN'])
    authUser.roles = ['COMPANY_ADMIN']
    authUser.status = 'authenticated'
    const userView = mount(DefaultLayout, { global: { plugins: [i18n, piniaUser, buildRouter()] } })
    expect(userView.text()).toContain('Painel')
    expect(userView.text()).not.toContain('Empresas')

    const piniaAdmin = createPinia()
    setActivePinia(piniaAdmin)
    const authAdmin = useAuthStore()
    authAdmin.accessToken = jwt(['PLATFORM_ADMIN'])
    authAdmin.roles = ['PLATFORM_ADMIN']
    authAdmin.status = 'authenticated'
    const adminView = mount(DefaultLayout, { global: { plugins: [i18n, piniaAdmin, buildRouter()] } })
    expect(adminView.text()).toContain('Empresas')
  })

  it('sidebar logout returns to login', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    vi.spyOn(http, 'post').mockResolvedValue({ data: {} } as never)
    const auth = useAuthStore()
    auth.accessToken = jwt(['PLATFORM_ADMIN'])
    auth.roles = ['PLATFORM_ADMIN']
    auth.status = 'authenticated'
    const router = buildRouter()
    await router.push('/dashboard')
    await router.isReady()
    const wrapper = mount(DefaultLayout, { global: { plugins: [i18n, pinia, router] } })
    await wrapper.find('button[aria-label="Sair"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.name).toBe('login')
  })

  it('sidebar hides documents list link and keeps technical detail reachable', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.accessToken = jwt(['COMPANY_ADMIN'])
    auth.roles = ['COMPANY_ADMIN']
    auth.status = 'authenticated'
    const router = buildRouter()
    await router.push('/dashboard')
    await router.isReady()
    const wrapper = mount(DefaultLayout, { global: { plugins: [i18n, pinia, router] } })
    expect(wrapper.find('a[href="/documents"]').exists()).toBe(false)
    expect(wrapper.find('a[href="/drive"]').exists()).toBe(true)
  })

  it('mobile drawer toggles via hamburger with touch target and overlay', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.accessToken = jwt(['PLATFORM_ADMIN'])
    auth.roles = ['PLATFORM_ADMIN']
    auth.status = 'authenticated'
    const router = buildRouter()
    await router.push('/dashboard')
    await router.isReady()
    const wrapper = mount(DefaultLayout, { global: { plugins: [i18n, pinia, router] } })
    const hamburger = wrapper.find('button[aria-label="Abrir menu"]')
    expect(hamburger.exists()).toBe(true)
    expect(hamburger.classes()).toContain('md:hidden')
    expect(wrapper.find('aside').classes()).toContain('-translate-x-full')
    await hamburger.trigger('click')
    expect(wrapper.find('aside').classes()).toContain('translate-x-0')
    expect(wrapper.find('button[aria-label="Fechar menu"]').exists()).toBe(true)
  })
})
