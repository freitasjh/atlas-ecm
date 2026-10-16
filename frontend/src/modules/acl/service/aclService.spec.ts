import { describe, expect, it, vi, beforeEach } from 'vitest'
import { http } from '@/lib/axios'
import {
  AclApiError,
  AclService,
  ACL_ERROR_BY_CODE,
  aclMachineCode,
  isAclConcurrencyError,
  isAclGrantConflict,
  mapAclErrorCode,
  newIdempotencyKey,
  toAclError,
  useAclService,
  resetAclService,
} from '@/modules/acl/service/aclService'
import type { AclReplaceInput } from '@/modules/acl/model/acl'

const canonical: AclReplaceInput = {
  idempotencyKey: 'key-1',
  grants: [{ subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ', 'WRITE'] }],
}

function response(data: unknown = { resourceType: 'FOLDER', resourceId: 'f1', inheritPermissions: false, grants: [] }) {
  return { data } as never
}

function rejection(status: number, code?: string) {
  return { response: { status, data: { message: 'Resource not found', code } } }
}

/**
 * Shape the real `GlobalExceptionHandler.handleBase` produces for every `BaseException` that is not
 * a payload/semantic ACL exception: the machine code is the *message* and there is no `code` field.
 */
function baseRejection(status: number, message: string) {
  return { response: { status, data: { message, status } } }
}

describe('aclService - canonical contract', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('lists folder grants via GET /internal/folders/{id}/permissions', async () => {
    const spy = vi.spyOn(http, 'get').mockResolvedValue(response())
    const state = await new AclService().list('folder', 'f1')
    expect(spy).toHaveBeenCalledWith('/internal/folders/f1/permissions')
    expect(state.inheritPermissions).toBe(false)
    expect(state.grants).toEqual([])
  })

  it('lists document grants via GET /internal/documents/{id}/permissions', async () => {
    const spy = vi.spyOn(http, 'get').mockResolvedValue(response())
    await new AclService().list('document', 'd1')
    expect(spy).toHaveBeenCalledWith('/internal/documents/d1/permissions')
  })

  it('sends the canonical replace envelope and never the legacy level shape', async () => {
    const spy = vi.spyOn(http, 'put').mockResolvedValue(response())
    await new AclService().replace('folder', 'f1', canonical)
    expect(spy).toHaveBeenCalledWith('/internal/folders/f1/permissions', {
      idempotencyKey: 'key-1',
      grants: [
        { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ', 'WRITE'] },
      ],
    })
    const body = JSON.stringify(spy.mock.calls[0]?.[1])
    expect(body).not.toContain('"level"')
    expect(body).not.toContain('confirmPublicExposure')
  })

  it('adds confirmPublicExposure only when the caller confirmed the EVERYONE grant', async () => {
    const spy = vi.spyOn(http, 'put').mockResolvedValue(response())
    await new AclService().replace('folder', 'f1', {
      idempotencyKey: 'key-2',
      grants: [{ subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ'], confirmPublicExposure: true }],
    })
    expect(spy).toHaveBeenCalledWith('/internal/folders/f1/permissions', {
      idempotencyKey: 'key-2',
      confirmPublicExposure: true,
      grants: [{ subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ'] }],
    })
  })

  it('sends the mandatory Idempotency-Key header on DELETE', async () => {
    const spy = vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    await new AclService().deleteGrant('folder', 'f1', 'g1', 'key-3')
    expect(spy).toHaveBeenCalledWith('/internal/folders/f1/permissions/g1', { headers: { 'Idempotency-Key': 'key-3' } })
  })

  it('sets inheritance with the plain inherit body (no idempotency envelope)', async () => {
    const spy = vi.spyOn(http, 'put').mockResolvedValue(response())
    await new AclService().setInheritance('folder', 'f1', false)
    expect(spy).toHaveBeenCalledWith('/internal/folders/f1/permissions/inheritance', { inherit: false })
  })

  it('maps http failures to AclApiError with status and code', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(rejection(409, 'LAST_MANAGE_REQUIRED'))
    await expect(new AclService().list('folder', 'f1')).rejects.toMatchObject({
      status: 409,
      code: 'LAST_MANAGE_REQUIRED',
    } satisfies Partial<AclApiError>)
  })

  it('generates a distinct idempotency key per call', () => {
    const first = newIdempotencyKey()
    const second = newIdempotencyKey()
    expect(first).not.toBe(second)
    expect(first.length).toBeGreaterThan(8)
  })

  it('exposes a shared service instance', () => {
    resetAclService()
    expect(useAclService()).toBe(useAclService())
  })
})

describe('mapAclErrorCode - code first, status fallback', () => {
  it('maps every real semantic code before the status', () => {
    const cases: [number, string | undefined, string][] = [
      [422, 'ACL_NON_CANONICAL_PAYLOAD', 'acl.errors.nonCanonical'],
      [422, 'ACL_LEVEL_NOT_CUMULATIVE', 'acl.errors.levelNotCumulative'],
      [422, 'EVERYONE_CONFIRMATION_REQUIRED', 'acl.errors.everyoneConfirmRequired'],
      [422, 'ACL_TOO_MANY_GRANTS', 'acl.errors.tooMany'],
      [422, 'INHERITANCE_REQUIRES_OWN_GRANT', 'acl.errors.breakRequiresOwnGrant'],
      [400, 'ACL_IDEMPOTENCY_KEY_REQUIRED', 'acl.errors.payloadRejected'],
      [400, 'ACL_PERMISSIONS_REQUIRED', 'acl.errors.capabilitiesRequired'],
      [409, 'IDEMPOTENCY_KEY_REUSED', 'acl.errors.idempotencyConflict'],
      [409, 'LAST_MANAGE_REQUIRED', 'acl.errors.lastManage'],
      [422, 'ACL_DUPLICATE_SUBJECT', 'acl.errors.duplicateSubject'],
      [503, 'ACL_SNAPSHOT_CHANGED', 'acl.errors.snapshotConflict'],
      // 🟡-2: the system-owned root refusals live under `acl.errors`, not `folders.errors`.
      [422, 'ROOT_EVERYONE_IS_SYSTEM_OWNED', 'acl.errors.rootEveryoneSystemOwned'],
      [409, 'ROOT_BASELINE_REQUIRED', 'acl.errors.rootBaselineRequired'],
    ]
    for (const [status, code, expected] of cases) {
      expect(mapAclErrorCode(new AclApiError(status, 'raw server text', code))).toBe(expected)
    }
  })

  it('maps ACL_DUPLICATE_SUBJECT to its own key, never the tooMany fallback', () => {
    const key = mapAclErrorCode(new AclApiError(422, 'raw', 'ACL_DUPLICATE_SUBJECT'))
    expect(key).toBe('acl.errors.duplicateSubject')
    expect(key).not.toBe('acl.errors.tooMany')
  })

  it('keeps only codes that exist in the backend and drops every fictive alias', () => {
    // `AclSemanticException.TOO_MANY_GRANTS` is ACL_TOO_MANY_GRANTS; there is no TOO_MANY_GRANTS.
    expect(ACL_ERROR_BY_CODE).not.toHaveProperty('TOO_MANY_GRANTS')
    // `LastManageRequiredException` answers LAST_MANAGE_REQUIRED.
    expect(ACL_ERROR_BY_CODE).not.toHaveProperty('LAST_MANAGE')
    // The anti-oracle 404 body deliberately carries no code at all.
    expect(ACL_ERROR_BY_CODE).not.toHaveProperty('GRANT_NOT_FOUND')
    expect(ACL_ERROR_BY_CODE).not.toHaveProperty('ACL_SNAPSHOT_CONFLICT')
    expect(ACL_ERROR_BY_CODE).not.toHaveProperty('ACL_SNAPSHOT_STALE')
    // Every remaining entry must be a code copied from an exception class.
    expect(Object.keys(ACL_ERROR_BY_CODE).sort()).toEqual([
      'ACL_DUPLICATE_SUBJECT',
      'ACL_IDEMPOTENCY_KEY_REQUIRED',
      'ACL_LEVEL_NOT_CUMULATIVE',
      'ACL_NON_CANONICAL_PAYLOAD',
      'ACL_PERMISSIONS_REQUIRED',
      'ACL_SNAPSHOT_CHANGED',
      'ACL_TOO_MANY_GRANTS',
      'EVERYONE_CONFIRMATION_REQUIRED',
      'IDEMPOTENCY_KEY_REUSED',
      'INHERITANCE_REQUIRES_OWN_GRANT',
      'LAST_MANAGE_REQUIRED',
      // ADR-022 rev.3 / FE-03: the personal-area 403 refusal carries its own code, mapped to the
      // honest message and an `orient` recovery (never the generic `forbidden`).
      'PERSONAL_FOLDER_NOT_SHAREABLE',
      // 🟡-2 (P3+P4 review): the root's system-owned baseline, reachable via the ACL PUT (422) and
      // the baseline DELETE (409). Both carry their own `acl.errors.*` message.
      'ROOT_BASELINE_REQUIRED',
      'ROOT_EVERYONE_IS_SYSTEM_OWNED',
    ])
  })

  it('never reaches tooMany through a 422 without a code', () => {
    const key = mapAclErrorCode(new AclApiError(422, 'whatever the server said'))
    expect(key).toBe('acl.errors.payloadRejected')
    expect(key).not.toBe('acl.errors.tooMany')
  })

  it('reads the machine code from the message when the response has no code field', () => {
    // `InheritanceRequiresOwnGrantException` and `AclSnapshotChangedException` both go through
    // `handleBase`, which emits `{message, status}` only: the code IS the message.
    expect(mapAclErrorCode(toAclError(baseRejection(422, 'INHERITANCE_REQUIRES_OWN_GRANT')))).toBe(
      'acl.errors.breakRequiresOwnGrant',
    )
    expect(mapAclErrorCode(toAclError(baseRejection(503, 'ACL_SNAPSHOT_CHANGED')))).toBe(
      'acl.errors.snapshotConflict',
    )
  })

  it('never mistakes free text for a machine code', () => {
    expect(aclMachineCode(toAclError(baseRejection(422, 'java.lang.NullPointerException at /secret/x')))).toBe('')
    expect(aclMachineCode(toAclError(baseRejection(404, 'Resource not found')))).toBe('')
    expect(aclMachineCode(new AclApiError(422, 'ACL_DUPLICATE_SUBJECT'))).toBe('ACL_DUPLICATE_SUBJECT')
  })

  it('maps a real 409 conflict without a code to grantConflict, not to the concurrency copy', () => {
    expect(mapAclErrorCode(new AclApiError(409, 'Grant update conflict, retry the request'))).toBe(
      'acl.errors.grantConflict',
    )
  })

  it('treats concurrency by code, not by 409 status', () => {
    expect(isAclConcurrencyError(new AclApiError(503, 'x', 'ACL_SNAPSHOT_CHANGED'))).toBe(true)
    expect(isAclConcurrencyError(new AclApiError(409, 'x'))).toBe(false)
    expect(isAclConcurrencyError(new AclApiError(503, 'x'))).toBe(false)
    expect(isAclConcurrencyError(new AclApiError(409, 'x', 'LAST_MANAGE_REQUIRED'))).toBe(false)
    expect(isAclConcurrencyError(new AclApiError(409, 'x', 'IDEMPOTENCY_KEY_REUSED'))).toBe(false)
    expect(isAclConcurrencyError(new AclApiError(0, 'x'))).toBe(false)
    // `VERSION_CONFLICT` never existed in the backend: a stale alias would only be reachable by a
    // wrong test, so the concurrency set holds the single real code.
    expect(isAclConcurrencyError(new AclApiError(409, 'x', 'VERSION_CONFLICT'))).toBe(false)
  })

  it('detects a generic 409 grant conflict and excludes the two coded conflicts', () => {
    expect(isAclGrantConflict(new AclApiError(409, 'Grant update conflict, retry the request'))).toBe(true)
    expect(isAclGrantConflict(new AclApiError(409, 'x', 'SOMETHING_NEW'))).toBe(true)
    expect(isAclGrantConflict(new AclApiError(409, 'x', 'LAST_MANAGE_REQUIRED'))).toBe(false)
    expect(isAclGrantConflict(new AclApiError(409, 'x', 'IDEMPOTENCY_KEY_REUSED'))).toBe(false)
    // 🟡-2: the root baseline 409 keeps its own message, never the generic grant conflict.
    expect(isAclGrantConflict(new AclApiError(409, 'x', 'ROOT_BASELINE_REQUIRED'))).toBe(false)
    expect(isAclGrantConflict(new AclApiError(422, 'x'))).toBe(false)
    expect(isAclGrantConflict(new AclApiError(503, 'x', 'ACL_SNAPSHOT_CHANGED'))).toBe(false)
  })

  it('keeps the 404 anti-oracle: never notFound', () => {
    expect(mapAclErrorCode(new AclApiError(404, 'Resource not found'))).toBe('acl.errors.noAccess')
    expect(mapAclErrorCode(new AclApiError(404, 'Resource not found'))).not.toBe('acl.errors.notFound')
  })

  it('falls back to the status when the code is unknown', () => {
    expect(mapAclErrorCode(new AclApiError(400, 'x'))).toBe('acl.errors.payloadRejected')
    // A read refusal is the anti-oracle answer, same as 404 (UX-B83-P1-10); a write refusal keeps
    // its own message, which `byStatus` takes from the `operation` argument.
    expect(mapAclErrorCode(new AclApiError(403, 'x'), 'load')).toBe('acl.errors.noAccess')
    expect(mapAclErrorCode(new AclApiError(403, 'x'), 'save')).toBe('acl.errors.forbidden')
    expect(mapAclErrorCode(new AclApiError(409, 'x'))).toBe('acl.errors.grantConflict')
    expect(mapAclErrorCode(new AclApiError(422, 'x'))).toBe('acl.errors.payloadRejected')
    expect(mapAclErrorCode(new AclApiError(503, 'x'))).toBe('acl.errors.unavailable')
  })

  it('uses the caller default for a transport failure', () => {
    expect(mapAclErrorCode(new AclApiError(0, 'x'), 'load')).toBe('acl.errors.load')
    expect(mapAclErrorCode(new AclApiError(0, 'x'), 'save')).toBe('acl.errors.save')
  })

  it('leaves 401 to the axios interceptor and never renders a message', () => {
    expect(mapAclErrorCode(new AclApiError(401, 'Unauthorized'))).toBeNull()
  })

  it('never leaks the raw server message into the returned key', () => {
    const key = mapAclErrorCode(new AclApiError(422, 'java.lang.NullPointerException at /secret/path UUID 123'))
    expect(key).toBe('acl.errors.payloadRejected')
    expect(key).not.toContain('NullPointer')
    expect(key).not.toContain('123')
  })

  it('toAclError tolerates a network error without response', () => {
    const error = toAclError(new Error('boom'))
    expect(error.status).toBe(0)
    expect(mapAclErrorCode(error, 'load')).toBe('acl.errors.load')
  })
})
