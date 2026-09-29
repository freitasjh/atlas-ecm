export type CompanyUserStatus = 'PENDING_INVITE' | 'ACTIVE' | 'BLOCKED' | 'REMOVED' | 'SUSPENDED'

export type AssignableRole = 'COMPANY_ADMIN' | 'COMPANY_MEMBER'

export const ASSIGNABLE_ROLES: AssignableRole[] = ['COMPANY_ADMIN', 'COMPANY_MEMBER']

export interface CompanyUser {
  id: string
  companyId: string
  userId: string
  status: CompanyUserStatus
  mustChangePassword: boolean
  name: string | null
  email: string | null
  inviteExpiresAt?: string | null
  createdAt?: string | null
}

export interface CompanyUserPage {
  content: CompanyUser[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export interface CompanyUserFilter {
  search?: string
  status?: CompanyUserStatus | ''
  page?: number
  size?: number
  companyId?: string
}

export interface CompanyUserSaveInput {
  name: string
  email: string
  roleIds: string[]
}

export interface CompanyUserUpdateInput {
  name?: string
  roleIds?: string[]
}

export interface ChangePasswordInput {
  oldPassword: string
  newPassword: string
}

export interface MeResponse {
  id: string
  email: string | null
  name: string | null
  companyId: string | null
  mustChangePassword: boolean
  roles: string[]
}

export function emptyUserPage(): CompanyUserPage {
  return { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 }
}

function toFiniteNumber(value: unknown): number | null {
  if (typeof value === 'number') return Number.isFinite(value) ? value : null
  if (typeof value === 'string' && value.trim() !== '') {
    const parsed = Number(value)
    return Number.isFinite(parsed) ? parsed : null
  }
  return null
}

function asRecord(value: unknown): Record<string, unknown> {
  return typeof value === 'object' && value !== null ? (value as Record<string, unknown>) : {}
}

export function normalizeUserPage(raw: unknown): CompanyUserPage {
  if (raw === null || raw === undefined || typeof raw !== 'object') return emptyUserPage()
  const payload = raw as Record<string, unknown>
  const content = Array.isArray(payload.content) ? (payload.content as CompanyUser[]) : []
  const nested = asRecord(payload.page)
  const pageable = asRecord(payload.pageable)
  const size = toFiniteNumber(payload.size) ?? toFiniteNumber(nested.size) ?? toFiniteNumber(pageable.pageSize) ?? 20
  const safeSize = size > 0 ? Math.floor(size) : 20
  const number = toFiniteNumber(payload.number) ?? toFiniteNumber(nested.number) ?? toFiniteNumber(pageable.pageNumber) ?? 0
  const safeNumber = number >= 0 ? Math.floor(number) : 0
  const totalElements =
    toFiniteNumber(payload.totalElements) ?? toFiniteNumber(nested.totalElements) ?? content.length
  const safeTotal = totalElements >= 0 ? Math.floor(totalElements) : content.length
  const totalPages =
    toFiniteNumber(payload.totalPages) ??
    toFiniteNumber(nested.totalPages) ??
    (safeTotal === 0 ? 0 : Math.max(Math.ceil(safeTotal / safeSize), 1))
  return { content, totalElements: safeTotal, totalPages, number: safeNumber, size: safeSize }
}
