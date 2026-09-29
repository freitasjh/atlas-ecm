import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, DOMWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import FolderFormModal from '@/modules/folders/components/FolderFormModal.vue'
import { http } from '@/lib/axios'

function mountModal(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(FolderFormModal, {
    props: { open: true, editing: null, parentId: 'root-1', ...props },
    attachTo: el,
    global: { plugins: [createPinia(), i18n] },
  })
}

function bodyText(): string {
  return document.body.textContent ?? ''
}

async function submitForm(): Promise<void> {
  const form = document.body.querySelector('form')
  if (!form) throw new Error('missing form')
  await new DOMWrapper(form).trigger('submit')
}

describe('FolderFormModal', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders create title and validates name client-side', async () => {
    const wrapper = mountModal()
    expect(bodyText()).toContain('Nova pasta')
    await submitForm()
    expect(bodyText()).toContain('muito curto')
    wrapper.unmount()
  })

  it('maps 409 conflict to nameConflict message', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 409, data: { message: 'x', code: 'FOLDER_NAME_CONFLICT' } } })
    vi.spyOn(http, 'get').mockResolvedValue({ data: [] } as never)
    const wrapper = mountModal()
    const input = document.body.querySelector('input[name="name"]')
    if (!input) throw new Error('missing name input')
    await new DOMWrapper(input).setValue('Contratos')
    await submitForm()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(bodyText()).toContain('Já existe uma pasta')
    wrapper.unmount()
  })

  it('emits saved on successful create', async () => {
    const folder = { id: 'f1', parentId: 'root-1', code: 'CUSTOM', name: 'Contratos', path: '/root-1/f1/', depth: 1 }
    vi.spyOn(http, 'post').mockResolvedValue({ data: folder } as never)
    vi.spyOn(http, 'get').mockResolvedValue({ data: [] } as never)
    const wrapper = mountModal()
    const input = document.body.querySelector('input[name="name"]')
    if (!input) throw new Error('missing name input')
    await new DOMWrapper(input).setValue('Contratos')
    await submitForm()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.emitted('saved')).toBeTruthy()
    wrapper.unmount()
  })

  it('emits close on cancel', async () => {
    const wrapper = mountModal()
    const cancel = document.body.querySelector('[data-testid="folder-form-cancel"]')
    if (!cancel) throw new Error('missing cancel')
    await new DOMWrapper(cancel).trigger('click')
    expect(wrapper.emitted('close')).toBeTruthy()
    wrapper.unmount()
  })
})
