import { computed, ref, type Ref } from 'vue'
import { useI18n } from 'vue-i18n'
import type { ToastKind } from '@/composables/useToast'
import {
  hasDuplicateSubjects,
  hasEveryonePublicExposure,
  hasExplicitGrants,
  hasRecognizedSubject,
  isAclLevel,
  soleManagerIsEveryone,
  toCumulativePermissions,
  visibleGrants,
  type AclGrant,
  type AclGrantInput,
  type AclReplaceInput,
  type AclResourceType,
  type AclWarning,
} from '@/modules/acl/model/acl'
import {
  AclApiError,
  isAclConcurrencyError,
  isAclGrantConflict,
  mapAclErrorCode,
  newIdempotencyKey,
  useAclService,
} from '@/modules/acl/service/aclService'

function toAclError(err: unknown): AclApiError {
  return err instanceof AclApiError ? err : new AclApiError(0, 'request-failed')
}

export interface AclLoadOptions {
  /**
   * Paints the fresh read over the state already on screen instead of over the skeleton, so a
   * refetch that follows a write does not blink the table away. The state it replaces is still the
   * one the user is looking at - the outcome of that write is already announced.
   */
  background?: boolean
  /**
   * Skips the EVERYONE exposure announcement. Used by a write that already announced its own
   * outcome: the same exposure must not be spoken twice for one user action.
   */
  announceWarnings?: boolean
}

export interface AclPanelOptions {
  /**
   * Receives every outcome the panel announces, in order. This host-local callback is the panel's
   * only sink: the global toast buffer has no visual host in the drive, so writing into it would
   * grow a message list nobody renders and would not give the user any feedback.
   */
  onAnnounce?: (message: string, kind: ToastKind) => void
}

