import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import FilterTags from '@/components/ui/FilterTags.vue'

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
}

describe('FilterTags', () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('renders search input with placeholder and aria-label', () => {
    const wrapper = mount(FilterTags, {
      props: { searchPlaceholder: 'Buscar...' },
      global: { plugins: [buildI18n()] },
    })
    const input = wrapper.find('input[type="search"]')
    expect(input.exists()).toBe(true)
    expect(input.attributes('placeholder')).toBe('Buscar...')
    expect(input.attributes('aria-label')).toBe('Buscar...')
  })

  it('emits debounced search after 300ms', async () => {
    const wrapper = mount(FilterTags, {
      props: { searchPlaceholder: 'Buscar...' },
      global: { plugins: [buildI18n()] },
    })
    await wrapper.find('input[type="search"]').setValue('acme')
    expect(wrapper.emitted('search')).toBeFalsy()
    vi.advanceTimersByTime(300)
    await wrapper.vm.$nextTick()
    expect(wrapper.emitted('search')).toHaveLength(1)
    expect(wrapper.emitted('search')?.[0]).toEqual(['acme'])
  })

  it('renders tag pills and emits remove-tag on pill remove', async () => {
    const wrapper = mount(FilterTags, {
      props: {
        searchPlaceholder: 'Buscar...',
        tags: [
          { key: 'status', label: 'Ativo' },
          { key: 'type', label: 'PJ' },
        ],
      },
      global: { plugins: [buildI18n()] },
    })
    expect(wrapper.findAll('[data-testid="filter-tag"]')).toHaveLength(2)
    expect(wrapper.text()).toContain('Filtros ativos')
    await wrapper.findAll('[data-testid="filter-tag-remove"]')[0].trigger('click')
    expect(wrapper.emitted('remove-tag')).toEqual([['status']])
  })

  it('emits clear-all and exposes clear button only with tags', async () => {
    const wrapper = mount(FilterTags, {
      props: { searchPlaceholder: 'Buscar...', tags: [{ key: 'status', label: 'Ativo' }] },
      global: { plugins: [buildI18n()] },
    })
    const clear = wrapper.find('[data-testid="filter-tags-clear"]')
    expect(clear.exists()).toBe(true)
    expect(clear.text()).toContain('Limpar filtros')
    await clear.trigger('click')
    expect(wrapper.emitted('clear-all')).toHaveLength(1)

    const empty = mount(FilterTags, {
      props: { searchPlaceholder: 'Buscar...' },
      global: { plugins: [buildI18n()] },
    })
    expect(empty.find('[data-testid="filter-tags-clear"]').exists()).toBe(false)
  })

  it('toggles expandable content with aria-expanded', async () => {
    const wrapper = mount(FilterTags, {
      props: { searchPlaceholder: 'Buscar...', expandable: true },
      slots: { default: '<input name="extra" />' },
      global: { plugins: [buildI18n()] },
    })
    const toggle = wrapper.find('[data-testid="filter-tags-toggle"]')
    expect(toggle.attributes('aria-expanded')).toBe('false')
    await toggle.trigger('click')
    expect(wrapper.find('[data-testid="filter-tags-toggle"]').attributes('aria-expanded')).toBe('true')
    expect(wrapper.find('input[name="extra"]').exists()).toBe(true)
  })
})
