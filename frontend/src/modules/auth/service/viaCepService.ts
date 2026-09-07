import { stripDigits } from '@/modules/auth/model/masks'

export interface ViaCepAddress {
  street: string
  neighborhood: string
  city: string
  state: string
}

interface ViaCepPayload {
  logradouro?: string
  bairro?: string
  localidade?: string
  uf?: string
  erro?: boolean | string
}

export async function fetchAddressByCep(rawCep: string): Promise<ViaCepAddress | null> {
  const cep = stripDigits(rawCep)
  if (cep.length !== 8) return null
  try {
    const response = await fetch(`https://viacep.com.br/ws/${cep}/json/`)
    if (!response.ok) return null
    const payload = (await response.json()) as ViaCepPayload
    if (payload.erro === true || payload.erro === 'true') return null
    if (!payload.localidade || !payload.uf) return null
    return {
      street: payload.logradouro ?? '',
      neighborhood: payload.bairro ?? '',
      city: payload.localidade ?? '',
      state: payload.uf ?? '',
    }
  } catch {
    return null
  }
}
