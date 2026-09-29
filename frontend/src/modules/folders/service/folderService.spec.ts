import { describe, expect, it, vi, beforeEach } from 'vitest'
import { http } from '@/lib/axios'
import { FolderApiError, FolderService } from '@/modules/folders/service/folderService'

const folder = {
  id: 'f1',
  parentId: 'root-1',
  code: 'CUSTOM',
  name: 'Contratos',
  path: '/root-1/f1/',
  depth: 1,
  createdBy: 'u1',
  createdAt: '2026-09-10T10:00:00',
  updatedAt: '2026-09-10T10:00:00',
}

describe('FolderService', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
  })

  it('creates folders via POST /internal/folders', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: folder } as never)
    const created = await new FolderService().create({ name: 'Contratos', parentId: 'root-1' })
    expect(post).toHaveBeenCalledWith('/internal/folders', { name: 'Contratos', parentId: 'root-1' })
    expect(created.id).toBe('f1')
  })

  it('filters folders with cleaned params', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [folder], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const page = await new FolderService().filter({ name: 'cont', page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith('/internal/folders/filter', { params: { name: 'cont', page: 0, size: 20 } })
    expect(page.content).toHaveLength(1)
  })

  it('loads tree with depth param', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: [] } as never)
    await new FolderService().tree(2)
    expect(get).toHaveBeenCalledWith('/internal/folders/tree', { params: { depth: 2 } })
  })

  it('fetches single folder, children, breadcrumb and documents', async () => {
    const get = vi.spyOn(http, 'get')
      .mockResolvedValueOnce({ data: folder } as never)
      .mockResolvedValueOnce({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 } } as never)
      .mockResolvedValueOnce({ data: [folder] } as never)
      .mockResolvedValueOnce({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 } } as never)
    const service = new FolderService()
    expect((await service.findById('f1')).id).toBe('f1')
    expect(get).toHaveBeenCalledWith('/internal/folders/f1')
    await service.children('f1', 0, 20)
    expect(get).toHaveBeenCalledWith('/internal/folders/f1/children', { params: { page: 0, size: 20 } })
    await service.breadcrumb('f1')
    expect(get).toHaveBeenCalledWith('/internal/folders/f1/breadcrumb')
    await service.documents('f1', 0, 20)
    expect(get).toHaveBeenCalledWith('/internal/folders/f1/documents', { params: { page: 0, size: 20 } })
  })

  it('renames via PUT and moves via POST move', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { ...folder, name: 'Contratos 2026' } } as never)
    const renamed = await new FolderService().rename('f1', { name: 'Contratos 2026' })
    expect(put).toHaveBeenCalledWith('/internal/folders/f1', { name: 'Contratos 2026' })
    expect(renamed.name).toBe('Contratos 2026')
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: folder } as never)
    await new FolderService().move('f1', { destinationParentId: 'f2' })
    expect(post).toHaveBeenCalledWith('/internal/folders/f1/move', { destinationParentId: 'f2' })
  })

  it('removes with force flag as query param', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ data: null } as never)
    await new FolderService().remove('f1', true)
    expect(del).toHaveBeenCalledWith('/internal/folders/f1', { params: { force: true } })
  })

  it('wraps server errors with status and code', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 409, data: { message: 'conflict', code: 'FOLDER_NAME_CONFLICT' } } })
    const err = await new FolderService().create({ name: 'X' }).catch((e: unknown) => e)
    expect(err).toBeInstanceOf(FolderApiError)
    expect((err as FolderApiError).status).toBe(409)
    expect((err as FolderApiError).code).toBe('FOLDER_NAME_CONFLICT')
  })
})
