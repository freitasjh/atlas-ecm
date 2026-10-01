export type AclResourceType = 'folder' | 'document'

export type AclSubjectType = 'USER' | 'GROUP' | 'EVERYONE'

export type AclLevel = 'READ' | 'WRITE' | 'DELETE' | 'MANAGE'

/** Neutral display level for a payload the backend did not describe in terms of `AclLevel`. */
export const ACL_LEVEL_UNKNOWN = 'unknown'

export type AclDisplayLevel = AclLevel | typeof ACL_LEVEL_UNKNOWN

/**
 * The badge variant a level is allowed to take. UX-B83-P2-02: a level is **not** a state, so it
 * never gets a state token. `active` (green), `warning` (amber) and `blocked` (red) mean
 * "published", "attention" and "denied"; painting Leitura green and Gestão red made the widest
 * privilege share its colour with the "Remover" button on the same row, and made the same level
 * green in the table and amber in the modal. The rank lives in typography
 * ({@link aclLevelTypography}) and colour is left to the one binary that cannot be misread — public
 * exposure.
 */
export type AclLevelVariant = 'custom' | 'unknown'

export interface AclGrant {
  id: string
  /** `null` when the payload described no recognized subject type: the row fails closed, never EVERYONE. */
  subjectType: AclSubjectType | null
  subjectUserId?: string | null
  subjectGroupId?: string | null
  subjectLabel?: string | null
  /**
   * Server-derived level. `null` means an explicit "no effective READ"; `'unknown'` means the
   * payload did not describe the level (legacy or unrecognized shape) and the backend is the gate.
   */
  level: AclDisplayLevel | null
  /** Whether the row may be shown: an explicit `null` or an unrecognized level fails closed. */
  visible: boolean
  grantedBy?: string | null
  createdAt?: string | null
}

/** Structured backend warning. Carries a semantic code and a subject type - never PII. */
export interface AclWarning {
  code: string
  subjectType: AclSubjectType | null
}

export const EVERYONE_PUBLIC_EXPOSURE = 'EVERYONE_PUBLIC_EXPOSURE'

export interface AclState {
  resourceType: string
  resourceId: string
  /** `null` when the backend did not say - rendered as a neutral "unknown" badge, never "Explicit". */
  inheritPermissions: boolean | null
  grants: AclGrant[]
  warnings: AclWarning[]
}

/** Canonical grant input: cumulative capabilities only, the legacy `level` shape is never built. */
export interface AclGrantInput {
  subjectType: AclSubjectType
  subjectUserId?: string | null
  subjectGroupId?: string | null
  permissions: AclLevel[]
  confirmPublicExposure?: boolean
}

/** Canonical replace envelope (ADR-018). */
export interface AclReplaceInput {
  idempotencyKey: string
  grants: AclGrantInput[]
}

export interface AclSubjectCandidate {
  id: string
  label: string
}

export const ACL_LEVELS: AclLevel[] = ['READ', 'WRITE', 'DELETE', 'MANAGE']

export const ACL_SUBJECTS: AclSubjectType[] = ['USER', 'GROUP', 'EVERYONE']

const LEVEL_SET: ReadonlySet<string> = new Set<string>(ACL_LEVELS)

const SUBJECT_SET: ReadonlySet<string> = new Set<string>(ACL_SUBJECTS)

export function isAclLevel(value: unknown): value is AclLevel {
  return typeof value === 'string' && LEVEL_SET.has(value)
}

export function isAclSubjectType(value: unknown): value is AclSubjectType {
  return typeof value === 'string' && SUBJECT_SET.has(value)
}

/** Cumulative expansion: `MANAGE` implies `READ`, `WRITE` and `DELETE`. */
export function expandCumulative(level: AclLevel): AclLevel[] {
  return ACL_LEVELS.slice(0, ACL_LEVELS.indexOf(level) + 1)
}

