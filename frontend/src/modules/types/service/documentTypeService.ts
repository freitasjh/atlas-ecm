import { http } from '@/lib/axios'
import { normalizeDocumentType, normalizeTypePage, type DocumentType, type TypeFilter, type TypePage, type TypeSaveInput, type TypeUpdateInput } from '@/modules/types/model/documentType'

export class TypeApiError extends Error {
  readonly status: number
  readonly code?: string

  constructor(status: number, message: string, code?: string) {
    super(message)
    this.name = 'TypeApiError'
    this.status = status
    this.code = code
  }
}

interface ErrorResponse {
  status?: number
  data?: { message?: string; code?: string }
}

function toError(error: unknown): TypeApiError {
  const response = (error as { response?: ErrorResponse }).response
  return new TypeApiError(response?.status ?? 0, response?.data?.message ?? 'request-failed', response?.data?.code)
}

function cleanParams<T extends object>(params: T): Record<string, string | number> {
  const out: Record<string, string | number> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') out[key] = value as string | number
  }
  return out
}

export class TypeService {
  private readonly endpoint = '/internal/types'

  async filter(params: TypeFilter): Promise<TypePage> {
    try {
      const { data } = await http.get<TypePage>(`${this.endpoint}/filter`, { params: cleanParams(params) })
      return normalizeTypePage(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async findById(id: string): Promise<DocumentType> {
    try {
      const { data } = await http.get<unknown>(`${this.endpoint}/${id}`)
      return normalizeDocumentType(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async create(input: TypeSaveInput): Promise<DocumentType> {
    try {
      const { data } = await http.post<unknown>(this.endpoint, input)
      return normalizeDocumentType(data)
    } catch (error: unknown) {
      throw toError(error)
    }
  }

  async update(id: string, input: TypeUpdateInput): Promise<DocumentType> {
    try {
      const { data } = await http.put<unknown>(`${this.endpoint}/${id}`, input)
      return normalizeDocumentType(data)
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

  async removeField(id: string, key: string): Promise<void> {
    try {
      await http.delete(`${this.endpoint}/${id}/fields/${encodeURIComponent(key)}`)
    } catch (error: unknown) {
      const mapped = toError(error)
      // Reuso da chave i18n FIELD_NOT_FOUND como codigo do 404 restrito; 404 de rota/tipo e erro real.
      if (mapped.status === 404 && mapped.code === 'FIELD_NOT_FOUND') {
        return
      }
      throw mapped
    }
  }
}
