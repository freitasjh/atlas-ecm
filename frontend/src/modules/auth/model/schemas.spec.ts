import { describe, expect, it } from 'vitest'
import {
  addressSchema,
  adminSchema,
  contactSchema,
  identificationSchema,
  passwordScore,
} from '@/modules/auth/model/schemas'

describe('wizard schemas (TDD)', () => {
  it('accepts valid PJ identification with formatted CNPJ', () => {
    const result = identificationSchema.safeParse({
      type: 'LEGAL_ENTITY',
      document: '11.222.333/0001-81',
      legalName: 'Acme Corporation Ltda',
      tradeName: 'Acme Corp',
      slug: 'acme-corp',
    })
    expect(result.success).toBe(true)
  })

  it('rejects CNPJ with bad check digits', () => {
    const result = identificationSchema.safeParse({
      type: 'LEGAL_ENTITY',
      document: '11.222.333/0001-82',
      legalName: 'Acme Corporation Ltda',
      tradeName: 'Acme Corp',
      slug: '',
    })
    expect(result.success).toBe(false)
  })

  it('accepts valid PF identification with formatted CPF and empty slug', () => {
    const result = identificationSchema.safeParse({
      type: 'INDIVIDUAL',
      document: '529.982.247-25',
      legalName: 'Maria Silva',
      tradeName: 'Maria Silva',
      slug: '',
    })
    expect(result.success).toBe(true)
  })

  it('rejects slug with invalid pattern', () => {
    const result = identificationSchema.safeParse({
      type: 'INDIVIDUAL',
      document: '52998224725',
      legalName: 'Maria Silva',
      tradeName: 'Maria Silva',
      slug: 'INVALID_SLUG',
    })
    expect(result.success).toBe(false)
  })

  it('validates contact email, phone digits and https website', () => {
    expect(
      contactSchema.safeParse({ mainEmail: 'contato@acme.com', phone: '(11) 99999-9999', cellPhone: '', website: '' })
        .success,
    ).toBe(true)
    expect(
      contactSchema.safeParse({ mainEmail: 'not-an-email', phone: '', cellPhone: '', website: '' }).success,
    ).toBe(false)
    expect(
      contactSchema.safeParse({ mainEmail: 'a@b.com', phone: '123', cellPhone: '', website: '' }).success,
    ).toBe(false)
    expect(
      contactSchema.safeParse({ mainEmail: 'a@b.com', phone: '', cellPhone: '', website: 'http://acme.com' }).success,
    ).toBe(false)
  })

  it('allows empty address but requires full set when partially filled', () => {
    const empty = { zipCode: '', street: '', number: '', complement: '', neighborhood: '', city: '', state: '', country: '' }
    expect(addressSchema.safeParse(empty).success).toBe(true)
    expect(addressSchema.safeParse({ ...empty, city: 'São Paulo' }).success).toBe(false)
    const full = { ...empty, zipCode: '01310-100', street: 'Av. Paulista', city: 'São Paulo', state: 'SP' }
    expect(addressSchema.safeParse(full).success).toBe(true)
  })

  it('scores password strength 0-4 and blocks weak passwords', () => {
    expect(passwordScore('abcdefghij')).toBe(1)
    expect(passwordScore('Abc123!defg')).toBe(4)
    const weak = adminSchema.safeParse({ name: 'Root', email: 'root@acme.com', password: 'abcdefghij', confirm: 'abcdefghij', terms: true })
    expect(weak.success).toBe(false)
    const mismatch = adminSchema.safeParse({ name: 'Root', email: 'root@acme.com', password: 'Abc123!defg', confirm: 'other', terms: true })
    expect(mismatch.success).toBe(false)
    const noTerms = adminSchema.safeParse({ name: 'Root', email: 'root@acme.com', password: 'Abc123!defg', confirm: 'Abc123!defg', terms: false })
    expect(noTerms.success).toBe(false)
    const strong = adminSchema.safeParse({ name: 'Root Admin', email: 'root@acme.com', password: 'Abc123!defg', confirm: 'Abc123!defg', terms: true })
    expect(strong.success).toBe(true)
  })
})
