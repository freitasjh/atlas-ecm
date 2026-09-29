import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import { http } from '@/lib/axios'
import ptBR from '@/i18n/messages/pt-BR'
import GroupMembersDrawer from '@/modules/groups/components/GroupMembersDrawer.vue'
import type { Group } from '@/modules/groups/model/group'

const group: Group = {
  id: 'g1',
  name: 'Financeiro',
  description: null,
  code: 'FINANCEIRO',
  status: 'ACTIVE',
  type: 'CUSTOM',
  memberCount: 1,
}

const membersPage = {
  content: [
    { companyUserId: 'cu1', userName: 'Ana', userEmail: 'ana@example.com', membershipStatus: 'ACTIVE', addedBy: null, addedAt: null },
  ],
  totalElements: 1,
  totalPages: 1,
  number: 0,
  size: 100,
}

const candidateAna = { id: 'cu2', companyId: 'c1', userId: 'u2', status: 'ACTIVE', mustChangePassword: false, name: 'Beto', email: 'beto@example.com' }

function mountDrawer() {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
  const pinia = createPinia()
  setActivePinia(pinia)
  vi.spyOn(http, 'get').mockImplementation((url: string) => {
    if (String(url).includes('/internal/groups/g1/members')) return Promise.resolve({ data: membersPage } as never)
    return Promise.resolve({ data: { content: [candidateAna], totalElements: 1, totalPages: 1, number: 0, size: 20 } } as never)
  })
  return mount(GroupMembersDrawer, { props: { open: true, group }, global: { plugins: [i18n, pinia] } })
}

