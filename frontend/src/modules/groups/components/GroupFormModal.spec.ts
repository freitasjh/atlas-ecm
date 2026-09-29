import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, DOMWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import GroupFormModal from '@/modules/groups/components/GroupFormModal.vue'

const systemGroup = {
  id: 'g0',
  name: 'Administradores',
  description: null,
  code: 'ADMINISTRADORES',
  status: 'ACTIVE',
  type: 'SYSTEM',
  memberCount: 1,
}

function mountModal(editing: unknown = null) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
  const pinia = createPinia()
  setActivePinia(pinia)
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(GroupFormModal, {
    props: { open: true, editing: editing as never },
    attachTo: el,
    global: { plugins: [i18n, pinia] },
  })
}

function query(selector: string): Element | null {
  return document.body.querySelector(selector)
}

function setInputValue(selector: string, value: string | boolean): Promise<void> {
  const el = query(selector)
  if (!el) throw new Error(`missing element: ${selector}`)
  return new DOMWrapper(el).setValue(value)
}

async function submitForm(): Promise<void> {
  const form = query('form')
  if (!form) throw new Error('missing form')
  await new DOMWrapper(form).trigger('submit')
}

describe('GroupFormModal', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders create mode with name, description and code fields', () => {
    const wrapper = mountModal()
    expect(query('input[name="name"]')).not.toBeNull()
    expect(query('textarea[name="description"]')).not.toBeNull()
    expect(query('input[name="code"]')).not.toBeNull()
    expect(query('[role="dialog"]')?.getAttribute('aria-modal')).toBe('true')
    wrapper.unmount()
  })

  it('validates name min length before submitting', async () => {
    const wrapper = mountModal()
    await setInputValue('input[name="name"]', 'X')
    await setInputValue('input[name="code"]', 'X1')
    await submitForm()
    expect(document.body.textContent ?? '').toContain('Valor muito curto.')
    expect(http.post).toBeDefined()
    wrapper.unmount()
  })

  it('locks SYSTEM groups: inputs disabled with immutable notice', () => {
    const wrapper = mountModal(systemGroup)
    expect(query('input[name="code"]')).toBeNull()
    const nameInput = query('input[name="name"]') as HTMLInputElement | null
    expect(nameInput?.getAttribute('disabled')).not.toBeNull()
    expect(nameInput?.value).toContain('Administradores')
    expect(document.body.textContent ?? '').toContain('não podem ser editados')
    wrapper.unmount()
  })

  it('shows inline field error on 409 GROUP_CODE_EXISTS', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({
      response: { status: 409, data: { message: 'Exists', code: 'GROUP_CODE_EXISTS' } },
    })
    const wrapper = mountModal()
    await setInputValue('input[name="name"]', 'Financeiro')
    await setInputValue('input[name="code"]', 'FINANCEIRO')
    await submitForm()
    await wrapper.vm.$nextTick()
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(document.body.textContent ?? '').toContain('Este código já está em uso.')
    wrapper.unmount()
  })

  it('emits saved on successful create', async () => {
    vi.spyOn(http, 'post').mockResolvedValue({
      data: { ...systemGroup, id: 'g9', name: 'Financeiro', code: 'FINANCEIRO', type: 'CUSTOM' },
    } as never)
    const wrapper = mountModal()
    await setInputValue('input[name="name"]', 'Financeiro')
    await setInputValue('input[name="code"]', 'FINANCEIRO')
    await submitForm()
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(wrapper.emitted('saved')).toBeTruthy()
    wrapper.unmount()
  })
})
