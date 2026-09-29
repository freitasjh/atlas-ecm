import { describe, expect, it, vi, beforeEach } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import DocumentDetailView from '@/modules/documents/pages/DocumentDetailView.vue'
import { http } from '@/lib/axios'

async function buildRouter(from?: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/drive', name: 'drive', component: { template: '<div />' } },
      { path: '/drive/:id', name: 'drive-detail', component: { template: '<div />' } },
      { path: '/documents/:id', name: 'document-detail', component: { template: '<div />' } },
    ],
  })
  if (from) await router.push({ name: 'document-detail', params: { id: 'd1' }, query: { from } })
  else await router.push({ name: 'document-detail', params: { id: 'd1' } })
  await router.isReady()
  return router
}

async function mountDetail(from?: string) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  setActivePinia(createPinia())
  const router = await buildRouter(from)
  const wrapper = mount(DocumentDetailView, {
    props: { id: 'd1' },
    global: {
      plugins: [i18n, router],
      stubs: {
        VersionsDrawer: { template: '<div />', props: ['open', 'documentId', 'archived', 'versions', 'loading'] },
        ConfirmDialog: { template: '<div />', props: ['open', 'title', 'message', 'confirmLabel', 'danger', 'loading'] },
        DocumentFormModal: { template: '<div />', props: ['open', 'editing'] },
        RouterLink: { template: '<a><slot /></a>', props: ['to'] },
      },
    },
  })
  return { wrapper, router }
}

describe('DocumentDetailView', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/documents/d1') {
        return Promise.resolve({ data: { id: 'd1', title: 'Doc', description: null, status: 'DRAFT', documentTypeId: null, typeCode: null, typeName: null, currentVersion: 1, metadata: { a: '1' } } }) as never
      }
      return Promise.resolve({ data: { content: [], totalElements: 0 } }) as never
    })
  })

  it('renders detail after load', async () => {
    const { wrapper } = await mountDetail()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Doc')
  })

  it('shows metadata section', async () => {
    const { wrapper } = await mountDetail()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.text()).toContain('Metadados')
  })

  it('uses lean header with xs ghost actions and sr-only title', async () => {
    const { wrapper } = await mountDetail()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('h1.sr-only').exists()).toBe(true)
    expect(wrapper.find('div.h-8').exists()).toBe(true)
  })

  it('whenFromQuery_thenBackRespectsOrigin', async () => {
    const { wrapper, router } = await mountDetail('/drive/f9')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const push = vi.spyOn(router, 'push')
    await wrapper.find('button[aria-label="Voltar para a lista"]').trigger('click')
    await flushPromises()
    expect(push).toHaveBeenCalledWith('/drive/f9')
  })

  it('whenNoFromQuery_thenBackDefaultsToDrive', async () => {
    const { wrapper, router } = await mountDetail()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    const push = vi.spyOn(router, 'push')
    await wrapper.find('button[aria-label="Voltar para a lista"]').trigger('click')
    await flushPromises()
    expect(push).toHaveBeenCalledWith('/drive')
  })
})
