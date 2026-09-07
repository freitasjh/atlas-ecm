import { describe, expect, it } from 'vitest'
import { i18n } from '@/i18n'

describe('i18n shell', () => {
  it('resolves pt-BR shell keys', () => {
    const { t } = i18n.global
    expect(t('common.actions.loading')).toBe('Carregando')
    expect(t('auth.login.title')).not.toBe('auth.login.title')
    expect(t('dashboard.empty.title')).not.toBe('dashboard.empty.title')
  })
})
