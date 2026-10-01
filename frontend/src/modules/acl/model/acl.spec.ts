import { describe, expect, it } from 'vitest'
import {
  ACL_LEVELS,
  ACL_SUBJECTS,
  aclLevelVariant,
  dedupeGrantInputs,
  expandCumulative,
  hasDuplicateSubjects,
  hasEveryonePublicExposure,
  hasRecognizedSubject,
  isEveryoneGrant,
  isExplicitGrant,
  normalizeAclGrant,
  normalizeAclState,
  normalizeAclWarning,
  soleManagerIsEveryone,
  subjectKey,
  toCumulativePermissions,
  visibleGrants,
  type AclGrant,
  type AclGrantInput,
} from '@/modules/acl/model/acl'

function rawGrant(level: unknown): Record<string, unknown> {
  return { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level }
}

describe('acl model - levels', () => {
  it('expands a level into its cumulative capability set', () => {
    expect(expandCumulative('READ')).toEqual(['READ'])
    expect(expandCumulative('WRITE')).toEqual(['READ', 'WRITE'])
    expect(expandCumulative('DELETE')).toEqual(['READ', 'WRITE', 'DELETE'])
    expect(expandCumulative('MANAGE')).toEqual(['READ', 'WRITE', 'DELETE', 'MANAGE'])
  })

  it('unions selections into an ordered cumulative payload without isolated levels', () => {
    expect(toCumulativePermissions(['MANAGE', 'READ'])).toEqual(['READ', 'WRITE', 'DELETE', 'MANAGE'])
    expect(toCumulativePermissions(['WRITE', 'DELETE'])).toEqual(['READ', 'WRITE', 'DELETE'])
    expect(toCumulativePermissions([])).toEqual([])
  })

  it('never reports a legacy isolated level as canonical', () => {
    for (const level of ACL_LEVELS) {
      expect(toCumulativePermissions([level])).toEqual(expandCumulative(level))
    }
  })

  it('maps an unrecognized level to a neutral unknown badge, never MANAGE', () => {
    const grant = normalizeAclGrant(rawGrant('SUPERUSER'))
    expect(grant.level).toBe('unknown')
    expect(aclLevelVariant(grant.level)).toBe('unknown')
    expect(ACL_LEVELS).toEqual(['READ', 'WRITE', 'DELETE', 'MANAGE'])
    expect(ACL_SUBJECTS).toEqual(['USER', 'GROUP', 'EVERYONE'])
  })
})

describe('acl model - null/undefined defense', () => {
  it('treats an absent level as indeterminate and keeps the row visible', () => {
    const grant = normalizeAclGrant(rawGrant(undefined))
    expect(grant.level).toBe('unknown')
    expect(grant.visible).toBe(true)
  })

  it('treats an explicit null level as no READ and hides the row', () => {
    const grant = normalizeAclGrant(rawGrant(null))
    expect(grant.level).toBeNull()
    expect(grant.visible).toBe(false)
  })

  it('fails closed on an invalid level string', () => {
    expect(normalizeAclGrant(rawGrant('WRITE_X')).visible).toBe(false)
    expect(normalizeAclGrant(rawGrant(42)).visible).toBe(false)
    expect(normalizeAclGrant(rawGrant({})).visible).toBe(false)
  })

  it('keeps a valid level visible, on a neutral badge', () => {
    const grant = normalizeAclGrant(rawGrant('MANAGE'))
    expect(grant.level).toBe('MANAGE')
    expect(grant.visible).toBe(true)
    // UX-B83-P2-02: a level is not a state, so no level takes a state token. The rank is carried by
    // `aclLevelTypography`, asserted in `AclPanelLevelBadge.spec.ts`.
    expect(aclLevelVariant('MANAGE')).toBe('custom')
  })

  it('filters hidden grants out of the visible set', () => {
    const grants = [
      normalizeAclGrant(rawGrant('READ')),
      normalizeAclGrant(rawGrant(null)),
      normalizeAclGrant(rawGrant('NOPE')),
    ]
    expect(visibleGrants(grants)).toHaveLength(1)
  })

  it('normalizes inheritPermissions to boolean|null and never coerces absence to false', () => {
    expect(normalizeAclState({ inheritPermissions: true }).inheritPermissions).toBe(true)
    expect(normalizeAclState({ inheritPermissions: false }).inheritPermissions).toBe(false)
    expect(normalizeAclState({}).inheritPermissions).toBeNull()
    expect(normalizeAclState({ inheritPermissions: 'yes' }).inheritPermissions).toBeNull()
  })
})

