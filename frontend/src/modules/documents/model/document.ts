export type DocumentStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'

export interface DocumentMetadata {
  [key: string]: string | number | boolean | null
}

export interface Document {
  id: string
  title: string
  description: string | null
  status: DocumentStatus
  documentTypeId: string | null
  parentFolderId: string | null
  typeCode: string | null
  typeName: string | null
  currentVersion: number
  metadata: DocumentMetadata | null
  sizeBytes?: number | null
  mimeType?: string | null
  contentHash?: string | null
  deduped?: boolean
  createdBy?: string | null
  createdAt?: string | null
  updatedAt?: string | null
  effectivePermission?: string | null
  /** ADR-025: walk-up flag — true for a document inside "Meus Documentos". */
  personal?: boolean
  /** ADR-025: explicit management signal; never assumed when the field is absent. */
  canManage?: boolean
}

export interface DocumentVersion {
  version: number
  contentHash: string
  sizeBytes: number
  mimeType: string
  createdBy: string | null
  createdAt: string | null
  comment?: string | null
  current?: boolean
}

export interface DocumentPage {
  content: Document[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export interface VersionPage {
  content: DocumentVersion[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export interface DocumentFilter {
  q?: string
  status?: DocumentStatus | ''
  documentTypeId?: string
  dateFrom?: string
  dateTo?: string
  page?: number
  size?: number
}

export interface DocumentCreateInput {
  title: string
  description?: string
  documentTypeId?: string
  parentFolderId: string
  metadata?: DocumentMetadata
  file: File
}

export interface DocumentUpdateInput {
  title?: string
  description?: string
  documentTypeId?: string
  parentFolderId?: string
  metadata?: DocumentMetadata
}

export function emptyDocumentPage(): DocumentPage {
  return { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 }
}

export function emptyVersionPage(): VersionPage {
  return { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 }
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

export function parseMetadataJson(raw: unknown): DocumentMetadata | null {
  if (raw === null || raw === undefined) return null
  if (typeof raw === 'object' && !Array.isArray(raw)) return raw as DocumentMetadata
  if (typeof raw !== 'string' || raw.trim() === '' || raw.trim() === '{}') return null
  try {
    const parsed: unknown = JSON.parse(raw)
    if (typeof parsed === 'object' && parsed !== null && !Array.isArray(parsed)) return parsed as DocumentMetadata
    return null
  } catch {
    return null
  }
}

export function normalizeDocument(raw: unknown): Document {
  const doc = raw as Document & { metadataJson?: unknown }
  const fromObject = typeof doc.metadata === 'object' && doc.metadata !== null ? doc.metadata : null
  const metadata = fromObject ?? parseMetadataJson(doc.metadataJson)
  return { ...doc, metadata }
}

export function normalizeDocumentPage(raw: unknown): DocumentPage {
  if (raw === null || raw === undefined || typeof raw !== 'object') return emptyDocumentPage()
  const payload = raw as Record<string, unknown>
  const rawContent = Array.isArray(payload.content) ? (payload.content as unknown[]) : []
  const content = rawContent.map((item) => normalizeDocument(item))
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

export function normalizeVersionPage(raw: unknown): VersionPage {
  if (raw === null || raw === undefined || typeof raw !== 'object') return emptyVersionPage()
  const payload = raw as Record<string, unknown>
  const content = Array.isArray(payload.content) ? (payload.content as DocumentVersion[]) : []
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

export interface MetadataEntry {
  key: string
  value: string
}

export function metadataTop3(metadata: DocumentMetadata | null | undefined): MetadataEntry[] {
  if (!metadata || typeof metadata !== 'object') return []
  return Object.keys(metadata)
    .sort()
    .slice(0, 3)
    .map((key) => ({ key, value: String(metadata[key] ?? '') }))
}

export function shortHash(hash: string | null | undefined): string {
  if (!hash) return '—'
  return hash.length > 12 ? `${hash.slice(0, 12)}…` : hash
}
