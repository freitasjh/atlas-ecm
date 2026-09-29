import { describe, expect, it, vi, beforeEach } from 'vitest'
import { http } from '@/lib/axios'
import {
  AuthService,
  TenantRequiredError,
  AuthApiError,
  decodeJwtPayload,
  decodeCompanyId,
  isTokenExpired,
} from '@/modules/auth/service/authService'

function jwt(expSecondsFromNow: number, companyId: string | null): string {
  const header = btoa(JSON.stringify({ alg: 'RS256', typ: 'JWT' })).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  const payload = btoa(
    JSON.stringify({ sub: 'u1', company_id: companyId, exp: Math.floor(Date.now() / 1000) + expSecondsFromNow }),
  )
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '')
  return `${header}.${payload}.sig`
}

describe('authService token helpers', () => {
  it('decodes company_id claim', () => {
    expect(decodeCompanyId(jwt(900, 'c1'))).toBe('c1')
    expect(decodeCompanyId(jwt(900, null))).toBeNull()
  })

  it('detects expired token', () => {
    expect(isTokenExpired(jwt(900, 'c1'))).toBe(false)
    expect(isTokenExpired(jwt(-10, 'c1'))).toBe(true)
  })

  it('returns null payload for malformed token', () => {
    expect(decodeJwtPayload('not-a-token')).toBeNull()
    expect(decodeCompanyId('not-a-token')).toBeNull()
    expect(isTokenExpired('not-a-token')).toBe(true)
  })
})

describe('AuthService.login', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('resolves 200 login response', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValueOnce({
      data: { accessToken: 'tok', tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: 'c1', roles: ['COMPANY_ADMIN'] },
    } as never)
    const svc = new AuthService()
    const res = await svc.login({ email: 'a@b.com', password: 'secret12345' })
    expect(post).toHaveBeenCalledOnce()
    expect(post).toHaveBeenCalledWith('/internal/auth/login', { email: 'a@b.com', password: 'secret12345' })
    expect(res.accessToken).toBe('tok')
  })

  it('throws TenantRequiredError on 300', async () => {
    vi.spyOn(http, 'post').mockRejectedValueOnce({ response: { status: 300, data: { message: 'Multiple tenants', status: 300 } } })
    const svc = new AuthService()
    const err = (await svc.login({ email: 'a@b.com', password: 'secret12345' }).catch((e: unknown) => e)) as TenantRequiredError
    expect(err).toBeInstanceOf(TenantRequiredError)
    expect(err.companies).toEqual([])
  })

  it('parses companies[] from 300 payload', async () => {
    vi.spyOn(http, 'post').mockRejectedValueOnce({
      response: {
        status: 300,
        data: {
          message: 'Multiple tenants',
          status: 300,
          companies: [
            { id: 'c1', tradeName: 'Atlas', slug: 'atlas', status: 'ACTIVE' },
            { id: 'c2', tradeName: 'Beta', slug: 'beta', status: 'ACTIVE' },
          ],
        },
      },
    })
    const svc = new AuthService()
    const err = (await svc.login({ email: 'a@b.com', password: 'secret12345' }).catch((e: unknown) => e)) as TenantRequiredError
    expect(err).toBeInstanceOf(TenantRequiredError)
    expect(err.companies).toHaveLength(2)
    expect(err.companies[0]).toMatchObject({ id: 'c1', tradeName: 'Atlas', slug: 'atlas', status: 'ACTIVE' })
  })

  it('drops malformed company entries from 300 payload', async () => {
    vi.spyOn(http, 'post').mockRejectedValueOnce({
      response: {
        status: 300,
        data: { message: 'Multiple tenants', status: 300, companies: [{ id: '' }, null, { tradeName: 'NoId' }, { id: 'c9' }] },
      },
    })
    const svc = new AuthService()
    const err = (await svc.login({ email: 'a@b.com', password: 'secret12345' }).catch((e: unknown) => e)) as TenantRequiredError
    expect(err.companies).toEqual([{ id: 'c9' }])
  })

  it('maps 401 to generic invalid-credentials error', async () => {
    vi.spyOn(http, 'post').mockRejectedValueOnce({ response: { status: 401, data: { message: 'Invalid email or password', status: 401 } } })
    const svc = new AuthService()
    const err = await svc.login({ email: 'a@b.com', password: 'x' }).catch((e: unknown) => e)
    expect(err).toBeInstanceOf(AuthApiError)
    expect((err as AuthApiError).status).toBe(401)
  })

  it('maps 423/429 with retryAfter defaults', async () => {
    vi.spyOn(http, 'post').mockRejectedValueOnce({ response: { status: 423, data: { message: 'locked', status: 423 }, headers: {} } })
    const svc = new AuthService()
    const err = (await svc.login({ email: 'a@b.com', password: 'x' }).catch((e: unknown) => e)) as AuthApiError
    expect(err.status).toBe(423)
    expect(err.retryAfterSeconds).toBe(900)
  })

  it('never sends X-Tenant-ID header', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValueOnce({ data: {} } as never)
    const svc = new AuthService()
    await svc.login({ email: 'a@b.com', password: 'secret12345' }).catch(() => undefined)
    const payload = post.mock.calls[0]?.[1] as Record<string, unknown> | undefined
    expect(payload).not.toHaveProperty('tenantId')
    expect(payload).not.toHaveProperty('X-Tenant-ID')
  })
})
