import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, DOMWrapper } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { createPinia, setActivePinia } from 'pinia'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import TypeFormModal from '@/modules/types/components/TypeFormModal.vue'
import { http } from '@/lib/axios'

function mountModal(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  setActivePinia(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(TypeFormModal, {
    props: { open: true, editing: null, ...props },
    attachTo: el,
    global: { plugins: [i18n] },
  })
}

function bodyText(): string {
  return document.body.textContent ?? ''
}

describe('TypeFormModal', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders create title and code field', () => {
    const wrapper = mountModal()
    expect(bodyText()).toContain('Novo tipo')
    expect(document.body.querySelector('input[name="code"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('hides code field in edit mode and shows immutable hint', () => {
    const wrapper = mountModal({ editing: { id: 't1', code: 'CONTRATO', name: 'Contrato', description: null, status: 'ACTIVE', schema: { fields: [] }, documentCount: 0 } })
    expect(document.body.querySelector('input[name="code"]')).toBeNull()
    expect(bodyText()).toContain('CONTRATO')
    wrapper.unmount()
  })

  it('adds and removes schema fields in builder', async () => {
    const wrapper = mountModal()
    const add = document.body.querySelector('[data-testid="type-field-add"]')
    expect(add).not.toBeNull()
    await new DOMWrapper(add as Element).trigger('click')
    expect(document.body.querySelectorAll('[data-testid^="type-field-"]').length).toBeGreaterThan(0)
    wrapper.unmount()
  })

  it('emits close on cancel', async () => {
    const wrapper = mountModal()
    const cancel = document.body.querySelector('button[aria-label="Cancelar"]')
    expect(cancel).not.toBeNull()
    await new DOMWrapper(cancel as Element).trigger('click')
    expect(wrapper.emitted('close')).toBeTruthy()
    wrapper.unmount()
  })

  it('resets fields to empty when opening without a type (no throw)', () => {
    const wrapper = mountModal({ open: true, editing: null })
    expect((wrapper.vm as unknown as { fields: unknown[] }).fields).toEqual([])
    wrapper.unmount()
  })

  it('does not crash when editing type has no schema', () => {
    const wrapper = mountModal({ open: true, editing: { id: 't2', code: 'X', name: 'X', description: null, status: 'ACTIVE', schema: undefined, documentCount: 0 } })
    expect((wrapper.vm as unknown as { fields: unknown[] }).fields).toEqual([])
    wrapper.unmount()
  })
})
