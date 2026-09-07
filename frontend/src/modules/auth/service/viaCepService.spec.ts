import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchAddressByCep } from '@/modules/auth/service/viaCepService'

describe('viaCepService (TDD)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('fills street/neighborhood/city/state on 200', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue({
        ok: true,
        json: () =>
          Promise.resolve({ logradouro: 'Avenida Paulista', bairro: 'Bela Vista', localidade: 'São Paulo', uf: 'SP' }),
      }),
    )
    await expect(fetchAddressByCep('01310-100')).resolves.toEqual({
      street: 'Avenida Paulista',
      neighborhood: 'Bela Vista',
      city: 'São Paulo',
      state: 'SP',
    })
  })

  it('returns null when ViaCEP is down and never throws', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('network down')))
    await expect(fetchAddressByCep('01310100')).resolves.toBeNull()
  })

  it('returns null for unknown cep flag and short input without fetching', async () => {
    const spy = vi.fn().mockResolvedValue({ ok: true, json: () => Promise.resolve({ erro: true }) })
    vi.stubGlobal('fetch', spy)
    await expect(fetchAddressByCep('00000000')).resolves.toBeNull()
    expect(spy).toHaveBeenCalledTimes(1)
    await expect(fetchAddressByCep('123')).resolves.toBeNull()
    expect(spy).toHaveBeenCalledTimes(1)
  })
})