/** Union of the selected levels as an ordered cumulative capability set. */
export function toCumulativePermissions(levels: readonly AclLevel[]): AclLevel[] {
  const selected = new Set<AclLevel>()
  for (const level of levels) {
    for (const expanded of expandCumulative(level)) selected.add(expanded)
  }
  return ACL_LEVELS.filter((level) => selected.has(level))
}

/** The displayed level is never inferred from a payload that did not describe one. */
export function toDisplayLevel(raw: unknown): AclDisplayLevel | null {
  if (raw === null) return null
  if (isAclLevel(raw)) return raw
  return ACL_LEVEL_UNKNOWN
}

/**
 * `undefined`/absent = legacy or indeterminate payload: the backend is the gate, so the row is
 * shown. Explicit `null` = no effective READ: hidden. Unrecognized value: hidden, fail closed.
 */
export function grantVisible(raw: unknown): boolean {
  if (raw === null) return false
  if (raw === undefined) return true
  return isAclLevel(raw)
}

/** Neutral for every recognized level, `unknown` only for a level the payload did not describe. */
export function aclLevelVariant(level: AclDisplayLevel | null | undefined): AclLevelVariant {
  if (isAclLevel(level)) return 'custom'
  return 'unknown'
}

/**
 * The rank, expressed as type treatment instead of colour: the wider the level, the heavier and the
 * more widely tracked the label. A four-step ordinal scale needs no ramp, and this survives a
 * grayscale print and a colour-vision difference, which a green-to-red ramp does not.
 */
export function aclLevelTypography(level: AclDisplayLevel | null | undefined): string {
  if (level === 'MANAGE') return 'font-semibold uppercase tracking-wide'
  if (level === 'DELETE') return 'font-semibold'
  if (level === 'WRITE') return 'font-medium'
  return 'font-normal'
}

export function isExplicitGrant(grant: Pick<AclGrant, 'subjectType'>): boolean {
  return grant.subjectType === 'USER' || grant.subjectType === 'GROUP'
}

export function isEveryoneGrant(grant: Pick<AclGrant, 'subjectType'>): boolean {
  return grant.subjectType === 'EVERYONE'
}

/** An unrecognized subject type is not a subject: the row is hidden and never rewritten. */
export function hasRecognizedSubject(grant: Pick<AclGrant, 'subjectType'>): boolean {
  return isAclSubjectType(grant.subjectType)
}

export function hasExplicitGrants(grants: Pick<AclGrant, 'subjectType'>[]): boolean {
  return grants.some(isExplicitGrant)
}

export function normalizeAclWarning(raw: unknown): AclWarning | null {
  if (typeof raw !== 'object' || raw === null) return null
  const record = raw as Record<string, unknown>
  if (typeof record['code'] !== 'string' || record['code'] === '') return null
  return {
    code: record['code'],
    subjectType: isAclSubjectType(record['subjectType']) ? record['subjectType'] : null,
  }
}

export function normalizeAclGrant(raw: unknown): AclGrant {
  const record = (typeof raw === 'object' && raw !== null ? raw : {}) as Record<string, unknown>
  const subjectType = isAclSubjectType(record['subjectType']) ? record['subjectType'] : null
  return {
    id: typeof record['id'] === 'string' ? record['id'] : '',
    subjectType,
    subjectUserId: (record['subjectUserId'] as string | null | undefined) ?? null,
    subjectGroupId: (record['subjectGroupId'] as string | null | undefined) ?? null,
    subjectLabel: (record['subjectLabel'] as string | null | undefined) ?? null,
    level: toDisplayLevel(record['level']),
    // Failing closed on the subject type matters more than on the level: a row silently typed as
    // EVERYONE would expose the item to the whole company.
    visible: grantVisible(record['level']) && subjectType !== null,
    grantedBy: (record['grantedBy'] as string | null | undefined) ?? null,
    createdAt: (record['createdAt'] as string | null | undefined) ?? null,
  }
}

