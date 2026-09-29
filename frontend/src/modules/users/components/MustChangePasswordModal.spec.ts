import { describe, expect, it, vi, beforeEach } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import MustChangePasswordModal from '@/modules/users/components/MustChangePasswordModal.vue'
import { usePasswordChangeStore } from '@/modules/users/store/usePasswordChangeStore'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'

function enc(o: unknown): string {
  return btoa(JSON.stringify(o)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

function jwt(): string {
  return `${enc({ alg: 'RS256' })}.${enc({ sub: 'u1', company_id: 'c1', roles: ['COMPANY_MEMBER'], exp: Math.floor(Date.now() / 1000) + 900 })}.sig`
}

function mountModal() {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.accessToken = jwt()
  auth.roles = ['COMPANY_MEMBER']
  auth.status = 'authenticated'
  const mcp = usePasswordChangeStore()
  mcp.require()
  return { wrapper: mount(MustChangePasswordModal, { global: { plugins: [i18n, pinia] } }), mcp }
}

describe('MustChangePasswordModal', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
    vi.useRealTimers()
  })

  it('is blocking: no close button and no dismiss action', async () => {
    const { wrapper } = mountModal()
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="dialog"]').exists()).toBe(true)
    expect(wrapper.find('[role="dialog"]').attributes('aria-modal')).toBe('true')
    expect(wrapper.find('button[aria-label="Fechar"]').exists()).toBe(false)
    expect(wrapper.html()).not.toContain('aria-label="Fechar"')
  })

  it('stays hidden when not required', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    const wrapper = mount(MustChangePasswordModal, { global: { plugins: [i18n, pinia] } })
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
  })

  it('rejects mismatched confirmation without calling API', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: {} } as never)
    const { wrapper } = mountModal()
    await wrapper.vm.$nextTick()
    await wrapper.find('input[name="oldPassword"]').setValue('Atlas@123')
    await wrapper.find('input[name="newPassword"]').setValue('Str0ng!Pass99')
    await wrapper.find('input[name="confirmPassword"]').setValue('Different!99')
    await wrapper.find('form').trigger('submit')
    await wrapper.vm.$nextTick()
    expect(post).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Os valores não conferem.')
  })

  it('rejects weak password client-side without calling API', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: {} } as never)
    const { wrapper } = mountModal()
    await wrapper.vm.$nextTick()
    await wrapper.find('input[name="oldPassword"]').setValue('Atlas@123')
    await wrapper.find('input[name="newPassword"]').setValue('abcdefghij')
    await wrapper.find('input[name="confirmPassword"]').setValue('abcdefghij')
    await wrapper.find('form').trigger('submit')
    await wrapper.vm.$nextTick()
    expect(post).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Senha fraca')
  })

  it('emits changed and clears flag on success with fresh token', async () => {
    vi.spyOn(http, 'post').mockResolvedValue({
      data: { accessToken: jwt(), tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: 'c1', roles: ['COMPANY_MEMBER'] },
    } as never)
    const { wrapper, mcp } = mountModal()
    await wrapper.vm.$nextTick()
    await wrapper.find('input[name="oldPassword"]').setValue('Atlas@123')
    await wrapper.find('input[name="newPassword"]').setValue('Str0ng!Pass99')
    await wrapper.find('input[name="confirmPassword"]').setValue('Str0ng!Pass99')
    await wrapper.find('form').trigger('submit')
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()
    expect(wrapper.emitted('changed')).toHaveLength(1)
    expect(mcp.isRequired).toBe(false)
  })

  it('maps 401 to incorrect-password inline error', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 401, data: { message: 'Current password incorrect' } } })
    const { wrapper } = mountModal()
    await wrapper.vm.$nextTick()
    await wrapper.find('input[name="oldPassword"]').setValue('Wrong@123')
    await wrapper.find('input[name="newPassword"]').setValue('Str0ng!Pass99')
    await wrapper.find('input[name="confirmPassword"]').setValue('Str0ng!Pass99')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Senha atual incorreta.')
  })

  it('fallback logout emits logged-out', async () => {
    vi.spyOn(http, 'post').mockResolvedValue({ data: {} } as never)
    const { wrapper } = mountModal()
    await wrapper.vm.$nextTick()
    await wrapper.find('button[aria-label="Sair sem trocar"]').trigger('click')
    expect(wrapper.emitted('logged-out')).toHaveLength(1)
  })
})
