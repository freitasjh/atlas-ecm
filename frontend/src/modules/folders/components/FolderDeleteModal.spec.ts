import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, DOMWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import FolderDeleteModal from '@/modules/folders/components/FolderDeleteModal.vue'
import { http } from '@/lib/axios'

function mountModal(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(FolderDeleteModal, {
    props: { open: true, folderId: 'f1', folderName: 'Contratos', childCount: 0, documentCount: 0, ...props },
    attachTo: el,
    global: { plugins: [createPinia(), i18n] },
  })
}

function bodyText(): string {
  return document.body.textContent ?? ''
}

function query(selector: string): Element {
  const el = document.body.querySelector(selector)
  if (!el) throw new Error(`missing element: ${selector}`)
  return el
}

describe('FolderDeleteModal', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders simple confirm when folder is empty', () => {
    const wrapper = mountModal()
    expect(bodyText()).toContain('Excluir pasta')
    expect(query('[data-testid="folder-delete-confirm"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('shows 409 explanation with move-docs and cancel actions', () => {
    const wrapper = mountModal({ serverConflict: true, childCount: 2, documentCount: 3 })
    expect(bodyText()).toContain('2')
    expect(query('[data-testid="folder-delete-move-docs"]')).not.toBeNull()
    expect(query('[data-testid="folder-delete-cancel"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('requires force checkbox plus textual confirm for force delete', async () => {
    const wrapper = mountModal({ childCount: 2, documentCount: 0 })
    await new DOMWrapper(query('[data-testid="folder-delete-force-toggle"]')).setValue(true)
    const confirmBtn = query('[data-testid="folder-delete-confirm"]') as HTMLButtonElement
    expect(confirmBtn.disabled).toBe(true)
    await new DOMWrapper(query('[data-testid="folder-delete-confirm-text"]')).setValue('EXCLUIR')
    expect((query('[data-testid="folder-delete-confirm"]') as HTMLButtonElement).disabled).toBe(false)
    wrapper.unmount()
  })

  it('emits deleted on successful remove', async () => {
    vi.spyOn(http, 'delete').mockResolvedValue({ data: null } as never)
    vi.spyOn(http, 'get').mockResolvedValue({ data: [] } as never)
    const wrapper = mountModal()
    await new DOMWrapper(query('[data-testid="folder-delete-confirm"]')).trigger('click')
    await new Promise((r) => setTimeout(r, 0))
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()
    expect(wrapper.emitted('deleted')).toBeTruthy()
    wrapper.unmount()
  })

  it('shows has-docs guide on 422', async () => {
    vi.spyOn(http, 'delete').mockRejectedValue({ response: { status: 422, data: { message: 'x', code: 'FOLDER_HAS_DOCUMENTS' } } })
    const wrapper = mountModal({ childCount: 2, documentCount: 0 })
    await new DOMWrapper(query('[data-testid="folder-delete-force-toggle"]')).setValue(true)
    await new DOMWrapper(query('[data-testid="folder-delete-confirm-text"]')).setValue('EXCLUIR')
    await new DOMWrapper(query('[data-testid="folder-delete-confirm"]')).trigger('click')
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(bodyText()).toContain('documentos')
    wrapper.unmount()
  })
})
