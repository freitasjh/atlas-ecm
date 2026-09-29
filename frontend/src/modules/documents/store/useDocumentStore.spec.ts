import { describe, expect, it, vi, beforeEach } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'
import { useDocumentStore } from '@/modules/documents/store/useDocumentStore'
import { http } from '@/lib/axios'

describe('useDocumentStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  it('fetches page with filters', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [{ id: 'd1', title: 'Doc', status: 'DRAFT', currentVersion: 1 }], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const store = useDocumentStore()
    await store.fetchPage({ q: 'doc', page: 0, size: 20 })
    expect(store.page.totalElements).toBe(1)
    expect(store.error).toBeNull()
  })

  it('loads versions for current document', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [{ version: 1, contentHash: 'abc', sizeBytes: 10, mimeType: 'application/pdf', createdBy: null, createdAt: null }], totalElements: 1 },
    } as never)
    const store = useDocumentStore()
    await store.fetchVersions('d1')
    expect(store.versions).toHaveLength(1)
  })

  it('restores version and bumps current', async () => {
    vi.spyOn(http, 'post').mockResolvedValue({ data: { version: 3, contentHash: 'abc', sizeBytes: 10, mimeType: 'application/pdf', createdBy: null, createdAt: null } } as never)
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    const store = useDocumentStore()
    const restored = await store.restoreVersion('d1', 1)
    expect(restored?.version).toBe(3)
  })
})
