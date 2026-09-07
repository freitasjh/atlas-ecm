import { describe, expect, it } from 'vitest'
import {
  conflictStep,
  fieldStep,
  inferConflictField,
  parseFieldErrors,
} from '@/modules/auth/model/registerErrors'

describe('register error parsers (TDD)', () => {
  it('parses {message} 400 shape into field map', () => {
    expect(parseFieldErrors('legalName: is required; document: invalid')).toEqual({
      legalName: 'is required',
      document: 'invalid',
    })
  })

  it('returns empty map for generic messages without field separator', () => {
    expect(parseFieldErrors('Validation error')).toEqual({})
  })

  it('infers conflict field from 409 message substrings', () => {
    expect(inferConflictField('Company with document already exists: 123')).toBe('document')
    expect(inferConflictField('User with email already registered')).toBe('email')
    expect(inferConflictField('Slug already taken')).toBe('slug')
    expect(inferConflictField('Company already exists')).toBe('document')
    expect(inferConflictField('User already exists')).toBe('email')
    expect(inferConflictField('User already exists: companyId=abc')).toBe('email')
    expect(inferConflictField('Something else')).toBeNull()
  })

  it('maps wire fields to wizard steps', () => {
    expect(fieldStep('document')).toBe(0)
    expect(fieldStep('company.tradeName')).toBe(0)
    expect(fieldStep('company.address.city')).toBe(2)
    expect(fieldStep('mainEmail')).toBe(1)
    expect(fieldStep('address.zipCode')).toBe(2)
    expect(fieldStep('city')).toBe(2)
    expect(fieldStep('admin.email')).toBe(3)
    expect(fieldStep('password')).toBe(3)
  })

  it('maps conflict fields to their steps with retention target', () => {
    expect(conflictStep('document')).toBe(0)
    expect(conflictStep('slug')).toBe(0)
    expect(conflictStep('email')).toBe(3)
  })
})
