import { describe, expect, it, vi, beforeEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { http } from '@/lib/axios'
import { usePasswordChangeStore } from '@/modules/users/store/usePasswordChangeStore'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'

function enc(o: unknown): string {
  return btoa(JSON.stringify(o)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

function jwt(roles: string[] = ['COMPANY_MEMBER']): string {
  return `${enc({ alg: 'RS256' })}.${enc({ sub: 'u1', company_id: 'c1', roles, exp: Math.floor(Date.now() / 1000) + 900 })}.sig`
}

describe('usePasswordChangeStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('persists required flag across hydrate (F5 survival)', () => {
    const store = usePasswordChangeStore()
    expect(store.isRequired).toBe(false)
    store.require()
    expect(store.isRequired).toBe(true)
    expect(localStorage.getItem('atlas:mcp')).toBe('1')
    const rehydrated = usePasswordChangeStore()
    rehydrated.hydrateMcp()
    expect(rehydrated.isRequired).toBe(true)
    rehydrated.clear()
    expect(localStorage.getItem('atlas:mcp')).toBeNull()
  })

  it('refreshFromMe sets required from server projection', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { id: 'u1', email: 'a@e.com', name: 'Ana', companyId: 'c1', mustChangePassword: true, roles: ['COMPANY_MEMBER'] },
    } as never)
    const auth = useAuthStore()
    auth.accessToken = jwt()
    auth.roles = ['COMPANY_MEMBER']
    auth.status = 'authenticated'
    const store = usePasswordChangeStore()
    await store.refreshFromMe()
    expect(store.isRequired).toBe(true)
    expect(store.meData?.email).toBe('a@e.com')
  })

  it('refreshFromMe clears when server says no change needed', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({
      data: { id: 'u1', email: 'a@e.com', name: 'Ana', companyId: 'c1', mustChangePassword: false, roles: ['COMPANY_MEMBER'] },
    } as never)
    const auth = useAuthStore()
    auth.accessToken = jwt()
    auth.roles = ['COMPANY_MEMBER']
    auth.status = 'authenticated'
    const store = usePasswordChangeStore()
    store.require()
    await store.refreshFromMe()
    expect(store.isRequired).toBe(false)
  })

  it('submitChange applies fresh token and clears flag', async () => {
    const fresh = jwt()
    vi.spyOn(http, 'post').mockResolvedValue({
      data: { accessToken: fresh, tokenType: 'Bearer', expiresIn: 900, userId: 'u1', companyId: 'c1', roles: ['COMPANY_MEMBER'] },
    } as never)
    const auth = useAuthStore()
    auth.accessToken = jwt()
    auth.roles = ['COMPANY_MEMBER']
    auth.status = 'authenticated'
    const store = usePasswordChangeStore()
    store.require()
    await store.submitChange({ oldPassword: 'Atlas@123', newPassword: 'Str0ng!Pass99' })
    expect(store.error).toBeNull()
    expect(store.isRequired).toBe(false)
    expect(auth.accessToken).toBe(fresh)
  })

  it('submitChange records incorrect-password error on 401', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 401, data: { message: 'Current password incorrect' } } })
    const auth = useAuthStore()
    auth.accessToken = jwt()
    auth.roles = ['COMPANY_MEMBER']
    auth.status = 'authenticated'
    const store = usePasswordChangeStore()
    store.require()
    await expect(store.submitChange({ oldPassword: 'bad', newPassword: 'Str0ng!Pass99' })).rejects.toBeDefined()
    expect(store.error).toBe('auth.passwordChange.incorrect')
    expect(store.isRequired).toBe(true)
  })
})
