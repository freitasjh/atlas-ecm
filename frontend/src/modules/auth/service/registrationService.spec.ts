import { describe, expect, it, vi } from 'vitest'
import { http } from '@/lib/axios'
import { RegistrationApiError, RegistrationService } from '@/modules/auth/service/registrationService'

vi.mock('@/lib/axios', () => ({
  http: { post: vi.fn() },
}))

const payload = {
  company: { legalName: 'Acme Corporation Ltda', tradeName: 'Acme Corp', document: '52998224725' },
  admin: { name: 'Root Admin', email: 'root@acme.com', password: 'Secret123!' },
}

describe('registrationService (TDD)', () => {
  it('posts to /internal/registrations without /api/api/ duplication', async () => {
    const post = vi.mocked(http.post).mockResolvedValueOnce({ data: { company: { id: '1' } } } as never)
    const service = new RegistrationService()
    await service.register(payload)
    expect(post).toHaveBeenCalledTimes(1)
    expect(post).toHaveBeenCalledWith('/internal/registrations', payload)
  })

  it('maps 409/400 to RegistrationApiError with server message', async () => {
    vi.mocked(http.post).mockRejectedValueOnce({
      response: { status: 409, data: { message: 'Company with document already exists', status: 409 }, headers: {} },
    })
    await expect(new RegistrationService().register(payload)).rejects.toMatchObject({
      status: 409,
    } satisfies Partial<RegistrationApiError>)
  })

  it('propagates Retry-After on 429 from header or body', async () => {
    vi.mocked(http.post).mockRejectedValueOnce({
      response: { status: 429, data: { message: 'Too many', status: 429, retryAfterSeconds: 60 }, headers: { 'retry-after': '60' } },
    })
    const error = (await new RegistrationService().register(payload).catch((e: unknown) => e)) as RegistrationApiError
    expect(error).toBeInstanceOf(RegistrationApiError)
    expect(error.retryAfterSeconds).toBe(60)
  })
})
