import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, DOMWrapper } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { createPinia, setActivePinia } from 'pinia'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import DocumentFormModal from '@/modules/documents/components/DocumentFormModal.vue'
import type { DocumentType } from '@/modules/types/model/documentType'
import { http } from '@/lib/axios'

function mountForm(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  setActivePinia(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(DocumentFormModal, {
    props: { open: true, editing: null, ...props },
    attachTo: el,
    global: {
      plugins: [i18n],
      stubs: {
        UploadZone: { template: '<div />', props: ['modelValue', 'progress', 'error'] },
      },
    },
  })
}

function bodyText(): string {
  return document.body.textContent ?? ''
}

function setInputValue(selector: string, value: string): Promise<void> {
  const el = document.body.querySelector(selector)
  if (!el) throw new Error(`missing element: ${selector}`)
  return new DOMWrapper(el).setValue(value)
}

describe('DocumentFormModal', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders title field with counter', async () => {
    const wrapper = mountForm()
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('input[name="title"]')).not.toBeNull()
    expect(bodyText()).toContain('/200')
    wrapper.unmount()
  })

  it('renders dynamic enum field for selected type', async () => {
    const wrapper = mountForm({
      editing: null,
      presetTypes: [{ id: 't1', code: 'C', name: 'C', description: null, status: 'ACTIVE', schema: { fields: [{ key: 'prioridade', label: 'Prioridade', type: 'ENUM', required: true, options: ['ALTA', 'BAIXA'] }] }, documentCount: 0 }],
    })
    await wrapper.vm.$nextTick()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await setInputValue('select[name="documentTypeId"]', 't1')
    await wrapper.vm.$nextTick()
    expect(bodyText()).toContain('Prioridade')
    wrapper.unmount()
  })

  it('renders selected type without schema safely', async () => {
    const wrapper = mountForm({
      presetTypes: [
        { id: 't2', code: 'C', name: 'C', description: null, status: 'ACTIVE', documentCount: 0 } as unknown as DocumentType,
      ],
    })
    await wrapper.vm.$nextTick()
    await setInputValue('select[name="documentTypeId"]', 't2')
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('form')).not.toBeNull()
    expect(bodyText()).not.toContain('Prioridade')
    wrapper.unmount()
  })

  it('shows title label via i18n', async () => {
    const wrapper = mountForm()
    expect(bodyText()).toContain('Título')
    wrapper.unmount()
  })

  it('renders required parentFolder TreeSelect', async () => {
    const wrapper = mountForm()
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('#doc-parentFolder')).not.toBeNull()
    expect(bodyText()).toContain('Pasta')
    wrapper.unmount()
  })

  it('blocks submit without parentFolder', async () => {
    const wrapper = mountForm()
    await wrapper.vm.$nextTick()
    await setInputValue('input[name="title"]', 'Contrato 2026')
    const form = document.body.querySelector('form')
    if (!form) throw new Error('missing form')
    await new DOMWrapper(form).trigger('submit')
    await wrapper.vm.$nextTick()
    expect(bodyText()).toContain('Selecione uma pasta')
    wrapper.unmount()
  })
})
