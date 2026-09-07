import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import { http } from '@/lib/axios'
import RegisterView from '@/modules/auth/pages/RegisterView.vue'

vi.mock('@/lib/axios', () => ({
  http: { post: vi.fn(), interceptors: { request: { use: vi.fn() }, response: { use: vi.fn() } } },
  AUTH_LOCK_RETRY_SECONDS: 900,
  AUTH_RATE_RETRY_SECONDS: 60,
  registerAuthHandlers: vi.fn(),
  parseRetryAfterSeconds: vi.fn(),
}))

function buildHarness() {
  setActivePinia(createPinia())
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/register', name: 'register', component: { template: '<div />' } },
      { path: '/login', name: 'login', component: { template: '<div />' } },
    ],
  })
  return { i18n, router }
}

async function advance(wrapper: ReturnType<typeof mount>) {
  await wrapper.find('form').trigger('submit.prevent')
  await wrapper.vm.$nextTick()
}

describe('RegisterView wizard (TDD)', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('renders 4 steps with i18n labels', async () => {
    const { i18n, router } = buildHarness()
    const wrapper = mount(RegisterView, { global: { plugins: [i18n, router] } })
    expect(wrapper.findAll('ol li').length).toBe(4)
    expect(wrapper.html()).toContain('Identificação')
    expect(wrapper.find('input[name="document"]').exists()).toBe(true)
  })

  it('navigates steps with draft retention', async () => {
    const { i18n, router } = buildHarness()
    const wrapper = mount(RegisterView, { global: { plugins: [i18n, router] } })
    await wrapper.find('input[name="document"]').setValue('11222333000181')
    await wrapper.find('input[name="legalName"]').setValue('Acme Corporation Ltda')
    await wrapper.find('input[name="tradeName"]').setValue('Acme Corp')
    await advance(wrapper)
    expect(wrapper.html()).toContain('Contato')
  })

  it('shows inline 409 document error on step 1 without losing draft', async () => {
    const { i18n, router } = buildHarness()
    vi.mocked(http.post).mockRejectedValueOnce({
      response: { status: 409, data: { message: 'Company with document already exists', status: 409 }, headers: {} },
    })
    const wrapper = mount(RegisterView, { global: { plugins: [i18n, router] } })
    await wrapper.find('input[name="document"]').setValue('11222333000181')
    await wrapper.find('input[name="legalName"]').setValue('Acme Corporation Ltda')
    await wrapper.find('input[name="tradeName"]').setValue('Acme Corp')
    await advance(wrapper)
    await wrapper.find('input[name="mainEmail"]').setValue('contato@acme.com')
    await advance(wrapper)
    await advance(wrapper)
    await wrapper.find('input[name="adminName"]').setValue('Root Admin')
    await wrapper.find('input[name="adminEmail"]').setValue('root@acme.com')
    await wrapper.find('input[name="password"]').setValue('Abc123!defg')
    await wrapper.find('input[name="confirm"]').setValue('Abc123!defg')
    await wrapper.find('input[name="terms"]').setValue(true)
    await advance(wrapper)
    expect(vi.mocked(http.post)).toHaveBeenCalledTimes(1)
    expect(vi.mocked(http.post)).toHaveBeenCalledWith('/internal/registrations', expect.objectContaining({
      company: expect.objectContaining({ document: '11222333000181' }),
    }))
    await wrapper.vm.$nextTick()
    expect(wrapper.html()).toContain('Identificação')
    expect(wrapper.html()).toContain('já está cadastrado')
    expect((wrapper.find('input[name="tradeName"]').element as HTMLInputElement).value).toBe('Acme Corp')
  })
})
