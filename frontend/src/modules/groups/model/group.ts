export type GroupStatus = 'ACTIVE' | 'BLOCKED'

export type GroupType = 'SYSTEM' | 'CUSTOM'

export interface Group {
  id: string
  name: string
  description: string | null
  code: string
  status: GroupStatus
  type: GroupType
  memberCount: number
  createdBy?: string | null
  createdAt?: string | null
  updatedAt?: string | null
}

export interface GroupPage {
  content: Group[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export interface GroupFilter {
  q?: string
  status?: GroupStatus | ''
  type?: GroupType | ''
  page?: number
  size?: number
  sort?: string
}

export interface GroupSaveInput {
  name: string
  description?: string
  code: string
}

export interface GroupUpdateInput {
  name?: string
  description?: string
}

export interface GroupMember {
  companyUserId: string
  userName: string | null
  userEmail: string | null
  membershipStatus: string | null
  addedBy?: string | null
  addedAt?: string | null
}

export interface GroupMemberPage {
  content: GroupMember[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export interface GroupMemberFilter {
  page?: number
  size?: number
}

export function emptyGroupPage(): GroupPage {
  return { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 }
}

export function emptyMemberPage(): GroupMemberPage {
  return { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 }
}

export function toFinite(value: unknown): number | null {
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

export function normalizeGroupPage(raw: unknown): GroupPage {
  if (raw === null || raw === undefined || typeof raw !== 'object') return emptyGroupPage()
  const payload = raw as Record<string, unknown>
  const content = Array.isArray(payload.content) ? (payload.content as Group[]) : []
  const nested = asRecord(payload.page)
  const pageable = asRecord(payload.pageable)
  const size = toFinite(payload.size) ?? toFinite(nested.size) ?? toFinite(pageable.pageSize) ?? 20
  const safeSize = size > 0 ? Math.floor(size) : 20
  const number = toFinite(payload.number) ?? toFinite(nested.number) ?? toFinite(pageable.pageNumber) ?? 0
  const safeNumber = number >= 0 ? Math.floor(number) : 0
  const totalElements =
    toFinite(payload.totalElements) ?? toFinite(nested.totalElements) ?? content.length
  const safeTotal = totalElements >= 0 ? Math.floor(totalElements) : content.length
  const totalPages =
    toFinite(payload.totalPages) ??
    toFinite(nested.totalPages) ??
    (safeTotal === 0 ? 0 : Math.max(Math.ceil(safeTotal / safeSize), 1))
  return { content, totalElements: safeTotal, totalPages, number: safeNumber, size: safeSize }
}

export function normalizeMemberPage(raw: unknown): GroupMemberPage {
  if (raw === null || raw === undefined || typeof raw !== 'object') return emptyMemberPage()
  const payload = raw as Record<string, unknown>
  const content = Array.isArray(payload.content) ? (payload.content as GroupMember[]) : []
  const nested = asRecord(payload.page)
  const size = toFinite(payload.size) ?? toFinite(nested.size) ?? 20
  const safeSize = size > 0 ? Math.floor(size) : 20
  const number = toFinite(payload.number) ?? toFinite(nested.number) ?? 0
  const safeNumber = number >= 0 ? Math.floor(number) : 0
  const totalElements = toFinite(payload.totalElements) ?? toFinite(nested.totalElements) ?? content.length
  const safeTotal = totalElements >= 0 ? Math.floor(totalElements) : content.length
  const totalPages =
    toFinite(payload.totalPages) ??
    toFinite(nested.totalPages) ??
    (safeTotal === 0 ? 0 : Math.max(Math.ceil(safeTotal / safeSize), 1))
  return { content, totalElements: safeTotal, totalPages, number: safeNumber, size: safeSize }
}

export function isSystemGroup(group: Pick<Group, 'type'>): boolean {
  return group.type === 'SYSTEM'
}
