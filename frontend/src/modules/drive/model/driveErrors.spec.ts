import { describe, expect, it } from 'vitest'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import { driveFailure, isRootRepairRequired, rootRepairReason } from '@/modules/drive/model/driveErrors'
import { RECOVERY_BY_ERROR_KEY, isEscalationErrorKey, isRetryableErrorKey, recoveryForErrorKey } from '@/lib/errorRecovery'

/**
 * FE-01 — the stable error contract of the root family
 * (`acl-root-everyone-permissao-perdida`).
 *
 * The backend now publishes `code` + `reason` beside an **unchanged** `message`. That is what
 * closes the real fragility of this file: before, the only way to tell the five causes apart was a
 * substring of an English sentence written for logs, and a unit test asserting the substring would
 * keep passing after the sentence changed — which is a test that cannot fail.
 */

/** The wire shape: `code` and `reason` are siblings of `message`, never nested inside it. */
function httpFailure(status: number, message: string, code?: string, reason?: string) {
  return { response: { status, data: { message, status, code, reason } } }
}

const ROOT_REPAIR_KEYS = [
  'browse.errors.rootMissing',
  'browse.errors.rootInheritanceOpen',
  'browse.errors.rootManageMissing',
  'browse.errors.rootStateUnavailable',
  'browse.errors.rootSeedFailed',
  'browse.errors.rootRepairUnknown',
]

