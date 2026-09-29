import { ref, watch } from 'vue'
import { GroupService } from '@/modules/groups/service/groupService'
import type { CompanyUser } from '@/modules/users/model/user'

export const MEMBER_SEARCH_MIN_CHARS = 2
export const MEMBER_SEARCH_DEBOUNCE_MS = 300

export interface UseMemberSearchOptions {
  excludeIds: () => string[]
  service?: GroupService
  debounceMs?: number
}

export function useMemberSearch(options: UseMemberSearchOptions) {
  const service = options.service ?? new GroupService()
  const debounceMs = options.debounceMs ?? MEMBER_SEARCH_DEBOUNCE_MS

  const query = ref('')
  const candidates = ref<CompanyUser[]>([])
  const rawCount = ref(0)
  const isSearching = ref(false)
  const searchError = ref<string | null>(null)

  let timer: ReturnType<typeof setTimeout> | null = null
  let requestSeq = 0

  function clearResults(): void {
    candidates.value = []
    rawCount.value = 0
    searchError.value = null
  }

  function clear(): void {
    query.value = ''
    clearResults()
  }

  async function runSearch(rawQuery: string): Promise<void> {
    const q = rawQuery.trim()
    if (q.length < MEMBER_SEARCH_MIN_CHARS) {
      clearResults()
      return
    }
    const seq = (requestSeq += 1)
    isSearching.value = true
    searchError.value = null
    try {
      const result = await service.searchCandidates(q)
      if (seq !== requestSeq) return
      rawCount.value = result.length
      const excluded = new Set(options.excludeIds())
      candidates.value = result.filter((user) => !excluded.has(user.id))
    } catch {
      if (seq !== requestSeq) return
      candidates.value = []
      rawCount.value = 0
      searchError.value = 'request-failed'
    } finally {
      if (seq === requestSeq) isSearching.value = false
    }
  }

  watch(query, (value) => {
    if (timer !== null) clearTimeout(timer)
    const q = value.trim()
    if (q.length < MEMBER_SEARCH_MIN_CHARS) {
      clearResults()
      return
    }
    timer = setTimeout(() => {
      void runSearch(value)
    }, debounceMs)
  })

  return { query, candidates, rawCount, isSearching, searchError, runSearch, clear, clearResults }
}
