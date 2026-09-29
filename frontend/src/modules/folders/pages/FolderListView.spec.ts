import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import { createRouter, createWebHistory, createMemoryHistory } from 'vue-router'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import FolderListView from '@/modules/folders/pages/FolderListView.vue'
import FolderTreeView from '@/modules/folders/components/FolderTreeView.vue'
import { http } from '@/lib/axios'

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
}

function mountView() {
  const i18n = buildI18n()
  const router = createRouter({ history: createWebHistory(), routes: [{ path: '/', component: { template: '<div />' } }, { path: '/folders/:id?', component: { template: '<div />' } }] })
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(FolderListView, {
    attachTo: el,
    global: { plugins: [createPinia(), i18n, router] },
  })
}

function mountViewWithNamedRouter() {
  const i18n = buildI18n()
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/drive', name: 'drive', component: { template: '<div />' } },
      { path: '/drive/:id', name: 'drive-detail', component: { template: '<div />' } },
    ],
  })
  const push = vi.spyOn(router, 'push')
  const el = document.createElement('div')
  document.body.appendChild(el)
  const wrapper = mount(FolderListView, {
    attachTo: el,
    global: { plugins: [createPinia(), i18n, router] },
  })
  return { wrapper, router, push }
}

describe('FolderListView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') return Promise.resolve({ data: [] })
      if (url.endsWith('/breadcrumb')) return Promise.resolve({ data: [] })
      if (url.endsWith('/children')) return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
      if (url.endsWith('/documents')) return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 } })
      return Promise.resolve({ data: {} })
    })
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders title, tree and breadcrumb regions', async () => {
    const wrapper = mountView()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Pastas')
    expect(wrapper.find('[data-testid="folders-layout"]').exists()).toBe(true)
  })

  it('uses lean 52px header with sr-only title and compact table', async () => {
    const wrapper = mountView()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('h1.sr-only').exists()).toBe(true)
    expect(wrapper.find('div.h-\\[52px\\]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="folders-new"]').classes()).not.toContain('w-full')
    wrapper.unmount()
  })

  it('opens create modal from header CTA', async () => {
    const wrapper = mountView()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    await wrapper.find('[data-testid="folders-new"]').trigger('click')
    expect(document.body.querySelector('[role="dialog"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('does not navigate when selecting the already active folder (idempotent)', async () => {
    const { wrapper, router, push } = mountViewWithNamedRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    push.mockClear()
    await wrapper.findComponent(FolderTreeView).vm.$emit('select', 'f1')
    await wrapper.vm.$nextTick()
    expect(push).not.toHaveBeenCalled()
  })

  it('navigates when selecting a different folder', async () => {
    const { wrapper, router, push } = mountViewWithNamedRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    push.mockClear()
    await wrapper.findComponent(FolderTreeView).vm.$emit('select', 'f2')
    await wrapper.vm.$nextTick()
    expect(push).toHaveBeenCalledWith({ name: 'drive-detail', params: { id: 'f2' } })
  })

  it('navigates to drive root when breadcrumb emits null', async () => {
    const { wrapper, router, push } = mountViewWithNamedRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    push.mockClear()
    await wrapper.findComponent({ name: 'FolderBreadcrumb' }).vm.$emit('navigate', null)
    await wrapper.vm.$nextTick()
    expect(push).toHaveBeenCalledWith({ name: 'drive' })
  })

  it('renders folder documents in a data table with skeleton support', async () => {
    const i18n = buildI18n()
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/drive', name: 'drive', component: { template: '<div />' } },
        { path: '/drive/:id', name: 'drive-detail', component: { template: '<div />' } },
      ],
    })
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') return Promise.resolve({ data: [] })
      if (url === '/internal/folders/f1') {
        return Promise.resolve({ data: { id: 'f1', parentId: null, code: 'CUSTOM', name: 'Plans', path: '/Plans', depth: 1 } })
      }
      if (url.endsWith('/breadcrumb')) {
        return Promise.resolve({ data: [{ id: 'f1', parentId: null, code: 'CUSTOM', name: 'Plans', path: '/Plans', depth: 1 }] })
      }
      if (url.endsWith('/children')) return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
      if (url.endsWith('/documents')) {
        return Promise.resolve({
          data: {
            content: [{ id: 'd1', title: 'Contract', status: 'DRAFT', updatedAt: '2026-09-01T10:00:00' }],
            totalElements: 1,
            totalPages: 1,
            number: 0,
            size: 20,
          },
        })
      }
      return Promise.resolve({ data: {} })
    })
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(FolderListView, { global: { plugins: [createPinia(), i18n, router] } })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(1)
    expect(wrapper.text()).toContain('Contract')
  })

  it('shows rich empty state when folder has no documents', async () => {
    const { wrapper, router } = mountViewWithNamedRouter()
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.findAll('[data-testid="data-row"]')).toHaveLength(0)
    expect(wrapper.find('[data-testid="table-empty-icon"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Nenhum documento nesta pasta.')
  })

  it('wraps layout in section with aria-label', async () => {
    const wrapper = mountView()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('section[data-testid="folders-layout"][aria-label="Pastas"]').exists()).toBe(true)
    wrapper.unmount()
  })

  it('announces loading via role=status', async () => {
    const i18n = buildI18n()
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/drive', name: 'drive', component: { template: '<div />' } },
        { path: '/drive/:id', name: 'drive-detail', component: { template: '<div />' } },
      ],
    })
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') return Promise.resolve({ data: [] })
      if (url === '/internal/folders/f1') {
        return Promise.resolve({ data: { id: 'f1', parentId: null, code: 'CUSTOM', name: 'Plans', path: '/Plans', depth: 1 } })
      }
      if (url.endsWith('/breadcrumb')) {
        return Promise.resolve({ data: [{ id: 'f1', parentId: null, code: 'CUSTOM', name: 'Plans', path: '/Plans', depth: 1 }] })
      }
      if (url.endsWith('/children')) return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
      if (url.endsWith('/documents')) return new Promise(() => {})
      return Promise.resolve({ data: {} })
    })
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(FolderListView, { global: { plugins: [createPinia(), i18n, router] } })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    const status = wrapper.find('[role="status"]')
    expect(status.exists()).toBe(true)
    expect(status.text()).toContain('Carregando dados...')
    wrapper.unmount()
  })

  it('announces document count via aria-live', async () => {
    const i18n = buildI18n()
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/drive', name: 'drive', component: { template: '<div />' } },
        { path: '/drive/:id', name: 'drive-detail', component: { template: '<div />' } },
      ],
    })
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') return Promise.resolve({ data: [] })
      if (url === '/internal/folders/f1') {
        return Promise.resolve({ data: { id: 'f1', parentId: null, code: 'CUSTOM', name: 'Plans', path: '/Plans', depth: 1 } })
      }
      if (url.endsWith('/breadcrumb')) {
        return Promise.resolve({ data: [{ id: 'f1', parentId: null, code: 'CUSTOM', name: 'Plans', path: '/Plans', depth: 1 }] })
      }
      if (url.endsWith('/children')) return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
      if (url.endsWith('/documents')) {
        return Promise.resolve({
          data: {
            content: [{ id: 'd1', title: 'Contract', status: 'DRAFT', updatedAt: '2026-09-01T10:00:00' }],
            totalElements: 1,
            totalPages: 1,
            number: 0,
            size: 20,
          },
        })
      }
      return Promise.resolve({ data: {} })
    })
    await router.push({ name: 'drive-detail', params: { id: 'f1' } })
    const wrapper = mount(FolderListView, { global: { plugins: [createPinia(), i18n, router] } })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    const count = wrapper.find('[data-testid="folders-doc-count"]')
    expect(count.exists()).toBe(true)
    expect(count.attributes('aria-live')).toBe('polite')
    expect(count.text()).toContain('1 item(ns)')
    wrapper.unmount()
  })
})
