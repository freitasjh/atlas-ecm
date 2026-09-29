import type { NavigationGuardNext, RouteLocationNormalized } from 'vue-router'

export interface GuardRoute {
  path: string
  meta: { publicOnly?: boolean; requiresTenant?: boolean; requiresRole?: string }
  query: Record<string, unknown>
}

export interface GuardSession {
  isAuthenticated: boolean
  needsCompany: boolean
  expired?: boolean
  hasToken?: boolean
  isPlatformAdmin?: boolean
  /** False when the JWT carries no company_id (global PLATFORM_ADMIN login). Undefined = unknown (legacy callers). */
  hasCompanyContext?: boolean
}

export type GuardDecision =
  | { name: 'login'; query: { redirect: string } }
  | { name: 'select-company'; query: { redirect: string } }
  | { path: string }
  | null

export function sanitizeRedirect(value: unknown): string | null {
  if (typeof value !== 'string' || value.length === 0) return null
  if (!value.startsWith('/') || value.startsWith('//')) return null
  return value
}

export function defaultLanding(session: GuardSession): string {
  return session.isPlatformAdmin ? '/companies' : '/dashboard'
}

export function decideNavigation(to: GuardRoute, session: GuardSession): GuardDecision {
  const redirect = to.path
  if (to.meta.requiresRole) {
    if (!session.hasToken && !session.isAuthenticated) {
      return { name: 'login', query: { redirect } }
    }
    if (!session.isPlatformAdmin) {
      return { path: '/dashboard' }
    }
    if (!to.meta.requiresTenant) return null
  }
  if (to.meta.publicOnly && session.isAuthenticated && !session.needsCompany) {
    return { path: defaultLanding(session) }
  }
  if (to.meta.publicOnly) return null
  if (to.path === '/select-company') return null
  if (!session.isAuthenticated) {
    return { name: 'login', query: { redirect } }
  }
  if (to.meta.requiresTenant && session.isPlatformAdmin && session.hasCompanyContext === false) {
    return { path: '/companies' }
  }
  if (to.meta.requiresTenant && session.needsCompany) {
    return { name: 'select-company', query: { redirect } }
  }
  return null
}

export function createAuthGuard(
  resolveSession: () => GuardSession,
  onExpired: () => void,
) {
  return (
    to: RouteLocationNormalized,
    _from: RouteLocationNormalized,
    next: NavigationGuardNext,
  ): void => {
    const session = resolveSession()
    if (session.expired) onExpired()
    const decision = decideNavigation(
      { path: to.path, meta: to.meta as GuardRoute['meta'], query: to.query as Record<string, unknown> },
      session,
    )
    if (decision) next(decision as never)
    else next()
  }
}
