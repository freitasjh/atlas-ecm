import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import FolderBreadcrumb from '@/modules/folders/components/FolderBreadcrumb.vue'

function mountCrumb(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  return mount(FolderBreadcrumb, {
    props: { trail: [], loading: false, ...props },
    global: { plugins: [i18n] },
  })
}

/**
 * RF-01 / L1: the breadcrumb of a first-level folder has **one** item and no root crumb, so the
 * fixture starts at depth 1. The first entry of the bar is the top-of-tree *navigation* (it emits
 * `null`, the Drive home) - it is not a node of the tree, and its label is L8-02's business.
 */
const trail = [
  { id: 'l1', parentId: 'root-1', code: 'CUSTOM', name: 'A', path: '/root-1/l1/', depth: 1 },
  { id: 'l2', parentId: 'l1', code: 'CUSTOM', name: 'B', path: '/root-1/l1/l2/', depth: 2 },
  { id: 'l3', parentId: 'l2', code: 'CUSTOM', name: 'C', path: '/root-1/l1/l2/l3/', depth: 3 },
  { id: 'l4', parentId: 'l3', code: 'CUSTOM', name: 'D', path: '/root-1/l1/l2/l3/l4/', depth: 4 },
  { id: 'l5', parentId: 'l4', code: 'CUSTOM', name: 'E', path: '/root-1/l1/l2/l3/l4/l5/', depth: 5 },
] as never[]

describe('FolderBreadcrumb', () => {
  it('renders nav with aria-label breadcrumb', () => {
    const wrapper = mountCrumb({ trail: trail.slice(0, 2) })
    expect(wrapper.find('nav[aria-label]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="crumb-l1"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="crumb-root-1"]').exists()).toBe(false)
  })

  it('collapses overflow beyond 4 levels with ellipsis', () => {
    const wrapper = mountCrumb({ trail })
    expect(wrapper.text()).toContain('…')
    expect(wrapper.text()).toContain('E')
  })

  it('emits navigate with folder id on click', async () => {
    const wrapper = mountCrumb({ trail: trail.slice(0, 2) })
    await wrapper.find('[data-testid="crumb-l1"]').trigger('click')
    expect(wrapper.emitted('navigate')?.[0]).toEqual(['l1'])
  })

  it('renders 32px desktop bar with 40px mobile back to parent', async () => {
    const wrapper = mountCrumb({ trail: trail.slice(0, 2) })
    expect(wrapper.find('nav').classes().join(' ')).toContain('md:min-h-[32px]')
    const back = wrapper.find('[data-testid="crumb-back"]')
    expect(back.exists()).toBe(true)
    await back.trigger('click')
    expect(wrapper.emitted('navigate')?.[0]).toEqual(['l1'])
  })

  it('renders loading state', () => {
    const wrapper = mountCrumb({ loading: true })
    expect(wrapper.find('[data-testid="breadcrumb-loading"]').exists()).toBe(true)
  })

  it('renders root entry and emits null on root click', async () => {
    const wrapper = mountCrumb({ trail: trail.slice(0, 2) })
    expect(wrapper.find('[data-testid="crumb-root"]').exists()).toBe(true)
    await wrapper.find('[data-testid="crumb-root"]').trigger('click')
    expect(wrapper.emitted('navigate')?.[0]).toEqual([null])
  })

  it('marks the top of the tree as current when trail is empty (no root crumb exists)', () => {
    const wrapper = mountCrumb({ trail: [] })
    expect(wrapper.find('[data-testid="crumb-root"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('Raiz')
  })

  /**
   * ADR-025 / G8: the personal folder's physical name carries the uniqueness suffix
   * (`displayName + ' · ' + companyUserId`) and must never reach the screen. Every crumb renders
   * `displayName ?? name`, so the walk-up node of the personal area shows "Meus Documentos" and the
   * raw suffix is absent.
   */
  const personalTrail = [
    {
      id: 'p1',
      parentId: 'root-1',
      code: 'CUSTOM',
      name: 'Meus Documentos \u00b7 b0000000-0000-4000-8000-000000000030',
      displayName: 'Meus Documentos',
      path: '/root-1/p1/',
      depth: 1,
      personal: true,
    },
    { id: 'p2', parentId: 'p1', code: 'CUSTOM', name: 'Subpasta', path: '/root-1/p1/p2/', depth: 2, personal: true },
  ] as never[]

  it('renders displayName instead of the physical personal-folder name', () => {
    const wrapper = mountCrumb({ trail: personalTrail })
    expect(wrapper.text()).toContain('Meus Documentos')
    expect(wrapper.text()).not.toContain('\u00b7')
    expect(wrapper.text()).not.toContain('b0000000-0000-4000-8000-000000000030')
  })

  it('renders displayName for the mobile back-to-parent label', () => {
    const wrapper = mountCrumb({ trail: personalTrail })
    const back = wrapper.find('[data-testid="crumb-back"]')
    expect(back.text()).toContain('Meus Documentos')
    expect(back.text()).not.toContain('\u00b7')
    expect(back.text()).not.toContain('b0000000-0000-4000-8000-000000000030')
  })
})
