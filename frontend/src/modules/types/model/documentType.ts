export type TypeStatus = 'ACTIVE' | 'BLOCKED'

export type TypeFieldKind = 'TEXT' | 'NUMBER' | 'DATE' | 'ENUM'

export interface TypeField {
  key: string
  label: string
  type: TypeFieldKind
  required: boolean
  options?: string[]
}

export interface TypeSchema {
  fields: TypeField[]
}

export interface DocumentType {
  id: string
  code: string
  name: string
  description: string | null
  status: TypeStatus
  schema: TypeSchema
  documentCount: number
  createdBy?: string | null
  createdAt?: string | null
  updatedAt?: string | null
}

export interface TypePage {
  content: DocumentType[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export interface TypeFilter {
  q?: string
  status?: TypeStatus | ''
  page?: number
  size?: number
}

export interface TypeSaveInput {
  code: string
  name: string
  description?: string
  status?: TypeStatus
  schema: TypeSchema
}

export interface TypeUpdateInput {
  name?: string
  description?: string
  status?: TypeStatus
  schema?: TypeSchema
}

export function emptyTypePage(): TypePage {
  return { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 }
}

export function emptySchema(): TypeSchema {
  return { fields: [] }
}

export function normalizeUpperSnake(value: string): string {
  return value
    .normalize('NFD')
    .replace(/[^\x00-\x7F]/g, '')
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .replace(/_+/g, '_')
}

function toFinite(value: unknown): number | null {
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

export function normalizeTypePage(raw: unknown): TypePage {
  if (raw === null || raw === undefined || typeof raw !== 'object') return emptyTypePage()
  const payload = raw as Record<string, unknown>
  const content = Array.isArray(payload.content) ? (payload.content as DocumentType[]) : []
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

export function isValidSchema(schema: TypeSchema): boolean {
  if (!schema || !Array.isArray(schema.fields)) return false
  const keys = new Set<string>()
  for (const field of schema.fields) {
    if (!field.key || !field.label || !field.type) return false
    if (keys.has(field.key)) return false
    keys.add(field.key)
    if (field.type === 'ENUM' && (!field.options || field.options.length === 0)) return false
  }
  return true
}
