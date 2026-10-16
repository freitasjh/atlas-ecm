import { http } from '@/lib/axios'
import {
  normalizeAclState,
  type AclGrantInput,
  type AclReplaceInput,
  type AclResourceType,
  type AclState,
} from '@/modules/acl/model/acl'

/** Operation the failure belongs to, used only as a last-resort fallback message. */
export type AclOperation = 'load' | 'save'

export class AclApiError extends Error {
  readonly status: number
  readonly code?: string

  constructor(status: number, message: string, code?: string) {
    super(message)
    this.name = 'AclApiError'
    this.status = status
    this.code = code
  }
}

interface ErrorResponse {
  status?: number
  data?: { message?: string; code?: string } | null
}

export function toAclError(error: unknown): AclApiError {
  const response = (error as { response?: ErrorResponse }).response
  return new AclApiError(
    response?.status ?? 0,
    (response?.data?.message ?? 'request-failed') as string,
    response?.data?.code,
  )
}

/**
 * The backend sends the machine code in two different shapes. `AclPayloadException` and
 * `AclSemanticException` get a dedicated `code()` body; every other `BaseException`
 * (`InheritanceRequiresOwnGrantException`, `AclSnapshotChangedException`, `GrantConflictException`)
 * goes through `handleBase`, which answers `{message, status}` only - the *message* is the code.
 */
const MACHINE_CODE = /^[A-Z][A-Z0-9_]*$/

/** The backend machine code for a failure, or `''` when the payload carries none. */
export function aclMachineCode(error: AclApiError): string {
  const code = (error.code ?? '').trim()
  if (code !== '') return code
  const message = (error.message ?? '').trim()
  return MACHINE_CODE.test(message) ? message : ''
}

/** Semantic backend code to i18n key. The status is only a fallback - the code always wins. */
export const ACL_ERROR_BY_CODE: Readonly<Record<string, string>> = {
  ACL_NON_CANONICAL_PAYLOAD: 'acl.errors.nonCanonical',
  ACL_LEVEL_NOT_CUMULATIVE: 'acl.errors.levelNotCumulative',
  EVERYONE_CONFIRMATION_REQUIRED: 'acl.errors.everyoneConfirmRequired',
  ACL_DUPLICATE_SUBJECT: 'acl.errors.duplicateSubject',
  ACL_TOO_MANY_GRANTS: 'acl.errors.tooMany',
  ACL_IDEMPOTENCY_KEY_REQUIRED: 'acl.errors.payloadRejected',
  ACL_PERMISSIONS_REQUIRED: 'acl.errors.capabilitiesRequired',
  IDEMPOTENCY_KEY_REUSED: 'acl.errors.idempotencyConflict',
  LAST_MANAGE_REQUIRED: 'acl.errors.lastManage',
  INHERITANCE_REQUIRES_OWN_GRANT: 'acl.errors.breakRequiresOwnGrant',
  ACL_SNAPSHOT_CHANGED: 'acl.errors.snapshotConflict',
  // FE-03 (ADR-022 rev.3, C4): the owner tried to grant on the personal area — a deterministic 403
  // policy refusal with its own honest message and an `orient` recovery, not the generic `forbidden`.
  PERSONAL_FOLDER_NOT_SHAREABLE: 'acl.errors.personalNotShareable',
  // 🟡-2 (P3+P4 review): the two system-owned root refusals travel on the ACL PUT/DELETE and are
  // rendered by the panel, so their copy lives under `acl.errors` — the old `folders.errors` key was
  // in a namespace this path never reaches. `ROOT_EVERYONE_IS_SYSTEM_OWNED` is a 422 on the replace;
  // `ROOT_BASELINE_REQUIRED` is a 409 on the delete of the root's baseline grant (ADR-024).
  ROOT_EVERYONE_IS_SYSTEM_OWNED: 'acl.errors.rootEveryoneSystemOwned',
  ROOT_BASELINE_REQUIRED: 'acl.errors.rootBaselineRequired',
}
// Every entry above is a constant copied from an exception class. Codes that never existed on the
// server were removed because a fictive code is reachable only by a wrong test: TOO_MANY_GRANTS (the
// real one is ACL_TOO_MANY_GRANTS), LAST_MANAGE (LastManageRequiredException), GRANT_NOT_FOUND (the
// anti-oracle 404 body carries no code at all), ACL_SNAPSHOT_CONFLICT/ACL_SNAPSHOT_STALE,
// VERSION_CONFLICT.

/** Codes that mean "the ACL moved under you" - the panel refetches instead of showing a dead end. */
export const ACL_CONCURRENCY_CODES: ReadonlySet<string> = new Set(['ACL_SNAPSHOT_CHANGED'])

/** Coded 409s that are not a generic grant conflict and must keep their own message. */
const ACL_CODED_409: ReadonlySet<string> = new Set(['LAST_MANAGE_REQUIRED', 'IDEMPOTENCY_KEY_REUSED', 'ROOT_BASELINE_REQUIRED'])

export function isAclConcurrencyError(error: AclApiError): boolean {
  const code = aclMachineCode(error)
  return code !== '' && ACL_CONCURRENCY_CODES.has(code)
}

