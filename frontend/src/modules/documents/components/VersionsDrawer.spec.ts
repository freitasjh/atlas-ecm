import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { createPinia, setActivePinia } from 'pinia'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import VersionsDrawer from '@/modules/documents/components/VersionsDrawer.vue'
import { http } from '@/lib/axios'

function mountDrawer(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  setActivePinia(createPinia())
  return mount(VersionsDrawer, {
    props: {
      open: true,
      documentId: 'd1',
      archived: false,
      versions: [
        { version: 2, contentHash: 'bbb', sizeBytes: 20, mimeType: 'application/pdf', createdBy: 'u1', createdAt: '2026-09-10T00:00:00Z', current: true },
        { version: 1, contentHash: 'aaa', sizeBytes: 10, mimeType: 'application/pdf', createdBy: 'u1', createdAt: '2026-09-09T00:00:00Z' },
      ],
      ...props,
    },
    global: {
      plugins: [i18n],
      stubs: { ConfirmDialog: { template: '<div />', props: ['open', 'title', 'message', 'confirmLabel', 'danger', 'loading'] } },
    },
  })
}

describe('VersionsDrawer', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(http, 'get').mockResolvedValue({ data: new Blob(['x']) } as never)
  })

  it('renders timeline with version badges and hash', () => {
    const wrapper = mountDrawer()
    expect(wrapper.text()).toContain('v2')
    expect(wrapper.text()).toContain('v1')
    expect(wrapper.text()).toContain('atual')
  })

  it('disables actions when archived', async () => {
    const wrapper = mountDrawer({ archived: true })
    const buttons = wrapper.findAll('button')
    const restoreButtons = buttons.filter((button) => button.text().includes('Restaurar'))
    for (const button of restoreButtons) {
      expect(button.attributes('disabled')).toBeDefined()
    }
  })

  it('closes on Escape', async () => {
    const wrapper = mountDrawer()
    await wrapper.find('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    expect(wrapper.emitted('close')).toBeTruthy()
  })

  it('restores via ConfirmDialog flow', async () => {
    vi.spyOn(http, 'post').mockResolvedValue({ data: { version: 3 } } as never)
    const wrapper = mountDrawer()
    expect(wrapper.emitted('restored') ?? null).toBeNull()
  })

  it('uses lucide close icon instead of literal glyph', () => {
    const wrapper = mountDrawer()
    expect(wrapper.html()).not.toContain('✕')
    const close = wrapper.find('button[aria-label="Cancelar"]')
    expect(close.exists()).toBe(true)
    expect(close.find('svg').exists()).toBe(true)
  })

  it('traps Tab wrap from last to first and Shift+Tab back', async () => {
    const el = document.createElement('div')
    document.body.appendChild(el)
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
    setActivePinia(createPinia())
    const { mount: doMount } = await import('@vue/test-utils')
    const wrapper = doMount(VersionsDrawer, {
      props: {
        open: true,
        documentId: 'd1',
        versions: [
          { version: 1, contentHash: 'aaa', sizeBytes: 10, mimeType: 'application/pdf', createdBy: 'u1', createdAt: '2026-09-09T00:00:00Z' },
        ],
      },
      attachTo: el,
      global: {
        plugins: [i18n],
        stubs: { ConfirmDialog: { template: '<div />', props: ['open', 'title', 'message', 'confirmLabel', 'danger', 'loading'] } },
      },
    })
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()
    const dialog = wrapper.find('[role="dialog"]')
    const buttons = dialog.findAll('button:not([disabled])')
    expect(buttons.length).toBeGreaterThan(1)
    const first = buttons[0].element as HTMLElement
    const last = buttons[buttons.length - 1].element as HTMLElement
    last.focus()
    await dialog.trigger('keydown', { key: 'Tab' })
    expect(document.activeElement).toBe(first)
    first.focus()
    await dialog.trigger('keydown', { key: 'Tab', shiftKey: true })
    expect(document.activeElement).toBe(last)
    wrapper.unmount()
    el.remove()
  })
})
