import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import { createRouter, createMemoryHistory } from 'vue-router'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import BrowseView from '@/modules/drive/pages/BrowseView.vue'
import { http } from '@/lib/axios'

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
}

function buildRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/drive', name: 'drive', component: { template: '<div />' } },
      { path: '/drive/:id', name: 'drive-detail', component: { template: '<div />' } },
      { path: '/documents/:id', name: 'document-detail', component: { template: '<div />' } },
    ],
  })
}

function mockHttpEmpty() {
  vi.spyOn(http, 'get').mockImplementation((url: string) => {
    if (url === '/internal/folders/tree') return Promise.resolve({ data: [] })
    if (url.endsWith('/breadcrumb')) return Promise.resolve({ data: [] })
    if (url.endsWith('/children')) {
      return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
    }
    if (url.endsWith('/documents')) {
      return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
    }
    if (url === '/internal/documents/filter') {
      return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 } })
    }
    return Promise.resolve({ data: {} })
  })
}

function mockHttpFull() {
  vi.spyOn(http, 'get').mockImplementation((url: string) => {
    if (url === '/internal/folders/tree') {
      return Promise.resolve({ data: [{ id: 'f1', parentId: 'root-1', name: 'Documentos', depth: 1, canManage: true }] })
    }
    if (url === '/internal/folders/f1') {
      return Promise.resolve({ data: { id: 'f1', parentId: 'root-1', code: 'CUSTOM', name: 'Documentos', path: '/root-1/f1/', depth: 1 } })
    }
    if (url.endsWith('/breadcrumb')) {
      return Promise.resolve({ data: [{ id: 'f1', parentId: 'root-1', code: 'CUSTOM', name: 'Documentos', path: '/root-1/f1/', depth: 1 }] })
    }
    if (url.endsWith('/children')) {
      return Promise.resolve({
        data: {
          content: [{ id: 'f2', parentId: 'f1', code: 'CUSTOM', name: 'Plans', path: '/Plans', depth: 1, canManage: true }],
          totalElements: 1,
          totalPages: 1,
          number: 0,
          size: 100,
        },
      })
    }
    if (url.endsWith('/documents')) {
      return Promise.resolve({
        data: {
          content: [
            {
              id: 'd1',
              title: 'Contract',
              description: null,
              status: 'DRAFT',
              documentTypeId: null,
              parentFolderId: 'f1',
              typeCode: null,
              typeName: null,
              currentVersion: 1,
              metadata: null,
            },
          ],
          totalElements: 1,
          totalPages: 1,
          number: 0,
          size: 100,
        },
      })
    }
    if (url === '/internal/documents/filter') {
      return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 } })
    }
    return Promise.resolve({ data: {} })
  })
}

/**
 * ADR-025 fixture: the home exposes a personal node (walk-up `personal: true` + `displayName`) and a
 * corporate one; inside the personal folder its children and documents carry `personal: true` with
 * an explicit `canManage`, so removing the `!row.personal` gate is observable.
 */
function mockHttpPersonal() {
  vi.spyOn(http, 'get').mockImplementation((url: string) => {
    if (url === '/internal/folders/tree') {
      return Promise.resolve({
        data: [
          { id: 'p1', parentId: 'root-1', name: 'Meus Documentos \u00b7 x', displayName: 'Meus Documentos', depth: 1, personal: true, canManage: false },
          { id: 'c1', parentId: 'root-1', name: 'Contratos', depth: 1, personal: false, canManage: true, effectivePermission: 'MANAGE' },
        ],
      })
    }
    if (url === '/internal/folders/p1') {
      return Promise.resolve({ data: { id: 'p1', parentId: 'root-1', code: 'CUSTOM', name: 'Meus Documentos \u00b7 x', displayName: 'Meus Documentos', path: '/root-1/p1/', depth: 1, personal: true, canManage: false } })
    }
    if (url.endsWith('/breadcrumb')) {
      return Promise.resolve({ data: [{ id: 'p1', parentId: 'root-1', code: 'CUSTOM', name: 'Meus Documentos', path: '/root-1/p1/', depth: 1, personal: true }] })
    }
    if (url.endsWith('/children')) {
      return Promise.resolve({
        data: {
          content: [{ id: 'p2', parentId: 'p1', code: 'CUSTOM', name: 'Notas', path: '/root-1/p1/p2/', depth: 2, personal: true, canManage: true, effectivePermission: 'MANAGE' }],
          totalElements: 1,
          totalPages: 1,
          number: 0,
          size: 100,
        },
      })
    }
    if (url.endsWith('/documents')) {
      return Promise.resolve({
        data: {
          content: [{ id: 'd9', title: 'Diario', description: null, status: 'DRAFT', documentTypeId: null, parentFolderId: 'p1', typeCode: null, typeName: null, currentVersion: 1, metadata: null, personal: true, canManage: true, effectivePermission: 'MANAGE' }],
          totalElements: 1,
          totalPages: 1,
          number: 0,
          size: 100,
        },
      })
    }
    if (url === '/internal/documents/filter') {
      return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 } })
    }
    return Promise.resolve({ data: {} })
  })
}

