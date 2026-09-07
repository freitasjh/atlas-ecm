import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import StepAdmin from '@/modules/auth/components/StepAdmin.vue'

const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })

describe('StepAdmin', () => {
  it('renders strength label once (bar is aria-hidden)', () => {
    const wrapper = mount(StepAdmin, {
      props: { draft: { name: '', email: '', password: 'abc', confirm: '', terms: false }, errors: {} },
      global: { plugins: [i18n] },
    })
    const text = wrapper.text()
    const occurrences = text.split('Muito fraca').length - 1
    expect(occurrences).toBe(1)
    expect(wrapper.find('[role="img"]').exists()).toBe(false)
  })
})
