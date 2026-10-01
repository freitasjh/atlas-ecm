/**
 * A Drive listing failure, described in the two things a screen needs: the message to show and the
 * class of recovery it can honestly offer.
 *
 * The old contract was a single `drive.loadError` for every failure, which is what made the 503
 * non-actionable (UX-B83-P1-04): the message described an HTTP symptom, the only offered action
 * repeated the same GET, and repeating it led to the same 503 forever.
 *
 * FE-01 (`acl-root-everyone-permissao-perdida`) replaced the single `browse.errors.rootRepair` with
 * one key per CAUSE. That message was not just vague, it was factually wrong: it said the tenant's
 * root "was never created", and in the bug that produced this work the root existed, was closed, and
 * was missing a MANAGE of a person — a change the reader had just made itself.
 */

/** The machine family. The backend publishes it as an exact `code`; the substring is the legacy probe. */
const ROOT_REPAIR_REQUIRED = 'ROOT_REPAIR_REQUIRED'

/**
 * The five causes the backend declares, as a CLOSED set. A value outside it is not a cause the system
 * knows, and the honest answer to "which cause" is then "unknown" — never the closest match, and
 * never the sentence in the message.
 */
export type RootRepairReason =
  | 'ROOT_MISSING'
  | 'ROOT_INHERITANCE_OPEN'
  | 'ROOT_MANAGE_MISSING'
  | 'ROOT_STATE_UNAVAILABLE'
  | 'ROOT_SEED_FAILED'

/**
 * `rootRepairUnknown` is the key of the UNKNOWN cause, not a seventh cause invented to catch
 * something. It is what a payload with no `reason`, or with one this build does not know, degrades
 * to on purpose: the alternative is a new backend reason silently rendering yesterday's text, which
 * is the exact defect this mapping exists to remove.
 */
const ROOT_REPAIR_REASON_KEYS: Readonly<Record<RootRepairReason, string>> = {
  ROOT_MISSING: 'browse.errors.rootMissing',
  ROOT_INHERITANCE_OPEN: 'browse.errors.rootInheritanceOpen',
  ROOT_MANAGE_MISSING: 'browse.errors.rootManageMissing',
  ROOT_STATE_UNAVAILABLE: 'browse.errors.rootStateUnavailable',
  ROOT_SEED_FAILED: 'browse.errors.rootSeedFailed',
}

const UNKNOWN_ROOT_REPAIR_KEY = 'browse.errors.rootRepairUnknown'

export interface DriveFailure {
  /** i18n key, or `null` when there is nothing to show (a 401 the interceptor already handled). */
  key: string | null
}

interface ErrorResponse {
  message?: string
  code?: string
  reason?: string
}

interface HttpLikeError {
  status?: number
  code?: string
  reason?: string
  message?: string
  response?: { status?: number; data?: ErrorResponse | null } | null
}

function dataOf(error: unknown): ErrorResponse | null {
  if (typeof error !== 'object' || error === null) return null
  const candidate = error as HttpLikeError
  return candidate.response?.data ?? null
}

function codeOf(error: unknown): string {
  if (typeof error !== 'object' || error === null) return ''
  const candidate = error as HttpLikeError
  return (candidate.code ?? dataOf(error)?.code ?? '').toString()
}

function reasonOf(error: unknown): string {
  if (typeof error !== 'object' || error === null) return ''
  const candidate = error as HttpLikeError
  return (candidate.reason ?? dataOf(error)?.reason ?? '').toString()
}

function messageOf(error: unknown): string {
  if (typeof error !== 'object' || error === null) return ''
  const candidate = error as HttpLikeError
  return (candidate.message ?? dataOf(error)?.message ?? '').toString()
}

