import { ref } from 'vue'
import { defineStore } from 'pinia'
import { CompanyService } from '@/modules/company/service/companyService'
import { emptyPage, type Company, type CompanyFilterParams, type CompanyPage, type CompanyStatus } from '@/modules/company/model/company'

export const useCompanyStore = defineStore('company', () => {
  const page = ref<CompanyPage>(emptyPage())
  const current = ref<Company | null>(null)
  const isLoading = ref(false)
  const error = ref<string | null>(null)
  const lastFilter = ref<CompanyFilterParams>({ page: 0, size: 20 })
  const service = new CompanyService()

  async function fetchPage(filter: CompanyFilterParams = lastFilter.value): Promise<void> {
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

  async function patchCompanyStatus(id: string, status: CompanyStatus): Promise<Company | null> {
    isLoading.value = true
    error.value = null
    try {
      const updated = await service.patchStatus(id, status)
      await fetchPage(lastFilter.value)
      return updated
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'request-failed'
      return null
    } finally {
      isLoading.value = false
    }
  }

  return { page, current, isLoading, error, lastFilter, fetchPage, loadById, clearCurrent, patchCompanyStatus }
})
