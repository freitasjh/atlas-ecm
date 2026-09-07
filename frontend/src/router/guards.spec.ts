import { describe, expect, it } from 'vitest'
import { decideNavigation, sanitizeRedirect } from '@/router/guards'

describe('sanitizeRedirect', () => {
  it('keeps internal paths and rejects external', () => {
    expect(sanitizeRedirect('/dashboard')).toBe('/dashboard')
    expect(sanitizeRedirect('https://evil.com/x')).toBeNull()
    expect(sanitizeRedirect('//evil.com')).toBeNull()
    expect(sanitizeRedirect('')).toBeNull()
  })
})

describe('decideNavigation', () => {
  it('anon to tenant-required redirects login with redirect query', () => {
    const out = decideNavigation(
      { path: '/dashboard', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: false, needsCompany: false },
    )
    expect(out).toEqual({ name: 'login', query: { redirect: '/dashboard' } })
  })

  it('authed to public-only goes dashboard', () => {
    const out = decideNavigation(
      { path: '/login', meta: { publicOnly: true }, query: {} },
      { isAuthenticated: true, needsCompany: false },
    )
    expect(out).toEqual({ path: '/dashboard' })
  })

  it('token without company to tenant-required goes select-company', () => {
    const out = decideNavigation(
      { path: '/dashboard', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: true, needsCompany: true },
    )
    expect(out).toEqual({ name: 'select-company', query: { redirect: '/dashboard' } })
  })

  it('allows select-company for partial session without loop', () => {
    const out = decideNavigation(
      { path: '/select-company', meta: {}, query: {} },
      { isAuthenticated: false, needsCompany: true },
    )
    expect(out).toBeNull()
    const back = decideNavigation(
      { path: '/login', meta: { publicOnly: true }, query: {} },
      { isAuthenticated: false, needsCompany: true },
    )
    expect(back).toBeNull()
  })

  it('expired session redirects login', () => {
    const out = decideNavigation(
      { path: '/dashboard', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: false, needsCompany: false, expired: true },
    )
    expect(out).toEqual({ name: 'login', query: { redirect: '/dashboard' } })
  })
})

describe('decideNavigation roles (DEC-03)', () => {
  it('anon to role-guarded route redirects login with redirect query', () => {
    const out = decideNavigation(
      { path: '/companies', meta: { requiresRole: 'PLATFORM_ADMIN' }, query: {} },
      { isAuthenticated: false, needsCompany: false, hasToken: false, isPlatformAdmin: false },
    )
    expect(out).toEqual({ name: 'login', query: { redirect: '/companies' } })
  })

  it('authed non-admin to role-guarded route goes dashboard', () => {
    const out = decideNavigation(
      { path: '/companies', meta: { requiresRole: 'PLATFORM_ADMIN' }, query: {} },
      { isAuthenticated: true, needsCompany: false, hasToken: true, isPlatformAdmin: false },
    )
    expect(out).toEqual({ path: '/dashboard' })
  })

  it('platform admin without company context reaches role-guarded route', () => {
    const out = decideNavigation(
      { path: '/companies', meta: { requiresRole: 'PLATFORM_ADMIN' }, query: {} },
      { isAuthenticated: false, needsCompany: true, hasToken: true, isPlatformAdmin: true },
    )
    expect(out).toBeNull()
  })

  it('platform admin on public-only lands on companies (superuser default)', () => {
    const out = decideNavigation(
      { path: '/login', meta: { publicOnly: true }, query: {} },
      { isAuthenticated: true, needsCompany: false, hasToken: true, isPlatformAdmin: true },
    )
    expect(out).toEqual({ path: '/companies' })
  })

  it('regular user on public-only still lands on dashboard', () => {
    const out = decideNavigation(
      { path: '/login', meta: { publicOnly: true }, query: {} },
      { isAuthenticated: true, needsCompany: false, hasToken: true, isPlatformAdmin: false },
    )
    expect(out).toEqual({ path: '/dashboard' })
  })
})
