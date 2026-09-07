import { http } from '@/lib/axios'
import type { AddressDTO, CompanyType } from '@/modules/auth/model/dtos'

export interface RegistrationCompanyPayload {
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
}

export interface RegistrationAdminPayload {
  name: string
  email: string
  password: string
}

export interface RegistrationPayload {
  company: RegistrationCompanyPayload
  admin: RegistrationAdminPayload
}

export interface RegistrationResponse {
  company: { id: string; slug: string; status: string }
  userId: string
  companyUserId: string
  accessToken: string
  tokenType: string
  expiresIn: number
  companyId: string
  roles: string[]
}

export class RegistrationApiError extends Error {
  readonly status: number
  readonly rawMessage: string
  readonly retryAfterSeconds?: number

  constructor(status: number, message: string, retryAfterSeconds?: number) {
    super(message)
    this.name = 'RegistrationApiError'
    this.status = status
    this.rawMessage = message
    this.retryAfterSeconds = retryAfterSeconds
  }
}

interface ErrorResponse {
  status?: number
  data?: { message?: string; retryAfterSeconds?: number }
  headers?: Record<string, unknown>
}

function retryAfter(headers: Record<string, unknown> | undefined, body: number | undefined): number | undefined {
  const raw = headers?.['retry-after'] ?? headers?.['Retry-After']
  const parsed = typeof raw === 'string' ? Number.parseInt(raw, 10) : Number.NaN
  if (Number.isFinite(parsed) && parsed > 0) return parsed
  return body
}

export class RegistrationService {
  private readonly endpoint = '/internal/registrations'

  async register(payload: RegistrationPayload): Promise<RegistrationResponse> {
    try {
      const { data } = await http.post<RegistrationResponse>(this.endpoint, payload)
      return data
    } catch (error: unknown) {
      const response = (error as { response?: ErrorResponse }).response
      const status = response?.status ?? 0
      const message = response?.data?.message ?? 'request-failed'
      if (status === 429) {
        throw new RegistrationApiError(status, message, retryAfter(response?.headers, response?.data?.retryAfterSeconds))
      }
      throw new RegistrationApiError(status, message)
    }
  }
}
