import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import FolderTreeView from '@/modules/folders/components/FolderTreeView.vue'
import { http } from '@/lib/axios'

function mountTree(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  return mount(FolderTreeView, {
    props: { selectedId: null, ...props },
    global: { plugins: [createPinia(), i18n] },
  })
}

describe('FolderTreeView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
  })

  it('renders loading skeleton while fetching', async () => {
    vi.spyOn(http, 'get').mockReturnValue(new Promise(() => undefined) as never)
    const wrapper = mountTree()
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="folder-tree-loading"]').exists()).toBe(true)
  })

  it('renders empty state with CTA when tree is empty', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: [] } as never)
    const wrapper = mountTree()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Nenhuma pasta')
    expect(wrapper.find('[data-testid="folder-tree-empty-cta"]').exists()).toBe(true)
  })

  it('renders tree nodes with role=tree and emits select', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: [{ id: 'f1', parentId: 'root-1', name: 'Contratos', depth: 1, children: [{ id: 'f1b', parentId: 'f1', name: '2026', depth: 2 }] }],
    } as never)
    const wrapper = mountTree()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[role="tree"]').exists()).toBe(true)
    expect(wrapper.findAll('[role="treeitem"]').length).toBeGreaterThan(0)
    await wrapper.find('[data-testid="folder-node-f1"]').trigger('click')
    expect(wrapper.emitted('select')?.[0]).toEqual(['f1'])
  })

  it('emits create when empty CTA is clicked', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: [] } as never)
    const wrapper = mountTree()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    await wrapper.find('[data-testid="folder-tree-empty-cta"]').trigger('click')
    expect(wrapper.emitted('create')).toBeTruthy()
  })
})
