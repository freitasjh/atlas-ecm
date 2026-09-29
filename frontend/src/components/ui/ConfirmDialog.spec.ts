import { describe, expect, it, vi, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

function mountDialog(props: Record<string, unknown> = {}) {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const wrapper = mount(ConfirmDialog, {
    props: { open: true, title: 'T', message: 'M', ...props },
    attachTo: el,
    global: { plugins: [buildI18n()] },
  })
  return wrapper
}

afterEach(() => {
  document.body.innerHTML = ''
  vi.restoreAllMocks()
})

describe('ConfirmDialog', () => {
  it('focuses confirm button once via useFocusTrap (no double manual focus)', async () => {
    const focusSpy = vi.spyOn(HTMLButtonElement.prototype, 'focus')
    const wrapper = mountDialog()
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()
    await new Promise((resolve) => setTimeout(resolve, 0))
    const confirmBtn = document.body.querySelector('[data-testid="confirm-dialog-button"]') as HTMLElement
    expect(confirmBtn).not.toBeNull()
    expect(document.activeElement).toBe(confirmBtn)
    const confirmFocusCalls = focusSpy.mock.calls.filter(() => document.activeElement === confirmBtn)
    expect(confirmFocusCalls.length).toBeLessThanOrEqual(1)
    expect(focusSpy.mock.calls.length).toBeLessThanOrEqual(2)
    wrapper.unmount()
  })

  it('resets acknowledgement on open without manual focus watch', async () => {
    const wrapper = mountDialog({ checkboxLabel: 'Confirmo' })
    const checkbox = document.body.querySelector('input[name="acknowledge"]') as HTMLInputElement
    expect(checkbox).not.toBeNull()
    checkbox.checked = true
    checkbox.dispatchEvent(new Event('change', { bubbles: true }))
    await wrapper.setProps({ open: false })
    await wrapper.setProps({ open: true })
    await wrapper.vm.$nextTick()
    const reopened = document.body.querySelector('input[name="acknowledge"]') as HTMLInputElement
    expect(reopened.checked).toBe(false)
    wrapper.unmount()
  })
})
