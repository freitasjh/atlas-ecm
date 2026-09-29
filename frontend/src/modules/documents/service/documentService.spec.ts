import { describe, expect, it, vi, beforeEach } from 'vitest'
import { DocumentService, DocumentApiError } from '@/modules/documents/service/documentService'
import { http } from '@/lib/axios'

describe('DocumentService', () => {
  const service = new DocumentService()

  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('filters documents with /filter suffix', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    await service.filter({ q: 'x', status: 'DRAFT', page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith(
      '/internal/documents/filter',
      expect.objectContaining({ params: expect.objectContaining({ q: 'x' }) }),
    )
  })

  it('creates document as multipart FormData', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { id: 'd1' } } as never)
    const file = new File(['hello'], 'doc.pdf', { type: 'application/pdf' })
    const created = await service.create({ title: 'Doc', parentFolderId: 'f1', file })
    expect(created.id).toBe('d1')
    const body = post.mock.calls[0]?.[1]
    expect(body).toBeInstanceOf(FormData)
  })

  it('maps 422 to METADATA_INVALID', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 422, data: { message: 'bad', code: 'METADATA_INVALID' } } })
    const file = new File(['hello'], 'doc.pdf', { type: 'application/pdf' })
    const error = await service.create({ title: 'Doc', parentFolderId: 'f1', file }).catch((err: unknown) => err)
    expect(error).toBeInstanceOf(DocumentApiError)
    expect((error as DocumentApiError).code).toBe('METADATA_INVALID')
  })

  it('returns notModified on 304 download', async () => {
    vi.spyOn(http, 'get').mockRejectedValue({ response: { status: 304, data: null, headers: {} } })
    const result = await service.download('d1', undefined, '"abc"')
    expect(result.notModified).toBe(true)
  })

  it('restores a version via POST', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { version: 3 } } as never)
    const restored = await service.restore('d1', 1)
    expect(restored.version).toBe(3)
    expect(post).toHaveBeenCalledWith('/internal/documents/d1/versions/1/restore')
  })

  it('findById normalizes metadataJson into metadata (BUG-004)', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { id: 'd1', metadataJson: '{"a":"1"}' } } as never)
    const doc = await service.findById('d1')
    expect(doc.metadata).toEqual({ a: '1' })
  })
  it('newVersion without file posts metadata-only FormData (BUG-005)', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { version: 2 } } as never)
    const created = await service.newVersion('d1', null, { k: 'v' })
    expect(created.version).toBe(2)
    const body = post.mock.calls[0]?.[1] as FormData
    expect(body).toBeInstanceOf(FormData)
    expect(body.has('file')).toBe(false)
    expect(body.get('metadataJson')).toBe('{"k":"v"}')
  })

  it('omits blank parentFolderId so backend returns 422 (folder-harness B-004)', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { id: 'd1' } } as never)
    const file = new File(['hello'], 'doc.pdf', { type: 'application/pdf' })
    await service.create({ title: 'Doc', parentFolderId: '', file })
    const body = post.mock.calls[0]?.[1] as FormData
    expect(body.has('parentFolderId')).toBe(false)
  })

  it('throws 400 client-side without file (folder-harness B-004)', async () => {
    const post = vi.spyOn(http, 'post')
    const error = await service.create({ title: 'Doc', parentFolderId: 'f1', file: undefined as never }).catch((err: unknown) => err)
    expect(error).toBeInstanceOf(DocumentApiError)
    expect((error as DocumentApiError).status).toBe(400)
    expect(post).not.toHaveBeenCalled()
  })
})
