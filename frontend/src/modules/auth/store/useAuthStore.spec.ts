import { describe, expect, it, vi, beforeEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { http } from '@/lib/axios'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { useSessionStore } from '@/modules/auth/store/useSessionStore'

function jwt(companyId: string | null): string {
  const enc = (o: unknown) =>
    btoa(JSON.stringify(o)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${enc({ alg: 'RS256' })}.${enc({ sub: 'u1', company_id: companyId, exp: Math.floor(Date.now() / 1000) + 900 })}.sig`
}

function jwtWith(companyId: string | null, roles: string[]): string {
  const enc = (o: unknown) =>
    btoa(JSON.stringify(o)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${enc({ alg: 'RS256' })}.${enc({ sub: 'u1', company_id: companyId, roles, exp: Math.floor(Date.now() / 1000) + 900 })}.sig`
}

describe('useAuthStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('login 200 with company_id authenticates and persists token', async () => {
    vi.spyOn(http, 'post').mockResolvedValueOnce({
      data: { accessToken: jwt('c1'), tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: 'c1', roles: [] },
    } as never)
    const auth = useAuthStore()
    const out = await auth.login({ email: 'a@b.com', password: 'secret12345' })
    expect(out.type).toBe('authenticated')
    expect(auth.isAuthenticated).toBe(true)
    expect(localStorage.getItem('accessToken')).not.toBeNull()
  })

  it('login 300 sets partial and keeps credentials in memory only', async () => {
    vi.spyOn(http, 'post').mockRejectedValueOnce({ response: { status: 300, data: { message: 'Multiple tenants', status: 300 } } })
    const auth = useAuthStore()
    const out = await auth.login({ email: 'a@b.com', password: 'secret12345' })
    expect(out.type).toBe('partial')
    expect(auth.needsCompanySelection).toBe(true)
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('password')).toBeNull()
  })

  it('login 300 with companies fills availableCompanies', async () => {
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
    const auth = useAuthStore()
    const out = await auth.login({ email: 'a@b.com', password: 'secret12345' })
    expect(out.type).toBe('partial')
    expect(auth.availableCompanies).toHaveLength(2)
    expect(auth.availableCompanies[0]).toMatchObject({ id: 'c1', tradeName: 'Atlas' })
    expect(auth.pendingCredentials).toEqual({ email: 'a@b.com', password: 'secret12345' })
  })

  it('login 403 without membership maps to noCompanyAccess error', async () => {
    vi.spyOn(http, 'post').mockRejectedValueOnce({ response: { status: 403, data: { message: 'No active membership', status: 403 } } })
    const auth = useAuthStore()
    const out = await auth.login({ email: 'a@b.com', password: 'secret12345' })
    expect(out.type).toBe('error')
    expect(auth.lastError?.status).toBe(403)
    expect(auth.lastError?.message).toBe('auth.errors.noCompanyAccess')
  })

  it('login 200 global admin without company authenticates to companies landing', async () => {
    vi.spyOn(http, 'post').mockResolvedValueOnce({
      data: { accessToken: jwtWith(null, ['PLATFORM_ADMIN']), tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: null, roles: ['PLATFORM_ADMIN'] },
    } as never)
    const auth = useAuthStore()
    const out = await auth.login({ email: 'admin@atlas.local', password: 'secret12345' })
    expect(out.type).toBe('authenticated')
    expect(auth.isAuthenticated).toBe(true)
    expect(auth.isPlatformAdmin).toBe(true)
    expect(auth.needsCompanySelection).toBe(false)
    expect(auth.defaultLanding).toBe('/companies')
  })

  it('login 200 tenant without company stays partial and needs selection', async () => {
    vi.spyOn(http, 'post').mockResolvedValueOnce({
      data: { accessToken: jwtWith(null, []), tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: null, roles: [] },
    } as never)
    const auth = useAuthStore()
    const out = await auth.login({ email: 'a@b.com', password: 'secret12345' })
    expect(out.type).toBe('authenticated')
    expect(auth.isAuthenticated).toBe(false)
    expect(auth.needsCompanySelection).toBe(true)
    expect(auth.defaultLanding).toBe('/dashboard')
  })

  it('hydrate restores global admin token as authenticated', () => {
    const auth = useAuthStore()
    localStorage.setItem('accessToken', jwtWith(null, ['PLATFORM_ADMIN']))
    auth.hydrate()
    expect(auth.isAuthenticated).toBe(true)
    expect(auth.needsCompanySelection).toBe(false)
  })

  it('hydrate keeps tenant token without company as partial', () => {
    const auth = useAuthStore()
    localStorage.setItem('accessToken', jwtWith(null, []))
    auth.hydrate()
    expect(auth.isAuthenticated).toBe(false)
    expect(auth.needsCompanySelection).toBe(true)
  })

  it('login 401 shows single generic message', async () => {
    vi.spyOn(http, 'post').mockRejectedValueOnce({ response: { status: 401, data: { message: 'Invalid email or password', status: 401 } } })
    const auth = useAuthStore()
    const out = await auth.login({ email: 'a@b.com', password: 'wrong' })
    expect(out.type).toBe('error')
    expect(auth.lastError?.message).toBe('auth.errors.invalidCredentials')
  })

  it('blocks double submit with single http call', async () => {
    let calls = 0
    vi.spyOn(http, 'post').mockImplementation(async () => {
      calls += 1
      await new Promise((r) => setTimeout(r, 20))
      return { data: { accessToken: jwt('c1'), tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: 'c1', roles: [] } } as never
    })
    const auth = useAuthStore()
    await Promise.all([
      auth.login({ email: 'a@b.com', password: 'secret12345' }),
      auth.login({ email: 'a@b.com', password: 'secret12345' }),
    ])
    expect(calls).toBe(1)
  })

  it('logout clears token and session', async () => {
    vi.spyOn(http, 'post').mockResolvedValueOnce({
      data: { accessToken: jwt('c1'), tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: 'c1', roles: [] },
    } as never)
    const auth = useAuthStore()
    await auth.login({ email: 'a@b.com', password: 'secret12345' })
    auth.logout()
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(auth.isAuthenticated).toBe(false)
    expect(useSessionStore().currentCompany).toBeNull()
  })

  it('hydrate restores valid token and silently drops expired', () => {
    const auth = useAuthStore()
    localStorage.setItem('accessToken', jwt('c9'))
    auth.hydrate()
    expect(auth.isAuthenticated).toBe(true)
    const enc = (o: unknown) =>
      btoa(JSON.stringify(o)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
    const expired = `${enc({ alg: 'RS256' })}.${enc({ sub: 'u1', company_id: 'c1', exp: 1 })}.sig`
    localStorage.setItem('accessToken', expired)
    auth.hydrate()
    expect(auth.isAuthenticated).toBe(false)
  })
})
