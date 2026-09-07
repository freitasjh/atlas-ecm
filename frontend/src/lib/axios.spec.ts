import { describe, expect, it, vi, beforeEach } from 'vitest'
import { http, registerAuthHandlers, parseRetryAfterSeconds } from '@/lib/axios'

describe('axios base', () => {
  it('uses /api baseURL with 15s timeout', () => {
    expect(http.defaults.baseURL).toBe('/api')
    expect(http.defaults.timeout).toBe(15000)
  })

  it('has request interceptor for correlation id', () => {
    expect((http.interceptors.request as unknown as { handlers: unknown[] }).handlers.length).toBeGreaterThan(0)
  })

  it('has response interceptor for auth mapping', () => {
    expect((http.interceptors.response as unknown as { handlers: unknown[] }).handlers.length).toBeGreaterThan(0)
  })

  it('parses Retry-After header with fallback', () => {
    expect(parseRetryAfterSeconds({ 'retry-after': '120' }, 60)).toBe(120)
    expect(parseRetryAfterSeconds({}, 60)).toBe(60)
  })
})

describe('axios auth response mapping', () => {
  beforeEach(() => {
    registerAuthHandlers({ onUnauthorized: () => undefined, onLocked: () => undefined, onRateLimited: () => undefined })
  })

  async function dispatch(status: number, headers: Record<string, string> = {}) {
    const handler = (http.interceptors.response as unknown as {
      handlers: Array<{ rejected?: (e: unknown) => unknown }>
    }).handlers[0]?.rejected
    expect(handler).toBeDefined()
    return handler?.({ response: { status, headers, data: { message: 'm', status } }, config: {} })
  }

  it('401 triggers single logout handler and propagates', async () => {
    const onUnauthorized = vi.fn()
    registerAuthHandlers({ onUnauthorized })
    await expect(dispatch(401)).rejects.toBeDefined()
    await expect(dispatch(401)).rejects.toBeDefined()
    expect(onUnauthorized).toHaveBeenCalledTimes(2)
  })

  it('423/429 trigger toast handlers with defaults and propagate', async () => {
    const onLocked = vi.fn()
    const onRateLimited = vi.fn()
    registerAuthHandlers({ onLocked, onRateLimited })
    await expect(dispatch(423)).rejects.toBeDefined()
    expect(onLocked).toHaveBeenCalledWith(900)
    await expect(dispatch(429)).rejects.toBeDefined()
    expect(onRateLimited).toHaveBeenCalledWith(60)
  })

  it('409/400 propagate without auth handlers', async () => {
    const onUnauthorized = vi.fn()
    registerAuthHandlers({ onUnauthorized })
    await expect(dispatch(409)).rejects.toBeDefined()
    await expect(dispatch(400)).rejects.toBeDefined()
    expect(onUnauthorized).not.toHaveBeenCalled()
  })
})
