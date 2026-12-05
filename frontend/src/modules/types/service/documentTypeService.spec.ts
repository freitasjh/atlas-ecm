import { describe, expect, it, vi, beforeEach } from 'vitest'
import { TypeService, TypeApiError } from '@/modules/types/service/documentTypeService'
import { http } from '@/lib/axios'

describe('TypeService', () => {
  const service = new TypeService()

  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('filters types with cleaned params', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0 } } as never)
    await service.filter({ q: '', status: 'ACTIVE', page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith(
      '/internal/types/filter',
      expect.objectContaining({ params: expect.objectContaining({ status: 'ACTIVE' }) }),
    )
  })

  it('creates a type and returns payload', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { id: 't1' } } as never)
    const created = await service.create({
      code: 'CONTRATO',
      name: 'Contrato',
      schema: { fields: [] },
    })
    expect(created.id).toBe('t1')
    expect(post).toHaveBeenCalledWith('/internal/types', expect.anything())
  })

  it('maps 409 to TYPE_CODE_EXISTS error code', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({
      response: { status: 409, data: { message: 'taken', code: 'TYPE_CODE_EXISTS' } },
    })
    const error = await service.create({
      code: 'DUP',
      name: 'Dup',
      schema: { fields: [] },
    }).catch((err: unknown) => err)
    expect(error).toBeInstanceOf(TypeApiError)
    expect((error as TypeApiError).code).toBe('TYPE_CODE_EXISTS')
  })

  it('removes a type without an unsupported force flag', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    await service.remove('t1')
    expect(del).toHaveBeenCalledWith('/internal/types/t1')
  })

  it('removes a metadata field by key', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    await service.removeField('t1', 'CAMPO_UM')
    expect(del).toHaveBeenCalledWith('/internal/types/t1/fields/CAMPO_UM')
  })

  it('treats FIELD_NOT_FOUND 404 as idempotent success', async () => {
    vi.spyOn(http, 'delete').mockRejectedValue({
      response: { status: 404, data: { message: 'not found', code: 'FIELD_NOT_FOUND' } },
    })
    await expect(service.removeField('t1', 'CAMPO_UM')).resolves.toBeUndefined()
  })

  it('does not swallow a 404 without FIELD_NOT_FOUND', async () => {
    vi.spyOn(http, 'delete').mockRejectedValue({
      response: { status: 404, data: { message: 'route missing' } },
    })
    const error = await service.removeField('t1', 'CAMPO_UM').catch((err: unknown) => err)
    expect(error).toBeInstanceOf(TypeApiError)
    expect((error as TypeApiError).status).toBe(404)
  })

  it('maps field removal 409 to its error code', async () => {
    vi.spyOn(http, 'delete').mockRejectedValue({
      response: { status: 409, data: { message: 'in use', code: 'FIELD_KEY_RETIRED' } },
    })
    const error = await service.removeField('t1', 'CAMPO_UM').catch((err: unknown) => err)
    expect(error).toBeInstanceOf(TypeApiError)
    expect((error as TypeApiError).code).toBe('FIELD_KEY_RETIRED')
  })

  it('updates a type without sending schema', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { id: 't1' } } as never)
    await service.update('t1', { name: 'Contrato', status: 'ACTIVE' })
    expect(put).toHaveBeenCalledWith(
      '/internal/types/t1',
      expect.not.objectContaining({ schema: expect.anything() }),
    )
  })
})
