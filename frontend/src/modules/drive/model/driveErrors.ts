/**
 * A Drive listing failure, described in the two things a screen needs: the message to show and the
 * class of recovery it can honestly offer.
 *
 * The old contract was a single `drive.loadError` for every failure, which is what made the 503
 * non-actionable (UX-B83-P1-04): the message described an HTTP symptom, the only offered action
 * repeated the same GET, and repeating it led to the same 503 forever.
 */

/** The backend's provisioning failure: the tenant's root folder was never created. */
const ROOT_REPAIR_REQUIRED = 'ROOT_REPAIR_REQUIRED'

export interface DriveFailure {
  /** i18n key, or `null` when there is nothing to show (a 401 the interceptor already handled). */
  key: string | null
}

interface HttpLikeError {
  status?: number
  code?: string
  message?: string
  response?: { status?: number; data?: { message?: string; code?: string } | null }
}

/**
 * `ROOT_REPAIR_REQUIRED` arrives as a `BaseException` **message** (`"ROOT_REPAIR_REQUIRED: root is
 * missing; authorized human repair and audit are required"`), not as a `code` field, so the token has
 * to be read out of the message. Substring, not equality: the message is a sentence around the code.
 */
export function isRootRepairRequired(error: unknown): boolean {
  if (typeof error !== 'object' || error === null) return false
  const candidate = error as HttpLikeError
  const code = (candidate.code ?? candidate.response?.data?.code ?? '').toString()
  if (code.includes(ROOT_REPAIR_REQUIRED)) return true
  const message = (candidate.message ?? candidate.response?.data?.message ?? '').toString()
  return message.includes(ROOT_REPAIR_REQUIRED)
}

function statusOf(error: unknown): number {
  if (typeof error !== 'object' || error === null) return 0
  const candidate = error as HttpLikeError
  return candidate.response?.status ?? candidate.status ?? 0
}

/**
 * Maps a listing failure to the message the screen shows.
 *
 * - provisioning (5xx carrying `ROOT_REPAIR_REQUIRED`): the tenant's root was never created. No retry
 *   can create it, and neither can the user — this is `browse.errors.rootRepair`, an infrastructure
 *   answer that escalates.
 * - 403 and 404: the same anti-oracle answer as the ACL panel, and the same string, so a resource
 *   that does not exist and one the user may not see are indistinguishable here too.
 * - everything else, including a 5xx without a provisioning code and a network failure (status 0):
 *   transient, so the load is worth repeating.
 * - 401: `null`. The axios interceptor already cleared the session and redirected; a second message
 *   would be noise on a screen the user is about to leave.
 */
export function driveFailure(error: unknown): DriveFailure {
  const status = statusOf(error)
  if (isRootRepairRequired(error)) return { key: 'browse.errors.rootRepair' }
  if (status === 401) return { key: null }
  if (status === 403 || status === 404) return { key: 'browse.errors.noAccess' }
  return { key: 'drive.loadError' }
}
