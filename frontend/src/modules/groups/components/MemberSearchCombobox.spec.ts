import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import MemberSearchCombobox from '@/modules/groups/components/MemberSearchCombobox.vue'

vi.useFakeTimers()

const ana = { id: 'cu1', companyId: 'c1', userId: 'u1', status: 'ACTIVE', mustChangePassword: false, name: 'Ana', email: 'ana@example.com' }
const beto = { id: 'cu2', companyId: 'c1', userId: 'u2', status: 'ACTIVE', mustChangePassword: false, name: 'Beto', email: 'beto@example.com' }

function mountCombobox(props: { excludeIds?: string[] } = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  return mount(MemberSearchCombobox, {
    props: { excludeIds: [], ...props },
    global: { plugins: [i18n] },
  })
}

function tick(): Promise<void> {
  return Promise.resolve()
}

describe('MemberSearchCombobox', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.clearAllTimers()
  })

  afterEach(() => {
    vi.clearAllTimers()
  })

  it('does not search below min chars and shows minLength hint', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [] } } as never)
    const wrapper = mountCombobox()
    await wrapper.find('input[role="combobox"]').setValue('a')
    await tick()
    await vi.advanceTimersByTimeAsync(400)
    expect(get).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('Digite ao menos 2 caracteres')
  })

  it('debounces search by 300ms with ACTIVE status filter', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [ana], totalElements: 1, totalPages: 1, number: 0, size: 20 } } as never)
    const wrapper = mountCombobox()
    await wrapper.find('input[role="combobox"]').setValue('an')
    await tick()
    expect(get).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(300)
    await tick()
    expect(get).toHaveBeenCalledWith('/internal/company-users/filter', {
      params: { search: 'an', status: 'ACTIVE', page: 0, size: 20 },
    })
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="listbox"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Ana')
  })

  it('excludes already-members and shows allAdded when all filtered', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [ana], totalElements: 1, totalPages: 1, number: 0, size: 20 } } as never)
    const wrapper = mountCombobox({ excludeIds: ['cu1'] })
    await wrapper.find('input[role="combobox"]').setValue('ana')
    await tick()
    await vi.advanceTimersByTimeAsync(300)
    await tick()
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="candidate-cu1"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('já são membros')
  })

  it('shows noResults empty state when backend returns nothing', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 } } as never)
    const wrapper = mountCombobox()
    await wrapper.find('input[role="combobox"]').setValue('zzz')
    await tick()
    await vi.advanceTimersByTimeAsync(300)
    await tick()
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Nenhum membro encontrado para esta busca')
  })

  it('navigates with keyboard and selects on Enter', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [ana, beto], totalElements: 2, totalPages: 1, number: 0, size: 20 } } as never)
    const wrapper = mountCombobox()
    const input = wrapper.find('input[role="combobox"]')
    await input.setValue('a')
    await input.setValue('ab')
    await tick()
    await vi.advanceTimersByTimeAsync(300)
    await tick()
    await wrapper.vm.$nextTick()
    await input.trigger('keydown', { key: 'ArrowDown' })
    expect(input.attributes('aria-activedescendant')).toContain('option-0')
    await input.trigger('keydown', { key: 'ArrowDown' })
    expect(input.attributes('aria-activedescendant')).toContain('option-1')
    await input.trigger('keydown', { key: 'ArrowUp' })
    await input.trigger('keydown', { key: 'Home' })
    await input.trigger('keydown', { key: 'End' })
    expect(input.attributes('aria-activedescendant')).toContain('option-1')
    await input.trigger('keydown', { key: 'Enter' })
    expect(wrapper.emitted('select')).toBeTruthy()
    expect((wrapper.emitted('select') as unknown[][])[0]?.[0]).toMatchObject({ id: 'cu2' })
  })

  it('closes listbox on Escape without closing drawer (stopPropagation)', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [ana], totalElements: 1, totalPages: 1, number: 0, size: 20 } } as never)
    const wrapper = mountCombobox()
    const input = wrapper.find('input[role="combobox"]')
    await input.setValue('ana')
    await tick()
    await vi.advanceTimersByTimeAsync(300)
    await tick()
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="listbox"]').exists()).toBe(true)
    await input.trigger('keydown', { key: 'Escape' })
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="listbox"]').exists()).toBe(false)
  })

  it('shows skeleton while searching', async () => {
    let resolveGet!: (value: unknown) => void
    vi.spyOn(http, 'get').mockImplementation(() => new Promise((resolve) => { resolveGet = resolve as never }))
    const wrapper = mountCombobox()
    await wrapper.find('input[role="combobox"]').setValue('ana')
    await tick()
    await vi.advanceTimersByTimeAsync(300)
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="member-skeleton"]').exists()).toBe(true)
    resolveGet({ data: { content: [ana], totalElements: 1, totalPages: 1, number: 0, size: 20 } })
    await tick()
    await wrapper.vm.$nextTick()
  })
})