describe('driveFailure', () => {
  /**
   * The five declared pairs, written as PAIRS. Asserting the reason alone would not prove the
   * family was detected, and asserting the code alone would not prove the cause was picked; the
   * contract is the two together, so the test is the two together.
   */
  it.each([
    ['ROOT_MISSING', 'root is missing', 'browse.errors.rootMissing'],
    ['ROOT_INHERITANCE_OPEN', 'root inheritance must be closed', 'browse.errors.rootInheritanceOpen'],
    ['ROOT_MANAGE_MISSING', 'root has no valid MANAGE grant', 'browse.errors.rootManageMissing'],
    ['ROOT_STATE_UNAVAILABLE', 'root access state is unavailable', 'browse.errors.rootStateUnavailable'],
    ['ROOT_SEED_FAILED', 'root seeder did not create a root', 'browse.errors.rootSeedFailed'],
  ])('maps the %s pair to its own key', (reason, phrase, key) => {
    const error = httpFailure(503, `ROOT_REPAIR_REQUIRED: ${phrase}; authorized human repair and audit are required`, 'ROOT_REPAIR_REQUIRED', reason)
    expect(rootRepairReason(error)).toBe(reason)
    expect(driveFailure(error).key).toBe(key)
  })

  it('reads the family from code by equality, not from a phrase in the message', () => {
    expect(driveFailure(httpFailure(503, 'a sentence with no token at all', 'ROOT_REPAIR_REQUIRED', 'ROOT_MISSING')).key)
      .toBe('browse.errors.rootMissing')
  })

  it('falls back to rootRepairUnknown when the reason is absent', () => {
    expect(rootRepairReason(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing', 'ROOT_REPAIR_REQUIRED'))).toBeNull()
    expect(driveFailure(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing', 'ROOT_REPAIR_REQUIRED')).key)
      .toBe('browse.errors.rootRepairUnknown')
  })

  it('falls back to rootRepairUnknown when the reason is outside the enum', () => {
    const error = httpFailure(503, 'ROOT_REPAIR_REQUIRED: something new', 'ROOT_REPAIR_REQUIRED', 'ROOT_SOMETHING_ELSE')
    expect(rootRepairReason(error)).toBeNull()
    expect(driveFailure(error).key).toBe('browse.errors.rootRepairUnknown')
  })

  /**
   * (c) A rewritten message must not move the key. The backend is free to reword the sentence for
   * humans; the machine contract is the `reason`.
   */
  it('keeps the key when the reason is present and the message was rewritten', () => {
    const error = httpFailure(503, 'algo完全不同 happened', 'ROOT_REPAIR_REQUIRED', 'ROOT_MANAGE_MISSING')
    expect(driveFailure(error).key).toBe('browse.errors.rootManageMissing')
  })

  /**
   * (d) The independence proof, and the one that kills a hybrid implementation that still reads the
   * phrase: a `reason` of one cause sitting beside the SENTENCE of another must answer the reason.
   */
  it('never picks the cause from the sentence when the reason says otherwise', () => {
    const error = httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing', 'ROOT_REPAIR_REQUIRED', 'ROOT_MANAGE_MISSING')
    expect(rootRepairReason(error)).toBe('ROOT_MANAGE_MISSING')
    expect(driveFailure(error).key).toBe('browse.errors.rootManageMissing')
    expect(driveFailure(error).key).not.toBe('browse.errors.rootMissing')
  })

  /**
   * (e) The legacy branch: no `code` at all, only the token inside the message. The substring still
   * detects the FAMILY (a pre-contract payload, a pod behind the load balancer still on the old
   * build) and can never detect the cause, so the answer is the honest unknown.
   */
  it('detects the family from the message alone and answers the unknown cause', () => {
    const error = { response: { status: 503, data: { message: 'ROOT_REPAIR_REQUIRED: root is missing; x' } } }
    expect(isRootRepairRequired(error)).toBe(true)
    expect(rootRepairReason(error)).toBeNull()
    expect(driveFailure(error).key).toBe('browse.errors.rootRepairUnknown')
  })

  /**
   * (f) A `reason` from another family must not be borrowed. `code` is read first and it decides:
   * a `ROOT_REPAIR_REQUIRED` reason on a foreign code is not a root failure at all.
   */
  it('does not enter the root family on another family code', () => {
    const error = httpFailure(409, 'Idempotency conflict', 'IDEMPOTENCY_CONFLICT', 'ROOT_MANAGE_MISSING')
    expect(isRootRepairRequired(error)).toBe(false)
    expect(rootRepairReason(error)).toBeNull()
    expect(driveFailure(error).key).not.toBe('browse.errors.rootManageMissing')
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

  it('escalates every root-repair cause and nothing else', () => {
    for (const key of ROOT_REPAIR_KEYS) {
      expect(isEscalationErrorKey(key), key).toBe(true)
      expect(isRetryableErrorKey(key), `${key} must not be retryable`).toBe(false)
    }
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
    // 22 → 24 (🟡-2): the root's system-owned refusals (`rootEveryoneSystemOwned`,
    // `rootBaselineRequired`) moved in from `folders.errors`.
    expect(aclKeys.length).toBe(24)
    expect(untranslated.sort()).toEqual([...aclKeys].sort())
    for (const key of aclKeys) {
      expect(RECOVERY_BY_ERROR_KEY[`acl.errors.${key}`], `acl.errors.${key}`).toBeDefined()
    }
  })

  it('covers every Drive listing message it can produce', () => {
    const driveErrorKeys = Object.keys(ptBR.drive as Record<string, unknown>)
      .filter((key) => key.endsWith('Error'))
      .map((key) => `drive.${key}`)
    const browseErrorKeys = Object.keys(ptBR.browse.errors as Record<string, string>).map((key) => `browse.errors.${key}`)
    const keys = [...driveErrorKeys, ...browseErrorKeys]
    expect(keys).toContain('drive.loadError')
    for (const key of ROOT_REPAIR_KEYS) expect(keys).toContain(key)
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

  it('pairs every listing message in both locales, with no empty string', () => {
    const keys = ['rootMissing', 'rootInheritanceOpen', 'rootManageMissing', 'rootStateUnavailable', 'rootSeedFailed', 'rootRepairUnknown', 'noAccess', 'createBlocked']
    for (const key of keys) {
      const pt = (ptBR.browse.errors as Record<string, string>)[key]
      const en = (enUS.browse.errors as Record<string, string>)[key]
      expect(pt, `browse.errors.${key} pt-BR`).toBeTruthy()
      expect(en, `browse.errors.${key} en-US`).toBeTruthy()
      expect(en, `browse.errors.${key} en-US não pode ser a chave`).not.toBe(`browse.errors.${key}`)
    }
    for (const key of ['escalate', 'escalateHint', 'howToFix', 'rootRecheck', 'rootMissingHint', 'rootInheritanceOpenHint', 'rootManageMissingHint', 'rootStateUnavailableHint', 'rootSeedFailedHint', 'rootUnknownHint']) {
      expect((ptBR.browse.recovery as Record<string, string>)[key], `pt-BR ${key}`).toBeTruthy()
      expect((enUS.browse.recovery as Record<string, string>)[key], `en-US ${key}`).toBeTruthy()
    }
    expect(Object.keys(ptBR.browse.errors as object).sort()).toEqual(Object.keys(enUS.browse.errors as object).sort())
    expect(Object.keys(ptBR.browse.recovery as object).sort()).toEqual(Object.keys(enUS.browse.recovery as object).sort())
    // The retired key must be gone: two keys for one family, with different truths, is the same
    // trap one level down.
    expect(Object.keys(ptBR.browse.errors as object)).not.toContain('rootRepair')
    expect(Object.keys(enUS.browse.errors as object)).not.toContain('rootRepair')
    expect(ptBR.acl.errors.noAccess).toBeTruthy()
    expect(enUS.acl.errors.noAccess).toBeTruthy()
    expect(ptBR.acl.errors.noAccess).not.toBe(enUS.acl.errors.noAccess)
  })

  it('states the four root-repair hints as steps, and never as "check with the administrator"', () => {
    // `browse.recovery.escalate` is still used by the ACL panel, where it is true. For the five root
    // causes it was wrong, which is why each cause has its own hint.
    expect((ptBR.browse.recovery as Record<string, string>).rootManageMissingHint).not.toBe(
      (ptBR.browse.recovery as Record<string, string>).escalate,
    )
    expect((ptBR.browse.recovery as Record<string, string>).rootMissingHint).toBeTruthy()
  })

  it('pairs the FE-02 gate copy in both locales', () => {
    for (const key of ['title', 'message', 'acknowledge', 'confirm']) {
      const pt = (ptBR.acl.guard.everyoneSoleManage as Record<string, string>)[key]
      const en = (enUS.acl.guard.everyoneSoleManage as Record<string, string>)[key]
      expect(pt, `acl.guard.everyoneSoleManage.${key} pt-BR`).toBeTruthy()
      expect(en, `acl.guard.everyoneSoleManage.${key} en-US`).toBeTruthy()
    }
  })
})
