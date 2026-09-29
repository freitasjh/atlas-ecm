import { http, AUTH_LOCK_RETRY_SECONDS, AUTH_RATE_RETRY_SECONDS } from '@/lib/axios'
import type { LoginDTO, LoginResponseDTO } from '@/modules/auth/model/dtos'

export class AuthApiError extends Error {
  readonly status: number
  readonly retryAfterSeconds?: number

  constructor(status: number, message: string, retryAfterSeconds?: number) {
    super(message)
    this.name = 'AuthApiError'
    this.status = status
    this.retryAfterSeconds = retryAfterSeconds
  }
}

export interface CompanyOption {
  id: string
  tradeName?: string | null
  slug?: string | null
  status?: string | null
}

export class TenantRequiredError extends AuthApiError {
  readonly companies: CompanyOption[]

  constructor(message = 'Multiple tenants available, companyId required', companies: CompanyOption[] = []) {
    super(300, message)
    this.name = 'TenantRequiredError'
    this.companies = companies
  }
}

function parseCompanies(data: unknown): CompanyOption[] {
  const raw = (data as { companies?: unknown } | null | undefined)?.companies
  if (!Array.isArray(raw)) return []
  const options: CompanyOption[] = []
  for (const item of raw) {
    if (typeof item !== 'object' || item === null) continue
    const record = item as Record<string, unknown>
    if (typeof record.id !== 'string' || record.id.trim().length === 0) continue
    const option: CompanyOption = { id: record.id }
    if (typeof record.tradeName === 'string') option.tradeName = record.tradeName
    if (typeof record.slug === 'string') option.slug = record.slug
    if (typeof record.status === 'string') option.status = record.status
    options.push(option)
  }
  return options
}

interface JwtPayload {
  sub?: string
  company_id?: string | null
  roles?: string[]
  exp?: number
}

function base64UrlDecode(segment: string): string {
  const normalized = segment.replace(/-/g, '+').replace(/_/g, '/')
  const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4)
  return atob(padded)
}

export function decodeJwtPayload(token: string): JwtPayload | null {
  try {
    const parts = token.split('.')
    if (parts.length < 2 || !parts[1]) return null
    return JSON.parse(base64UrlDecode(parts[1])) as JwtPayload
  } catch {
    return null
  }
}

export function decodeCompanyId(token: string): string | null {
  return decodeJwtPayload(token)?.company_id ?? null
}

export function decodeUserId(token: string): string | null {
  return decodeJwtPayload(token)?.sub ?? null
}

export function decodeRoles(token: string): string[] {
  const roles = decodeJwtPayload(token)?.roles
  return Array.isArray(roles) ? roles.filter((r): r is string => typeof r === 'string') : []
}

export function isTokenExpired(token: string): boolean {
  const payload = decodeJwtPayload(token)
  if (!payload?.exp) return true
  return payload.exp * 1000 <= Date.now()
}

function retryAfterFrom(headers: Record<string, unknown> | undefined, fallback: number): number {
  const raw = headers?.['retry-after'] ?? headers?.['Retry-After']
  const parsed = typeof raw === 'string' ? Number.parseInt(raw, 10) : Number.NaN
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback
}

export class AuthService {
  private readonly endpoint = '/internal/auth/login'

  async login(dto: LoginDTO): Promise<LoginResponseDTO> {
    try {
      const { data } = await http.post<LoginResponseDTO>(this.endpoint, {
        email: dto.email,
        password: dto.password,
        ...(dto.companyId ? { companyId: dto.companyId } : {}),
      })
      return data
    } catch (error: unknown) {
      const response = (error as { response?: { status?: number; data?: { message?: string; companies?: unknown }; headers?: Record<string, unknown> } }).response
      const status = response?.status ?? 0
      if (status === 300) throw new TenantRequiredError(response?.data?.message, parseCompanies(response?.data))
      if (status === 423) throw new AuthApiError(423, response?.data?.message ?? 'locked', retryAfterFrom(response?.headers, AUTH_LOCK_RETRY_SECONDS))
      if (status === 429) throw new AuthApiError(429, response?.data?.message ?? 'rate-limited', retryAfterFrom(response?.headers, AUTH_RATE_RETRY_SECONDS))
      throw new AuthApiError(status, response?.data?.message ?? 'request-failed')
    }
  }

  async logout(): Promise<void> {
    try {
      await http.post('/internal/auth/logout')
    } catch {
      return
    }
  }
}
