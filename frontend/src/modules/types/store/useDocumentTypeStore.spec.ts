import { describe, expect, it, vi, beforeEach } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { useTypeStore } from '@/modules/types/store/useDocumentTypeStore'
import { http } from '@/lib/axios'

describe('useTypeStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  it('fetches page and stores content', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [{ id: 't1', code: 'A', name: 'A', status: 'ACTIVE', schema: { fields: [] }, documentCount: 0 }], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const store = useTypeStore()
    await store.fetchPage({ page: 0, size: 20 })
    expect(store.page.totalElements).toBe(1)
    expect(store.error).toBeNull()
  })

  it('captures error code on failed create', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 409, data: { message: 'x', code: 'TYPE_CODE_EXISTS' } } })
    const store = useTypeStore()
    const created = await store.createType({ code: 'DUP', name: 'Dup', schema: { fields: [] } })
    expect(created).toBeNull()
    expect(store.error).toBe('TYPE_CODE_EXISTS')
  })

  it('removes type and refetches', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const store = useTypeStore()
    const ok = await store.removeType('t1')
    expect(ok).toBe(true)
    expect(del).toHaveBeenCalledWith('/internal/types/t1')
  })

  it('removes a metadata field and refetches', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const store = useTypeStore()
    const ok = await store.removeFieldFromType('t1', 'CAMPO_UM')
    expect(ok).toBe(true)
    expect(del).toHaveBeenCalledWith('/internal/types/t1/fields/CAMPO_UM')
  })

  it('treats an already removed field as a successful removal', async () => {
    vi.spyOn(http, 'delete').mockRejectedValue({ response: { status: 404, data: { message: 'missing', code: 'FIELD_NOT_FOUND' } } })
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const store = useTypeStore()
    const ok = await store.removeFieldFromType('t1', 'CAMPO_UM')
    expect(ok).toBe(true)
    expect(store.error).toBeNull()
  })

  it('captures error code on failed field removal', async () => {
    vi.spyOn(http, 'delete').mockRejectedValue({ response: { status: 409, data: { message: 'retired', code: 'FIELD_KEY_RETIRED' } } })
    const store = useTypeStore()
    const ok = await store.removeFieldFromType('t1', 'CAMPO_UM')
    expect(ok).toBe(false)
    expect(store.error).toBe('FIELD_KEY_RETIRED')
  })

  it('loadById returns the normalized detail without touching isLoading', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { id: 't1', code: 'A', name: 'A', status: 'ACTIVE', fields: [{ key: 'k', label: 'K', fieldType: 'TEXT', required: false }], documentCount: 0 },
    } as never)
    const store = useTypeStore()
    store.isLoading = true
    const detail = await store.loadById('t1')
    expect(detail?.id).toBe('t1')
    expect(detail?.schema.fields).toHaveLength(1)
    expect(store.current?.id).toBe('t1')
    expect(store.isLoading).toBe(true)
  })

  it('loadById captures the TypeApiError code on failure', async () => {
    vi.spyOn(http, 'get').mockRejectedValue({ response: { status: 500, data: { message: 'detail failed', code: 'DETAIL_LOAD_FAILED' } } })
    const store = useTypeStore()
    const detail = await store.loadById('t1')
    expect(detail).toBeNull()
    expect(store.error).toBe('DETAIL_LOAD_FAILED')
  })

  it('loadById rejects a detail whose id differs from the requested one', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { id: 'other-id', code: 'A', name: 'A', status: 'ACTIVE', fields: [] },
    } as never)
    const store = useTypeStore()
    const detail = await store.loadById('t1')
    expect(detail).toBeNull()
    expect(store.current).toBeNull()
  })
})
