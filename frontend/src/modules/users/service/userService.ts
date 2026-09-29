import { http } from '@/lib/axios'
import { decodeCompanyId } from '@/modules/auth/service/authService'
import type { LoginResponseDTO } from '@/modules/auth/model/dtos'
import {
  normalizeUserPage,
  type ChangePasswordInput,
  type CompanyUser,
  type CompanyUserFilter,
  type CompanyUserPage,
  type CompanyUserSaveInput,
  type CompanyUserUpdateInput,
  type MeResponse,
} from '@/modules/users/model/user'

export class UserApiError extends Error {
  readonly status: number
  readonly code?: string

  constructor(status: number, message: string, code?: string) {
    super(message)
    this.name = 'UserApiError'
    this.status = status
    this.code = code
  }
}

interface ErrorResponse {
  status?: number
  data?: { message?: string; code?: string }
}

function toError(error: unknown): UserApiError {
  const response = (error as { response?: ErrorResponse }).response
  return new UserApiError(response?.status ?? 0, response?.data?.message ?? 'request-failed', response?.data?.code)
}

function cleanParams(params: CompanyUserFilter): Record<string, string | number> {
  const out: Record<string, string | number> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') out[key] = value as string | number
  }
  return out
}

function currentCompanyIdFromToken(): string | null {
  try {
    const token = localStorage.getItem('accessToken')
    if (!token) return null
    return decodeCompanyId(token)
  } catch {
    return null
  }
}

export class UserService {
  private readonly endpoint = '/internal/company-users'

  async filter(params: CompanyUserFilter): Promise<CompanyUserPage> {
    try {
      const companyId = params.companyId ?? currentCompanyIdFromToken()
      const effective: CompanyUserFilter =
        companyId !== null && companyId !== undefined ? { ...params, companyId } : { ...params }
      const { data } = await http.get<CompanyUserPage>(`${this.endpoint}/filter`, { params: cleanParams(effective) })
      return normalizeUserPage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async findById(id: string): Promise<CompanyUser> {
    try {
      const { data } = await http.get<CompanyUser>(`${this.endpoint}/${id}`)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async create(input: CompanyUserSaveInput): Promise<CompanyUser> {
    try {
      const { data } = await http.post<CompanyUser>(this.endpoint, input)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async update(id: string, input: CompanyUserUpdateInput): Promise<CompanyUser> {
    try {
      const { data } = await http.put<CompanyUser>(`${this.endpoint}/${id}`, input)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async block(id: string, reason?: string): Promise<CompanyUser> {
    try {
      const { data } = await http.post<CompanyUser>(`${this.endpoint}/${id}/block`, { reason })
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async unblock(id: string): Promise<CompanyUser> {
    try {
      const { data } = await http.post<CompanyUser>(`${this.endpoint}/${id}/unblock`, {})
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async remove(id: string): Promise<void> {
    try {
      await http.delete(`${this.endpoint}/${id}`)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async me(): Promise<MeResponse> {
    try {
      const { data } = await http.get<MeResponse>('/internal/users/me')
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async changePassword(input: ChangePasswordInput): Promise<LoginResponseDTO> {
    try {
      const { data } = await http.post<LoginResponseDTO>('/internal/auth/change-password', {
        oldPassword: input.oldPassword,
        newPassword: input.newPassword,
        confirmPassword: input.newPassword,
      })
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }
}
