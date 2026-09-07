import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { AuthService, TenantRequiredError, AuthApiError, decodeCompanyId, decodeRoles, isTokenExpired } from '@/modules/auth/service/authService'
import { useSessionStore } from '@/modules/auth/store/useSessionStore'

export type AuthStatus = 'idle' | 'authenticating' | 'authenticated' | 'partial' | 'locked' | 'rateLimited' | 'error'

export interface AuthErrorState {
  status: number
  message: string
  retryAfterSeconds?: number
}

export interface LoginInput {
  email: string
  password: string
  companyId?: string | null
}

export type LoginOutcome =
  | { type: 'authenticated' }
  | { type: 'partial' }
  | { type: 'error' }

const TOKEN_KEY = 'accessToken'

export const useAuthStore = defineStore('auth', () => {
  const accessToken = ref<string | null>(null)
  const user = ref<{ id: string | null; email: string | null } | null>(null)
  const status = ref<AuthStatus>('idle')
  const lastError = ref<AuthErrorState | null>(null)
  const isSubmitting = ref(false)
  const pendingCredentials = ref<{ email: string; password: string } | null>(null)
  const roles = ref<string[]>([])
  const service = new AuthService()

  const isAuthenticated = computed(() => status.value === 'authenticated' && accessToken.value !== null)
  const isPlatformAdmin = computed(() => roles.value.includes('PLATFORM_ADMIN'))
  const defaultLanding = computed(() => (isPlatformAdmin.value ? '/companies' : '/dashboard'))
  const needsCompanySelection = computed(
    () => status.value === 'partial' || (accessToken.value !== null && decodeCompanyId(accessToken.value) === null),
  )
  const authHeader = computed(() => (accessToken.value ? `Bearer ${accessToken.value}` : null))

  function applyToken(token: string, email: string | null, tokenRoles?: string[]): void {
    accessToken.value = token
    localStorage.setItem(TOKEN_KEY, token)
    user.value = { id: null, email }
    roles.value = tokenRoles ?? decodeRoles(token)
    const companyId = decodeCompanyId(token)
    const session = useSessionStore()
    if (companyId) {
      session.setCurrentFromToken(token)
      status.value = 'authenticated'
    } else {
      status.value = 'partial'
    }
  }

  async function login(input: LoginInput): Promise<LoginOutcome> {
    if (isSubmitting.value) return { type: 'error' }
    isSubmitting.value = true
    status.value = 'authenticating'
    lastError.value = null
    try {
      const res = await service.login(input)
      pendingCredentials.value = null
      applyToken(res.accessToken, input.email, res.roles)
      const session = useSessionStore()
      if (res.companyId) session.rememberCompany({ id: res.companyId })
      return { type: 'authenticated' }
    } catch (error: unknown) {
      if (error instanceof TenantRequiredError) {
        status.value = 'partial'
        pendingCredentials.value = { email: input.email, password: input.password }
        lastError.value = null
        return { type: 'partial' }
      }
      if (error instanceof AuthApiError && error.status === 401) {
        status.value = 'error'
        lastError.value = { status: 401, message: 'auth.errors.invalidCredentials' }
        return { type: 'error' }
      }
      if (error instanceof AuthApiError && error.status === 423) {
        status.value = 'locked'
        lastError.value = { status: 423, message: 'auth.errors.locked', retryAfterSeconds: error.retryAfterSeconds }
        return { type: 'error' }
      }
      if (error instanceof AuthApiError && error.status === 429) {
        status.value = 'rateLimited'
        lastError.value = { status: 429, message: 'auth.errors.rateLimited', retryAfterSeconds: error.retryAfterSeconds }
        return { type: 'error' }
      }
      status.value = 'error'
      lastError.value = { status: 0, message: 'common.actions.error' }
      return { type: 'error' }
    } finally {
      isSubmitting.value = false
    }
  }

  async function loginAs(input: { email: string; password: string; companyId: string }): Promise<LoginOutcome> {
    return login(input)
  }

  function logout(): void {
    accessToken.value = null
    user.value = null
    roles.value = []
    status.value = 'idle'
    lastError.value = null
    pendingCredentials.value = null
    localStorage.removeItem(TOKEN_KEY)
    useSessionStore().clear()
    void service.logout()
  }

  function logoutSilent(): void {
    accessToken.value = null
    user.value = null
    roles.value = []
    status.value = 'idle'
    pendingCredentials.value = null
    localStorage.removeItem(TOKEN_KEY)
    useSessionStore().clear()
  }

  function hydrate(): void {
    const token = localStorage.getItem(TOKEN_KEY)
    if (!token || isTokenExpired(token)) {
      logoutSilent()
      return
    }
    accessToken.value = token
    user.value = { id: null, email: null }
    roles.value = decodeRoles(token)
    status.value = decodeCompanyId(token) ? 'authenticated' : 'partial'
    useSessionStore().setCurrentFromToken(token)
  }

  return {
    accessToken,
    user,
    roles,
    status,
    lastError,
    isSubmitting,
    pendingCredentials,
    isAuthenticated,
    isPlatformAdmin,
    defaultLanding,
    needsCompanySelection,
    authHeader,
    login,
    loginAs,
    logout,
    logoutSilent,
    hydrate,
  }
})
