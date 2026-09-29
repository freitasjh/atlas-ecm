import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import Badge from '@/components/ui/Badge.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'

function i18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

describe('Badge', () => {
  it('renders system variant with cyan dark-aware classes', () => {
    const wrapper = mount(Badge, { props: { variant: 'system' }, slots: { default: 'SYSTEM' } })
    expect(wrapper.text()).toContain('SYSTEM')
    expect(wrapper.classes().join(' ')).toContain('bg-cyan-100')
  })

  it('renders active and blocked variants', () => {
    const active = mount(Badge, { props: { variant: 'active' }, slots: { default: 'A' } })
    expect(active.classes().join(' ')).toContain('bg-green-100')
    const blocked = mount(Badge, { props: { variant: 'blocked' }, slots: { default: 'B' } })
    expect(blocked.classes().join(' ')).toContain('bg-red-100')
  })
})

describe('ConfirmDialog', () => {
  it('renders dialog with aria-modal and checkbox-gated confirm', async () => {
    const wrapper = mount(ConfirmDialog, {
      props: { open: true, title: 'Excluir?', message: 'Tem 2 membros.', confirmLabel: 'Excluir', checkboxLabel: 'Entendo', danger: true },
      global: { plugins: [i18n()] },
    })
    expect(wrapper.find('[role="dialog"]').attributes('aria-modal')).toBe('true')
    const confirm = wrapper.find('[data-testid="confirm-dialog-button"]')
    expect((confirm.element as HTMLButtonElement).disabled).toBe(true)
    await wrapper.find('input[name="acknowledge"]').setValue(true)
    expect((confirm.element as HTMLButtonElement).disabled).toBe(false)
    await confirm.trigger('click')
    expect(wrapper.emitted('confirm')).toBeTruthy()
  })

  it('emits close on Escape', async () => {
    const wrapper = mount(ConfirmDialog, {
      props: { open: true, title: 'T', message: 'M' },
      global: { plugins: [i18n()] },
    })
    await wrapper.find('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    expect(wrapper.emitted('close')).toBeTruthy()
  })
})
