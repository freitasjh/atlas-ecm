import { describe, expect, it, vi, beforeEach } from 'vitest'
import { http } from '@/lib/axios'
import { CompanyApiError, CompanyService } from '@/modules/company/service/companyService'

const company = {
  id: 'c1',
  legalName: 'Acme Ltda',
  tradeName: 'Acme',
  document: '123',
  slug: 'acme',
  status: 'ACTIVE',
  type: 'LEGAL_ENTITY',
}

describe('CompanyService', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('filters with cleaned params', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValueOnce({
      data: { content: [company], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const svc = new CompanyService()
    const page = await svc.filter({ name: 'Acme', status: '', page: 0, size: 20 })
    expect(page.totalElements).toBe(1)
    expect(get).toHaveBeenCalledWith('/internal/companies/filter', {
      params: { name: 'Acme', page: 0, size: 20 },
    })
  })

  it('finds by id', async () => {
    vi.spyOn(http, 'get').mockResolvedValueOnce({ data: company } as never)
    const found = await new CompanyService().findById('c1')
    expect(found.id).toBe('c1')
  })

  it('creates via POST', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValueOnce({ data: company } as never)
    const created = await new CompanyService().create({ legalName: 'Acme Ltda', tradeName: 'Acme', document: '123' })
    expect(created.slug).toBe('acme')
    expect(post).toHaveBeenCalledWith('/internal/companies', { legalName: 'Acme Ltda', tradeName: 'Acme', document: '123' })
  })

  it('updates via PUT', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValueOnce({ data: company } as never)
    const updated = await new CompanyService().update('c1', { legalName: 'Acme Ltda', tradeName: 'Acme', document: '123' })
    expect(updated.id).toBe('c1')
    expect(put).toHaveBeenCalledWith('/internal/companies/c1', { legalName: 'Acme Ltda', tradeName: 'Acme', document: '123' })
  })

  it('wraps failures in CompanyApiError', async () => {
    vi.spyOn(http, 'get').mockRejectedValueOnce({ response: { status: 403, data: { message: 'forbidden' } } })
    await expect(new CompanyService().filter({})).rejects.toMatchObject({ status: 403 })
    try {
      await new CompanyService().filter({})
    } catch (error: unknown) {
      expect(error).toBeInstanceOf(CompanyApiError)
    }
  })
})
