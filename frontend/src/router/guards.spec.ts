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

describe('decideNavigation global admin (first-access superadmin)', () => {
  it('global admin without company context on tenant route goes companies', () => {
    const out = decideNavigation(
      { path: '/dashboard', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: true, needsCompany: false, hasToken: true, isPlatformAdmin: true, hasCompanyContext: false },
    )
    expect(out).toEqual({ path: '/companies' })
  })

  it('admin with company context on tenant route is allowed', () => {
    const out = decideNavigation(
      { path: '/dashboard', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: true, needsCompany: false, hasToken: true, isPlatformAdmin: true, hasCompanyContext: true },
    )
    expect(out).toBeNull()
  })

  it('legacy session without context flag keeps previous behavior', () => {
    const out = decideNavigation(
      { path: '/dashboard', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: true, needsCompany: false, hasToken: true, isPlatformAdmin: true },
    )
    expect(out).toBeNull()
  })

  it('global admin reaches companies role-guarded route', () => {
    const out = decideNavigation(
      { path: '/companies', meta: { requiresRole: 'PLATFORM_ADMIN' }, query: {} },
      { isAuthenticated: true, needsCompany: false, hasToken: true, isPlatformAdmin: true, hasCompanyContext: false },
    )
    expect(out).toBeNull()
  })

  it('tenant partial on tenant route still goes select-company', () => {
    const out = decideNavigation(
      { path: '/dashboard', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: false, needsCompany: true, hasToken: false, isPlatformAdmin: false, hasCompanyContext: false },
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

describe('decideNavigation documents/types (FE-03)', () => {
  it('anon to /documents redirects login with redirect query', () => {
    const out = decideNavigation(
      { path: '/documents', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: false, needsCompany: false },
    )
    expect(out).toEqual({ name: 'login', query: { redirect: '/documents' } })
  })

  it('anon to /types redirects login with redirect query', () => {
    const out = decideNavigation(
      { path: '/types', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: false, needsCompany: false },
    )
    expect(out).toEqual({ name: 'login', query: { redirect: '/types' } })
  })

  it('tenant session without company goes select-company for /documents', () => {
    const out = decideNavigation(
      { path: '/documents', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: true, needsCompany: true },
    )
    expect(out).toEqual({ name: 'select-company', query: { redirect: '/documents' } })
  })

  it('tenant session without company goes select-company for /documents/:id', () => {
    const out = decideNavigation(
      { path: '/documents/d1', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: true, needsCompany: true },
    )
    expect(out).toEqual({ name: 'select-company', query: { redirect: '/documents/d1' } })
  })

  it('authed tenant with company reaches /documents and /types', () => {
    for (const path of ['/documents', '/documents/d1', '/types']) {
      const out = decideNavigation(
        { path, meta: { requiresTenant: true }, query: {} },
        { isAuthenticated: true, needsCompany: false, hasToken: true, isPlatformAdmin: false, hasCompanyContext: true },
      )
      expect(out).toBeNull()
    }
  })

  it('global admin without company context goes companies for /documents', () => {
    const out = decideNavigation(
      { path: '/documents', meta: { requiresTenant: true }, query: {} },
      { isAuthenticated: true, needsCompany: false, hasToken: true, isPlatformAdmin: true, hasCompanyContext: false },
    )
    expect(out).toEqual({ path: '/companies' })
  })
})