describe('GroupMembersDrawer', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    vi.useRealTimers()
  })

  it('renders as dialog drawer with members list', async () => {
    const wrapper = mountDrawer()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="dialog"]').attributes('aria-modal')).toBe('true')
    expect(wrapper.text()).toContain('Ana')
    expect(wrapper.text()).toContain('ana@example.com')
  })

  it('has no UUID literal input left', async () => {
    const wrapper = mountDrawer()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('input[name="new-member"]').exists()).toBe(false)
    expect(wrapper.html()).not.toContain('UUID')
    expect(wrapper.find('input[role="combobox"]').exists()).toBe(true)
  })

  it('filters members client-side via search', async () => {
    const wrapper = mountDrawer()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    await wrapper.find('input[name="member-search"]').setValue('zzz-no-match')
    expect(wrapper.text()).toContain('Nenhum membro encontrado.')
  })

  it('adds selected member via combobox and clears on success', async () => {
    vi.useFakeTimers()
    const wrapper = mountDrawer()
    await vi.advanceTimersByTimeAsync(0)
    await wrapper.vm.$nextTick()
    const post = vi.spyOn(http, 'post').mockResolvedValue({
      data: { companyUserId: 'cu2', userName: 'Beto', userEmail: 'beto@example.com', membershipStatus: 'ACTIVE', addedBy: null, addedAt: null },
    } as never)
    const combobox = wrapper.findComponent({ name: 'MemberSearchCombobox' })
    expect(combobox.exists()).toBe(true)
    combobox.vm.$emit('select', candidateAna)
    await wrapper.vm.$nextTick()
    await wrapper.find('button[data-testid="add-member"]').trigger('click')
    await vi.advanceTimersByTimeAsync(0)
    await wrapper.vm.$nextTick()
    expect(post).toHaveBeenCalledWith('/internal/groups/g1/members', { companyUserId: 'cu2' })
    vi.useRealTimers()
  })

  it('shows inline error on 409 conflict and dismisses after 5s', async () => {
    vi.useFakeTimers()
    const wrapper = mountDrawer()
    await vi.advanceTimersByTimeAsync(0)
    await wrapper.vm.$nextTick()
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 409, data: { message: 'Exists', code: 'ALREADY_MEMBER' } } })
    const combobox = wrapper.findComponent({ name: 'MemberSearchCombobox' })
    combobox.vm.$emit('select', candidateAna)
    await wrapper.vm.$nextTick()
    await wrapper.find('button[data-testid="add-member"]').trigger('click')
    await vi.advanceTimersByTimeAsync(0)
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="alert"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('já é membro')
    await vi.advanceTimersByTimeAsync(5000)
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
    vi.useRealTimers()
  })

  it('asks confirmation before remove and surfaces LAST_ADMIN inline (not generic)', async () => {
    vi.useFakeTimers()
    const wrapper = mountDrawer()
    await vi.advanceTimersByTimeAsync(0)
    await wrapper.vm.$nextTick()
    await wrapper.find('button[data-testid="remove-cu1"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Remover membro')
    vi.spyOn(http, 'delete').mockRejectedValue({
      response: { status: 409, data: { message: 'Last admin', code: 'LAST_ADMIN' } },
    })
    await wrapper.findComponent({ name: 'ConfirmDialog' }).vm.$emit('confirm', false)
    await vi.advanceTimersByTimeAsync(0)
    await wrapper.vm.$nextTick()
    const alert = wrapper.find('[role="alert"]')
    expect(alert.exists()).toBe(true)
    expect(alert.text()).toContain('Não é possível remover o último administrador.')
    expect(wrapper.text()).not.toContain('Não foi possível remover o membro.')
    expect(wrapper.text()).not.toContain('Não foi possível carregar os grupos')
    await vi.advanceTimersByTimeAsync(5000)
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
    vi.useRealTimers()
  })

  it('clears LAST_ADMIN inline error on new query', async () => {
    vi.useFakeTimers()
    const wrapper = mountDrawer()
    await vi.advanceTimersByTimeAsync(0)
    await wrapper.vm.$nextTick()
    await wrapper.find('button[data-testid="remove-cu1"]').trigger('click')
    await wrapper.vm.$nextTick()
    vi.spyOn(http, 'delete').mockRejectedValue({
      response: { status: 409, data: { message: 'Last admin', code: 'LAST_ADMIN' } },
    })
    await wrapper.findComponent({ name: 'ConfirmDialog' }).vm.$emit('confirm', false)
    await vi.advanceTimersByTimeAsync(0)
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="alert"]').exists()).toBe(true)
    await wrapper.find('input[name="member-search"]').setValue('ana')
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
    vi.useRealTimers()
  })

  it('closes on Escape with aria labels', async () => {
    const wrapper = mountDrawer()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.find('[role="dialog"]').trigger('keydown', { key: 'Escape' })
    expect(wrapper.emitted('close')).toBeTruthy()
  })

  it('traps Tab wrap from last to first and Shift+Tab back', async () => {
    const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR } })
    const pinia = createPinia()
    setActivePinia(pinia)
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (String(url).includes('/internal/groups/g1/members')) return Promise.resolve({ data: membersPage } as never)
      return Promise.resolve({ data: { content: [candidateAna], totalElements: 1, totalPages: 1, number: 0, size: 20 } } as never)
    })
    const el = document.createElement('div')
    document.body.appendChild(el)
    const { mount: doMount } = await import('@vue/test-utils')
    const wrapper = doMount(GroupMembersDrawer, {
      props: { open: true, group },
      attachTo: el,
      global: { plugins: [i18n, pinia] },
    })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()
    const dialog = wrapper.find('[role="dialog"]')
    const focusables = dialog.findAll('button:not([disabled]), input:not([disabled])')
    expect(focusables.length).toBeGreaterThan(1)
    const first = focusables[0].element as HTMLElement
    const last = focusables[focusables.length - 1].element as HTMLElement
    last.focus()
    await dialog.trigger('keydown', { key: 'Tab' })
    expect(document.activeElement).toBe(first)
    first.focus()
    await dialog.trigger('keydown', { key: 'Tab', shiftKey: true })
    expect(document.activeElement).toBe(last)
    wrapper.unmount()
    el.remove()
  })
})
