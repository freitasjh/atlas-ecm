import { describe, expect, it, vi, beforeEach } from 'vitest'
import { http } from '@/lib/axios'
import { UserService, UserApiError } from '@/modules/users/service/userService'

const member = {
  id: 'm1',
  companyId: 'c1',
  userId: 'u1',
  status: 'ACTIVE',
  mustChangePassword: false,
  name: 'Ana',
  email: 'ana@example.com',
  inviteExpiresAt: null,
  createdAt: '2026-09-07T10:00:00',
}

describe('UserService', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
  })

  function jwtWithCompany(companyId: string | null): string {
    const enc = (obj: unknown): string =>
      btoa(JSON.stringify(obj)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
    return `${enc({ alg: 'RS256' })}.${enc({ sub: 'u1', company_id: companyId, exp: Math.floor(Date.now() / 1000) + 900 })}.sig`
  }

  it('filters members paginated via /internal/company-users/filter', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [member], totalElements: 1, totalPages: 1, number: 0, size: 20 },
    } as never)
    const page = await new UserService().filter({ search: 'ana', status: 'ACTIVE', page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith('/internal/company-users/filter', {
      params: { search: 'ana', status: 'ACTIVE', page: 0, size: 20 },
    })
    expect(page.content).toHaveLength(1)
    expect(page.content[0]?.email).toBe('ana@example.com')
  })

  it('normalizes partial page payloads without NaN (PAG-NaN regression)', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [member] } } as never)
    const page = await new UserService().filter({ search: 'ana', page: 0, size: 20 })
    expect(Number.isFinite(page.number)).toBe(true)
    expect(Number.isFinite(page.totalPages)).toBe(true)
    expect(page.totalElements).toBe(1)
    expect(page.totalPages).toBe(1)
  })

  it('injects companyId from session token when absent (P1-B regression)', async () => {
    localStorage.setItem('accessToken', jwtWithCompany('c9'))
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [member], page: { size: 20, number: 0, totalElements: 1, totalPages: 1 } },
    } as never)
    const page = await new UserService().filter({ page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith('/internal/company-users/filter', {
      params: { page: 0, size: 20, companyId: 'c9' },
    })
    expect(page.totalElements).toBe(1)
  })

  it('keeps explicit companyId for PLATFORM_ADMIN cross-tenant query', async () => {
    localStorage.setItem('accessToken', jwtWithCompany('c9'))
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: { content: [member], page: { size: 20, number: 0, totalElements: 1, totalPages: 1 } },
    } as never)
    await new UserService().filter({ companyId: 'other', page: 0, size: 20 })
    expect(get).toHaveBeenCalledWith('/internal/company-users/filter', {
      params: { companyId: 'other', page: 0, size: 20 },
    })
  })

  it('creates member directly without companyId in payload', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: member } as never)
    const created = await new UserService().create({ name: 'Ana', email: 'ana@example.com', roleIds: ['COMPANY_MEMBER'] })
    expect(post).toHaveBeenCalledWith('/internal/company-users', {
      name: 'Ana',
      email: 'ana@example.com',
      roleIds: ['COMPANY_MEMBER'],
    })
    expect(created.id).toBe('m1')
  })

  it('maps 409 duplicate to UserApiError with status', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 409, data: { message: 'Already member' } } })
    const err = await new UserService().create({ name: 'Ana', email: 'ana@example.com', roleIds: ['COMPANY_MEMBER'] }).catch((e: unknown) => e)
    expect(err).toBeInstanceOf(UserApiError)
    expect((err as UserApiError).status).toBe(409)
  })

  it('updates member name and roles without password fields', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { ...member, name: 'Ana Souza' } } as never)
    const updated = await new UserService().update('m1', { name: 'Ana Souza', roleIds: ['COMPANY_ADMIN'] })
    expect(put).toHaveBeenCalledWith('/internal/company-users/m1', { name: 'Ana Souza', roleIds: ['COMPANY_ADMIN'] })
    expect(updated.name).toBe('Ana Souza')
  })

  it('blocks, unblocks and removes via member endpoints', async () => {
    const post = vi.spyOn(http, 'post')
      .mockResolvedValueOnce({ data: { ...member, status: 'BLOCKED' } } as never)
      .mockResolvedValueOnce({ data: { ...member, status: 'ACTIVE' } } as never)
    const blocked = await new UserService().block('m1', 'abuse')
    expect(post).toHaveBeenCalledWith('/internal/company-users/m1/block', { reason: 'abuse' })
    expect(blocked.status).toBe('BLOCKED')
    const unblocked = await new UserService().unblock('m1')
    expect(post).toHaveBeenCalledWith('/internal/company-users/m1/unblock', {})
    expect(unblocked.status).toBe('ACTIVE')
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ data: null } as never)
    await new UserService().remove('m1')
    expect(del).toHaveBeenCalledWith('/internal/company-users/m1')
  })

  it('loads me projection and changes password returning fresh token', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { id: 'u1', email: 'a@e.com', name: 'Ana', companyId: 'c1', mustChangePassword: true, roles: ['COMPANY_MEMBER'] },
    } as never)
    const me = await new UserService().me()
    expect(me.mustChangePassword).toBe(true)
    const post = vi.spyOn(http, 'post').mockResolvedValue({
      data: { accessToken: 'new-jwt', tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: 'c1', roles: ['COMPANY_MEMBER'] },
    } as never)
    const token = await new UserService().changePassword({ oldPassword: 'Atlas@123', newPassword: 'Str0ng!Pass99' })
    expect(post).toHaveBeenCalledWith('/internal/auth/change-password', {
      oldPassword: 'Atlas@123',
      newPassword: 'Str0ng!Pass99',
      confirmPassword: 'Str0ng!Pass99',
    })
    expect(token.accessToken).toBe('new-jwt')
  })

  it('extracts PASSWORD_CHANGE_REQUIRED code from 403', async () => {
    vi.spyOn(http, 'get').mockRejectedValue({
      response: { status: 403, data: { code: 'PASSWORD_CHANGE_REQUIRED', message: 'Password change required', status: 403 } },
    })
    const err = await new UserService().filter({}).catch((e: unknown) => e)
    expect((err as UserApiError).status).toBe(403)
    expect((err as UserApiError).code).toBe('PASSWORD_CHANGE_REQUIRED')
  })
})
