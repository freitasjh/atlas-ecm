import { describe, expect, it, beforeEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useSessionStore } from '@/modules/auth/store/useSessionStore'

function jwt(companyId: string | null): string {
  const enc = (o: unknown) =>
    btoa(JSON.stringify(o)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${enc({ alg: 'RS256' })}.${enc({ sub: 'u1', company_id: companyId, exp: Math.floor(Date.now() / 1000) + 900 })}.sig`
}

describe('useSessionStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
  })

  it('setCurrentFromToken decodes company_id and keeps invariant', () => {
    const session = useSessionStore()
    session.setCurrentFromToken(jwt('c1'))
    expect(session.currentCompany?.id).toBe('c1')
    session.setCurrentFromToken(jwt(null))
    expect(session.currentCompany).toBeNull()
  })

  it('remembers company history and clears on clear()', () => {
    const session = useSessionStore()
    session.rememberCompany({ id: 'c1', name: 'Atlas', slug: 'atlas' })
    session.rememberCompany({ id: 'c1', name: 'Atlas', slug: 'atlas' })
    expect(session.knownCompanies).toHaveLength(1)
    session.clear()
    expect(session.knownCompanies).toHaveLength(0)
    expect(session.currentCompany).toBeNull()
    expect(session.pendingRedirect).toBeNull()
  })

  it('displayNameFor prefers trade_name over raw UUID', () => {
    const session = useSessionStore()
    session.rememberCompany({ id: 'c1', name: 'Acme Corp', slug: 'acme' })
    expect(session.displayNameFor('c1')).toBe('Acme Corp')
    expect(session.displayNameFor('unknown-id')).toBe('unknown-id')
    expect(session.currentCompanyName).toBeNull()
  })
})
