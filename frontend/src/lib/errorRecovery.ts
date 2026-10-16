/**
 * The recovery a message offers, chosen by the **code** and never by the mere existence of an error
 * (UX-R06).
 *
 * - `retry`: repeating the same request can still succeed. The button is literally "try again", so
 *   the label describes the real action.
 * - `orient`: repeating cannot help. The failure is deterministic — a refused write, a state the
 *   panel never loaded — so the message must already contain the guidance that resolves it. Offering
 *   a retry here teaches the user that the button is decoration.
 * - `escalate`: the failure is the platform's, not the user's. Retrying repeats a request that
 *   cannot succeed, and the only real recovery is an authorized human.
 *
 * One table for every listing that can fail, so the Drive and the ACL panel cannot drift into
 * offering a retry on a deterministic refusal (UX-B83-P1-04). The ACL keys are present here even
 * though the panel still renders its own banner: the codes that decide *which* action is offered are
 * the same, and UX-B83-P2-01 (which retires the panel's unconditional retry) then becomes a one-line
 * change instead of a second table.
 */
export type RecoveryAction = 'retry' | 'orient' | 'escalate'

export const RECOVERY_BY_ERROR_KEY: Readonly<Record<string, RecoveryAction>> = {
  // Drive — the listing and its filters.
  'drive.loadError': 'retry',
  'drive.actionError': 'orient',
  // REQ-A-09: creating a folder is a deterministic POST that already reported why it failed (name
  // conflict, quota, refusal); repeating it unchanged cannot resolve it.
  'drive.createError': 'orient',
  // C1: a separate message, and a separate recovery. The search repeats a GET that a refetch can
  // still answer, so `retry` is right — but rendering the listing's "could not load the Drive" here
  // claimed the folder below had failed too, which is the same conflation the two refs removed.
  'drive.searchError': 'retry',
  // FE-01: the six root keys replace one. All six escalate and NONE retries, and that is not a
  // formality: the listing is a deterministic GET, so a retry repeats a request that cannot succeed
  // until a human repairs the root. What they DO differ on is the step - the screen shows the one
  // that names the cause, via `rootRepairHintKey`, not a generic "check with the administrator",
  // which is false for the provisioning causes and points at the user for the self-caused one.
  'browse.errors.rootMissing': 'escalate',
  'browse.errors.rootInheritanceOpen': 'escalate',
  'browse.errors.rootManageMissing': 'escalate',
  'browse.errors.rootStateUnavailable': 'escalate',
  'browse.errors.rootSeedFailed': 'escalate',
  'browse.errors.rootRepairUnknown': 'escalate',
  'browse.errors.noAccess': 'orient',
  'browse.errors.createBlocked': 'orient',

  // ACL — transient: the read comes back on its own, or the panel already refetched.
  'acl.errors.load': 'retry',
  'acl.errors.unavailable': 'retry',
  'acl.errors.snapshotConflict': 'retry',
  'acl.errors.concurrentRefetched': 'retry',
  'acl.errors.grantConflict': 'retry',
  'acl.errors.indeterminateLevel': 'retry',
  'acl.errors.unrecognizedSubject': 'retry',

  // ACL — deterministic: the same request is refused again, and the message says what to do.
  'acl.errors.save': 'orient',
  'acl.errors.forbidden': 'orient',
  'acl.errors.noAccess': 'orient',
  'acl.errors.nonCanonical': 'orient',
  'acl.errors.levelNotCumulative': 'orient',
  'acl.errors.everyoneConfirmRequired': 'orient',
  'acl.errors.capabilitiesRequired': 'orient',
  'acl.errors.payloadRejected': 'orient',
  'acl.errors.idempotencyConflict': 'orient',
  'acl.errors.lastManage': 'orient',
  'acl.errors.breakRequiresOwnGrant': 'orient',
  // FE-03: the personal area is not shareable — a deterministic refusal. The message already says
  // what to do ("go back to the Drive"), so repeating the identical PUT cannot resolve it.
  'acl.errors.personalNotShareable': 'orient',
  // 🟡-2 (P3+P4 review): the root's EVERYONE baseline is system-owned. Neither the 422 on the replace
  // nor the 409 on the baseline delete repeats itself away, so both are `orient` (the message names
  // the owner and why), never a retry that repeats the identical refusal.
  'acl.errors.rootEveryoneSystemOwned': 'orient',
  'acl.errors.rootBaselineRequired': 'orient',
  'acl.errors.tooMany': 'orient',
  'acl.errors.stateNotLoaded': 'orient',
  'acl.errors.duplicateSubject': 'orient',
}

/**
 * `null` when the key is not a message this table knows — a caller that renders a button for an
 * unmapped error is guessing, and a guessed retry is the defect this table exists to prevent.
 */
export function recoveryForErrorKey(key: string | null | undefined): RecoveryAction | null {
  if (!key) return null
  return RECOVERY_BY_ERROR_KEY[key] ?? null
}

/** `true` when the listing may offer "try again" for this message. */
export function isRetryableErrorKey(key: string | null | undefined): boolean {
  return recoveryForErrorKey(key) === 'retry'
}

/** `true` when the failure is the platform's and the recovery is a human being. */
export function isEscalationErrorKey(key: string | null | undefined): boolean {
  return recoveryForErrorKey(key) === 'escalate'
}
