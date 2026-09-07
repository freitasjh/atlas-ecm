import { ref, computed } from 'vue'
import { defineStore } from 'pinia'
import { decodeCompanyId } from '@/modules/auth/service/authService'

export interface KnownCompany {
  id: string
  name?: string
  slug?: string
  lastUsed?: number
}

export interface CurrentCompany {
  id: string
  name?: string
  slug?: string
}

const HISTORY_KEY = 'atlas-known-companies'

function readHistory(): KnownCompany[] {
  try {
    const raw = localStorage.getItem(HISTORY_KEY)
    if (!raw) return []
    const parsed = JSON.parse(raw) as KnownCompany[]
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

export const useSessionStore = defineStore('session', () => {
  const knownCompanies = ref<KnownCompany[]>(readHistory())
  const currentCompany = ref<CurrentCompany | null>(null)
  const pendingRedirect = ref<string | null>(null)

  const hasContext = computed(() => currentCompany.value !== null)
  const currentCompanyName = computed(() => currentCompany.value?.name ?? currentCompany.value?.id ?? null)

  function displayNameFor(id: string | null | undefined): string {
    if (!id) return '—'
    return knownCompanies.value.find((c) => c.id === id)?.name ?? (currentCompany.value?.id === id ? (currentCompany.value.name ?? id) : id)
  }

  function persistHistory(): void {
    localStorage.setItem(HISTORY_KEY, JSON.stringify(knownCompanies.value))
  }

  function rememberCompany(entry: KnownCompany): void {
    const existing = knownCompanies.value.find((c) => c.id === entry.id)
    if (existing) {
      if (entry.name) existing.name = entry.name
      if (entry.slug) existing.slug = entry.slug
      existing.lastUsed = Date.now()
    } else {
      knownCompanies.value = [...knownCompanies.value, { ...entry, lastUsed: Date.now() }]
    }
    persistHistory()
  }

  function setCurrentFromToken(token: string): void {
    const companyId = decodeCompanyId(token)
    if (!companyId) {
      currentCompany.value = null
      return
    }
    const known = knownCompanies.value.find((c) => c.id === companyId)
    currentCompany.value = { id: companyId, name: known?.name, slug: known?.slug }
    rememberCompany({ id: companyId, name: known?.name, slug: known?.slug })
  }

  function setCompanies(companies: KnownCompany[]): void {
    for (const company of companies) rememberCompany(company)
  }

  async function ensureCompanyName(id: string): Promise<void> {
    const known = knownCompanies.value.find((c) => c.id === id)
    if (known?.name) {
      if (currentCompany.value?.id === id && !currentCompany.value.name) {
        currentCompany.value = { id, name: known.name, slug: known.slug }
      }
      return
    }
    try {
      const { CompanyService } = await import('@/modules/company/service/companyService')
      const company = await new CompanyService().findById(id)
      const tradeName = (company as { tradeName?: string })?.tradeName
      if (tradeName) {
        rememberCompany({ id, name: tradeName, slug: (company as { slug?: string }).slug })
        if (currentCompany.value?.id === id) {
          currentCompany.value = { id, name: tradeName, slug: (company as { slug?: string }).slug }
        }
      }
    } catch {
      return
    }
  }

  function setPendingRedirect(path: string | null): void {
    pendingRedirect.value = path
  }

  function clear(): void {
    knownCompanies.value = []
    currentCompany.value = null
    pendingRedirect.value = null
    localStorage.removeItem(HISTORY_KEY)
  }

  return {
    knownCompanies,
    currentCompany,
    currentCompanyName,
    pendingRedirect,
    hasContext,
    displayNameFor,
    ensureCompanyName,
    rememberCompany,
    setCurrentFromToken,
    setCompanies,
    setPendingRedirect,
    clear,
  }
})
