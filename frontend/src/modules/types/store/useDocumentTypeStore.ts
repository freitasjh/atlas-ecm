import { ref } from 'vue'
import { defineStore } from 'pinia'
import { TypeApiError, TypeService } from '@/modules/types/service/documentTypeService'
import {
  emptyTypePage,
  type DocumentType,
  type TypeFilter,
  type TypePage,
  type TypeSaveInput,
  type TypeUpdateInput,
} from '@/modules/types/model/documentType'

export const useTypeStore = defineStore('documentTypes', () => {
  const page = ref<TypePage>(emptyTypePage())
  const current = ref<DocumentType | null>(null)
  const isLoading = ref(false)
  const error = ref<string | null>(null)
  const lastFilter = ref<TypeFilter>({ page: 0, size: 20 })
  const service = new TypeService()

  async function fetchPage(filter: TypeFilter = lastFilter.value): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      lastFilter.value = { ...filter }
      page.value = await service.filter({ ...filter })
    } catch (err: unknown) {
      error.value = err instanceof TypeApiError && err.code ? err.code : err instanceof Error ? err.message : 'request-failed'
    } finally {
      isLoading.value = false
    }
  }

  async function loadById(id: string): Promise<DocumentType | null> {
    error.value = null
    try {
      const found = await service.findById(id)
      if (!found || found.id !== id) {
        current.value = null
        return null
      }
      current.value = found
      return found
    } catch (err: unknown) {
      current.value = null
      error.value = err instanceof TypeApiError && err.code ? err.code : err instanceof Error ? err.message : 'request-failed'
      return null
    }
  }

  async function createType(input: TypeSaveInput): Promise<DocumentType | null> {
    isLoading.value = true
    error.value = null
    try {
      const created = await service.create(input)
      await fetchPage(lastFilter.value)
      return created
    } catch (err: unknown) {
      error.value = err instanceof TypeApiError && err.code ? err.code : err instanceof Error ? err.message : 'request-failed'
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function updateType(id: string, input: TypeUpdateInput): Promise<DocumentType | null> {
    isLoading.value = true
    error.value = null
    try {
      const updated = await service.update(id, input)
      await fetchPage(lastFilter.value)
      return updated
    } catch (err: unknown) {
      error.value = err instanceof TypeApiError && err.code ? err.code : err instanceof Error ? err.message : 'request-failed'
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function removeType(id: string): Promise<boolean> {
    isLoading.value = true
    error.value = null
    try {
      await service.remove(id)
      await fetchPage(lastFilter.value)
      return true
    } catch (err: unknown) {
      error.value = err instanceof TypeApiError && err.code ? err.code : err instanceof Error ? err.message : 'request-failed'
      return false
    } finally {
      isLoading.value = false
    }
  }

  async function removeFieldFromType(id: string, key: string): Promise<boolean> {
    isLoading.value = true
    error.value = null
    try {
      await service.removeField(id, key)
      await fetchPage(lastFilter.value)
      return true
    } catch (err: unknown) {
      error.value = err instanceof TypeApiError && err.code ? err.code : err instanceof Error ? err.message : 'request-failed'
      return false
    } finally {
      isLoading.value = false
    }
  }

  return { page, current, isLoading, error, lastFilter, fetchPage, loadById, createType, updateType, removeType, removeFieldFromType }
})
