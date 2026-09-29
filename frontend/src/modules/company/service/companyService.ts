import { http } from '@/lib/axios'
import type { Company, CompanyFilterParams, CompanyPage, CompanyStatus } from '@/modules/company/model/company'
import type { CompanySaveDTO } from '@/modules/auth/model/dtos'

export class CompanyApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.name = 'CompanyApiError'
    this.status = status
  }
}

function cleanParams(params: CompanyFilterParams): Record<string, string | number> {
  const out: Record<string, string | number> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') out[key] = value as string | number
  }
  return out
}

export class CompanyService {
  private readonly endpoint = '/internal/companies'

  async filter(params: CompanyFilterParams): Promise<CompanyPage> {
    try {
      const { data } = await http.get<CompanyPage>(`${this.endpoint}/filter`, { params: cleanParams(params) })
      return data
    } catch (error: unknown) {
      const response = (error as { response?: { status?: number; data?: { message?: string } } }).response
      throw new CompanyApiError(response?.status ?? 0, response?.data?.message ?? 'request-failed')
    }
  }

  async findById(id: string): Promise<Company> {
    try {
      const { data } = await http.get<Company>(`${this.endpoint}/${id}`)
      return data
    } catch (error: unknown) {
      const response = (error as { response?: { status?: number; data?: { message?: string } } }).response
      throw new CompanyApiError(response?.status ?? 0, response?.data?.message ?? 'request-failed')
    }
  }

  async create(payload: CompanySaveDTO): Promise<Company> {
    try {
      const { data } = await http.post<Company>(this.endpoint, payload)
      return data
    } catch (error: unknown) {
      const response = (error as { response?: { status?: number; data?: { message?: string } } }).response
      throw new CompanyApiError(response?.status ?? 0, response?.data?.message ?? 'request-failed')
    }
  }

  async update(id: string, payload: CompanySaveDTO): Promise<Company> {
    try {
      const { data } = await http.put<Company>(`${this.endpoint}/${id}`, payload)
      return data
    } catch (error: unknown) {
      const response = (error as { response?: { status?: number; data?: { message?: string } } }).response
      throw new CompanyApiError(response?.status ?? 0, response?.data?.message ?? 'request-failed')
    }
  }

  async patchStatus(id: string, status: CompanyStatus): Promise<Company> {
    try {
      const { data } = await http.patch<Company>(`${this.endpoint}/${id}/status`, { status })
      return data
    } catch (error: unknown) {
      const response = (error as { response?: { status?: number; data?: { message?: string } } }).response
      throw new CompanyApiError(response?.status ?? 0, response?.data?.message ?? 'request-failed')
    }
  }
}