/**
 * A real `409` that carries no coded conflict: `GrantConflictException` answers 409 with a free
 * message. Someone else changed the grants, so the panel refetches instead of showing a dead end.
 */
export function isAclGrantConflict(error: AclApiError): boolean {
  return error.status === 409 && !ACL_CODED_409.has(aclMachineCode(error))
}

function byStatus(status: number, operation: AclOperation): string {
  if (status === 400) return 'acl.errors.payloadRejected'
  // UX-B83-P1-10 / UX-R10 — on a READ, a refusal is not a fact about the resource, it is the
  // anti-oracle answer. The backend already answers 404 for a node without READ, another tenant and
  // a missing node alike (see `PermissionEndpointSupport`); a 403 that rendered a *different* string
  // would hand the panel back the oracle the server removed, because a caller could tell the two
  // statuses apart and learn which ids exist. So both statuses render the one neutral message.
  //
  // Nothing is lost: `canManage` is still set from the status and drives the read-only note, which
  // states the capability ("você não tem gestão sobre este item") without claiming to know whether
  // the resource is there. A *write* refusal is a different question — you can already read what you
  // cannot change — and keeps its own message.
  if (status === 403) return operation === 'save' ? 'acl.errors.forbidden' : 'acl.errors.noAccess'
  // 404 is the anti-oracle answer: a node without READ, another tenant and a missing node are
  // indistinguishable, so the UI must not say "not found".
  if (status === 404) return 'acl.errors.noAccess'
  if (status === 409) return 'acl.errors.grantConflict'
  // A 422 without a known code is a rejection, not a quota breach: `tooMany` is reachable only
  // through ACL_TOO_MANY_GRANTS, so a blank 422 can never claim a limit that was not reported.
  if (status === 422) return 'acl.errors.payloadRejected'
  if (status === 503) return 'acl.errors.unavailable'
  return operation === 'save' ? 'acl.errors.save' : 'acl.errors.load'
}

/**
 * Maps an ACL failure to an i18n key. `null` means "show nothing": a 401 is already handled by the
 * axios interceptor, which clears the session and redirects.
 */
export function mapAclErrorCode(error: AclApiError, operation: AclOperation = 'load'): string | null {
  if (error.status === 401) return null
  const code = aclMachineCode(error)
  if (code !== '' && ACL_ERROR_BY_CODE[code]) return ACL_ERROR_BY_CODE[code]
  return byStatus(error.status, operation)
}

export function newIdempotencyKey(): string {
  const cryptoRef = globalThis.crypto as Crypto | undefined
  if (cryptoRef && typeof cryptoRef.randomUUID === 'function') return cryptoRef.randomUUID()
  return `acl-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 12)}`
}

function canonicalGrant(grant: AclGrantInput) {
  const item: Record<string, unknown> = {
    subjectType: grant.subjectType,
    subjectUserId: grant.subjectType === 'USER' ? (grant.subjectUserId ?? null) : null,
    subjectGroupId: grant.subjectType === 'GROUP' ? (grant.subjectGroupId ?? null) : null,
    permissions: [...grant.permissions],
  }
  // The legacy `level` shape is never built: the backend answers 422 for it.
  return item
}

export class AclService {
  endpointFor(resourceType: AclResourceType, id: string): string {
    const base = resourceType === 'folder' ? '/internal/folders' : '/internal/documents'
    return `${base}/${id}/permissions`
  }

  async list(resourceType: AclResourceType, id: string): Promise<AclState> {
    try {
      const { data } = await http.get<AclState>(this.endpointFor(resourceType, id))
      return normalizeAclState(data)
    } catch (error: unknown) {
      throw toAclError(error)
    }
  }

  async replace(resourceType: AclResourceType, id: string, input: AclReplaceInput): Promise<AclState> {
    const body: Record<string, unknown> = {
      idempotencyKey: input.idempotencyKey,
      grants: input.grants.map(canonicalGrant),
    }
    if (input.grants.some((grant) => grant.confirmPublicExposure === true)) {
      body['confirmPublicExposure'] = true
    }
    try {
      const { data } = await http.put<AclState>(this.endpointFor(resourceType, id), body)
      return normalizeAclState(data)
    } catch (error: unknown) {
      throw toAclError(error)
    }
  }

  async setInheritance(resourceType: AclResourceType, id: string, inherit: boolean): Promise<AclState> {
    try {
      const { data } = await http.put<AclState>(`${this.endpointFor(resourceType, id)}/inheritance`, { inherit })
      return normalizeAclState(data)
    } catch (error: unknown) {
      throw toAclError(error)
    }
  }

  async deleteGrant(resourceType: AclResourceType, id: string, grantId: string, idempotencyKey: string): Promise<void> {
    try {
      await http.delete(`${this.endpointFor(resourceType, id)}/${grantId}`, {
        headers: { 'Idempotency-Key': idempotencyKey },
      })
    } catch (error: unknown) {
      throw toAclError(error)
    }
  }
}

let aclServiceInstance: AclService | null = null

export function useAclService(): AclService {
  if (!aclServiceInstance) aclServiceInstance = new AclService()
  return aclServiceInstance
}

export function resetAclService(): void {
  aclServiceInstance = null
}
