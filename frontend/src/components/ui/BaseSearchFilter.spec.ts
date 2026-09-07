import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import BaseSearchFilter from '@/components/ui/BaseSearchFilter.vue'

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

describe('BaseSearchFilter', () => {
  it('renders fields slot and emits submit on form submit', async () => {
    const wrapper = mount(BaseSearchFilter, {
      slots: { default: '<input name="q" />', actions: '<button type="submit">Go</button>' },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.find('form[role="search"]').exists()).toBe(true)
    expect(wrapper.find('input[name="q"]').exists()).toBe(true)
    await wrapper.find('form').trigger('submit.prevent')
    expect(wrapper.emitted('submit')).toHaveLength(1)
  })

  it('emits reset on form reset', async () => {
    const wrapper = mount(BaseSearchFilter, { global: { plugins: [buildI18n()] } })
    await wrapper.find('form').trigger('reset.prevent')
    expect(wrapper.emitted('reset')).toHaveLength(1)
  })

  it('renders collapsible toggle with touch target and toggles filters', async () => {
    const wrapper = mount(BaseSearchFilter, {
      props: { collapsible: true },
      slots: { default: '<input name="q" />' },
      global: { plugins: [buildI18n()] },
    })
    const toggle = wrapper.find('button[aria-expanded]')
    expect(toggle.exists()).toBe(true)
    expect(toggle.attributes('aria-expanded')).toBe('false')
    expect(toggle.classes()).toContain('min-h-[44px]')
    expect(toggle.text()).toContain('Mostrar filtros')
    await toggle.trigger('click')
    expect(wrapper.find('button[aria-expanded]').attributes('aria-expanded')).toBe('true')
    expect(wrapper.find('button[aria-expanded]').text()).toContain('Ocultar filtros')
  })

  it('does not render toggle when not collapsible', () => {
    const wrapper = mount(BaseSearchFilter, { global: { plugins: [buildI18n()] } })
    expect(wrapper.find('button[aria-expanded]').exists()).toBe(false)
  })
})
