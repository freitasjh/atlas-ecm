import axios, { type InternalAxiosRequestConfig } from 'axios'

export const AUTH_LOCK_RETRY_SECONDS = 900
export const AUTH_RATE_RETRY_SECONDS = 60

export const http = axios.create({
  baseURL: import.meta.env.VITE_API_URL ?? '/api',
  timeout: 15000,
  headers: {
    'Content-Type': 'application/json',
  },
})

http.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  config.headers.set('X-Correlation-ID', crypto.randomUUID())
  const token = localStorage.getItem('accessToken')
  if (token) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

export interface AuthInterceptorHandlers {
  onUnauthorized: () => void
  onLocked: (retryAfterSeconds: number) => void
  onRateLimited: (retryAfterSeconds: number) => void
  onPasswordChangeRequired: () => void
}

export const PASSWORD_CHANGE_REQUIRED_CODE = 'PASSWORD_CHANGE_REQUIRED'

const authHandlers: AuthInterceptorHandlers = {
  onUnauthorized: () => undefined,
  onLocked: () => undefined,
  onRateLimited: () => undefined,
  onPasswordChangeRequired: () => undefined,
}

export function registerAuthHandlers(handlers: Partial<AuthInterceptorHandlers>): void {
  Object.assign(authHandlers, handlers)
}

export function parseRetryAfterSeconds(headers: Record<string, unknown>, fallback: number): number {
  const raw = headers['retry-after'] ?? headers['Retry-After']
  const parsed = typeof raw === 'string' ? Number.parseInt(raw, 10) : Number.NaN
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback
}

http.interceptors.response.use(
  (response) => response,
  (error: unknown) => {
    const response = (error as { response?: { status?: number; headers?: Record<string, unknown>; data?: { code?: string } } }).response
    const status = response?.status
    if (status === 401) authHandlers.onUnauthorized()
    if (status === 423) authHandlers.onLocked(parseRetryAfterSeconds(response?.headers ?? {}, AUTH_LOCK_RETRY_SECONDS))
    if (status === 429) authHandlers.onRateLimited(parseRetryAfterSeconds(response?.headers ?? {}, AUTH_RATE_RETRY_SECONDS))
    if (status === 403 && response?.data?.code === PASSWORD_CHANGE_REQUIRED_CODE) authHandlers.onPasswordChangeRequired()
    return Promise.reject(error)
  },
)