export function normalizeAclState(data: unknown): AclState {
  const raw = (typeof data === 'object' && data !== null ? data : {}) as Record<string, unknown>
  const grants = Array.isArray(raw['grants']) ? (raw['grants'] as unknown[]).map(normalizeAclGrant) : []
  const warnings = Array.isArray(raw['warnings'])
    ? (raw['warnings'] as unknown[]).map(normalizeAclWarning).filter((w): w is AclWarning => w !== null)
    : []
  const inherit = raw['inheritPermissions']
  return {
    resourceType: typeof raw['resourceType'] === 'string' ? raw['resourceType'] : '',
    resourceId: typeof raw['resourceId'] === 'string' ? raw['resourceId'] : '',
    inheritPermissions: typeof inherit === 'boolean' ? inherit : null,
    grants,
    warnings,
  }
}

export function visibleGrants(grants: readonly AclGrant[]): AclGrant[] {
  return grants.filter((grant) => grant.visible)
}

export function hasEveryonePublicExposure(warnings: readonly AclWarning[]): boolean {
  return warnings.some((warning) => warning.code === EVERYONE_PUBLIC_EXPOSURE)
}

/**
 * FE-02 (`acl-root-everyone-permissao-perdida`) — `true` when EVERYONE would be the ONLY holder of
 * MANAGE in the payload the panel is about to send.
 *
 * <p>Why the result and not the row: the dangerous case is the MERGE. A root can already carry
 * `EVERYONE MANAGE` beside an admin's `MANAGE`; the user opens the admin's row, lowers it to Read,
 * and the aggregate leaves EVERYONE as the only carrier — which locks every content endpoint of the
 * tenant, for everybody, including whoever pressed save. `GrantFormModal` only ever sees the one row
 * being edited, so it cannot see this. That is why the predicate takes the whole payload.</p>
 *
 * <p>Pure, and in the model rather than in a component: `saveGrants` is the single path to the
 * machine, and an invariant that lived in a component would be bypassed by the first new caller.</p>
 *
 * <p>`GROUP` counts as identifiable, exactly as the backend's readiness query counts an active
 * `subject_group_id`. An empty payload is `false` — it carries no EVERYONE at all, and refusing it
 * here would duplicate (and pre-empt) the closed-node guard that already owns that case.</p>
 */
export function soleManagerIsEveryone(inputs: readonly AclGrantInput[]): boolean {
  let everyoneManages = false
  for (const input of inputs) {
    if (!toCumulativePermissions(input.permissions ?? []).includes('MANAGE')) continue
    if (input.subjectType === 'EVERYONE') {
      everyoneManages = true
      continue
    }
    // A USER or a GROUP carrying MANAGE: the payload keeps an identifiable carrier, so the
    // EVERYONE exposure is severe but not a lockout. The panel still warns, via the server-side
    // EVERYONE_PUBLIC_EXPOSURE banner.
    return false
  }
  return everyoneManages
}

/** Identity of a subject in a replace payload: type plus the id that type is addressed by. */
export function subjectKey(input: Pick<AclGrantInput, 'subjectType' | 'subjectUserId' | 'subjectGroupId'>): string {
  if (input.subjectType === 'USER') return `USER:${input.subjectUserId ?? ''}`
  if (input.subjectType === 'GROUP') return `GROUP:${input.subjectGroupId ?? ''}`
  return 'EVERYONE:'
}

function indexBySubject(inputs: readonly AclGrantInput[]): Map<string, AclGrantInput> {
  const seen = new Map<string, AclGrantInput>()
  for (const input of inputs) {
    const key = subjectKey(input)
    if (!seen.has(key)) seen.set(key, input)
  }
  return seen
}

/** First occurrence wins, mirroring the backend rejection order. */
export function dedupeGrantInputs(inputs: readonly AclGrantInput[]): AclGrantInput[] {
  return [...indexBySubject(inputs).values()]
}

/** `true` when the replace would be rejected as a duplicate subject (ADR-018 semantic 422). */
export function hasDuplicateSubjects(inputs: readonly AclGrantInput[]): boolean {
  return indexBySubject(inputs).size !== inputs.length
}
