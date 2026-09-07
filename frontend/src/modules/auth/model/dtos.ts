export type CompanyType = 'LEGAL_ENTITY' | 'INDIVIDUAL'

export interface AddressDTO {
  street: string
  city: string
  state: string
  zipCode: string
  number?: string
  complement?: string
  neighborhood?: string
  country?: string
}

export interface CompanySaveDTO {
  legalName: string
  tradeName: string
  document: string
  slug?: string
  type?: CompanyType
  mainEmail?: string
  phone?: string
  cellPhone?: string
  address?: AddressDTO
  website?: string
  description?: string
  industry?: string
  timezone?: string
  locale?: string
}

export interface LoginDTO {
  email: string
  password: string
  companyId?: string | null
}

export interface LoginResponseDTO {
  accessToken: string
  tokenType: string
  expiresIn: number
  userId: string
  companyId: string | null
  roles: string[]
}
