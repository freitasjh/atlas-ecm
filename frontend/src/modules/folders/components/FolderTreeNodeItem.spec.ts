import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import FolderTreeNodeItem from '@/modules/folders/components/FolderTreeNodeItem.vue'

function mountItem(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  return mount(FolderTreeNodeItem, {
    props: { node: { id: 'f1', parentId: 'root-1', name: 'Contratos', depth: 1 }, selectedId: null, level: 1, expandedIds: [], ...props },
    global: { plugins: [i18n] },
  })
}

describe('FolderTreeNodeItem', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('renders as treeitem with selection state', () => {
    const wrapper = mountItem({ selectedId: 'f1' })
    const item = wrapper.find('[role="treeitem"]')
    expect(item.exists()).toBe(true)
    expect(item.attributes('aria-selected')).toBe('true')
  })

  it('emits select on click and on Enter', async () => {
    const wrapper = mountItem()
    await wrapper.find('[data-testid="folder-node-f1"]').trigger('click')
    expect(wrapper.emitted('select')?.[0]).toEqual(['f1'])
    await wrapper.find('[data-testid="folder-node-f1"]').trigger('keydown', { key: 'Enter' })
    expect(wrapper.emitted('select')?.[1]).toEqual(['f1'])
  })

  it('expands and emits toggle on arrow keys', async () => {
    const wrapper = mountItem({ expandedIds: [], node: { id: 'f1', parentId: 'root-1', name: 'Contratos', depth: 1, children: [{ id: 'f2', parentId: 'f1', name: 'Sub', depth: 2 }] } })
    await wrapper.find('[data-testid="folder-node-f1"]').trigger('keydown', { key: 'ArrowRight' })
    expect(wrapper.emitted('toggle')).toBeTruthy()
  })

  it('prefers displayName over the physical name (ADR-025 / G8)', () => {
    const wrapper = mountItem({
      node: {
        id: 'p1',
        parentId: 'root-1',
        name: 'Meus Documentos \u00b7 b0000000-0000-4000-8000-000000000030',
        displayName: 'Meus Documentos',
        depth: 1,
        personal: true,
      },
    })
    expect(wrapper.text()).toContain('Meus Documentos')
    expect(wrapper.text()).not.toContain('\u00b7')
  })
})