describe('acl model - warnings', () => {
  it('keeps code and subject type only, dropping anything else', () => {
    const warning = normalizeAclWarning({ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE', label: 'Ana' })
    expect(warning).toEqual({ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' })
  })

  it('rejects warnings without a string code', () => {
    expect(normalizeAclWarning({ subjectType: 'EVERYONE' })).toBeNull()
    expect(normalizeAclWarning(null)).toBeNull()
    expect(normalizeAclWarning('EVERYONE_PUBLIC_EXPOSURE')).toBeNull()
  })

  it('normalizes an unknown subject type to null instead of leaking it', () => {
    expect(normalizeAclWarning({ code: 'X', subjectType: 'TERROR' })).toEqual({ code: 'X', subjectType: null })
  })

  it('detects the EVERYONE public exposure warning', () => {
    const state = normalizeAclState({
      grants: [],
      warnings: [{ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' }],
    })
    expect(state.warnings).toHaveLength(1)
    expect(hasEveryonePublicExposure(state.warnings)).toBe(true)
    expect(hasEveryonePublicExposure([])).toBe(false)
  })

  it('drops a non-array warnings field and a non-array grants field', () => {
    const state = normalizeAclState({ grants: 'nope', warnings: { code: 'X' } })
    expect(state.grants).toEqual([])
    expect(state.warnings).toEqual([])
  })
})

describe('acl model - grants', () => {
  it('recognizes EVERYONE and explicit subjects', () => {
    const everyone: AclGrant = normalizeAclGrant({
      id: 'g2',
      subjectType: 'EVERYONE',
      subjectUserId: null,
      subjectGroupId: null,
      subjectLabel: null,
      level: 'READ',
    })
    expect(isEveryoneGrant(everyone)).toBe(true)
    expect(isExplicitGrant(everyone)).toBe(false)
    expect(isEveryoneGrant(normalizeAclGrant(rawGrant('READ')))).toBe(false)
  })
})

describe('acl model - unrecognized subject fails closed', () => {
  it('never defaults an unrecognized subjectType to EVERYONE', () => {
    for (const value of ['SUPERUSER', '', 'user', 42, null, undefined, {}]) {
      const grant = normalizeAclGrant({ ...rawGrant('READ'), subjectType: value })
      expect(grant.subjectType).not.toBe('EVERYONE')
      expect(isEveryoneGrant(grant)).toBe(false)
    }
    expect(normalizeAclGrant({ ...rawGrant('READ'), subjectType: 'SUPERUSER' }).subjectType).toBeNull()
  })

  it('hides the row even when the level is a valid READ', () => {
    const grant = normalizeAclGrant({ ...rawGrant('READ'), subjectType: 'TERROR' })
    expect(grant.visible).toBe(false)
    expect(grant.level).toBe('READ')
    expect(hasRecognizedSubject(grant)).toBe(false)
    expect(visibleGrants([grant])).toHaveLength(0)
  })

  it('keeps a recognized subject visible and not everybody', () => {
    const grant = normalizeAclGrant(rawGrant('READ'))
    expect(grant.subjectType).toBe('USER')
    expect(grant.visible).toBe(true)
    expect(hasRecognizedSubject(grant)).toBe(true)
  })
})

describe('acl model - duplicate subjects', () => {
  const ana: AclGrantInput = { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ'] }
  const anaEscalated: AclGrantInput = { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ', 'WRITE'] }
  const bia: AclGrantInput = { subjectType: 'USER', subjectUserId: 'u2', subjectGroupId: null, permissions: ['READ'] }
  const finance: AclGrantInput = { subjectType: 'GROUP', subjectGroupId: 'gr1', subjectUserId: null, permissions: ['READ'] }
  const everyone: AclGrantInput = { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ'] }

  it('keys a subject by type plus the id that type is addressed by', () => {
    expect(subjectKey(ana)).toBe('USER:u1')
    expect(subjectKey(finance)).toBe('GROUP:gr1')
    expect(subjectKey(everyone)).toBe('EVERYONE:')
    expect(subjectKey({ subjectType: 'USER', subjectUserId: 'u1' })).not.toBe(subjectKey(finance))
  })

  it('detects the duplicate the backend rejects as ACL_DUPLICATE_SUBJECT', () => {
    expect(hasDuplicateSubjects([ana, bia, finance, everyone])).toBe(false)
    expect(hasDuplicateSubjects([ana, anaEscalated])).toBe(true)
    expect(hasDuplicateSubjects([finance, { ...finance }])).toBe(true)
    expect(hasDuplicateSubjects([everyone, { ...everyone }])).toBe(true)
    expect(hasDuplicateSubjects([ana, { ...ana, subjectUserId: 'u2' }])).toBe(false)
  })

  it('keeps the first occurrence, never merging the two conflicting grants', () => {
    expect(dedupeGrantInputs([ana, anaEscalated, bia])).toEqual([ana, bia])
    expect(dedupeGrantInputs([anaEscalated, ana])).toEqual([anaEscalated])
    expect(dedupeGrantInputs([])).toEqual([])
  })
})

/**
 * FE-02 (`acl-root-everyone-permissao-perdida`) — the pure predicate behind the panel's gate.
 *
 * The bug was that `EVERYONE` may carry `MANAGE` on the tenant root as long as it is not the ONLY
 * carrier; the panel could assemble exactly that payload because nothing in the form looked at the
 * RESULT of the merge. So the predicate lives in the model, is pure, and is tested here directly —
 * an invariant that only existed inside a component would break on the first new caller.
 */
describe('acl model - soleManagerIsEveryone', () => {
  const anaManage: AclGrantInput = { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ', 'WRITE', 'DELETE', 'MANAGE'] }
  const biaManage: AclGrantInput = { subjectType: 'USER', subjectUserId: 'u2', subjectGroupId: null, permissions: ['READ', 'WRITE', 'DELETE', 'MANAGE'] }
  const anaRead: AclGrantInput = { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ'] }
  const groupManage: AclGrantInput = { subjectType: 'GROUP', subjectGroupId: 'gr1', subjectUserId: null, permissions: ['READ', 'WRITE', 'DELETE', 'MANAGE'] }
  const everyoneRead: AclGrantInput = { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ'] }
  const everyoneManage: AclGrantInput = { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ', 'WRITE', 'DELETE', 'MANAGE'] }

  it('is true only when EVERYONE is the sole MANAGE carrier', () => {
    expect(soleManagerIsEveryone([everyoneManage])).toBe(true)
    expect(soleManagerIsEveryone([everyoneManage, anaRead])).toBe(true)
    // A second identifiable MANAGE is what makes EVERYONE *not* the only carrier - the exact
    // condition BE-01c accepts, and the reason the rule is "never the ONLY one" and not "never".
    expect(soleManagerIsEveryone([everyoneManage, biaManage])).toBe(false)
  })

  it('is false when an identifiable subject also carries MANAGE', () => {
    expect(soleManagerIsEveryone([everyoneManage, anaManage])).toBe(false)
    expect(soleManagerIsEveryone([everyoneManage, groupManage])).toBe(false)
  })

  it('is false when EVERYONE does not carry MANAGE at all', () => {
    expect(soleManagerIsEveryone([everyoneRead])).toBe(false)
    expect(soleManagerIsEveryone([everyoneRead, anaManage])).toBe(false)
    expect(soleManagerIsEveryone([anaManage])).toBe(false)
  })

  it('is false for an empty payload, which carries no EVERYONE at all', () => {
    expect(soleManagerIsEveryone([])).toBe(false)
  })

  /**
   * `MANAGE` is cumulative, so a level list that only names `READ` still has to be read through
   * `toCumulativePermissions` — a payload can never smuggle MANAGE past the predicate by listing
   * the levels out of order or by naming a subset.
   */
  it('reads the level through the cumulative expansion', () => {
    expect(soleManagerIsEveryone([{ ...everyoneManage, permissions: ['MANAGE'] }])).toBe(true)
    expect(soleManagerIsEveryone([{ ...everyoneManage, permissions: [] }])).toBe(false)
    expect(soleManagerIsEveryone([{ ...everyoneRead, permissions: ['READ'] }])).toBe(false)
  })

  it('treats a GROUP as an identifiable subject, exactly as the backend does', () => {
    expect(soleManagerIsEveryone([everyoneManage, groupManage])).toBe(false)
    expect(soleManagerIsEveryone([groupManage])).toBe(false)
  })
})
