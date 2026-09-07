export type CompanyStatus = 'ACTIVE' | 'INACTIVE' | 'SUSPENDED' | 'PENDING_APPROVAL'
export type CompanyType = 'LEGAL_ENTITY' | 'INDIVIDUAL'

export interface CompanyAddress {
  street?: string | null
  number?: string | null
  complement?: string | null
  neighborhood?: string | null
  city?: string | null
  state?: string | null
  zipCode?: string | null
  country?: string | null
}

export interface Company {
  id: string
  legalName: string
  tradeName: string
  document: string
  slug: string
  status: CompanyStatus
  type: CompanyType
  mainEmail?: string | null
  phone?: string | null
  cellPhone?: string | null
  website?: string | null
  address?: CompanyAddress | null
  createdAt?: string | null
}

export interface CompanyPage {
  content: Company[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export interface CompanyFilterParams {
  name?: string
  document?: string
  slug?: string
  status?: CompanyStatus | ''
  type?: CompanyType | ''
  city?: string
  state?: string
  page?: number
  size?: number
  sort?: string
}

export function emptyPage(): CompanyPage {
  return { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 }
}
