import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import FolderTreeSelect from '@/modules/folders/components/FolderTreeSelect.vue'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import { http } from '@/lib/axios'

/**
 * RF-01 / L1 (review 🔴-01): the fixture is the payload the backend produces **after** L1 - the tree
 * starts on the first level and the root row is not in it. The old fixture nested everything under a
 * fabricated root, which is exactly the shape L1 removed, and it kept this suite green against a
 * contract that no longer exists.
 */
const nodes = [
  { id: 'f1', parentId: 'root-1', name: 'Contratos', depth: 1, children: [{ id: 'f2', parentId: 'f1', name: '2026', depth: 2 }] },
  { id: 'f3', parentId: 'root-1', name: 'RH', depth: 1 },
]

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
}

function mountSelect(props: Record<string, unknown> = {}) {
  const i18n = buildI18n()
  return mount(FolderTreeSelect, {
    props: { modelValue: null, ...props },
    global: { plugins: [createPinia(), i18n] },
  })
}

async function settle(wrapper: ReturnType<typeof mountSelect>): Promise<void> {
  await new Promise((r) => setTimeout(r, 0))
  await wrapper.vm.$nextTick()
}

describe('FolderTreeSelect', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    vi.spyOn(http, 'get').mockResolvedValue({ data: nodes } as never)
  })

  it('offers only real folders - the root is not an option and nothing is disabled', async () => {
    const wrapper = mountSelect()
    await settle(wrapper)
    const options = wrapper.findAll('option').filter((o) => (o.element as HTMLOptionElement).value !== '')
    expect(options.map((o) => (o.element as HTMLOptionElement).value)).toEqual(['f1', 'f2', 'f3'])
    expect(options.every((o) => (o.element as HTMLOptionElement).disabled === false)).toBe(true)
  })

  it('prints no sentence about the root anywhere on the component', async () => {
    const wrapper = mountSelect()
    await settle(wrapper)
    expect(wrapper.text()).not.toMatch(/raiz|root/i)
    expect(wrapper.html()).not.toMatch(/rootDisabled/)
    // The hint element itself is gone: with no root there is nothing to explain about it.
    expect(wrapper.find('#parentFolder-hint').exists()).toBe(false)
  })

  it('keeps the ARIA wiring valid once the hint is gone', async () => {
    const withoutError = mountSelect()
    await settle(withoutError)
    expect(withoutError.find('select').attributes('aria-describedby')).toBeUndefined()

    const withError = mountSelect({ error: 'validation.required' })
    await settle(withError)
    expect(withError.find('select').attributes('aria-describedby')).toBe('parentFolder-error')
  })

  it('emits update:modelValue on selection', async () => {
    const wrapper = mountSelect()
    await settle(wrapper)
    await wrapper.find('select').setValue('f1')
    expect(wrapper.emitted('update:modelValue')?.[0]).toEqual(['f1'])
  })

  it('shows required error state', async () => {
    const wrapper = mountSelect({ error: 'validation.required' })
    await settle(wrapper)
    expect(wrapper.find('[role="alert"]').exists()).toBe(true)
  })

  it('reflects store tree updates without remount (computed, no deep watch)', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const wrapper = mount(FolderTreeSelect, {
      props: { modelValue: null },
      global: { plugins: [pinia, buildI18n()] },
    })
    await settle(wrapper)
    const store = useFolderStore()
    store.tree = [{ id: 'nova', parentId: 'root-1', name: 'Nova', depth: 1 }]
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="treeselect-nova"]').exists()).toBe(true)
  })
})
