import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import GrantFormModal from '@/modules/acl/components/GrantFormModal.vue'
import { http } from '@/lib/axios'

const groupPage = {
  content: [{ id: 'gr1', name: 'Administradores', code: 'ADMINISTRADORES', status: 'ACTIVE', type: 'SYSTEM', memberCount: 1 }],
  totalElements: 1,
  totalPages: 1,
  number: 0,
  size: 20,
}

const userPage = {
  content: [{ id: 'u9', companyId: 'c1', userId: 'x', status: 'ACTIVE', mustChangePassword: false, name: 'Maria Silva', email: 'maria@x.local' }],
  totalElements: 1,
  totalPages: 1,
  number: 0,
  size: 20,
}

function mockHttp() {
  vi.spyOn(http, 'get').mockImplementation(((url: string) => {
    if (String(url).includes('/internal/groups/filter')) return Promise.resolve({ data: groupPage })
    if (String(url).includes('/internal/company-users/filter')) return Promise.resolve({ data: userPage })
    return Promise.reject(new Error(`unexpected GET ${url}`))
  }) as never)
}

function mountModal(props: Record<string, unknown> = {}): VueWrapper {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(GrantFormModal, {
    props: { open: true, ...props },
    attachTo: el,
    global: { plugins: [createPinia(), i18n] },
  }) as unknown as VueWrapper
}

function q(testid: string): Element | null {
  return document.body.querySelector(`[data-testid="${testid}"]`)
}

async function flush(wrapper: VueWrapper, ms = 30) {
  await new Promise((r) => setTimeout(r, ms))
  await wrapper.vm.$nextTick()
}

describe('GrantFormModal candidate fetch', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    mockHttp()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('whenOpenUser_thenListsUsersFromApi', async () => {
    const wrapper = mountModal()
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledWith('/internal/company-users/filter', expect.anything())
    expect(q('grant-candidate-u9')).not.toBeNull()
    expect(q('grant-candidate-u9')?.textContent).toContain('Maria Silva')
  })

  it('whenSwitchToGroup_thenListsGroupsFromApi', async () => {
    const wrapper = mountModal()
    await flush(wrapper)
    ;(q('grant-subject-GROUP') as HTMLElement).click()
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledWith('/internal/groups/filter', expect.objectContaining({ params: expect.objectContaining({ status: 'ACTIVE' }) }))
    expect(q('grant-candidate-gr1')).not.toBeNull()
    expect(q('grant-candidate-gr1')?.textContent).toContain('Administradores')
  })

  it('whenEveryone_thenNoFetch', async () => {
    const wrapper = mountModal()
    await flush(wrapper)
    vi.mocked(http.get).mockClear()
    ;(q('grant-subject-EVERYONE') as HTMLElement).click()
    await flush(wrapper)
    expect(http.get).not.toHaveBeenCalled()
    expect((q('grant-search') as HTMLInputElement).disabled).toBe(true)
  })

  it('whenSaveGroup_thenEmitsGroupInput', async () => {
    const wrapper = mountModal()
    await flush(wrapper)
    ;(q('grant-subject-GROUP') as HTMLElement).click()
    await flush(wrapper)
    ;(q('grant-candidate-gr1') as HTMLElement).click()
    await wrapper.vm.$nextTick()
    expect(q('grant-chip')?.textContent).toContain('Administradores')
    ;(q('grant-save') as HTMLElement).click()
    await wrapper.vm.$nextTick()
    expect(wrapper.emitted('save')?.[0]?.[0]).toMatchObject({
      subjectType: 'GROUP',
      subjectGroupId: 'gr1',
      permissions: ['READ'],
    })
    expect(wrapper.emitted('save')?.[0]?.[0]).not.toHaveProperty('level')
  })

  it('whenApiFails_thenShowsSearchError', async () => {
    vi.mocked(http.get).mockRejectedValue({ response: { status: 403, data: { message: 'x' } } })
    mountModal()
    await new Promise((r) => setTimeout(r, 30))
    expect(q('grant-search-error')).not.toBeNull()
  })
})
