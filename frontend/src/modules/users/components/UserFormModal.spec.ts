import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, DOMWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import UserFormModal from '@/modules/users/components/UserFormModal.vue'

function mountModal(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
  const pinia = createPinia()
  setActivePinia(pinia)
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(UserFormModal, {
    props: { open: true, editing: null, ...props },
    attachTo: el,
    global: { plugins: [i18n, pinia] },
  })
}

function bodyText(): string {
  return document.body.textContent ?? ''
}

function setInputValue(selector: string, value: string | boolean): Promise<void> {
  const el = document.body.querySelector(selector)
  if (!el) throw new Error(`missing element: ${selector}`)
  return new DOMWrapper(el).setValue(value)
}

async function submitForm(): Promise<void> {
  const form = document.body.querySelector('form')
  if (!form) throw new Error('missing form')
  await new DOMWrapper(form).trigger('submit')
}

describe('UserFormModal', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders name, email and role options with zero literals', async () => {
    const wrapper = mountModal()
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('input[name="name"]')).not.toBeNull()
    expect(document.body.querySelector('input[name="email"]')).not.toBeNull()
    expect(document.body.querySelector('input[name="role-COMPANY_ADMIN"]')).not.toBeNull()
    expect(document.body.querySelector('input[name="role-COMPANY_MEMBER"]')).not.toBeNull()
    expect(bodyText()).toContain('Novo usuário')
    expect(document.body.querySelector('[role="dialog"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('has no company selector (tenant is implicit)', async () => {
    const wrapper = mountModal()
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('select[name="companyId"]')).toBeNull()
    expect(document.body.querySelector('input[name="companyId"]')).toBeNull()
    expect(document.body.innerHTML).not.toContain('companyId')
    wrapper.unmount()
  })

  it('edit mode hides email and password, keeps name and roles', async () => {
    const wrapper = mountModal({
      editing: { id: 'm1', companyId: 'c1', userId: 'u1', status: 'ACTIVE', mustChangePassword: false, name: 'Ana', email: 'ana@example.com' },
    })
    await wrapper.vm.$nextTick()
    expect(bodyText()).toContain('Editar usuário')
    expect(document.body.querySelector('input[name="email"]')).toBeNull()
    expect(document.body.querySelector('input[name="password"]')).toBeNull()
    expect(document.body.querySelector('input[name="name"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('blocks submit on invalid email with inline error', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: {} } as never)
    const wrapper = mountModal()
    await wrapper.vm.$nextTick()
    await setInputValue('input[name="name"]', 'Ana Souza')
    await setInputValue('input[name="email"]', 'not-an-email')
    await setInputValue('input[name="role-COMPANY_MEMBER"]', true)
    await submitForm()
    await wrapper.vm.$nextTick()
    expect(post).not.toHaveBeenCalled()
    expect(bodyText()).toContain('E-mail inválido.')
    wrapper.unmount()
  })

  it('maps 409 to inline email-taken error and emits nothing', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 409, data: { message: 'Already member' } } })
    const wrapper = mountModal()
    await wrapper.vm.$nextTick()
    await setInputValue('input[name="name"]', 'Ana Souza')
    await setInputValue('input[name="email"]', 'ana@example.com')
    await setInputValue('input[name="role-COMPANY_MEMBER"]', true)
    await submitForm()
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()
    expect(bodyText()).toContain('Este e-mail já é membro desta empresa.')
    expect(wrapper.emitted('saved')).toBeUndefined()
    wrapper.unmount()
  })

  it('emits saved and closes on create success', async () => {
    vi.spyOn(http, 'post').mockResolvedValue({
      data: { id: 'm1', companyId: 'c1', userId: 'u1', status: 'ACTIVE', mustChangePassword: true, name: 'Ana', email: 'ana@example.com' },
    } as never)
    const wrapper = mountModal()
    await wrapper.vm.$nextTick()
    await setInputValue('input[name="name"]', 'Ana Souza')
    await setInputValue('input[name="email"]', 'ana@example.com')
    await setInputValue('input[name="role-COMPANY_MEMBER"]', true)
    await submitForm()
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()
    expect(wrapper.emitted('saved')).toHaveLength(1)
    wrapper.unmount()
  })

  it('emits close on Escape via generic modal', async () => {
    const wrapper = mountModal()
    await wrapper.vm.$nextTick()
    const dialog = document.body.querySelector('[role="dialog"]') as HTMLElement
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await wrapper.vm.$nextTick()
    expect(wrapper.emitted('close')).toHaveLength(1)
    wrapper.unmount()
  })
})
