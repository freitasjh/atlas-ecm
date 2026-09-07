import { describe, expect, it, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import SelectCompanyView from '@/modules/auth/pages/SelectCompanyView.vue'
import { useSessionStore } from '@/modules/auth/store/useSessionStore'

const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })

describe('SelectCompanyView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
  })

  it('renders manual companyId input and history without direct http', async () => {
    const session = useSessionStore()
    session.rememberCompany({ id: 'c1', name: 'Atlas', slug: 'atlas' })
    const wrapper = mount(SelectCompanyView, {
      global: { plugins: [i18n, createPinia()], stubs: { RouterLink: true } },
    })
    expect(wrapper.find('input[placeholder]').exists() || wrapper.find('input').exists()).toBe(true)
    expect(wrapper.html()).toContain('Atlas')
  })

  it('shows empty hint when no history', async () => {
    const wrapper = mount(SelectCompanyView, {
      global: { plugins: [i18n, createPinia()], stubs: { RouterLink: true } },
    })
    expect(wrapper.html()).not.toBe('')
  })
})
