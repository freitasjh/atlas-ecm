import { ref } from 'vue'
import { GroupService } from '@/modules/groups/service/groupService'
import type { AclSubjectCandidate, AclSubjectType } from '@/modules/acl/model/acl'

export const GRANT_CANDIDATES_DEBOUNCE_MS = 300
export const GRANT_CANDIDATES_SIZE = 20
export const GRANT_CANDIDATES_SLICE = 8

export interface UseGrantCandidatesOptions {
  service?: GroupService
  debounceMs?: number
}

function userLabel(user: { name: string | null; email: string | null; id: string }): string {
  if (user.name && user.name.trim() !== '') return user.name
  if (user.email && user.email.trim() !== '') return user.email
  return user.id
}

export function useGrantCandidates(options: UseGrantCandidatesOptions = {}) {
  const service = options.service ?? new GroupService()
  const debounceMs = options.debounceMs ?? GRANT_CANDIDATES_DEBOUNCE_MS

  const candidates = ref<AclSubjectCandidate[]>([])
  const isSearching = ref(false)
  const searchError = ref<string | null>(null)

  let timer: ReturnType<typeof setTimeout> | null = null
  let requestSeq = 0

  function clear(): void {
    if (timer !== null) {
      clearTimeout(timer)
      timer = null
    }
    requestSeq += 1
    candidates.value = []
    searchError.value = null
    isSearching.value = false
  }

  async function search(type: AclSubjectType, rawQuery: string): Promise<void> {
    if (type === 'EVERYONE') {
      clear()
      return
    }
    const q = rawQuery.trim()
    const seq = (requestSeq += 1)
    isSearching.value = true
    searchError.value = null
    try {
      let list: AclSubjectCandidate[]
      if (type === 'GROUP') {
        const page = await service.filter({
          q: q === '' ? undefined : q,
          status: 'ACTIVE',
          page: 0,
          size: GRANT_CANDIDATES_SIZE,
        })
        if (seq !== requestSeq) return
        list = page.content.map((g) => ({ id: g.id, label: g.name }))
      } else {
        const users = await service.searchCandidates(q)
        if (seq !== requestSeq) return
        list = users.map((u) => ({ id: u.id, label: userLabel(u) }))
      }
      candidates.value = list.slice(0, GRANT_CANDIDATES_SLICE)
    } catch {
      if (seq !== requestSeq) return
      candidates.value = []
      searchError.value = 'acl.form.searchError'
    } finally {
      if (seq === requestSeq) isSearching.value = false
    }
  }

  function searchDebounced(type: AclSubjectType, rawQuery: string): void {
    if (timer !== null) clearTimeout(timer)
    timer = setTimeout(() => {
      void search(type, rawQuery)
    }, debounceMs)
  }

  return { candidates, isSearching, searchError, search, searchDebounced, clear }
}
