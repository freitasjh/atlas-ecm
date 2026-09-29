import { describe, expect, it } from 'vitest'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import { driveFailure, isRootRepairRequired } from '@/modules/drive/model/driveErrors'
import { RECOVERY_BY_ERROR_KEY, isEscalationErrorKey, isRetryableErrorKey, recoveryForErrorKey } from '@/lib/errorRecovery'

function httpFailure(status: number, message: string, code?: string) {
  return { response: { status, data: { message, code } } }
}

describe('driveFailure', () => {
  it('names the provisioning failure instead of the HTTP symptom', () => {
    const failure = driveFailure(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing; authorized human repair and audit are required'))
    expect(failure.key).toBe('browse.errors.rootRepair')
  })

  it('reads the provisioning token from a code field too', () => {
    expect(driveFailure(httpFailure(503, 'anything', 'ROOT_REPAIR_REQUIRED')).key).toBe('browse.errors.rootRepair')
  })

  it('treats a bare 503 as transient', () => {
    expect(driveFailure(httpFailure(503, 'service unavailable')).key).toBe('drive.loadError')
  })

  it('treats a network failure as transient', () => {
    expect(driveFailure(new Error('boom')).key).toBe('drive.loadError')
    expect(driveFailure(undefined).key).toBe('drive.loadError')
  })

  it.each([403, 404])('answers %i with the anti-oracle no-access message', (status) => {
    expect(driveFailure(httpFailure(status, 'not found')).key).toBe('browse.errors.noAccess')
  })

  it('shows nothing for a 401, which the interceptor already handled', () => {
    expect(driveFailure(httpFailure(401, 'unauthorized')).key).toBeNull()
  })

  it('is not fooled by a message that merely mentions the token in another case', () => {
    expect(isRootRepairRequired({ response: { data: { message: 'root_repair_required_hint' } } })).toBe(false)
  })
})

describe('recovery table', () => {
  it('offers a retry only where repeating can resolve the failure', () => {
    expect(isRetryableErrorKey('drive.loadError')).toBe(true)
    expect(isRetryableErrorKey('acl.errors.unavailable')).toBe(true)
    expect(isRetryableErrorKey('acl.errors.lastManage')).toBe(false)
    expect(isRetryableErrorKey('acl.errors.duplicateSubject')).toBe(false)
    expect(isRetryableErrorKey('acl.errors.stateNotLoaded')).toBe(false)
  })

  it('escalates a provisioning failure and nothing else', () => {
    expect(isEscalationErrorKey('browse.errors.rootRepair')).toBe(true)
    expect(isEscalationErrorKey('drive.loadError')).toBe(false)
    expect(recoveryForErrorKey('acl.errors.forbidden')).toBe('orient')
  })

  it('never guesses for a key it does not know', () => {
    expect(recoveryForErrorKey('nope.not.a.key')).toBeNull()
    expect(recoveryForErrorKey(null)).toBeNull()
    expect(recoveryForErrorKey('')).toBeNull()
  })

  /**
   * The table is only "a single source of truth" if it covers every message a screen can actually
   * show. A key missing here means a listing that guesses — and a guessed retry is the defect.
   */
  it('covers every ACL error message, in both locales', () => {
    const aclKeys = Object.keys(ptBR.acl.errors as Record<string, string>)
    const untranslated = Object.keys(enUS.acl.errors as Record<string, string>)
    expect(aclKeys.length).toBe(21)
    expect(untranslated.sort()).toEqual([...aclKeys].sort())
    for (const key of aclKeys) {
      expect(RECOVERY_BY_ERROR_KEY[`acl.errors.${key}`], `acl.errors.${key}`).toBeDefined()
    }
  })

  /**
   * Derived, not enumerated (UX-B83-🟡-4).
   *
   * This list used to be written out by hand, five keys long, while the ACL side above reads
   * `ptBR.acl.errors` and therefore notices a new message the moment it is added. A new
   * `browse.errors.*` — or a new `drive.*` the listing can render — passed silently, and a key the
   * table does not know is exactly what `recoveryForErrorKey` returns `null` for: a listing that
   * guesses. Reading the messages the Drive can actually show closes that gap for good, at the cost of
   * a test that fails when a message is added without a decision — which is the point.
   *
   * `ptBR.drive` and `ptBR.browse` also hold ordinary labels (`title`, `columns.*`, `kinds.*`) and
   * recovery button labels (`browse.recovery.*`), which are not failure messages and must not demand a
   * recovery of their own. The rule is the one the Drive already follows by convention — a failure
   * message under `drive` ends in `Error`, and the ones under `browse` live in `browse.errors` — so a
   * new message added in the right place is picked up without this list being touched.
   */
  it('covers every Drive listing message it can produce', () => {
    const driveErrorKeys = Object.keys(ptBR.drive as Record<string, unknown>)
      .filter((key) => key.endsWith('Error'))
      .map((key) => `drive.${key}`)
    const browseErrorKeys = Object.keys(ptBR.browse.errors as Record<string, string>).map((key) => `browse.errors.${key}`)
    const keys = [...driveErrorKeys, ...browseErrorKeys]
    expect(keys).toContain('drive.loadError')
    expect(keys).toContain('browse.errors.rootRepair')
    for (const key of keys) expect(RECOVERY_BY_ERROR_KEY[key], key).toBeDefined()
  })

  it('has a translated string for every message the recovery table knows', () => {
    for (const key of Object.keys(RECOVERY_BY_ERROR_KEY)) {
      const resolved = key.split('.').reduce<unknown>(
        (node, part) => (typeof node === 'object' && node !== null ? (node as Record<string, unknown>)[part] : undefined),
        ptBR as unknown,
      )
      expect(typeof resolved, `${key} (pt-BR)`).toBe('string')
    }
  })

  /**
   * `en-US` is unreachable in the running app (UX-B83-P2-11: there is no locale switcher), so the
   * narrow layout has never been rendered in English. What can be checked without one is the part
   * that decides whether a longer string breaks a card: no fixed width, no truncation. Both are
   * asserted in `BaseDataTableCompact.spec.ts`; here the copy itself is paired.
   */
  it('pairs every new listing message in both locales, with no empty string', () => {
    const keys = ['rootRepair', 'noAccess', 'createBlocked']
    for (const key of keys) {
      const pt = (ptBR.browse.errors as Record<string, string>)[key]
      const en = (enUS.browse.errors as Record<string, string>)[key]
      expect(pt, `browse.errors.${key} pt-BR`).toBeTruthy()
      expect(en, `browse.errors.${key} en-US`).toBeTruthy()
      expect(en, `browse.errors.${key} en-US não pode ser a chave`).not.toBe(`browse.errors.${key}`)
    }
    for (const key of ['escalate', 'escalateHint']) {
      expect((ptBR.browse.recovery as Record<string, string>)[key], key).toBeTruthy()
      expect((enUS.browse.recovery as Record<string, string>)[key], key).toBeTruthy()
    }
    expect(Object.keys(ptBR.browse.errors as object).sort()).toEqual(Object.keys(enUS.browse.errors as object).sort())
    expect(Object.keys(ptBR.browse.recovery as object).sort()).toEqual(Object.keys(enUS.browse.recovery as object).sort())
    // The anti-oracle copy has to exist in both, and it has to be one sentence covering both statuses.
    expect(ptBR.acl.errors.noAccess).toBeTruthy()
    expect(enUS.acl.errors.noAccess).toBeTruthy()
    expect(ptBR.acl.errors.noAccess).not.toBe(enUS.acl.errors.noAccess)
  })
})
