import { http } from '@/lib/axios'
import {
  normalizeFolderPage,
  type Folder,
  type FolderFilter,
  type FolderMoveInput,
  type FolderPage,
  type FolderSaveInput,
  type FolderTreeNode,
  type FolderUpdateInput,
} from '@/modules/folders/model/folder'
import type { DocumentPage } from '@/modules/documents/model/document'
import { normalizeDocumentPage } from '@/modules/documents/model/document'

export class FolderApiError extends Error {
  readonly status: number
  readonly code?: string
  /**
   * FE-01 (`acl-root-everyone-permissao-perdida`): the machine CAUSE, carried alongside `code`.
   *
   * <p>This wrapper flattens the axios error into three fields, and until now it flattened away
   * `reason` — so the family was detected (through `code`) while the cause was already lost, and
   * every one of the five root causes rendered as the honest-but-useless unknown. The contract is
   * only real if the field survives the whole way to the mapper, and this class is the last place
   * it can be dropped: a flattened field cannot be recovered further up.</p>
   */
  readonly reason?: string

  constructor(status: number, message: string, code?: string, reason?: string) {
    super(message)
    this.name = 'FolderApiError'
    this.status = status
    this.code = code
    this.reason = reason
  }
}

interface ErrorResponse {
  status?: number
  data?: { message?: string; code?: string; reason?: string } | null
}

function toError(error: unknown): FolderApiError {
  const response = (error as { response?: ErrorResponse }).response
  return new FolderApiError(response?.status ?? 0, (response?.data?.message ?? 'request-failed') as string,
    response?.data?.code, response?.data?.reason)
}

function cleanParams<T extends object>(params: T): Record<string, string | number> {
  const out: Record<string, string | number> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') out[key] = value as string | number
  }
  return out
}

export class FolderService {
  private readonly endpoint = '/internal/folders'

  async create(input: FolderSaveInput): Promise<Folder> {
    try {
      const { data } = await http.post<Folder>(this.endpoint, input)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async filter(params: FolderFilter): Promise<FolderPage> {
    try {
      const { data } = await http.get<FolderPage>(`${this.endpoint}/filter`, { params: cleanParams(params) })
      return normalizeFolderPage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async tree(depth = 2, rootId?: string): Promise<FolderTreeNode[]> {
    try {
      const { data } = await http.get<FolderTreeNode[]>(`${this.endpoint}/tree`, {
        params: cleanParams({ depth, rootId }),
      })
      return Array.isArray(data) ? data : []
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async findById(id: string): Promise<Folder> {
    try {
      const { data } = await http.get<Folder>(`${this.endpoint}/${id}`)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async rename(id: string, input: FolderUpdateInput): Promise<Folder> {
    try {
      const { data } = await http.put<Folder>(`${this.endpoint}/${id}`, input)
      return data
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async move(id: string, input: FolderMoveInput): Promise<Folder> {
    try {
      const { data } = await http.post<Folder>(`${this.endpoint}/${id}/move`, input)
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

  async children(id: string, page = 0, size = 20): Promise<FolderPage> {
    try {
      const { data } = await http.get<FolderPage>(`${this.endpoint}/${id}/children`, { params: { page, size } })
      return normalizeFolderPage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async breadcrumb(id: string): Promise<Folder[]> {
    try {
      const { data } = await http.get<Folder[]>(`${this.endpoint}/${id}/breadcrumb`)
      return Array.isArray(data) ? data : []
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async documents(id: string, page = 0, size = 20): Promise<DocumentPage> {
    try {
      const { data } = await http.get<DocumentPage>(`${this.endpoint}/${id}/documents`, { params: { page, size } })
      return normalizeDocumentPage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }
}

let folderServiceInstance: FolderService | null = null

export function useFolderService(): FolderService {
  if (!folderServiceInstance) folderServiceInstance = new FolderService()
  return folderServiceInstance
}

export function resetFolderService(): void {
  folderServiceInstance = null
}
