import { ref } from 'vue'
import { defineStore } from 'pinia'
import { GroupApiError, GroupService } from '@/modules/groups/service/groupService'
import {
  emptyGroupPage,
  type Group,
  type GroupFilter,
  type GroupMember,
  type GroupPage,
  type GroupSaveInput,
  type GroupUpdateInput,
} from '@/modules/groups/model/group'

export const useGroupStore = defineStore('groups', () => {
  const page = ref<GroupPage>(emptyGroupPage())
  const current = ref<Group | null>(null)
  const members = ref<GroupMember[]>([])
  const membersTotal = ref(0)
  const isLoading = ref(false)
  const error = ref<string | null>(null)
  const lastFilter = ref<GroupFilter>({ page: 0, size: 20 })
  const service = new GroupService()

  async function fetchPage(filter: GroupFilter = lastFilter.value): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      lastFilter.value = { ...filter }
      page.value = await service.filter({ ...filter })
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'request-failed'
    } finally {
      isLoading.value = false
    }
  }

  async function loadById(id: string): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      current.value = await service.findById(id)
    } catch (err: unknown) {
      current.value = null
      error.value = err instanceof Error ? err.message : 'request-failed'
    } finally {
      isLoading.value = false
    }
  }

  function clearCurrent(): void {
    current.value = null
    error.value = null
  }

  async function createGroup(input: GroupSaveInput): Promise<Group | null> {
    isLoading.value = true
    error.value = null
    try {
      const created = await service.create(input)
      await fetchPage(lastFilter.value)
      return created
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'request-failed'
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function updateGroup(id: string, input: GroupUpdateInput): Promise<Group | null> {
    isLoading.value = true
    error.value = null
    try {
      const updated = await service.update(id, input)
      await fetchPage(lastFilter.value)
      return updated
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'request-failed'
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function blockGroup(id: string): Promise<Group | null> {
    isLoading.value = true
    error.value = null
    try {
      const blocked = await service.block(id)
      await fetchPage(lastFilter.value)
      return blocked
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'request-failed'
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function unblockGroup(id: string): Promise<Group | null> {
    isLoading.value = true
    error.value = null
    try {
      const unblocked = await service.unblock(id)
      await fetchPage(lastFilter.value)
      return unblocked
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'request-failed'
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function removeGroup(id: string, force = false): Promise<boolean> {
    isLoading.value = true
    error.value = null
    try {
      await service.remove(id, force)
      await fetchPage(lastFilter.value)
      return true
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'request-failed'
      return false
    } finally {
      isLoading.value = false
    }
  }

  async function fetchMembers(id: string): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      const result = await service.listMembers(id, { page: 0, size: 100 })
      members.value = result.content
      membersTotal.value = result.totalElements
    } catch (err: unknown) {
      members.value = []
      membersTotal.value = 0
      error.value = err instanceof Error ? err.message : 'request-failed'
    } finally {
      isLoading.value = false
    }
  }

  async function addGroupMember(id: string, companyUserId: string): Promise<GroupMember | null> {
    isLoading.value = true
    error.value = null
    try {
      const added = await service.addMember(id, companyUserId)
      await fetchMembers(id)
      await fetchPage(lastFilter.value)
      return added
    } catch (err: unknown) {
      if (err instanceof GroupApiError && err.code) error.value = err.code
      else error.value = err instanceof Error ? err.message : 'request-failed'
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function removeGroupMember(id: string, companyUserId: string): Promise<boolean> {
    isLoading.value = true
    error.value = null
    try {
      await service.removeMember(id, companyUserId)
      await fetchMembers(id)
      await fetchPage(lastFilter.value)
      return true
    } catch (err: unknown) {
      if (err instanceof GroupApiError && err.code) error.value = err.code
      else error.value = err instanceof Error ? err.message : 'request-failed'
      return false
    } finally {
      isLoading.value = false
    }
  }

  return {
    page,
    current,
    members,
    membersTotal,
    isLoading,
    error,
    lastFilter,
    fetchPage,
    loadById,
    clearCurrent,
    createGroup,
    updateGroup,
    blockGroup,
    unblockGroup,
    removeGroup,
    fetchMembers,
    addGroupMember,
    removeGroupMember,
  }
})
