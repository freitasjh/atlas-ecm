import { describe, expect, it, vi, beforeEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { http } from '@/lib/axios'
import { useGroupStore } from '@/modules/groups/store/useGroupStore'

const group = {
  id: 'g1',
  name: 'Financeiro',
  description: null,
  code: 'FINANCEIRO',
  status: 'ACTIVE',
  type: 'CUSTOM',
  memberCount: 2,
  createdBy: null,
  createdAt: null,
  updatedAt: null,
}

describe('useGroupStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('fetchPage fills page and tracks lastFilter', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [group], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const store = useGroupStore()
    await store.fetchPage({ q: 'fin', page: 0, size: 20 })
    expect(store.page.content).toHaveLength(1)
    expect(store.lastFilter.q).toBe('fin')
    expect(store.isLoading).toBe(false)
    expect(store.error).toBeNull()
  })

  it('fetchPage records error message on failure', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(new Error('boom'))
    const store = useGroupStore()
    await store.fetchPage({ page: 0, size: 20 })
    expect(store.error).toBe('request-failed')
    expect(store.page.content).toHaveLength(0)
  })

  it('createGroup refreshes the list and returns the group', async () => {
    vi.spyOn(http, 'post').mockResolvedValue({ data: group } as never)
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [group], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const store = useGroupStore()
    const created = await store.createGroup({ name: 'Financeiro', code: 'FINANCEIRO' })
    expect(created?.id).toBe('g1')
    expect(store.page.content).toHaveLength(1)
  })

  it('blockGroup and unblockGroup toggle status', async () => {
    const store = useGroupStore()
    const patch = vi.spyOn(http, 'patch')
      .mockResolvedValueOnce({ data: { ...group, status: 'BLOCKED' } } as never)
      .mockResolvedValueOnce({ data: { ...group, status: 'ACTIVE' } } as never)
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [group], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const blocked = await store.blockGroup('g1')
    expect(blocked?.status).toBe('BLOCKED')
    const unblocked = await store.unblockGroup('g1')
    expect(unblocked?.status).toBe('ACTIVE')
    expect(patch).toHaveBeenCalledTimes(2)
  })

  it('removeGroup with force returns true and reloads', async () => {
    vi.spyOn(http, 'delete').mockResolvedValue({ data: null } as never)
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 },
    } as never)
    const store = useGroupStore()
    const ok = await store.removeGroup('g1', true)
    expect(ok).toBe(true)
  })

  it('removeGroupMember maps 409 LAST_ADMIN code (not generic)', async () => {
    vi.spyOn(http, 'delete').mockRejectedValue({
      response: { status: 409, data: { message: 'Last admin', code: 'LAST_ADMIN' } },
    })
    const store = useGroupStore()
    const ok = await store.removeGroupMember('g1', 'cu1')
    expect(ok).toBe(false)
    expect(store.error).toBe('LAST_ADMIN')
  })

  it('member actions load members into state', async () => {
    const member = { companyUserId: 'cu1', userName: 'Ana', userEmail: 'ana@example.com', membershipStatus: 'ACTIVE', addedBy: null, addedAt: null }
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [member], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const store = useGroupStore()
    await store.fetchMembers('g1')
    expect(store.members).toHaveLength(1)
    expect(store.members[0]?.userName).toBe('Ana')
  })
})
