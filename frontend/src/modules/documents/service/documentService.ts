import { http } from '@/lib/axios'
import {
  normalizeDocument,
  normalizeDocumentPage,
  normalizeVersionPage,
  type Document,
  type DocumentCreateInput,
  type DocumentFilter,
  type DocumentPage,
  type DocumentUpdateInput,
  type DocumentVersion,
  type VersionPage,
} from '@/modules/documents/model/document'

export class DocumentApiError extends Error {
  readonly status: number
  readonly code?: string
  /** FE-01: the machine cause, kept so `driveFailure` can name the root cause. See FolderApiError. */
  readonly reason?: string

  constructor(status: number, message: string, code?: string, reason?: string) {
    super(message)
    this.name = 'DocumentApiError'
    this.status = status
    this.code = code
    this.reason = reason
  }
}

interface ErrorResponse {
  status?: number
  headers?: Record<string, unknown>
  data?: { message?: string; code?: string; reason?: string } | null
}

function toError(error: unknown): DocumentApiError {
  const response = (error as { response?: ErrorResponse }).response
  return new DocumentApiError(response?.status ?? 0, (response?.data?.message ?? 'request-failed') as string,
    response?.data?.code, response?.data?.reason)
}

function cleanParams<T extends object>(params: T): Record<string, string | number> {
  const out: Record<string, string | number> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') out[key] = value as string | number
  }
  return out
}

export interface DownloadResult {
  blob: Blob | null
  etag: string | null
  notModified: boolean
}

export class DocumentService {
  private readonly endpoint = '/internal/documents'

  async filter(params: DocumentFilter): Promise<DocumentPage> {
    try {
      const { data } = await http.get<DocumentPage>(`${this.endpoint}/filter`, { params: cleanParams(params) })
      return normalizeDocumentPage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async findById(id: string): Promise<Document> {
    try {
      const { data } = await http.get<Document>(`${this.endpoint}/${id}`)
      return normalizeDocument(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async create(input: DocumentCreateInput, onProgress?: (percent: number) => void): Promise<Document> {
    if (!input.file) throw new DocumentApiError(400, 'file-required', 'FILE_REQUIRED')
    const form = new FormData()
    form.append('title', input.title)
    if (input.description) form.append('description', input.description)
    if (input.documentTypeId) form.append('documentTypeId', input.documentTypeId)
    if (input.parentFolderId?.trim()) form.append('parentFolderId', input.parentFolderId)
    if (input.metadata) form.append('metadataJson', JSON.stringify(input.metadata))
    form.append('file', input.file)
    try {
      const { data } = await http.post<Document>(this.endpoint, form, {
        headers: { 'Content-Type': 'multipart/form-data' },
        onUploadProgress: (event) => {
          if (!onProgress) return
          const total = event.total ?? 0
          if (total > 0) onProgress(Math.round(((event.loaded ?? 0) / total) * 100))
        },
      })
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async update(id: string, input: DocumentUpdateInput): Promise<Document> {
    try {
      const { data } = await http.put<Document>(`${this.endpoint}/${id}`, input)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async remove(id: string, force = false): Promise<void> {
    try {
      await http.delete(`${this.endpoint}/${id}`, { params: { force } })
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async patchStatus(id: string, to: 'PUBLISHED' | 'ARCHIVED'): Promise<Document> {
    try {
      const { data } = await http.patch<Document>(`${this.endpoint}/${id}/status`, { to })
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async newVersion(id: string, file?: File | null, metadata?: Record<string, string | number | boolean | null>, onProgress?: (percent: number) => void): Promise<DocumentVersion> {
    const form = new FormData()
    if (file) form.append('file', file)
    if (metadata) form.append('metadataJson', JSON.stringify(metadata))
    try {
      const { data } = await http.post<DocumentVersion>(`${this.endpoint}/${id}/versions`, form, {
        headers: { 'Content-Type': 'multipart/form-data' },
        onUploadProgress: (event) => {
          if (!onProgress) return
          const total = event.total ?? 0
          if (total > 0) onProgress(Math.round(((event.loaded ?? 0) / total) * 100))
        },
      })
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async listVersions(id: string, page = 0, size = 20): Promise<VersionPage> {
    try {
      const { data } = await http.get<VersionPage>(`${this.endpoint}/${id}/versions`, { params: { page, size } })
      return normalizeVersionPage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async getVersion(id: string, version: number): Promise<DocumentVersion> {
    try {
      const { data } = await http.get<DocumentVersion>(`${this.endpoint}/${id}/versions/${version}`)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async restore(id: string, version: number): Promise<DocumentVersion> {
    try {
      const { data } = await http.post<DocumentVersion>(`${this.endpoint}/${id}/versions/${version}/restore`)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async download(id: string, version?: number, etag?: string): Promise<DownloadResult> {    try {
      const response = await http.get<Blob>(`${this.endpoint}/${id}/content`, {
        params: version ? { version } : {},
        headers: etag ? { 'If-None-Match': etag } : {},
        responseType: 'blob',
      })
      const headers = (response.headers ?? {}) as Record<string, string>
      return { blob: response.data, etag: headers.etag ?? headers.ETag ?? null, notModified: false }
    } catch (error: unknown) {
      const response = (error as { response?: ErrorResponse }).response
      if (response?.status === 304) return { blob: null, etag: etag ?? null, notModified: true }
      throw toError(error)
    }
  }
}

let documentServiceInstance: DocumentService | null = null

export function useDocumentService(): DocumentService {
  if (!documentServiceInstance) documentServiceInstance = new DocumentService()
  return documentServiceInstance
}

export function resetDocumentService(): void {
  documentServiceInstance = null
}
