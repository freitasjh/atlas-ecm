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
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const store = useTypeStore()
    const ok = await store.removeType('t1')
    expect(ok).toBe(true)
  })
})
