import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import Pagination from '@/components/ui/Pagination.vue'

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

describe('Pagination', () => {
  it('renders page info and nav landmark', () => {
    const wrapper = mount(Pagination, {
      props: { current: 2, total: 5 },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.find('nav[aria-label="Paginação"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Página 2 de 5')
  })

  it('emits prev and next with touch targets', async () => {
    const wrapper = mount(Pagination, {
      props: { current: 2, total: 5 },
      global: { plugins: [buildI18n()] },
    })
    const prev = wrapper.find('[data-testid="pagination-prev"]')
    const next = wrapper.find('[data-testid="pagination-next"]')
    expect(prev.classes().join(' ')).toContain('min-h-[44px]')
    expect(prev.attributes('aria-label')).toBe('Anterior')
    expect(next.attributes('aria-label')).toBe('Próxima')
    await prev.trigger('click')
    await next.trigger('click')
    expect(wrapper.emitted('prev')).toHaveLength(1)
    expect(wrapper.emitted('next')).toHaveLength(1)
    expect(wrapper.emitted('change')).toEqual([[1], [3]])
  })

  it('disables prev on first page and next on last page', () => {
    const first = mount(Pagination, {
      props: { current: 1, total: 3 },
      global: { plugins: [buildI18n()] },
    })
    expect((first.find('[data-testid="pagination-prev"]').element as HTMLButtonElement).disabled).toBe(true)
    const last = mount(Pagination, {
      props: { current: 3, total: 3 },
      global: { plugins: [buildI18n()] },
    })
    expect((last.find('[data-testid="pagination-next"]').element as HTMLButtonElement).disabled).toBe(true)
  })

  it('hides when single page and showInfo false hides text', () => {
    const wrapper = mount(Pagination, {
      props: { current: 1, total: 1, showInfo: false },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.find('[data-testid="pagination-info"]').exists()).toBe(false)
  })
})
