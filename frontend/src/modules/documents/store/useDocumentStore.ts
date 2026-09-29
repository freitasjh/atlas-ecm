import { ref } from 'vue'
import { defineStore } from 'pinia'
import { DocumentApiError, useDocumentService } from '@/modules/documents/service/documentService'
import {
  emptyDocumentPage,
  emptyVersionPage,
  type Document,
  type DocumentCreateInput,
  type DocumentFilter,
  type DocumentPage,
  type DocumentUpdateInput,
  type DocumentVersion,
  type VersionPage,
} from '@/modules/documents/model/document'

export const useDocumentStore = defineStore('documents', () => {
  const page = ref<DocumentPage>(emptyDocumentPage())
  const versionsPage = ref<VersionPage>(emptyVersionPage())
  const versions = ref<DocumentVersion[]>([])
  const current = ref<Document | null>(null)
  const isLoading = ref(false)
  const error = ref<string | null>(null)
  const lastFilter = ref<DocumentFilter>({ page: 0, size: 20 })
  const service = useDocumentService()

  function toCode(err: unknown): string {
    if (err instanceof DocumentApiError && err.code) return err.code
    return err instanceof Error ? err.message : 'request-failed'
  }

  async function fetchPage(filter: DocumentFilter = lastFilter.value): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      lastFilter.value = { ...filter }
      page.value = await service.filter({ ...filter })
    } catch (err: unknown) {
      error.value = toCode(err)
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
      error.value = toCode(err)
    } finally {
      isLoading.value = false
    }
  }

  function clearCurrent(): void {
    current.value = null
    versions.value = []
    versionsPage.value = emptyVersionPage()
    error.value = null
  }

  async function createDocument(input: DocumentCreateInput, onProgress?: (percent: number) => void): Promise<Document | null> {
    isLoading.value = true
    error.value = null
    try {
      const created = await service.create(input, onProgress)
      await fetchPage(lastFilter.value)
      return created
    } catch (err: unknown) {
      error.value = toCode(err)
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function updateDocument(id: string, input: DocumentUpdateInput): Promise<Document | null> {
    isLoading.value = true
    error.value = null
    try {
      const updated = await service.update(id, input)
      current.value = updated
      await fetchPage(lastFilter.value)
      return updated
    } catch (err: unknown) {
      error.value = toCode(err)
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function removeDocument(id: string, force = false): Promise<boolean> {
    isLoading.value = true
    error.value = null
    try {
      await service.remove(id, force)
      await fetchPage(lastFilter.value)
      return true
    } catch (err: unknown) {
      error.value = toCode(err)
      return false
    } finally {
      isLoading.value = false
    }
  }

  async function changeStatus(id: string, to: 'PUBLISHED' | 'ARCHIVED'): Promise<Document | null> {
    isLoading.value = true
    error.value = null
    try {
      const updated = await service.patchStatus(id, to)
      current.value = updated
      await fetchPage(lastFilter.value)
      return updated
    } catch (err: unknown) {
      error.value = toCode(err)
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function fetchVersions(id: string): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      versionsPage.value = await service.listVersions(id, 0, 100)
      versions.value = versionsPage.value.content
    } catch (err: unknown) {
      versions.value = []
      versionsPage.value = emptyVersionPage()
      error.value = toCode(err)
    } finally {
      isLoading.value = false
    }
  }

  async function restoreVersion(id: string, version: number): Promise<DocumentVersion | null> {
    isLoading.value = true
    error.value = null
    try {
      const restored = await service.restore(id, version)
      await fetchVersions(id)
      await loadById(id)
      return restored
    } catch (err: unknown) {
      error.value = toCode(err)
      return null
    } finally {
      isLoading.value = false
    }
  }

  return {
    page,
    versionsPage,
    versions,
    current,
    isLoading,
    error,
    lastFilter,
    fetchPage,
    loadById,
    clearCurrent,
    createDocument,
    updateDocument,
    removeDocument,
    changeStatus,
    fetchVersions,
    restoreVersion,
  }
})
