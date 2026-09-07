import { describe, expect, it, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import DashboardShell from '@/modules/auth/pages/DashboardShell.vue'

const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })

describe('DashboardShell', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
  })

  it('does not duplicate company banner or logout (layout owns them)', () => {
    const wrapper = mount(DashboardShell, {
      global: { plugins: [i18n, createPinia()], stubs: { RouterView: true } },
    })
    const html = wrapper.html()
    expect(html).not.toContain('Empresa atual')
    expect(html).not.toContain('Sair')
    expect(html).toContain('Nada por aqui ainda')
  })
})
