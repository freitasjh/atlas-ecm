import { ref } from 'vue'
import { defineStore } from 'pinia'
import { UserService } from '@/modules/users/service/userService'
import {
  emptyUserPage,
  type CompanyUser,
  type CompanyUserFilter,
  type CompanyUserPage,
  type CompanyUserSaveInput,
  type CompanyUserUpdateInput,
} from '@/modules/users/model/user'

export const useUserStore = defineStore('users', () => {
  const page = ref<CompanyUserPage>(emptyUserPage())
  const current = ref<CompanyUser | null>(null)
  const isLoading = ref(false)
  const error = ref<string | null>(null)
  const lastFilter = ref<CompanyUserFilter>({ page: 0, size: 20 })
  const service = new UserService()

  async function fetchPage(filter: CompanyUserFilter = lastFilter.value): Promise<void> {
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

  async function createMember(input: CompanyUserSaveInput): Promise<CompanyUser | null> {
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

  async function updateMember(id: string, input: CompanyUserUpdateInput): Promise<CompanyUser | null> {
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

  async function blockMember(id: string, reason?: string): Promise<CompanyUser | null> {
    isLoading.value = true
    error.value = null
    try {
      const blocked = await service.block(id, reason)
      await fetchPage(lastFilter.value)
      return blocked
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'request-failed'
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function unblockMember(id: string): Promise<CompanyUser | null> {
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

  async function removeMember(id: string): Promise<boolean> {
    isLoading.value = true
    error.value = null
    try {
      await service.remove(id)
      await fetchPage(lastFilter.value)
      return true
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'request-failed'
      return false
    } finally {
      isLoading.value = false
    }
  }

  return {
    page,
    current,
    isLoading,
    error,
    lastFilter,
    fetchPage,
    loadById,
    clearCurrent,
    createMember,
    updateMember,
    blockMember,
    unblockMember,
    removeMember,
  }
})
