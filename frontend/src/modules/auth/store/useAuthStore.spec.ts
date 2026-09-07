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