/**
 * `isRootRepairRequired` answers the FAMILY, never the cause.
 *
 * - `code` is read FIRST, by equality. It is the contract, and a `reason` riding on a foreign code
 *   belongs to a different family that happens to talk about roots.
 * - the substring in `message` is a **family probe for pre-contract payloads only** — a pod behind
 *   the load balancer still on the previous build, a rolling deploy mid-flight. It is kept on
 *   purpose and it is not enough to become incidental: the `code` now exists, so this is not the
 *   legacy path, it is the compatibility floor. Removing it would make a 503 without a `code` fall
 *   through to `drive.loadError` — which is a `retry` — on a deterministic GET, exactly what
 *   `errorRecovery.ts` forbids. If the backend ever drops the token from the message, this has to be
 *   revisited deliberately, not tidied away.
 *
 * Picking the CAUSE is `rootRepairReason`'s job, and it reads `reason` only — in no branch, ever.
 */
export function isRootRepairRequired(error: unknown): boolean {
  if (typeof error !== 'object' || error === null) return false
  if (codeOf(error) === ROOT_REPAIR_REQUIRED) return true
  return messageOf(error).includes(ROOT_REPAIR_REQUIRED)
}

/**
 * The declared cause, or `null` when it cannot be known. `null` covers three different situations
 * that all deserve the same honest answer: a payload with no `reason`, a `reason` outside the enum,
 * and a payload that is not a root failure at all.
 */
export function rootRepairReason(error: unknown): RootRepairReason | null {
  if (!isRootRepairRequired(error)) return null
  const reason = reasonOf(error)
  return Object.prototype.hasOwnProperty.call(ROOT_REPAIR_REASON_KEYS, reason)
    ? (reason as RootRepairReason)
    : null
}

function statusOf(error: unknown): number {
  if (typeof error !== 'object' || error === null) return 0
  const candidate = error as HttpLikeError
  return candidate.response?.status ?? candidate.status ?? 0
}

/**
 * Maps a listing failure to the message the screen shows.
 *
 * - the root family: one key per declared cause, and the honest unknown for anything else. None of
 *   them is retryable — the GET is deterministic until a human repairs the root — so all of them
 *   escalate, and the screen's step is `browse.recovery.howToFix` + the cause's own hint.
 * - 403 and 404: the same anti-oracle answer as the ACL panel, and the same string, so a resource
 *   that does not exist and one the user may not see are indistinguishable here too.
 * - everything else, including a 5xx without a provisioning code and a network failure (status 0):
 *   transient, so the load is worth repeating.
 * - 401: `null`. The axios interceptor already cleared the session and redirected; a second message
 *   would be noise on a screen the user is about to leave.
 */
export function driveFailure(error: unknown): DriveFailure {
  if (isRootRepairRequired(error)) {
    const reason = rootRepairReason(error)
    return { key: (reason && ROOT_REPAIR_REASON_KEYS[reason]) || UNKNOWN_ROOT_REPAIR_KEY }
  }
  const status = statusOf(error)
  if (status === 401) return { key: null }
  if (status === 403 || status === 404) return { key: 'browse.errors.noAccess' }
  return { key: 'drive.loadError' }
}

/** The step that resolves this exact cause, or the honest unknown step. Never a generic one. */
export function rootRepairHintKey(key: string | null | undefined): string {
  switch (key) {
    case 'browse.errors.rootMissing':
      return 'browse.recovery.rootMissingHint'
    case 'browse.errors.rootInheritanceOpen':
      return 'browse.recovery.rootInheritanceOpenHint'
    case 'browse.errors.rootManageMissing':
      return 'browse.recovery.rootManageMissingHint'
    case 'browse.errors.rootStateUnavailable':
      return 'browse.recovery.rootStateUnavailableHint'
    case 'browse.errors.rootSeedFailed':
      return 'browse.recovery.rootSeedFailedHint'
    case UNKNOWN_ROOT_REPAIR_KEY:
      return 'browse.recovery.rootUnknownHint'
    default:
      return 'browse.recovery.escalateHint'
  }
}
