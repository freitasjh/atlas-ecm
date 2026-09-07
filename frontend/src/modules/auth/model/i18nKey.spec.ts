import { describe, expect, it } from 'vitest'
import { isI18nKey } from '@/modules/auth/model/i18nKey'

describe('isI18nKey (TDD)', () => {
  it('recognizes known namespace prefixes', () => {
    expect(isI18nKey('company.errors.documentTaken')).toBe(true)
    expect(isI18nKey('validation.required')).toBe(true)
    expect(isI18nKey('auth.errors.invalidCredentials')).toBe(true)
    expect(isI18nKey('common.actions.error')).toBe(true)
    expect(isI18nKey('dashboard.empty.title')).toBe(true)
    expect(isI18nKey('notFound.title')).toBe(true)
  })

  it('rejects raw server messages even when they contain dots', () => {
    expect(isI18nKey('Company already exists.')).toBe(false)
    expect(isI18nKey('User already exists: companyId=abc.123')).toBe(false)
    expect(isI18nKey('street: must not be blank. check input')).toBe(false)
    expect(isI18nKey('request-failed')).toBe(false)
    expect(isI18nKey('')).toBe(false)
  })
})
