import { describe, expect, it, vi, beforeEach } from 'vitest'
import { useGrantCandidates } from '@/modules/acl/composables/useGrantCandidates'
import { GroupService } from '@/modules/groups/service/groupService'

function fakeService() {
  return {
    filter: vi.fn(),
    searchCandidates: vi.fn(),
  } as unknown as GroupService & { filter: ReturnType<typeof vi.fn>; searchCandidates: ReturnType<typeof vi.fn> }
}

describe('useGrantCandidates', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('whenSearchGroup_thenReturnMappedGroups', async () => {
    const service = fakeService()
    service.filter.mockResolvedValue({
      content: [{ id: 'gr1', name: 'Administradores' }],
      totalElements: 1,
      totalPages: 1,
      number: 0,
      size: 20,
    })
    const { candidates, search, isSearching, searchError } = useGrantCandidates({ service })
    await search('GROUP', '')
    expect(service.filter).toHaveBeenCalledWith({ q: undefined, status: 'ACTIVE', page: 0, size: 20 })
    expect(candidates.value).toEqual([{ id: 'gr1', label: 'Administradores' }])
    expect(isSearching.value).toBe(false)
    expect(searchError.value).toBeNull()
  })

  it('whenSearchUser_thenReturnMappedUsers', async () => {
    const service = fakeService()
    service.searchCandidates.mockResolvedValue([
      { id: 'u9', name: 'Maria Silva', email: 'maria@x.local' },
      { id: 'u10', name: null, email: 'sem-nome@x.local' },
    ])
    const { candidates, search } = useGrantCandidates({ service })
    await search('USER', 'mar')
    expect(service.searchCandidates).toHaveBeenCalledWith('mar')
    expect(candidates.value).toEqual([
      { id: 'u9', label: 'Maria Silva' },
      { id: 'u10', label: 'sem-nome@x.local' },
    ])
  })

  it('whenSearchEveryone_thenNoFetchAndCleared', async () => {
    const service = fakeService()
    const { candidates, search } = useGrantCandidates({ service })
    await search('EVERYONE', '')
    expect(service.filter).not.toHaveBeenCalled()
    expect(service.searchCandidates).not.toHaveBeenCalled()
    expect(candidates.value).toEqual([])
  })

  it('whenApiFails_thenExposeSearchError', async () => {
    const service = fakeService()
    service.filter.mockRejectedValue(new Error('request-failed'))
    const { candidates, search, searchError, isSearching } = useGrantCandidates({ service })
    await search('GROUP', '')
    expect(candidates.value).toEqual([])
    expect(searchError.value).toBe('acl.form.searchError')
    expect(isSearching.value).toBe(false)
  })

  it('whenSearchDebounced_thenFiresOnce', async () => {
    vi.useFakeTimers()
    try {
      const service = fakeService()
      service.filter.mockResolvedValue({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 })
      const { searchDebounced } = useGrantCandidates({ service, debounceMs: 300 })
      searchDebounced('GROUP', 'a')
      searchDebounced('GROUP', 'ad')
      searchDebounced('GROUP', 'adm')
      expect(service.filter).not.toHaveBeenCalled()
      await vi.advanceTimersByTimeAsync(300)
      expect(service.filter).toHaveBeenCalledTimes(1)
      expect(service.filter).toHaveBeenCalledWith({ q: 'adm', status: 'ACTIVE', page: 0, size: 20 })
    } finally {
      vi.useRealTimers()
    }
  })
})
