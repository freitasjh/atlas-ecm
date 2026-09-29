import { describe, expect, it, vi, beforeEach } from 'vitest'
import { http, registerAuthHandlers, PASSWORD_CHANGE_REQUIRED_CODE } from '@/lib/axios'

describe('axios 403 password-change code', () => {
  beforeEach(() => {
    registerAuthHandlers({ onUnauthorized: () => undefined, onLocked: () => undefined, onRateLimited: () => undefined, onPasswordChangeRequired: () => undefined })
  })

  async function dispatch(status: number, data: Record<string, unknown> = {}) {
    const handler = (http.interceptors.response as unknown as {
      handlers: Array<{ rejected?: (e: unknown) => unknown }>
    }).handlers[0]?.rejected
    expect(handler).toBeDefined()
    return handler?.({ response: { status, headers: {}, data: { message: 'm', status, ...data } }, config: {} })
  }

  it('exposes PASSWORD_CHANGE_REQUIRED code constant', () => {
    expect(PASSWORD_CHANGE_REQUIRED_CODE).toBe('PASSWORD_CHANGE_REQUIRED')
  })

  it('403 with code triggers onPasswordChangeRequired and propagates', async () => {
    const onPasswordChangeRequired = vi.fn()
    registerAuthHandlers({ onPasswordChangeRequired })
    await expect(dispatch(403, { code: PASSWORD_CHANGE_REQUIRED_CODE })).rejects.toBeDefined()
    expect(onPasswordChangeRequired).toHaveBeenCalledTimes(1)
  })

  it('403 without code does not trigger password handler', async () => {
    const onPasswordChangeRequired = vi.fn()
    const onUnauthorized = vi.fn()
    registerAuthHandlers({ onPasswordChangeRequired, onUnauthorized })
    await expect(dispatch(403, { code: 'USER_INACTIVE' })).rejects.toBeDefined()
    await expect(dispatch(403)).rejects.toBeDefined()
    expect(onPasswordChangeRequired).not.toHaveBeenCalled()
    expect(onUnauthorized).not.toHaveBeenCalled()
  })
})