export function useAclPanel(
  resourceType: Ref<AclResourceType> | AclResourceType,
  resourceId: Ref<string | null> | string | null,
  options: AclPanelOptions = {},
) {
  const { t } = useI18n()
  const service = useAclService()

  const typeRef = typeof resourceType === 'string' ? ref<AclResourceType>(resourceType) : resourceType
  const idRef =
    typeof resourceId === 'string' || resourceId === null ? ref<string | null>(resourceId) : resourceId

  const grants = ref<AclGrant[]>([])
  const inheritPermissions = ref<boolean | null>(null)
  const warnings = ref<AclWarning[]>([])
  const isLoading = ref(false)
  const isSaving = ref(false)
  const error = ref<string | null>(null)
  const formError = ref<string | null>(null)
  const canManage = ref(true)
  /** `true` only after a GET that answered for the resource currently shown. */
  const loadedOnce = ref(false)
  /**
   * The resource the applied state belongs to, so a state can never be reused across a switch. A
   * UUID is not a resource identity on its own: the same id under another type is another resource,
   * and its grants are not ours to write.
   */
  const loadedId = ref<string | null>(null)
  const loadedType = ref<AclResourceType | null>(null)
  /** Monotonic token: only the newest load may apply its answer, and `reset()` invalidates it. */
  let loadSequence = 0

  const rows = computed(() => visibleGrants(grants.value))
  const explicitCount = computed(
    () => grants.value.filter((g) => hasRecognizedSubject(g) && g.subjectType !== 'EVERYONE').length,
  )
  const hasExplicit = computed(() => hasExplicitGrants(grants.value))
  const lastManageConflict = computed(() => error.value === 'acl.errors.lastManage')
  const everyoneWarning = computed(() => hasEveryonePublicExposure(warnings.value))
  const hasIndeterminate = computed(() => grants.value.some((grant) => !isAclLevel(grant.level)))
  const hasUnrecognizedSubject = computed(() => grants.value.some((grant) => !hasRecognizedSubject(grant)))
  /**
   * FE-02: the payload that would leave EVERYONE as the only MANAGE, held until the user answers.
   * It holds the PAYLOAD and not a boolean on purpose — a confirmation has to be about one exact
   * payload, and re-deciding it from a flag would let a later, different payload through on the
   * strength of an answer given about an earlier one.
   */
  const pendingSoleEveryone = ref<AclGrantInput[] | null>(null)
  /**
   * A write needs a loaded state to build on. While the GET is in flight, or after it failed, the
   * panel does not know the current grants - replacing from an unknown list would drop every
   * permission it could not read, so writes fail closed instead.
   *
   * `loadedOnce` is also what keeps the table on screen: a failed *write* leaves the loaded state
   * intact, and only a failed or missing read means the panel knows nothing.
   */
  const canWrite = computed(
    () =>
      loadedOnce.value &&
      loadedId.value !== null &&
      loadedId.value === resolveId() &&
      loadedType.value === resolveType() &&
      !isLoading.value,
  )
  /** The grants table may only be painted from a state that was actually read. */
  const showTable = computed(() => loadedOnce.value && !isLoading.value)

  function resolveType(): AclResourceType {
    return typeRef.value
  }

  function resolveId(): string | null {
    return idRef.value
  }

  function applyState(state: {
    grants: AclGrant[]
    inheritPermissions: boolean | null
    warnings: AclWarning[]
  }): void {
    grants.value = state.grants
    inheritPermissions.value = state.inheritPermissions
    warnings.value = state.warnings
  }

  function toErrorKey(err: unknown, operation: 'load' | 'save'): string | null {
    return mapAclErrorCode(toAclError(err), operation)
  }

  /**
   * Announces an outcome exactly once, into the host-local live region. The panel has no visual
   * toast host, and the global toast buffer has none either: the banner and the live region already
   * show the same text, so a visual sink would only repeat it.
   */
  function announce(message: string, kind: ToastKind): void {
    options.onAnnounce?.(message, kind)
  }

  function reportError(err: unknown, operation: 'load' | 'save'): string | null {
    const key = toErrorKey(err, operation)
    if (key === null) return null
    error.value = key
    if (toAclError(err).status === 403) canManage.value = false
    announce(t(key), 'error')
    return key
  }

  /** Refuses a write locally, with the reason in the banner, in the form and in the live region. */
  function refuse(key: string, inline: boolean): void {
    error.value = key
    if (inline) formError.value = key
    announce(t(key), 'error')
  }

  /**
   * Refuses a replace the panel cannot describe without losing anything: an undetermined level or an
   * unrecognized subject. `true` when refused, so a caller holding an open form can keep it open and
   * show the reason inline instead of returning silently.
   */
  function refuseUnrepresentableReplace(): boolean {
    if (hasIndeterminate.value) {
      refuse('acl.errors.indeterminateLevel', true)
      return true
    }
    if (hasUnrecognizedSubject.value) {
      refuse('acl.errors.unrecognizedSubject', true)
      return true
    }
    return false
  }

  /**
   * Drops everything the panel knew about the previous open: a stale list, a stale read-only
   * verdict, a stale message and the proof of a successful load. Called on every open, so a 403 or
   * a removed READ never survives a close/reopen of the same resource.
   */
  function reset(): void {
    loadSequence += 1
    grants.value = []
    inheritPermissions.value = null
    warnings.value = []
    error.value = null
    formError.value = null
    canManage.value = true
    loadedOnce.value = false
    loadedId.value = null
    loadedType.value = null
    pendingSoleEveryone.value = null
  }

  /**
   * Retires the refusal of the write the user was making. Called when the form changes the payload
   * (subject, kind or level), because a refusal that no longer describes what is about to be sent
   * is worse than no refusal: it accuses the payload the user just corrected. It clears the
   * panel-level error as well as the inline one, since from here on the open form owns the message.
   */
  function clearWriteRefusal(): void {
    error.value = null
    formError.value = null
    // The confirmation belongs to ONE payload, not to the session. `GrantFormModal` calls this on
    // every change of subject or level, which is exactly the right point to withdraw it: leaving it
    // would be a SILENT security failure, where a dangerous payload passes on the strength of an
    // answer the user gave about a different one.
    pendingSoleEveryone.value = null
  }

  async function load(options: AclLoadOptions = {}): Promise<void> {
    const id = resolveId()
    if (!id) return
    const type = resolveType()
    const background = options.background === true
    const announceWarnings = options.announceWarnings !== false
    loadSequence += 1
    const sequence = loadSequence
    if (!background) isLoading.value = true
    error.value = null
    try {
      const state = await service.list(type, id)
      // A response that lost the race, or that belongs to a resource the panel already left, must
      // never paint its state: it would show the grants of another item as if they were ours.
      if (sequence !== loadSequence || resolveId() !== id) return
      applyState(state)
      canManage.value = true
      loadedOnce.value = true
      loadedId.value = id
      loadedType.value = type
      // The EVERYONE banner is static, so the read that reveals a public exposure speaks it once
      // here. A save announces it too: same outcome, same single announcement.
      if (announceWarnings && hasEveryonePublicExposure(state.warnings)) {
        announce(t('acl.toasts.everyoneExposure'), 'warning')
      }
    } catch (err: unknown) {
      if (sequence !== loadSequence || resolveId() !== id) return
      loadedOnce.value = false
      loadedId.value = null
      loadedType.value = null
      reportError(err, 'load')
    } finally {
      if (!background && sequence === loadSequence) isLoading.value = false
    }
  }

  function retry(): void {
    void load()
  }

  /**
   * Canonical inputs for a full replace. `null` when any grant has an undetermined level or an
   * unrecognized subject: replacing would silently drop a permission the panel cannot describe, or
   * re-target a grant whose subject it could not read.
   */
  function toInputs(): AclGrantInput[] | null {
    if (hasIndeterminate.value || hasUnrecognizedSubject.value) return null
    return grants.value.map((grant) => {
      const level = grant.level as Exclude<typeof grant.level, null | 'unknown'>
      const subjectType = grant.subjectType as AclGrantInput['subjectType']
      const input: AclGrantInput = {
        subjectType,
        subjectUserId: subjectType === 'USER' ? (grant.subjectUserId ?? null) : null,
        subjectGroupId: subjectType === 'GROUP' ? (grant.subjectGroupId ?? null) : null,
        permissions: toCumulativePermissions([level]),
      }
      if (subjectType === 'EVERYONE') input.confirmPublicExposure = true
      return input
    })
  }

  /**
   * The single guard every write passes through. A write without a loaded state, or with one from
   * another resource, is refused before any request leaves - an empty replace is never a recovery.
   */
  function refuseWriteWithoutState(): boolean {
    if (canWrite.value) return false
    refuse('acl.errors.stateNotLoaded', false)
    return true
  }

  /**
   * Both a moved snapshot and a plain 409 mean the grants changed under us: refetch instead of
   * leaving the user on a dead end with a list that is already wrong. `true` when handled, so the
   * caller returns without reporting the failure twice.
   */
  async function refetchAfterConflict(err: AclApiError): Promise<boolean> {
    if (!isAclConcurrencyError(err) && !isAclGrantConflict(err)) return false
    await load()
    if (error.value === null) {
      error.value = toErrorKey(err, 'save') ?? 'acl.errors.concurrentRefetched'
      announce(t(error.value), 'info')
    }
    return true
  }

  async function saveGrants(inputs: AclGrantInput[]): Promise<boolean> {
    // FE-02: the aggregate, not the row. See `soleManagerIsEveryone` — the modal cannot see the case
    // where lowering one permission leaves EVERYONE as the only MANAGE. Checked BEFORE the common
    // guards so a panel that cannot write refuses for its own reason and never raises a gate the
    // user cannot act on.
    if (soleManagerIsEveryone(inputs)) {
      // Armed on EVERY attempt, never only on the first: the pending always describes the latest
      // payload, so a confirmation can never authorise something the user has not just been shown,
      // and a second press of "save" cannot slip the ungated payload out under an armed gate.
      pendingSoleEveryone.value = [...inputs]
      return false
    }
    return performSave(inputs)
  }

  /**
   * Everything a replace needs once the FE-02 gate has been answered. Split out so the confirmation
   * path cannot re-enter the gate it just passed - a "confirm then save" that goes back through the
   * gate would re-arm it and the user could never get the write out.
   */
  async function performSave(inputs: AclGrantInput[]): Promise<boolean> {
    const id = resolveId()
    if (!id || isSaving.value) return false
    if (refuseWriteWithoutState()) return false
    if (refuseUnrepresentableReplace()) return false
    // Caught before the request: the backend answers 422 ACL_DUPLICATE_SUBJECT and the form stays
    // open, but a payload the panel already knows to be invalid must not leave the machine.
    if (hasDuplicateSubjects(inputs)) {
      refuse('acl.errors.duplicateSubject', true)
      return false
    }
    isSaving.value = true
    error.value = null
    formError.value = null
    const payload: AclReplaceInput = { idempotencyKey: newIdempotencyKey(), grants: inputs }
    try {
      const state = await service.replace(resolveType(), id, payload)
      applyState(state)
      loadedId.value = id
      loadedType.value = resolveType()
      loadedOnce.value = true
      if (hasEveryonePublicExposure(state.warnings)) {
        announce(t('acl.toasts.everyoneExposure'), 'warning')
      }
      announce(t('acl.toasts.saved'), 'success')
      return true
    } catch (err: unknown) {
      const aclErr = toAclError(err)
      const key = toErrorKey(err, 'save')
      if (await refetchAfterConflict(aclErr)) return false
      // A duplicate that only the backend saw still has to land inline, with the form open.
      if (key === 'acl.errors.duplicateSubject') formError.value = key
      reportError(err, 'save')
      return false
    } finally {
      isSaving.value = false
    }
  }

  /**
   * The user answered the gate with the acknowledgement, and the very same payload goes through.
   * The payload is re-checked on the way out, not trusted: between the question and the answer the
   * form could have changed, and sending a payload nobody agreed to is the failure this gate exists
   * to prevent.
   */
  async function confirmSoleEveryoneManage(): Promise<boolean> {
    const payload = pendingSoleEveryone.value
    if (payload === null) return false
    pendingSoleEveryone.value = null
    if (!soleManagerIsEveryone(payload)) return false
    return performSave(payload)
  }

  /** Dismissing the gate is a decision, not an accident: the pending payload is dropped. */
  function cancelSoleEveryoneManage(): void {
    pendingSoleEveryone.value = null
  }

  async function toggleInheritance(inherit: boolean): Promise<boolean> {
    const id = resolveId()
    if (!id || isSaving.value) return false
    if (refuseWriteWithoutState()) return false
    isSaving.value = true
    error.value = null
    formError.value = null
    try {
      const state = await service.setInheritance(resolveType(), id, inherit)
      applyState(state)
      loadedId.value = id
      loadedType.value = resolveType()
      announce(t('acl.toasts.inheritanceChanged'), 'success')
      return true
    } catch (err: unknown) {
      reportError(err, 'save')
      return false
    } finally {
      isSaving.value = false
    }
  }

  async function removeGrant(grantId: string): Promise<boolean> {
    const id = resolveId()
    if (!id || isSaving.value) return false
    if (refuseWriteWithoutState()) return false
    isSaving.value = true
    error.value = null
    formError.value = null
    try {
      await service.deleteGrant(resolveType(), id, grantId, newIdempotencyKey())
      announce(t('acl.toasts.removed'), 'success')
      // The DELETE answers with no body, so the removed grant is the panel's only clue about the
      // new state - and `warnings` is a server verdict, not a client derivation. Filtering the list
      // locally left the EVERYONE exposure banner stale after the last EVERYONE grant was removed
      // (TD-B73-03). The refetch is the single source of truth: the banner clears only when the
      // backend stops reporting the exposure, and stays when another EVERYONE grant still carries
      // it. `background` keeps the table painted, and the write already announced its own outcome.
      await load({ background: true, announceWarnings: false })
      return true
    } catch (err: unknown) {
      // A 409 on a delete means the grant set moved: refetch so the table is not left lying.
      if (await refetchAfterConflict(toAclError(err))) return false
      reportError(err, 'save')
      return false
    } finally {
      isSaving.value = false
    }
  }

  return {
    grants,
    rows,
    inheritPermissions,
    warnings,
    isLoading,
    isSaving,
    error,
    formError,
    canManage,
    canWrite,
    showTable,
    loadedOnce,
    loadedId,
    loadedType,
    explicitCount,
    hasExplicit,
    lastManageConflict,
    everyoneWarning,
    pendingSoleEveryone,
    hasIndeterminate,
    hasUnrecognizedSubject,
    load,
    reset,
    retry,
    clearWriteRefusal,
    refuseUnrepresentableReplace,
    saveGrants,
    confirmSoleEveryoneManage,
    cancelSoleEveryoneManage,
    toggleInheritance,
    removeGrant,
    toInputs,
  }
}
