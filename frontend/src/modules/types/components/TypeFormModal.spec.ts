import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, DOMWrapper } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { createPinia, setActivePinia } from 'pinia'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import TypeFormModal from '@/modules/types/components/TypeFormModal.vue'
import { useTypeStore } from '@/modules/types/store/useDocumentTypeStore'
import { http } from '@/lib/axios'

function mountModal(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  setActivePinia(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(TypeFormModal, {
    props: { open: true, editing: null, ...props },
    attachTo: el,
    global: { plugins: [i18n] },
  })
}

function bodyText(): string {
  return document.body.textContent ?? ''
}

describe('TypeFormModal', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders create title and code field', () => {
    const wrapper = mountModal()
    expect(bodyText()).toContain('Novo tipo')
    expect(document.body.querySelector('input[name="code"]')).not.toBeNull()
    wrapper.unmount()
  })

  it('hides code field in edit mode and shows immutable hint', () => {
    const wrapper = mountModal({ editing: { id: 't1', code: 'CONTRATO', name: 'Contrato', description: null, status: 'ACTIVE', schema: { fields: [] }, documentCount: 0 } })
    expect(document.body.querySelector('input[name="code"]')).toBeNull()
    expect(bodyText()).toContain('CONTRATO')
    wrapper.unmount()
  })

  it('adds and removes schema fields in builder', async () => {
    const wrapper = mountModal()
    const add = document.body.querySelector('[data-testid="type-field-add"]')
    expect(add).not.toBeNull()
    await new DOMWrapper(add as Element).trigger('click')
    expect(document.body.querySelectorAll('[data-testid^="type-field-"]').length).toBeGreaterThan(0)
    wrapper.unmount()
  })

  it('emits close on cancel', async () => {
    const wrapper = mountModal()
    const cancel = document.body.querySelector('button[aria-label="Cancelar"]')
    expect(cancel).not.toBeNull()
    await new DOMWrapper(cancel as Element).trigger('click')
    expect(wrapper.emitted('close')).toBeTruthy()
    wrapper.unmount()
  })

  it('resets fields to empty when opening without a type (no throw)', () => {
    const wrapper = mountModal({ open: true, editing: null })
    expect((wrapper.vm as unknown as { fields: unknown[] }).fields).toEqual([])
    wrapper.unmount()
  })

  it('does not crash when editing type has no schema', () => {
    const wrapper = mountModal({ open: true, editing: { id: 't2', code: 'X', name: 'X', description: null, status: 'ACTIVE', schema: undefined, documentCount: 0 } })
    expect((wrapper.vm as unknown as { fields: unknown[] }).fields).toEqual([])
    wrapper.unmount()
  })

  it('omits schema from update payload', async () => {
    const editing = {
      id: 't1', code: 'QA_BROWSER_FINAL', name: 'QA Browser', description: null, status: 'ACTIVE' as const,
      schema: { fields: [
        { key: 'campo_1', label: 'Campo 1', type: 'TEXT' as const, required: false },
        { key: 'campo_2', label: 'Campo 2', type: 'NUMBER' as const, required: false },
      ] },
      documentCount: 0,
    }
    const wrapper = mountModal({ editing })
    const store = useTypeStore()
    const updateSpy = vi.spyOn(store, 'updateType').mockResolvedValue(editing as never)
    await new DOMWrapper(document.body.querySelector('form') as Element).trigger('submit')
    expect(updateSpy).toHaveBeenCalledTimes(1)
    expect(updateSpy.mock.calls[0][1]).toMatchObject({ name: 'QA Browser', status: 'ACTIVE' })
    expect(updateSpy.mock.calls[0][1]).not.toHaveProperty('schema')
    wrapper.unmount()
  })

  it('keeps schema fields in create payload', async () => {
    const wrapper = mountModal()
    const store = useTypeStore()
    const createSpy = vi.spyOn(store, 'createType').mockResolvedValue({ id: 't2' } as never)
    await new DOMWrapper(document.body.querySelector('input[name="code"]') as Element).setValue('QA_NEW_TYPE')
    await new DOMWrapper(document.body.querySelector('input[name="name"]') as Element).setValue('Novo tipo')
    await new DOMWrapper(document.body.querySelector('[data-testid="type-field-add"]') as Element).trigger('click')
    await new DOMWrapper(document.body.querySelector('input[name="field-key-0"]') as Element).setValue('chave_1')
    await new DOMWrapper(document.body.querySelector('input[name="field-label-0"]') as Element).setValue('Rotulo')
    await new DOMWrapper(document.body.querySelector('form') as Element).trigger('submit')
    expect(createSpy).toHaveBeenCalledTimes(1)
    const payload = createSpy.mock.calls[0][0]
    expect(payload.code).toBe('QA_NEW_TYPE')
    expect(payload.schema.fields).toHaveLength(1)
    expect(payload.schema.fields[0]).toMatchObject({ key: 'chave_1', label: 'Rotulo' })
    wrapper.unmount()
  })

  it('renders existing fields read-only in edit mode', () => {
    const wrapper = mountModal({ editing: {
      id: 't1', code: 'QA_BROWSER_FINAL', name: 'QA Browser', description: null, status: 'ACTIVE' as const,
      schema: { fields: [
        { key: 'campo_1', label: 'Campo 1', type: 'TEXT' as const, required: false },
        { key: 'campo_2', label: 'Campo 2', type: 'NUMBER' as const, required: false },
      ] },
      documentCount: 0,
    } })
    expect(document.body.querySelectorAll('[data-testid^="type-field-"]').length).toBe(2)
    expect(document.body.querySelector('[data-testid="type-field-add"]')).toBeNull()
    expect(document.body.querySelector('button[aria-label="Remover campo: campo_1"]')).not.toBeNull()
    const controls = document.body.querySelectorAll('[data-testid^="type-field-"] input, [data-testid^="type-field-"] select')
    expect(controls.length).toBeGreaterThan(0)
    controls.forEach((control) => expect((control as HTMLInputElement).disabled).toBe(true))
    wrapper.unmount()
  })

  it('shows the read-only hint in edit mode and keeps fields visible', () => {
    const wrapper = mountModal({ editing: {
      id: 't1', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE' as const,
      schema: { fields: [
        { key: 'campo_1', label: 'Campo 1', type: 'TEXT' as const, required: false },
        { key: 'campo_2', label: 'Campo 2', type: 'NUMBER' as const, required: false },
      ] },
      documentCount: 0,
    } })
    expect(bodyText()).toContain('Campos existentes não podem ser alterados. A remoção é aplicada ao salvar.')
    expect(document.body.querySelectorAll('[data-testid^="type-field-"]').length).toBe(2)
    wrapper.unmount()

    const create = mountModal()
    expect(bodyText()).not.toContain('Campos existentes não podem ser alterados. A remoção é aplicada ao salvar.')
    create.unmount()
  })

  it('stages a field removal in edit mode without calling the API before save', async () => {
    const editing = {
      id: 't1', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE' as const,
      schema: { fields: [
        { key: 'campo_1', label: 'Campo 1', type: 'TEXT' as const, required: false },
        { key: 'campo_2', label: 'Campo 2', type: 'NUMBER' as const, required: false },
      ] },
      documentCount: 0,
    }
    const wrapper = mountModal({ editing })
    const store = useTypeStore()
    const removeSpy = vi.spyOn(store, 'removeFieldFromType').mockResolvedValue(true)
    const removeButton = document.body.querySelector('button[aria-label="Remover campo: campo_1"]')!
    await new DOMWrapper(removeButton).trigger('click')

    expect(document.body.querySelectorAll('[data-testid^="type-field-"]')).toHaveLength(1)
    expect(document.body.querySelector('input[name="field-key-0"]')?.getAttribute('value')).toBeNull()
    expect(removeSpy).not.toHaveBeenCalled()
    wrapper.unmount()
  })

  it('persists staged field removals when saving an edited type', async () => {
    const editing = {
      id: 't1', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE' as const,
      schema: { fields: [
        { key: 'campo_1', label: 'Campo 1', type: 'TEXT' as const, required: false },
        { key: 'campo_2', label: 'Campo 2', type: 'NUMBER' as const, required: false },
      ] },
      documentCount: 0,
    }
    const wrapper = mountModal({ editing })
    const store = useTypeStore()
    vi.spyOn(store, 'updateType').mockResolvedValue(editing as never)
    const removeSpy = vi.spyOn(store, 'removeFieldFromType').mockResolvedValue(true)
    await new DOMWrapper(document.body.querySelector('button[aria-label="Remover campo: campo_1"]') as Element).trigger('click')
    await new DOMWrapper(document.body.querySelector('form') as Element).trigger('submit')
    await new Promise((resolve) => setTimeout(resolve, 0))

    expect(removeSpy).toHaveBeenCalledTimes(1)
    expect(removeSpy).toHaveBeenCalledWith('t1', 'campo_1')
    expect(wrapper.emitted('saved')).toBeTruthy()
    wrapper.unmount()
  })

  it('hides the remove button for inherited fields in edit mode', () => {
    const wrapper = mountModal({ editing: {
      id: 't1', code: 'FILHO', name: 'Filho', description: null, status: 'ACTIVE' as const,
      schema: { fields: [
        { key: 'PROPRIO', label: 'Próprio', type: 'TEXT' as const, required: false, inherited: false },
        { key: 'HERDADO', label: 'Herdado', type: 'DATE' as const, required: false, inherited: true },
      ] },
      documentCount: 0,
    } })
    expect(document.body.querySelector('button[aria-label="Remover campo: PROPRIO"]')).not.toBeNull()
    expect(document.body.querySelector('button[aria-label="Remover campo: HERDADO"]')).toBeNull()
    wrapper.unmount()
  })

  it('restores fields and mapped error code when field DELETE fails mid-save', async () => {
    const editing = {
      id: 't1', code: 'QA_BROWSER_FINAL', name: 'QA Browser Final', description: null, status: 'ACTIVE' as const,
      schema: { fields: [
        { key: 'campo_1', label: 'Campo 1', type: 'TEXT' as const, required: false },
        { key: 'campo_2', label: 'Campo 2', type: 'NUMBER' as const, required: false },
      ] },
      documentCount: 0,
    }
    const wrapper = mountModal({ editing })
    const store = useTypeStore()
    vi.spyOn(store, 'updateType').mockResolvedValue(editing as never)
    const loadSpy = vi.spyOn(store, 'loadById').mockResolvedValue(editing as never)
    vi.spyOn(store, 'removeFieldFromType').mockImplementation(async () => {
      store.error = 'FIELD_KEY_RETIRED'
      return false
    })
    await new DOMWrapper(document.body.querySelector('button[aria-label="Remover campo: campo_1"]') as Element).trigger('click')
    await new DOMWrapper(document.body.querySelector('form') as Element).trigger('submit')
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()

    const vm = wrapper.vm as unknown as { removedKeys: string[] }
    expect(loadSpy).toHaveBeenCalledWith('t1')
    expect(vm.removedKeys).toEqual([])
    expect(document.body.querySelector('[data-testid="type-field-0"]')).not.toBeNull()
    expect(document.body.querySelector('[data-testid="type-field-1"]')).not.toBeNull()
    expect(bodyText()).toContain('Esta chave de campo foi retirada e não pode ser reutilizada.')
    expect(wrapper.emitted('saved')).toBeFalsy()
    wrapper.unmount()
  })

  it('keeps field removal local in create mode', async () => {
    const wrapper = mountModal()
    const store = useTypeStore()
    const removeSpy = vi.spyOn(store, 'removeFieldFromType').mockResolvedValue(true)
    await new DOMWrapper(document.body.querySelector('[data-testid="type-field-add"]') as Element).trigger('click')
    await new DOMWrapper(document.body.querySelector('button[aria-label^="Remover campo"]') as Element).trigger('click')
    expect(document.body.querySelector('[data-testid="type-field-0"]')).toBeNull()
    expect(removeSpy).not.toHaveBeenCalled()
    wrapper.unmount()
  })
})
