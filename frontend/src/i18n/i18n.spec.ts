import { describe, expect, it } from 'vitest'
import { i18n } from '@/i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'

describe('i18n shell', () => {
  it('resolves pt-BR shell keys', () => {
    const { t } = i18n.global
    expect(t('common.actions.loading')).toBe('Carregando')
    expect(t('auth.login.title')).not.toBe('auth.login.title')
    expect(t('dashboard.empty.title')).not.toBe('dashboard.empty.title')
  })

  it('keeps folders at top level in en-US (no nesting under auth.login.features)', () => {
    expect(enUS.auth.login.features as Record<string, unknown>).not.toHaveProperty('folders')
    expect(enUS.folders.title).toBe('Folders')
    expect(enUS.folders.tree.label).toBe('Folder tree')
    expect(enUS.folders.errors.FOLDER_NAME_CONFLICT).toBeTruthy()
  })

  it('keeps login brand bullets in both locales', () => {
    for (const messages of [ptBR, enUS]) {
      expect(messages.auth.login.features.companies.title).toBeTruthy()
      expect(messages.auth.login.features.security.title).toBeTruthy()
      expect(messages.auth.login.features.documents.title).toBeTruthy()
    }
  })

  it('keeps drive breadcrumb back key and drops unused browse/drive subtitle keys', () => {
    for (const messages of [ptBR, enUS]) {
      const drive = messages.drive as Record<string, unknown>
      const breadcrumb = drive.breadcrumb as Record<string, unknown>
      expect(breadcrumb.back).toBeTruthy()
      expect(drive).not.toHaveProperty('subtitle')
      expect(messages.browse as Record<string, unknown>).not.toHaveProperty('title')
    }
  })

  it('keeps top-level key parity between locales', () => {
    expect(Object.keys(enUS).sort()).toEqual(Object.keys(ptBR).sort())
  })

  it('keeps deep key parity inside acl between locales', () => {
    expect(flatten(enUS.acl).sort()).toEqual(flatten(ptBR.acl).sort())
  })

  it('translates every acl error key used by mapAclErrorCode', () => {
    const required = [
      'load',
      'save',
      'forbidden',
      'noAccess',
      'nonCanonical',
      'levelNotCumulative',
      'everyoneConfirmRequired',
      'capabilitiesRequired',
      'payloadRejected',
      'idempotencyConflict',
      'snapshotConflict',
      'lastManage',
      'concurrentRefetched',
      'tooMany',
      'duplicateSubject',
      'unrecognizedSubject',
      'unavailable',
      'indeterminateLevel',
    ]
    for (const key of required) {
      expect(ptBR.acl.errors[key as keyof typeof ptBR.acl.errors]).toBeTruthy()
      expect(enUS.acl.errors[key as keyof typeof enUS.acl.errors]).toBeTruthy()
    }
    expect(ptBR.acl.errors).not.toHaveProperty('notFound')
    expect(enUS.acl.errors).not.toHaveProperty('notFound')
  })

  it('names EVERYONE as the whole company in both locales', () => {
    expect(ptBR.acl.subjects.EVERYONE).toBe('Toda a empresa')
    expect(enUS.acl.subjects.EVERYONE).toBe('Everyone in this company')
  })

  it('names an unrecognized subject without borrowing the EVERYONE copy', () => {
    for (const messages of [ptBR, enUS]) {
      expect(messages.acl.subjects.unknown).toBeTruthy()
      expect(messages.acl.subjects.unknown).not.toBe(messages.acl.subjects.EVERYONE)
    }
  })

  it('has the EVERYONE warning, marker and toast copy in both locales', () => {
    for (const messages of [ptBR, enUS]) {
      expect(messages.acl.warnings.everyonePublicExposure).toBeTruthy()
      expect(messages.acl.warnings.everyoneMarkerLabel).toBeTruthy()
      expect(messages.acl.toasts.everyoneExposure).toBeTruthy()
      expect(messages.acl.form.everyoneHint).toBeTruthy()
      expect(messages.acl.form.everyoneConfirm).toBeTruthy()
      expect(messages.acl.form.everyoneConfirmRequired).toBeTruthy()
      expect(messages.acl.form.everyoneDanger).toBeTruthy()
      expect(messages.acl.form.levelIncluded).toContain('{levels}')
      expect(messages.acl.form.levelGroupLabel).toBeTruthy()
    }
  })

  it('keeps a neutral unknown copy for an undetermined level and inheritance', () => {
    for (const messages of [ptBR, enUS]) {
      expect(messages.acl.levels.unknown).not.toBe(messages.acl.levels.MANAGE)
      expect(messages.acl.inheritance.unknownBadge).toBeTruthy()
      expect(messages.acl.inheritance.hintUnknown).toBeTruthy()
    }
  })
})

function flatten(node: unknown, prefix = ''): string[] {
  if (typeof node !== 'object' || node === null) return [prefix]
  return Object.entries(node as Record<string, unknown>).flatMap(([key, value]) =>
    flatten(value, prefix === '' ? key : `${prefix}.${key}`),
  )
}