async function flush(wrapper: { vm: { $nextTick: () => Promise<void> } }) {
  await new Promise((resolve) => setTimeout(resolve, 0))
  await wrapper.vm.$nextTick()
  await new Promise((resolve) => setTimeout(resolve, 0))
  await wrapper.vm.$nextTick()
}

function mountAttached(router: ReturnType<typeof buildRouter>) {
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(BrowseView, { attachTo: el, global: { plugins: [createPinia(), buildI18n(), router] } })
}

describe('BrowseView lean redesign', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('whenMountEmpty_thenFreshEmptyState', async () => {
    mockHttpEmpty()
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), buildI18n(), buildRouter()] } })
    await flush(wrapper)
    expect(wrapper.text()).toContain('Nenhum item por aqui ainda')
  })

  it('whenToolbar_thenSingle52pxRowWithInlineSearch', async () => {
    mockHttpEmpty()
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), buildI18n(), buildRouter()] } })
    await flush(wrapper)
    const toolbar = wrapper.find('[data-testid="drive-toolbar"]')
    expect(toolbar.exists()).toBe(true)
    expect(toolbar.classes().join(' ')).toContain('h-[52px]')
    expect(wrapper.find('[data-testid="drive-search"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="drive-filters-btn"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="drive-up"]').exists()).toBe(true)
  })

  it('whenView_thenSingleMdCtaAndCompactTable', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), buildI18n(), router] } })
    await flush(wrapper)
    const mdCtas = wrapper.findAllComponents({ name: 'Button' }).filter((b) => String(b.classes().join(' ')).includes('min-h-[44px]'))
    expect(mdCtas.length).toBeLessThanOrEqual(2)
    expect(wrapper.find('[data-testid="drive-new-folder"]').exists()).toBe(true)
    expect(wrapper.find('table').classes().join(' ')).toContain('text-[13px]')
  })

  it('whenBreadcrumb_thenCollapsedBackExists', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), buildI18n(), router] } })
    await flush(wrapper)
    expect(wrapper.find('[data-testid="crumb-back"]').exists()).toBe(true)
  })

  it('whenMountFull_thenFoldersFirst', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), buildI18n(), router] } })
    await flush(wrapper)
    const body = wrapper.text()
    expect(body).toContain('Plans')
    expect(body).toContain('Contract')
    expect(body.indexOf('Plans')).toBeLessThan(body.indexOf('Contract'))
  })

  it('whenToggleView_thenGridRenders', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), buildI18n(), router] } })
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-view-grid"]').trigger('click')
    expect(wrapper.find('[data-testid="drive-grid"]').exists()).toBe(true)
    await wrapper.find('[data-testid="drive-view-list"]').trigger('click')
    expect(wrapper.find('[data-testid="drive-grid"]').exists()).toBe(false)
  })

  it('whenQuickSearch_thenFiltersRows', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), buildI18n(), router] } })
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-search"]').setValue('contract')
    await new Promise((resolve) => setTimeout(resolve, 350))
    await wrapper.vm.$nextTick()
    const body = wrapper.text()
    expect(body).toContain('Contract')
    expect(body).not.toContain('Plans')
  })

  it('whenRowMenu_thenOpensAndNavigates', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const push = vi.spyOn(router, 'push')
    const wrapper = mountAttached(router)
    await flush(wrapper)
    push.mockClear()
    await wrapper.find('[data-testid="drive-menu-f2"]').trigger('click')
    expect(document.body.querySelector('[role="menu"]')).not.toBeNull()
    const firstItem = document.body.querySelector('[role="menu"] button') as HTMLElement
    firstItem.click()
    await flush(wrapper)
    expect(push).toHaveBeenCalledWith({ name: 'drive-detail', params: { id: 'f2' } })
    wrapper.unmount()
  })

  it('whenNewFolder_thenModalOpens', async () => {
    mockHttpEmpty()
    const wrapper = mountAttached(buildRouter())
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-new-folder"]').trigger('click')
    expect(document.body.querySelector('[role="dialog"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('whenVisibleText_thenAllFromI18n', async () => {
    mockHttpEmpty()
    const i18n = buildI18n()
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), i18n, buildRouter()] } })
    await flush(wrapper)
    const t = i18n.global.t as (key: string) => string
    expect(wrapper.text()).toContain(t('drive.title'))
    expect(wrapper.text()).toContain(t('browse.empty'))
  })

  it('whenFiltersPopover_thenGlobalSearchInside', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-filters-btn"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('[data-testid="drive-filters-popover"]')).not.toBeNull()
    expect(document.body.querySelector('input[name="global"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('whenLayout_thenSectionFillsAndTableScrolls', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), buildI18n(), router] } })
    await flush(wrapper)
    const section = wrapper.find('section[aria-label="Drive"]')
    expect(section.classes()).toContain('min-h-0')
    expect(section.classes()).toContain('flex-1')
    expect(section.classes()).toContain('overflow-hidden')
    const wrap = wrapper.find('[data-testid="drive-table-wrap"]')
    expect(wrap.exists()).toBe(true)
    expect(wrap.classes()).toContain('flex-1')
    expect(wrap.classes()).toContain('overflow-auto')
  })

  it('whenRowsRender_thenVersionStatusPublisherColumns', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(BrowseView, { global: { plugins: [createPinia(), buildI18n(), router] } })
    await flush(wrapper)
    const body = wrapper.text()
    expect(body).toContain('Versão')
    expect(body).toContain('Situação')
    expect(body).toContain('Publicado por')
    expect(body).toContain('v1')
    expect(body).toContain('Rascunho')
  })

  it('whenDocumentMenuOpen_thenNavigatesWithFromQuery', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const push = vi.spyOn(router, 'push')
    const wrapper = mountAttached(router)
    await flush(wrapper)
    push.mockClear()
    await wrapper.find('[data-testid="drive-menu-d1"]').trigger('click')
    const firstItem = document.body.querySelector('[role="menu"] button') as HTMLElement
    firstItem.click()
    await flush(wrapper)
    expect(push).toHaveBeenCalledWith({ name: 'document-detail', params: { id: 'd1' }, query: { from: '/drive/f1' } })
    wrapper.unmount()
  })

  it('whenFiltersPopover_thenAdvancedFiltersPresent', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-filters-btn"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('select[name="drive-status"]')).not.toBeNull()
    expect(document.body.querySelector('select[name="drive-type"]')).not.toBeNull()
    expect(document.body.querySelector('input[name="drive-date-from"]')).not.toBeNull()
    expect(document.body.querySelector('input[name="drive-date-to"]')).not.toBeNull()
    const popover = document.body.querySelector('[data-testid="drive-filters-popover"]') as HTMLElement
    expect(popover.className).toContain('max-h-none')
    expect(popover.className).toContain('overflow-visible')
    wrapper.unmount()
  })

  it('whenRowMenuTeleported_thenMenuHasNoScroll', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-menu-f2"]').trigger('click')
    await wrapper.vm.$nextTick()
    const menu = document.body.querySelector('[role="menu"]') as HTMLElement
    expect(menu).not.toBeNull()
    expect(menu.className).toContain('max-h-none')
    expect(menu.className).toContain('overflow-visible')
    expect(menu.parentElement?.tagName).not.toBe('TD')
    wrapper.unmount()
  })
  it('whenRowMenuOpen_thenAnchoredNearTrigger', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    const btn = wrapper.find('[data-testid="drive-menu-f2"]')
    const el = btn.element as HTMLElement
    vi.spyOn(el, 'getBoundingClientRect').mockReturnValue({ x: 276, y: 168, width: 32, height: 32, top: 168, right: 308, bottom: 200, left: 276, toJSON: () => ({}) } as DOMRect)
    await btn.trigger('click')
    await wrapper.vm.$nextTick()
    const menu = document.body.querySelector('[role="menu"]') as HTMLElement
    expect(menu).not.toBeNull()
    expect(menu.style.position).toBe('fixed')
    expect(menu.style.left).toBe('84px')
    expect(menu.style.top).toBe('204px')
    expect(document.body.querySelector('[data-testid="drive-menu-backdrop"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('whenRowMenuOpen_thenOutsidePointerDownCloses', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-menu-f2"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('[role="menu"]')).not.toBeNull()
    document.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true }))
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('[role="menu"]')).toBeNull()
    wrapper.unmount()
  })

  it('whenRowMenuOpen_thenEscapeClosesAndBackdropClickCloses', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-menu-f2"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('[role="menu"]')).not.toBeNull()
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('[role="menu"]')).toBeNull()
    await wrapper.find('[data-testid="drive-menu-f2"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('[role="menu"]')).not.toBeNull()
    ;(document.body.querySelector('[data-testid="drive-menu-backdrop"]') as HTMLElement).click()
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('[role="menu"]')).toBeNull()
    wrapper.unmount()
  })
  /**
   * 🟡-1 (P3+P4 review): the row's OWN `canManage` decides whether "Permissões" is offered, never the
   * store's optimistic global flag (`acl.canManage`, default `true`). The old gate read the global
   * flag, so a row the user cannot manage still opened the panel. A row with an explicit
   * `canManage: false` must not render the management action at all.
   */
  it('whenRowCannotManage_thenPermissionsActionIsHidden', async () => {
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') return Promise.resolve({ data: [] })
      if (url === '/internal/folders/f1') {
        return Promise.resolve({ data: { id: 'f1', parentId: 'root-1', code: 'CUSTOM', name: 'Documentos', path: '/root-1/f1/', depth: 1 } })
      }
      if (url.endsWith('/breadcrumb')) return Promise.resolve({ data: [] })
      if (url.endsWith('/children')) {
        return Promise.resolve({
          data: {
            content: [{ id: 'f2', parentId: 'f1', code: 'CUSTOM', name: 'Plans', path: '/Plans', depth: 1, canManage: false }],
            totalElements: 1,
            totalPages: 1,
            number: 0,
            size: 100,
          },
        })
      }
      if (url.endsWith('/documents')) {
        return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
      }
      return Promise.resolve({ data: {} })
    })
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-menu-f2"]').trigger('click')
    await wrapper.vm.$nextTick()
    // The store-wide flag is optimistic `true`; the row's own `canManage: false` must still win.
    const { useAclStore } = await import('@/modules/acl/store/useAclStore')
    expect(useAclStore().canManage).toBe(true)
    expect(document.body.querySelector('[data-testid="drive-permissions-f2"]')).toBeNull()
    wrapper.unmount()
  })

  /**
   * ADR-025 / UX-PARECER R4: a row whose payload carries neither `canManage` nor an effective level
   * is NOT manageable. Management fails closed — the backend is the only source of `canManage` — so
   * the action is hidden, never opened as if the user could manage a node the backend never claimed.
   */
  it('whenRowWithoutCanManage_thenPermissionsActionIsHidden', async () => {
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') return Promise.resolve({ data: [] })
      if (url === '/internal/folders/f1') {
        return Promise.resolve({ data: { id: 'f1', parentId: 'root-1', code: 'CUSTOM', name: 'Documentos', path: '/root-1/f1/', depth: 1 } })
      }
      if (url.endsWith('/breadcrumb')) return Promise.resolve({ data: [] })
      if (url.endsWith('/children')) {
        return Promise.resolve({
          data: {
            content: [{ id: 'f2', parentId: 'f1', code: 'CUSTOM', name: 'Plans', path: '/Plans', depth: 1 }],
            totalElements: 1,
            totalPages: 1,
            number: 0,
            size: 100,
          },
        })
      }
      if (url.endsWith('/documents')) {
        return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
      }
      return Promise.resolve({ data: {} })
    })
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-menu-f2"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('[data-testid="drive-permissions-f2"]')).toBeNull()
    wrapper.unmount()
  })

  it('whenDropFiles_thenUploadModalOpens', async () => {
    mockHttpEmpty()
    const i18n = buildI18n()
    const t = i18n.global.t as (key: string) => string
    const wrapper = mountAttached(buildRouter())
    await flush(wrapper)
    expect(document.body.querySelector('[role="dialog"]')).toBeNull()
    const file = new File(['%PDF'], 'drop.pdf', { type: 'application/pdf' })
    const dataTransfer = { files: [file] } as unknown as DataTransfer
    await wrapper.find(`section[aria-label="${t('drive.title')}"]`).trigger('drop', { dataTransfer })
    expect(document.body.querySelector('[role="dialog"]')).not.toBeNull()
    wrapper.unmount()
  })
  /**
   * B7.3-UX-A — P1-06: the row menu and its items are the primary path to a folder's permissions,
   * so their targets must be 44x44 (asserted on the Tailwind class: `min-h-11` = 44px; the
   * measurement that validates the inference is the harness at 375x800 and 1280x800).
   */
  it('whenRowMenuOpen_thenTriggerAndItemsHave44pxTargets (P1-06)', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)

    const trigger = wrapper.find('[data-testid="drive-menu-f2"]')
    expect(trigger.classes()).toContain('min-h-11')
    expect(trigger.classes()).toContain('min-w-11')

    await trigger.trigger('click')
    await flush(wrapper)
    const menu = document.body.querySelector('[role="menu"]') as HTMLElement
    expect(menu).not.toBeNull()
    const items = Array.from(menu.querySelectorAll<HTMLElement>('[role="menuitem"]'))
    expect(items.length).toBeGreaterThan(0)
    for (const item of items) {
      expect(item.className).toContain('min-h-11')
    }
    // The permissions entry is the one that opens the ACL panel: it must be reachable at 44px too.
    const permissions = menu.querySelector<HTMLElement>('[data-testid="drive-permissions-f2"]')
    expect(permissions).not.toBeNull()
    expect(permissions?.className).toContain('min-h-11')
    // >= 8px between stacked items.
    expect(menu.className).toContain('gap-2')
    wrapper.unmount()
  })

  // ------------------------------------------------------------------
  // FE-01 / FE-02 — "Meus Documentos" (ADR-025)
  // ------------------------------------------------------------------

  it('FE-01 whenHome_thenPersonalSectionIsPinnedAndNotACommonRow', async () => {
    mockHttpPersonal()
    const wrapper = mountAttached(buildRouter())
    await flush(wrapper)
    const section = wrapper.find('[data-testid="drive-personal-section"]')
    expect(section.exists()).toBe(true)
    const card = wrapper.find('[data-testid="drive-personal-card"]')
    expect(card.exists()).toBe(true)
    // REQ-B-02: the card is an accessible target, labelled with the fixed title from the API.
    expect(card.attributes('aria-label')).toBe('Abrir Meus Documentos')
    expect(card.text()).toContain('Meus Documentos')
    expect(card.text()).toContain('Pessoal')
    // REQ-B-04: the physical name (with the membership suffix) never shows.
    expect(card.text()).not.toContain('\u00b7')
    // REQ-B-03: the personal folder is NOT a row of the common listing; the corporate one is.
    expect(wrapper.find('[data-testid="drive-menu-p1"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="drive-menu-c1"]').exists()).toBe(true)
    // REQ-A-02: the home carries the company section header.
    expect(wrapper.find('[data-testid="drive-company-section"]').exists()).toBe(true)
    wrapper.unmount()
  })

  it('FE-01 whenPersonalCardClicked_thenNavigatesToThePersonalFolder', async () => {
    mockHttpPersonal()
    const router = buildRouter()
    await router.push({ name: 'drive' })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-personal-card"]').trigger('click')
    await flush(wrapper)
    expect(router.currentRoute.value.name).toBe('drive-detail')
    expect(router.currentRoute.value.params.id).toBe('p1')
    wrapper.unmount()
  })

  it('FE-02 whenPersonalSubtree_thenPermissionsActionIsHidden', async () => {
    mockHttpPersonal()
    const router = buildRouter()
    // Deep-link into the personal folder (the area is still reachable via AclPanel / stale links).
    await router.push({ name: 'drive-detail', params: { id: 'p1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    const { useAclStore } = await import('@/modules/acl/store/useAclStore')
    // The store-wide management flag is optimistic `true`; the row's `personal` flag must still hide
    // the action across the whole subtree (folder p2 and document d9).
    expect(useAclStore().canManage).toBe(true)
    await wrapper.find('[data-testid="drive-menu-p2"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(document.body.querySelector('[data-testid="drive-permissions-p2"]')).toBeNull()
    expect(wrapper.find('[data-testid="drive-personal-banner"]').exists()).toBe(true)
    wrapper.unmount()
  })

  it('FE-02 whenCorporateFolder_thenPermissionsActionStaysAvailable', async () => {
    mockHttpFull()
    const router = buildRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mountAttached(router)
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-menu-f2"]').trigger('click')
    await wrapper.vm.$nextTick()
    const action = document.body.querySelector('[data-testid="drive-permissions-f2"]')
    expect(action).not.toBeNull()
    ;(action as HTMLElement).click()
    await flush(wrapper)
    const { useAclStore } = await import('@/modules/acl/store/useAclStore')
    const acl = useAclStore()
    expect(acl.panelOpen).toBe(true)
    expect(acl.resourceId).toBe('f2')
    // The panel receives the ROW's management capability, resolved by `resolveRowCanManage`.
    expect(acl.canManage).toBe(true)
    wrapper.unmount()
  })

  it('FE-01 whenHomeRoot_thenCtaUsesTheRootFolderKey', async () => {
    mockHttpPersonal()
    const wrapper = mountAttached(buildRouter())
    await flush(wrapper)
    const cta = wrapper.find('[data-testid="drive-new-folder"]')
    expect(cta.text()).toContain('Nova pasta')
    expect(cta.attributes('aria-label')).toBe('Nova pasta')
    wrapper.unmount()
  })
})
