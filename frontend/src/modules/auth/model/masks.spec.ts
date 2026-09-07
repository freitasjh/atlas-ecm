import { describe, expect, it } from 'vitest'
import { isValidCnpj, isValidCpf, maskCep, maskCnpj, maskCpf, stripDigits } from '@/modules/auth/model/masks'

describe('masks', () => {
  it('strips punctuation before validating', () => {
    expect(stripDigits('12.345.678/0001-95')).toBe('12345678000195')
  })

  it('validates known good cpf', () => {
    expect(isValidCpf('529.982.247-25')).toBe(true)
  })

  it('rejects cpf with bad dv', () => {
    expect(isValidCpf('529.982.247-26')).toBe(false)
  })

  it('masks cpf and cnpj', () => {
    expect(maskCpf('52998224725')).toBe('529.982.247-25')
    expect(maskCnpj('12345678000195')).toBe('12.345.678/0001-95')
  })

  it('validates cnpj stripping punctuation', () => {
    expect(isValidCnpj('12.345.678/0001-95')).toBe(true)
    expect(isValidCnpj('12.345.678/0001-96')).toBe(false)
  })

  it('masks cep', () => {
    expect(maskCep('01310100')).toBe('01310-100')
  })
})
