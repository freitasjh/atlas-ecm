import { describe, expect, it, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import Modal from '@/components/ui/Modal.vue'

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

function mountModal(props: Record<string, unknown>, slots?: Record<string, string>) {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const wrapper = mount(Modal, {
    props: { open: false, title: 'Título', ...props },
    slots,
    attachTo: el,
    global: { plugins: [buildI18n()] },
  })
  return wrapper
}

afterEach(() => {
  document.body.innerHTML = ''
})

describe('Modal', () => {
  it('renders nothing when closed', () => {
    const wrapper = mountModal({ open: false })
    expect(document.body.querySelector('[role="dialog"]')).toBeNull()
    wrapper.unmount()
  })

  it('renders dialog with aria-modal, title and close button', () => {
    const wrapper = mountModal({ open: true, title: 'Nova pasta' }, { default: '<p>Corpo</p>' })
    const dialog = document.body.querySelector('[role="dialog"]')
    expect(dialog).not.toBeNull()
    expect(dialog?.getAttribute('aria-modal')).toBe('true')
    expect(document.body.innerHTML).toContain('Nova pasta')
    expect(document.body.innerHTML).toContain('Corpo')
    expect(document.body.querySelector('[data-testid="modal-close"]')?.getAttribute('aria-label')).toBe(
      'Fechar diálogo',
    )
    wrapper.unmount()
  })

  it('emits close on Escape and on backdrop click', async () => {
    const wrapper = mountModal({ open: true, title: 'T' })
    const dialog = document.body.querySelector('[role="dialog"]') as HTMLElement
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await wrapper.vm.$nextTick()
    expect(wrapper.emitted('close')).toHaveLength(1)
    const backdrop = document.body.querySelector('[data-testid="modal-backdrop"]') as HTMLElement
    backdrop.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await wrapper.vm.$nextTick()
    // .self modifier: direct dispatch on backdrop el triggers handler
    expect(wrapper.emitted('close')).toHaveLength(2)
    wrapper.unmount()
  })

  it('applies size class', () => {
    const wrapper = mountModal({ open: true, title: 'T', size: 'lg' })
    expect(document.body.querySelector('[data-testid="modal-panel"]')?.className).toContain('max-w-3xl')
    wrapper.unmount()
  })

  it('renders footer slot', () => {
    const wrapper = mountModal({ open: true, title: 'T' }, { footer: '<button>Salvar</button>' })
    expect(document.body.innerHTML).toContain('Salvar')
    wrapper.unmount()
  })
})
