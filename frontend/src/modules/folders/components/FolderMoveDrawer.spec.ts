import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import FolderMoveDrawer from '@/modules/folders/components/FolderMoveDrawer.vue'
import { http } from '@/lib/axios'

/**
 * RF-01 / L1 (review 🔴-01): the fixture is the payload the backend produces **after** L1 - the tree
 * starts on the first level and carries no root row. Every first-level node's `parentId` is the root
 * id, which is what `resolveTopLevelId` reads to offer "Top level" as a real destination.
 */
const nodes = [
  {
    id: 'f1',
    parentId: 'root-1',
    name: 'Contratos',
    depth: 1,
    children: [{ id: 'f2', parentId: 'f1', name: 'Sub', depth: 2 }],
  },
  { id: 'f3', parentId: 'root-1', name: 'RH', depth: 1 },
]

/** A tree with no first-level folder: the root id is not derivable, so no top-level destination. */
const nodesWithoutTopLevel = [{ id: 'f2', parentId: 'f1', name: 'Sub', depth: 2, children: [] }]

function mountDrawer(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  return mount(FolderMoveDrawer, {
    props: { open: true, folderId: 'f1', folderName: 'Contratos', currentParentId: 'root-1', ...props },
    global: { plugins: [createPinia(), i18n] },
  })
}

async function settle(wrapper: ReturnType<typeof mountDrawer>): Promise<void> {
  await new Promise((r) => setTimeout(r, 0))
  await wrapper.vm.$nextTick()
}

describe('FolderMoveDrawer', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    vi.spyOn(http, 'get').mockResolvedValue({ data: nodes } as never)
  })

  it('disables self and descendants as destinations (anti-cycle)', async () => {
    const wrapper = mountDrawer()
    await settle(wrapper)
    const self = wrapper.find('[data-testid="move-dest-f1"]')
    const desc = wrapper.find('[data-testid="move-dest-f2"]')
    const valid = wrapper.find('[data-testid="move-dest-f3"]')
    expect((self.element as HTMLInputElement).disabled).toBe(true)
    expect((desc.element as HTMLInputElement).disabled).toBe(true)
    expect((valid.element as HTMLInputElement).disabled).toBe(false)
  })

  it('never renders a root row: the only synthetic entry is the top-level destination', async () => {
    const wrapper = mountDrawer()
    await settle(wrapper)
    expect(wrapper.find('[data-testid="move-dest-root-1"]').exists()).toBe(false)
    const topLevel = wrapper.find('[data-testid="move-dest-top-level"]')
    expect(topLevel.exists()).toBe(true)
    expect((topLevel.element as HTMLInputElement).value).toBe('root-1')
    expect(wrapper.text()).not.toMatch(/\braiz\b/i)
  })

  it('moves a folder to the first level through the synthetic top-level destination', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { id: 'f1', name: 'Contratos' } } as never)
    const wrapper = mountDrawer({ folderId: 'f2', folderName: 'Sub', currentParentId: 'f1' })
    await settle(wrapper)
    await wrapper.find('[data-testid="move-dest-top-level"]').setValue(true)
    await wrapper.find('[data-testid="move-confirm"]').trigger('click')
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(post).toHaveBeenCalledWith('/internal/folders/f2/move', { destinationParentId: 'root-1' })
    expect(wrapper.emitted('moved')?.[0]).toEqual(['f1'])
  })

  it('emits noop toast info when destination equals current parent', async () => {
    const post = vi.spyOn(http, 'post')
    const wrapper = mountDrawer()
    await settle(wrapper)
    await wrapper.find('[data-testid="move-dest-top-level"]').setValue(true)
    await wrapper.find('[data-testid="move-confirm"]').trigger('click')
    expect(wrapper.emitted('noop')).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
  })

  it('says so instead of offering a broken destination when no first-level folder is visible', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: nodesWithoutTopLevel } as never)
    const wrapper = mountDrawer()
    await settle(wrapper)
    expect(wrapper.find('[data-testid="move-dest-top-level"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="move-dest-top-level-unavailable"]').text()).toContain('primeiro nível')
  })

  it('maps 422 cyclic to cyclic message', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 422, data: { message: 'x', code: 'CYCLIC_MOVE' } } })
    const wrapper = mountDrawer()
    await settle(wrapper)
    await wrapper.find('[data-testid="move-dest-f3"]').setValue(true)
    await wrapper.find('[data-testid="move-confirm"]').trigger('click')
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('descendente')
  })

  it('shows amber ACL warning and danger confirm when destination differs and grants are explicit', async () => {
    const wrapper = mountDrawer({ hasExplicitGrants: true })
    await settle(wrapper)
    expect(wrapper.find('[data-testid="move-acl-warning"]').exists()).toBe(false)
    await wrapper.find('[data-testid="move-dest-f3"]').setValue(true)
    await wrapper.vm.$nextTick()
    const warning = wrapper.find('[data-testid="move-acl-warning"]')
    expect(warning.exists()).toBe(true)
    expect(warning.attributes('role')).toBe('alert')
    expect(warning.attributes('aria-live')).toBe('assertive')
    expect(wrapper.text()).toContain('MOVE_RESET')
  })

  it('hides ACL warning when destination equals current parent', async () => {
    const wrapper = mountDrawer({ hasExplicitGrants: true })
    await settle(wrapper)
    await wrapper.find('[data-testid="move-dest-top-level"]').setValue(true)
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="move-acl-warning"]').exists()).toBe(false)
  })
})
