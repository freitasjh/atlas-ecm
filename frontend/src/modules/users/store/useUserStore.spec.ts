import { describe, expect, it, vi, beforeEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { http } from '@/lib/axios'
import { useUserStore } from '@/modules/users/store/useUserStore'

const member = {
  id: 'm1',
  companyId: 'c1',
  userId: 'u1',
  status: 'ACTIVE',
  mustChangePassword: false,
  name: 'Ana',
  email: 'ana@example.com',
  inviteExpiresAt: null,
  createdAt: null,
}

const pagePayload = { content: [member], totalElements: 1, totalPages: 1, number: 0, size: 20 }

describe('useUserStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  it('fetchPage fills page and clears loading/error', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: pagePayload } as never)
    const store = useUserStore()
    const pending = store.fetchPage({ search: 'ana' })
    expect(store.isLoading).toBe(true)
    await pending
    expect(store.isLoading).toBe(false)
    expect(store.error).toBeNull()
    expect(store.page.content).toHaveLength(1)
    expect(store.lastFilter.search).toBe('ana')
  })

  it('fetchPage records error message on failure', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(new Error('request-failed'))
    const store = useUserStore()
    await store.fetchPage({})
    expect(store.isLoading).toBe(false)
    expect(store.error).toBe('request-failed')
    expect(store.page.content).toHaveLength(0)
  })

  it('createMember refreshes current page on success', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: pagePayload } as never)
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: member } as never)
    const store = useUserStore()
    await store.fetchPage({})
    const created = await store.createMember({ name: 'Ana', email: 'ana@example.com', roleIds: ['COMPANY_MEMBER'] })
    expect(post).toHaveBeenCalledTimes(1)
    expect(created?.id).toBe('m1')
    expect(store.error).toBeNull()
  })

  it('blockMember and removeMember hit endpoints and refresh', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: pagePayload } as never)
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { ...member, status: 'BLOCKED' } } as never)
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ data: null } as never)
    const store = useUserStore()
    await store.fetchPage({})
    const blocked = await store.blockMember('m1')
    expect(post).toHaveBeenCalledWith('/internal/company-users/m1/block', { reason: undefined })
    expect(blocked?.status).toBe('BLOCKED')
    await store.removeMember('m1')
    expect(del).toHaveBeenCalledWith('/internal/company-users/m1')
  })
})
