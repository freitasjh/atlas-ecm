import { describe, expect, it, vi, beforeEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { http } from '@/lib/axios'
import { useCompanyStore } from '@/modules/company/store/useCompanyStore'

const company = {
  id: 'c1',
  legalName: 'Acme Ltda',
  tradeName: 'Acme',
  document: '123',
  slug: 'acme',
  status: 'ACTIVE',
  type: 'LEGAL_ENTITY',
}

describe('useCompanyStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  it('fetchPage stores page and remembers filter', async () => {
    vi.spyOn(http, 'get').mockResolvedValueOnce({
      data: { content: [company], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const store = useCompanyStore()
    await store.fetchPage({ name: 'Acme', page: 0, size: 20 })
    expect(store.page.totalElements).toBe(1)
    expect(store.lastFilter.name).toBe('Acme')
    expect(store.isLoading).toBe(false)
    expect(store.error).toBeNull()
  })

  it('fetchPage captures error message', async () => {
    vi.spyOn(http, 'get').mockRejectedValueOnce({ response: { status: 403, data: { message: 'forbidden' } } })
    const store = useCompanyStore()
    await store.fetchPage({})
    expect(store.error).not.toBeNull()
    expect(store.page.content).toHaveLength(0)
  })

  it('loadById stores current company', async () => {
    vi.spyOn(http, 'get').mockResolvedValueOnce({ data: company } as never)
    const store = useCompanyStore()
    await store.loadById('c1')
    expect(store.current?.id).toBe('c1')
    store.clearCurrent()
    expect(store.current).toBeNull()
  })
})
