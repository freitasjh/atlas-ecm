import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import { defineComponent, h } from 'vue'
import ptBR from '@/i18n/messages/pt-BR'
import { useDriveBrowse } from '@/modules/drive/composables/useDriveBrowse'
import { useDriveActions } from '@/modules/drive/composables/useDriveActions'
import { http } from '@/lib/axios'

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

function mountActions() {
  const i18n = buildI18n()
  const router = { push: vi.fn() }
  let captured: ReturnType<typeof useDriveActions> | null = null
  let driveRef: { currentId: { value: string | null } } | null = null
  const Host = defineComponent({
    setup() {
      const drive = useDriveBrowse()
      driveRef = drive
      captured = useDriveActions(drive, router as never)
      return () => h('div')
    },
  })
  const wrapper = mount(Host, { global: { plugins: [createPinia(), i18n] } })
  return { wrapper, actions: captured as unknown as ReturnType<typeof useDriveActions>, drive: driveRef as unknown as { currentId: { value: string | null } }, router }
}

describe('useDriveActions', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    vi.spyOn(http, 'get').mockResolvedValue({ data: {} })
    vi.spyOn(http, 'delete').mockResolvedValue({ data: {} })
  })

  it('whenAskDeleteDoc_thenConfirmRemoves', async () => {
    const { actions } = mountActions()
    actions.askDeleteDoc({ kind: 'document', id: 'd1', name: 'Contract', status: 'DRAFT', currentVersion: 2, createdBy: null, updatedAt: null })
    expect(actions.deleteDoc.value?.id).toBe('d1')
    await actions.confirmDeleteDoc()
    expect(actions.deleteDoc.value).toBeNull()
  })

  it('whenToggleMenu_thenOpensAndClosesOnEscape', () => {
    const { actions } = mountActions()
    actions.toggleMenu('f1')
    expect(actions.openMenuId.value).toBe('f1')
    actions.onMenuKeydown(new KeyboardEvent('keydown', { key: 'Escape' }))
    expect(actions.openMenuId.value).toBeNull()
  })

  it('whenOpenDocument_thenPushesDetailWithFromQuery', async () => {
    const { actions, drive, router } = mountActions()
    drive.currentId.value = 'f1'
    await actions.openEntry({ kind: 'document', id: 'd1', name: 'Contract', status: 'DRAFT', currentVersion: 1, createdBy: null, updatedAt: null })
    expect(router.push).toHaveBeenCalledWith({ name: 'document-detail', params: { id: 'd1' }, query: { from: '/drive/f1' } })
  })

  it('whenOpenDocumentAtRoot_thenFromIsDriveRoot', async () => {
    const { actions, router } = mountActions()
    await actions.openEntry({ kind: 'document', id: 'd1', name: 'Contract', status: 'DRAFT', currentVersion: 1, createdBy: null, updatedAt: null })
    expect(router.push).toHaveBeenCalledWith({ name: 'document-detail', params: { id: 'd1' }, query: { from: '/drive' } })
  })

  it('whenCloseMenu_thenAnchorCleared', () => {
    const { actions } = mountActions()
    actions.toggleMenu('f1')
    actions.closeMenu()
    expect(actions.openMenuId.value).toBeNull()
    expect(actions.menuAnchor.value).toBeNull()
  })
})
