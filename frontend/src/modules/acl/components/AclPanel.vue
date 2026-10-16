<script setup lang="ts">
import { computed, ref, toRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { FolderLock, Globe, Pencil, Plus, Shield, Trash2, TriangleAlert, X } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import BaseDataTable, { type DataTableColumn } from '@/components/ui/BaseDataTable.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import GrantFormModal from '@/modules/acl/components/GrantFormModal.vue'
import AclLiveRegion from '@/modules/acl/components/AclLiveRegion.vue'
import { useFocusTrap } from '@/composables/useFocusTrap'
import { recoveryForErrorKey } from '@/lib/errorRecovery'
import { type ToastKind } from '@/composables/useToast'
import { useAclPanel } from '@/modules/acl/composables/useAclPanel'
import { aclLevelTypography, aclLevelVariant, isEveryoneGrant, type AclDisplayLevel, type AclGrant, type AclGrantInput, type AclResourceType, type AclSubjectCandidate } from '@/modules/acl/model/acl'

const props = withDefaults(
  defineProps<{
    open: boolean
    resourceType: AclResourceType
    resourceId: string | null
    resourceName?: string
    resourcePath?: string
    canManage?: boolean
    personal?: boolean
    candidates?: AclSubjectCandidate[]
  }>(),
  { resourceName: '', resourcePath: '', canManage: true, personal: false, candidates: () => [] },
)

const emit = defineEmits<{ (e: 'close'): void }>()

const { t } = useI18n()

/**
 * Live region buffer. Every outcome the panel produces is announced here, exactly once, and the
 * visible banners stay neutral (`role="note"`) so no message is spoken twice. The buffer holds
 * exactly one message and only this panel's: it is never seeded from the global `toast.items`,
 * which carries other modules' messages and has no visual host in the drive.
 */
interface Announcement {
  seq: number
  message: string
  kind: ToastKind
}

const announcement = ref<Announcement | null>(null)
let announcementSeq = 0

function onAnnounce(message: string, kind: ToastKind): void {
  announcementSeq += 1
  announcement.value = { seq: announcementSeq, message, kind }
}

const panel = useAclPanel(toRef(props, 'resourceType'), toRef(props, 'resourceId'), { onAnnounce })

/**
 * DEC-A11Y-05: exactly one announcement destination per layer, ever. The "saving" note used to be a
 * second `aria-live` of its own, so for the whole duration of a write the panel held TWO live
 * regions: the note and the buffer. The invariant test passed only because no test exercised a save
 * with a live `isSaving`, so the break was one test away. The note stays as text — it is still what
 * a screen reader reads when the user navigates to it — but it no longer announces anything: the
 * message goes through the one buffer below, and the write's outcome overwrites it when it settles
 * (all three write paths announce on settle, so nothing can be left stranded in the buffer).
 */
watch(
  () => panel.isSaving.value,
  (saving, wasSaving) => {
    if (saving && !wasSaving) onAnnounce(t('acl.form.saving'), 'info')
  },
)

const showForm = ref(false)
const editing = ref<AclGrant | null>(null)
const pendingBreak = ref(false)
const pendingRemove = ref<AclGrant | null>(null)
const removing = ref(false)
const panelBody = ref<HTMLElement | null>(null)

const { onKeydown } = useFocusTrap(() => panelBody.value, toRef(props, 'open'), {
  // P2-06: without this the focus lands on the inheritance switch and the screen reader never
  // hears "Permissões · <recurso>" on open.
  initialSelector: '#acl-panel-title',
  onEscape: () => close(),
})

/**
 * P1-09: a panel that owns a modal child must not claim to be modal while that child is up. The
 * overlays already close on their own Escape because `Modal.vue` teleports to `body`, which keeps
 * the nested keydown out of this container.
 *
 * <p><strong>What this flag actually guarantees</strong> — and it is NOT that the DOM holds a single
 * `aria-modal`. It guarantees that the PANEL steps aside: `acl-body` answers `aria-modal="false"`
 * whenever any overlay owns the screen, so the a11y tree has exactly one layer <em>this
 * component</em> claims to be. An earlier version of this comment claimed the new term kept two
 * `aria-modal="true"` out of the DOM; that was false, and
 * `AclPanelLayering.spec.ts:398-400` says so in the only way that counts — it asserts the opposite,
 * naming the gate and the grant form as two `aria-modal="true"` elements.</p>
 *
 * <p><strong>P1-09 stays violated, by design, and that is a decision, not an oversight.</strong> Two
 * `aria-modal="true"` exist while the gate is up: the gate, and the grant form underneath it. The
 * form stays open on purpose — its draft is the user's, and the gate exists because of that draft,
 * so closing it would discard the very edit that led to the confirmation. Making the DOM carry one
 * would mean closing the form to open the gate, and the user would lose their work to answer a
 * question about it. The alternative (hide the form from the tree while the gate is up, and restore
 * it after) makes the screen reader read a dialog that is not there and would drop the field values
 * on some implementations. Neither is a fix; both cost more than the warning they remove. Recorded
 * here so the next reader does not "fix" the layer into data loss.</p>
 *
 * FE-02 adds a THIRD overlay (the sole-EVERYONE gate). Adding a modal child that is NOT in this
 * term would be a silent a11y failure: the panel would keep claiming modality over the screen, with
 * no visual symptom and no test failing.
 */
const hasOpenOverlay = computed(
  () =>
    showForm.value ||
    pendingBreak.value ||
    pendingRemove.value !== null ||
    panel.pendingSoleEveryone.value !== null,
)

/**
 * P1-05: while the grant form is open it owns the refusal, whichever layer decided it. A refusal
 * caught client-side arrives as `formError`; one decided by the server on a real 422/409 only sets
 * the panel error, so the form has to be handed that too — otherwise the panel would have to keep
 * its banner visible behind the form's own scrim, and the message would be rendered twice.
 */
const formExternalError = computed(() => panel.formError.value ?? (showForm.value ? panel.error.value : null))

/**
 * The panel message the open form has to speak, and only that: a message announced before the form
 * opened is stale news on open, and speaking it on mount is exactly the "announces on every mount"
 * defect UX-R01 forbids. Anything the panel announces from here on, while the form is up, is handed
 * to the dialog's single sink instead of a second one.
 */
let formOpenedAtSeq = 0
const formAnnouncement = computed(() => {
  const current = announcement.value
  if (!showForm.value || !current || current.seq <= formOpenedAtSeq) return null
  return current
})

const columns = computed<DataTableColumn[]>(() => [
  { key: 'subject', label: t('acl.table.subject') },
  { key: 'level', label: t('acl.table.level') },
  { key: 'actions', label: t('acl.table.actions') },
])

const rows = computed<Record<string, unknown>[]>(() =>
  panel.rows.value.map((g) => ({ id: g.id, subject: subjectLabel(g), level: g.level, grant: g })),
)

const subtitle = computed(() => {
  if (props.resourcePath) return t('acl.panel.subtitle', { path: props.resourcePath })
  return props.resourceName
})

/**
 * REQ-B-07: a personal node is never manageable — the area is exclusive to its owner and no grant
 * may be added. This gates every write control AND the grant modal, so "blocked" is expressed once
 * and cannot be re-decided downstream.
 */
const isPersonal = computed(() => props.personal)
const effectiveCanManage = computed(() => !isPersonal.value && props.canManage && panel.canManage.value)
/** Management plus a loaded state to write on top of: a pending or failed GET blocks every write. */
const effectiveCanWrite = computed(() => effectiveCanManage.value && panel.canWrite.value)

const inheritanceHint = computed(() => {
  if (panel.inheritPermissions.value === true) return t('acl.inheritance.hintOn')
  if (panel.inheritPermissions.value === false) return t('acl.inheritance.hintOff')
  return t('acl.inheritance.hintUnknown')
})

const inheritanceStatus = computed(() => {
  if (panel.inheritPermissions.value === true) return t('acl.inheritance.on')
  if (panel.inheritPermissions.value === false) return t('acl.inheritance.off')
  return t('acl.inheritance.unknownBadge')
})

const showInheritedEmpty = computed(
  () => panel.showTable.value && rows.value.length === 0 && panel.inheritPermissions.value === true,
)
const showBrokenEmpty = computed(
  () => panel.showTable.value && rows.value.length === 0 && panel.inheritPermissions.value === false,
)

// Every open re-reads the ACL, even for the same resource: permissions can be revoked while the
// panel is closed, and a cached read-only verdict or a cached list is a security answer we must not
// keep serving. The pending key keeps a single GET when `open` and the resource land in the same
// tick. The identity is `type:id` - the same id under another type is another resource.
let pendingKey: string | null = null

function openAndLoad(): void {
  if (!props.resourceId) return
  const key = `${props.resourceType}:${props.resourceId}`
  if (pendingKey === key && panel.isLoading.value) return
  pendingKey = key
  clearAnnouncement()
  panel.reset()
  void panel.load()
}

watch(
  () => props.open,
  (open) => {
    if (open) openAndLoad()
    if (!open) {
      resetOverlays()
      clearAnnouncement()
    }
  },
  { immediate: true },
)

watch(
  () => [props.resourceType, props.resourceId] as const,
  ([type, id]) => {
    if (props.open && id && `${type}:${id}` !== pendingKey) openAndLoad()
  },
)

// Losing management mid-flight must not leave an actionable overlay open on top of read-only data.
watch(effectiveCanManage, (canManage) => {
  if (!canManage) resetOverlays()
})

function resetOverlays(): void {
  showForm.value = false
  editing.value = null
  pendingBreak.value = false
  pendingRemove.value = null
}

function clearAnnouncement(): void {
  announcement.value = null
}

function subjectLabel(grant: AclGrant): string {
  if (isEveryoneGrant(grant)) return t('acl.subjects.EVERYONE')
  const label = grant.subjectLabel ?? grant.subjectUserId ?? grant.subjectGroupId
  if (label) return label
  return grant.subjectType === null ? t('acl.subjects.unknown') : t(`acl.subjects.${grant.subjectType}`)
}

function subjectTypeLabel(grant: AclGrant): string {
  return grant.subjectType === null ? t('acl.subjects.unknown') : t(`acl.subjects.${grant.subjectType}`)
}

function levelKey(level: AclDisplayLevel | null | undefined): string {
  return level === 'READ' || level === 'WRITE' || level === 'DELETE' || level === 'MANAGE' ? level : 'unknown'
}

type BadgeVariant = 'default' | 'system' | 'custom' | 'active' | 'blocked' | 'warning'

function badgeVariant(level: AclDisplayLevel | null | undefined): BadgeVariant {
  const variant = aclLevelVariant(level)
  return variant === 'unknown' ? 'custom' : variant
}

function openAdd(): void {
  if (!effectiveCanWrite.value) return
  editing.value = null
  formOpenedAtSeq = announcementSeq
  showForm.value = true
}

function openEdit(grant: AclGrant): void {
  if (!effectiveCanWrite.value) return
  editing.value = grant
  formOpenedAtSeq = announcementSeq
  showForm.value = true
}

async function onToggleInheritance(): Promise<void> {
  if (!effectiveCanWrite.value || panel.isSaving.value) return
  if (panel.inheritPermissions.value === true) {
    pendingBreak.value = true
    return
  }
  if (panel.inheritPermissions.value === null) return
  await panel.toggleInheritance(true)
}

async function onConfirmBreak(_acknowledged: boolean): Promise<void> {
  pendingBreak.value = false
  await panel.toggleInheritance(false)
}

async function onSaveForm(input: AclGrantInput): Promise<void> {
  const current = panel.toInputs()
  // A state the panel cannot describe has no canonical replace. Refuse it in the open form with the
  // reason inline - a silent return would look like a save that did nothing.
  if (current === null) {
    panel.refuseUnrepresentableReplace()
    return
  }
  let next: AclGrantInput[]
  if (editing.value) {
    const without = current.filter((_, index) => panel.grants.value[index]?.id !== editing.value?.id)
    next = [...without, input]
  } else {
    next = [...current, input]
  }
  const ok = await panel.saveGrants(next)
  if (ok) {
    showForm.value = false
    editing.value = null
  }
}

/**
 * The user acknowledged the gate. `confirmSoleEveryoneManage` re-checks the payload it holds and
 * sends that exact one; the form is closed only on success, so a refused write leaves the draft and
 * the reason where the user can act on them.
 */
async function onConfirmSoleEveryone(): Promise<void> {
  if (await panel.confirmSoleEveryoneManage()) {
    showForm.value = false
    editing.value = null
  }
}

function askRemove(grant: AclGrant): void {
  if (!effectiveCanWrite.value) return
  pendingRemove.value = grant
}

async function onConfirmRemove(): Promise<void> {
  const grant = pendingRemove.value
  if (!grant) return
  removing.value = true
  try {
    await panel.removeGrant(grant.id)
  } finally {
    // The dialog confirms an action; it is not where the outcome is reported. It closes as soon as
    // the write settles - accepted or refused - so a rejected removal returns the user to the
    // table with the banner and its Retry reachable instead of stranding them behind a dead
    // overlay (TD-B73-04). While the request is in flight it stays open, so a double confirm
    // cannot be sent.
    removing.value = false
    pendingRemove.value = null
  }
}

function retry(): void {
  panel.retry()
}

/**
 * UX-B83-P1-10 / 🟡-2: the recovery is read from the shared table, not re-decided here. The panel used
 * to render "Tentar novamente" for every failure, including `noAccess` — an anti-oracle denial where
 * repeating the same GET is refused again by construction. A retry on that state teaches the user
 * that the button is decoration, and it measures the panel as "actionable" when the only real
 * recovery is to go back and ask.
 */
const errorRecovery = computed(() => recoveryForErrorKey(panel.error.value))

/**
 * `noAccess` is the one `orient` state with an affordance of its own: the item's existence is
 * deliberately unknowable from here, so the way out is leaving. "Pedir acesso" stays in the message,
 * where the anti-oracle copy already puts it.
 */
const isNoAccessOrient = computed(() => panel.error.value === 'acl.errors.noAccess')

/**
 * FE-03 / REQ-B-08: the personal refusal is the other `orient` state with an affordance — the panel
 * cannot change anything here, so the way out is back to the Drive, exactly as the message says.
 */
const isPersonalRefusalOrient = computed(() => panel.error.value === 'acl.errors.personalNotShareable')
const showOrientBack = computed(() => isNoAccessOrient.value || isPersonalRefusalOrient.value)

function close(): void {
  emit('close')
}
</script>

<template>
  <div v-if="open" data-testid="acl-panel" class="fixed inset-0 z-50 flex justify-end bg-black/40" @click.self="close">
    <div
      ref="panelBody"
      data-testid="acl-body"
      role="dialog"
      :aria-modal="hasOpenOverlay ? 'false' : 'true'"
      aria-labelledby="acl-panel-title"
      :aria-busy="panel.isLoading.value || panel.isSaving.value"
      class="flex h-full w-full max-w-md flex-col bg-white shadow-xl dark:bg-zinc-900"
      @keydown="onKeydown"
    >
      <div data-testid="acl-header" class="border-b border-zinc-200 p-5 dark:border-zinc-800">
        <div class="flex items-center gap-2">
          <!-- REQ-B-07: the personal area shows `FolderLock` NEUTRAL, never the amber action shield. -->
          <FolderLock v-if="isPersonal" class="h-5 w-5 shrink-0 text-zinc-500 dark:text-zinc-400" aria-hidden="true" />
          <Shield v-else class="h-5 w-5 shrink-0 text-pulse" aria-hidden="true" />
          <h2 id="acl-panel-title" tabindex="-1" class="font-display text-lg font-bold focus-visible:outline-pulse">
            {{ t(isPersonal ? 'acl.panel.personalTitle' : 'acl.panel.title') }}
          </h2>
          <span class="flex-1" aria-hidden="true" />
          <!-- P2-05: the same labelled X the grant modal uses. One feature, one way out; the
               footer button alone sat ~700px below the title. -->
          <button
            type="button"
            data-testid="acl-close-header"
            :aria-label="t('common.modal.close')"
            class="inline-flex min-h-11 min-w-11 shrink-0 items-center justify-center rounded-lg hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800"
            @click="close"
          >
            <X class="h-5 w-5" aria-hidden="true" />
          </button>
        </div>
        <p v-if="subtitle" class="mt-1 text-xs text-zinc-500">{{ subtitle }}</p>
      </div>

      <div class="flex-1 overflow-y-auto p-4">
        <!-- REQ-B-07: the blocked state of the personal area. It supersedes the generic read-only
             note (the capability is not "missing", it is "not applicable here"). -->
        <p
          v-if="isPersonal"
          data-testid="acl-personal-blocked"
          role="note"
          class="mb-3 rounded-xl border border-zinc-200 bg-zinc-50 p-3 text-[13px] text-zinc-600 dark:border-zinc-800 dark:bg-zinc-900 dark:text-zinc-300"
        >
          <strong class="font-semibold">{{ t('acl.panel.personalBlocked') }}</strong>
          {{ t('acl.panel.personalBlockedHint') }}
        </p>
        <p
          v-if="!effectiveCanManage && !isPersonal && !panel.isLoading.value"
          data-testid="acl-readonly"
          role="note"
          class="mb-3 rounded-xl border border-zinc-300 bg-zinc-100 p-3 text-[13px] text-zinc-600 dark:border-zinc-700 dark:bg-zinc-800 dark:text-zinc-300"
        >
          {{ t('acl.panel.readOnly') }} {{ t('acl.panel.readOnlyHint') }}
        </p>

        <p
          v-if="panel.everyoneWarning.value"
          data-testid="acl-warning-everyone"
          data-severity="warning"
          role="note"
          class="mb-3 flex items-start gap-2 rounded-xl border border-amber-400 bg-amber-50 p-3 text-[13px] text-amber-900 dark:border-amber-700 dark:bg-amber-950"
        >
          <TriangleAlert class="mt-0.5 h-4 w-4 shrink-0 text-[#f59e0b]" aria-hidden="true" />
          <span>
            <strong class="font-semibold">{{ t('acl.warnings.everyonePublicExposure') }}</strong>
            {{ t('acl.form.everyoneHint') }}
          </span>
        </p>

        <div v-if="!isPersonal" data-testid="acl-inheritance-card" class="rounded-xl border border-zinc-200 p-4 dark:border-zinc-800">
          <div class="flex items-center justify-between gap-3">
            <div>
              <p class="text-sm font-semibold">{{ t('acl.inheritance.title') }}</p>
              <p class="mt-0.5 text-xs text-zinc-500">
                {{ inheritanceHint }}
              </p>
            </div>
            <div class="flex shrink-0 items-center gap-2">
              <Badge v-if="panel.inheritPermissions.value === true" data-testid="acl-inherited-badge" variant="system">
                {{ t('acl.inheritance.inheritedBadge') }}
              </Badge>
              <Badge v-else-if="panel.inheritPermissions.value === false" data-testid="acl-explicit-badge" variant="custom">
                {{ t('acl.inheritance.explicitBadge') }}
              </Badge>
              <Badge v-else data-testid="acl-inheritance-unknown-badge" variant="custom">
                {{ t('acl.inheritance.unknownBadge') }}
              </Badge>
              <button
                type="button"
                data-testid="acl-inheritance-toggle"
                role="switch"
                :aria-checked="panel.inheritPermissions.value === true"
                :aria-label="t('acl.inheritance.title')"
                :aria-disabled="!effectiveCanWrite"
                :disabled="!effectiveCanWrite || panel.isSaving.value || panel.inheritPermissions.value === null"
                class="relative inline-flex h-6 w-11 shrink-0 items-center rounded-full transition-colors focus-visible:outline-pulse disabled:opacity-60"
                :class="panel.inheritPermissions.value === true ? 'bg-pulse' : 'bg-zinc-300 dark:bg-zinc-700'"
                @click="onToggleInheritance"
              >
                <span
                  class="inline-block h-4 w-4 transform rounded-full bg-white shadow transition-transform"
                  :class="panel.inheritPermissions.value === true ? 'translate-x-6' : 'translate-x-1'"
                  aria-hidden="true"
                />
              </button>
            </div>
          </div>
        </div>

        <div v-if="!isPersonal" class="mt-3 flex items-center justify-between gap-2">
          <!-- Not a live region: the switch exposes its state through `aria-checked` and the outcome
               is announced once, through the panel-local live region below. -->
          <p class="text-[13px] text-zinc-500" aria-live="off">{{ inheritanceStatus }}</p>
          <Button
            size="xs"
            variant="primary"
            type="button"
            data-testid="acl-add"
            :disabled="!effectiveCanWrite || panel.isSaving.value"
            @click="openAdd"
          >
            <Plus class="h-3.5 w-3.5" aria-hidden="true" />{{ t('acl.panel.add') }}
          </Button>
        </div>

        <!-- P1-05: while the grant form is open it owns the refusal, and this banner would render
             the same string a second time — behind the form's own scrim, where it cannot be read. -->
        <p
          v-if="panel.error.value && !showForm"
          data-testid="acl-error"
          role="note"
          class="mt-3 rounded-xl border border-red-300 bg-red-50 p-3 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950"
        >
          {{ t(panel.error.value) }}
          <button v-if="errorRecovery === 'retry'" type="button" data-testid="acl-retry" class="underline focus-visible:outline-pulse" @click="retry">
            {{ t('common.actions.retry') }}
          </button>
          <!-- orient: repeating cannot change a deterministic refusal, so the way out is named. On
               `noAccess` the only way out of an unknowable item is to leave it. -->
          <button
            v-else-if="errorRecovery === 'escalate'"
            type="button"
            data-testid="acl-escalate"
            class="underline focus-visible:outline-pulse"
          >
            {{ t('browse.recovery.escalate') }}
          </button>
          <button
            v-else-if="showOrientBack"
            type="button"
            data-testid="acl-back"
            :title="t('acl.panel.backToDriveHint')"
            :aria-label="t('acl.panel.backToDrive')"
            class="underline focus-visible:outline-pulse"
            @click="close"
          >
            {{ t('acl.panel.backToDrive') }}
          </button>
        </p>

        <!-- The saving note is legible text, NOT a destination: the message is spoken by the one
             buffer below, so a write in flight never doubles the panel's live regions (DEC-A11Y-05). -->
        <p v-if="panel.isSaving.value" data-testid="acl-saving" class="sr-only">
          {{ t('acl.form.saving') }}
        </p>

        <!-- Panel-local live region (LoginView pattern): one buffer, never the global toast history,
             and the only thing that speaks an outcome. While the grant dialog is up, the dialog's
             own sink is the one destination and the panel's message is handed to it, so there is
             never a second sink and never an outcome spoken from behind a scrim (P1-05/P1-07). -->
        <AclLiveRegion v-if="!showForm" :announcement="announcement" />

        <div v-if="panel.isLoading.value" role="status" :aria-label="t('common.actions.loading')" class="mt-3 flex flex-col gap-1.5">
          <div v-for="i in [1, 2, 3]" :key="i" data-testid="acl-skeleton" class="h-10 animate-pulse rounded-xl bg-zinc-200 dark:bg-zinc-800" />
        </div>

        <div v-else-if="showInheritedEmpty" data-testid="acl-empty-inherited" class="mt-3 rounded-xl border border-dashed border-zinc-300 p-5 dark:border-zinc-700">
          <p class="text-[13px] font-medium">{{ t('acl.empty.inheritedTitle') }}</p>
          <p class="mt-0.5 text-[13px] text-zinc-500">{{ t('acl.empty.inheritedHint') }}</p>
        </div>

        <div v-else-if="showBrokenEmpty" data-testid="acl-empty-broken" class="mt-3 rounded-xl border border-dashed border-zinc-300 p-5 dark:border-zinc-700">
          <p class="text-[13px] font-medium">{{ t('acl.empty.brokenTitle') }}</p>
          <p class="mt-0.5 text-[13px] text-zinc-500">{{ t('acl.empty.brokenHint') }}</p>
        </div>

        <BaseDataTable
          v-else-if="panel.showTable.value"
          :columns="columns"
          :rows="rows"
          density="compact"
          :empty-message="t('acl.empty.brokenTitle')"
          :empty-title="t('acl.empty.brokenTitle')"
          :empty-hint="t('acl.empty.brokenHint')"
          :global-filter-fields="['subject']"
          class="mt-3"
        >
          <template #cell:subject="{ row }">
            <span class="flex flex-col">
              <span class="flex items-center gap-1.5 text-[13px] font-medium">
                <span
                  v-if="isEveryoneGrant(row.grant as AclGrant)"
                  data-testid="acl-everyone-marker"
                  class="inline-flex items-center text-amber-600 dark:text-amber-400"
                >
                  <Globe class="h-3.5 w-3.5" aria-hidden="true" />
                </span>
                <span>{{ String(row.subject) }}</span>
              </span>
              <span class="text-xs text-zinc-500">{{ subjectTypeLabel(row.grant as AclGrant) }}</span>
              <span
                v-if="isEveryoneGrant(row.grant as AclGrant)"
                :data-testid="`acl-everyone-marker-${String(row.id)}`"
                :aria-label="t('acl.warnings.everyoneMarkerLabel')"
                role="img"
                class="text-xs text-amber-700 dark:text-amber-300"
              >
                {{ t('acl.warnings.everyoneMarkerLabel') }}
              </span>
            </span>
          </template>
          <template #cell:level="{ row }">
            <!-- UX-B83-P2-02: neutral chip, rank in typography. `blocked` (red) on this row was the
                 same red as the "Remover" button beside it, and the same level was green here and
                 amber in the modal. Public exposure keeps the colour; privilege does not. -->
            <Badge
              :variant="badgeVariant((row.grant as AclGrant).level)"
              :class="aclLevelTypography((row.grant as AclGrant).level)"
            >
              {{ t(`acl.levels.${levelKey((row.grant as AclGrant).level)}`) }}
            </Badge>
          </template>
          <template #cell:actions="{ row }">
            <span v-if="effectiveCanWrite" class="inline-flex items-center gap-2">
              <button
                type="button"
                :data-testid="`acl-edit-${String(row.id)}`"
                :aria-label="t('acl.table.edit', { label: String(row.subject) })"
                class="inline-flex min-h-11 min-w-11 items-center justify-center rounded-lg px-1.5 hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800"
                @click="openEdit(row.grant as AclGrant)"
              >
                <Pencil class="h-3.5 w-3.5" aria-hidden="true" />
              </button>
              <button
                type="button"
                :data-testid="`acl-remove-${String(row.id)}`"
                :aria-label="t('acl.table.remove', { label: String(row.subject) })"
                class="inline-flex min-h-11 min-w-11 items-center justify-center rounded-lg px-1.5 text-red-600 hover:bg-zinc-100 focus-visible:outline-pulse dark:text-red-400 dark:hover:bg-zinc-800"
                @click="askRemove(row.grant as AclGrant)"
              >
                <Trash2 class="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            </span>
            <span v-else class="text-xs text-zinc-400">—</span>
          </template>
        </BaseDataTable>
      </div>

      <div class="flex flex-wrap justify-end gap-2 border-t border-zinc-200 p-4 dark:border-zinc-800">
        <Button variant="ghost" size="sm" type="button" data-testid="acl-close" :aria-label="t('acl.panel.close')" @click="close">
          {{ t('acl.panel.footerClose') }}
        </Button>
      </div>
    </div>

    <GrantFormModal
      v-if="effectiveCanManage"
      :open="showForm"
      :editing="editing"
      :candidates="candidates"
      :saving="panel.isSaving.value"
      :external-error="formExternalError"
      :pending-announcement="formAnnouncement"
      @close="showForm = false; editing = null"
      @clear-error="panel.clearWriteRefusal()"
      @save="onSaveForm"
    />

    <ConfirmDialog
      v-if="effectiveCanManage"
      :open="pendingBreak"
      :title="t('acl.inheritance.breakTitle')"
      :message="t('acl.inheritance.breakMessage')"
      :confirm-label="t('acl.inheritance.breakConfirm')"
      :checkbox-label="t('acl.inheritance.breakAcknowledge')"
      :danger="true"
      :loading="panel.isSaving.value"
      @close="pendingBreak = false"
      @confirm="onConfirmBreak"
    />

    <!-- FE-02. `danger` because this is a decision about blocking a send, which is what the amber
         EVERYONE_PUBLIC_EXPOSURE banner is NOT: the banner describes the state, this one decides
         about the payload, and two reds side by side would split one meaning in two colours. The
         grant form stays OPEN underneath - the draft is the user's, and closing it would throw away
         the edit that led here. DEC-A11Y-05: the dialog IS the announcement, so `announce()` is not
         called on the way in; a second sink would say the refusal twice. -->
    <!-- Teleported, and that is the whole point of the wrapper. `div.acl-panel` is itself a fixed
         element with `z-50`, so it owns a stacking context: any z-index given to a child of it is
         resolved INSIDE that context and can never lift the child above a sibling of the panel.
         The grant form is exactly such a sibling — `Modal.vue` teleports to `body` — so an inline
         gate is painted over by the form even with `z-[60]`, and its confirm button sits underneath
         the form's own "Salvar". Teleporting puts the gate in the same context as the form, where
         the layer decides. Measured in a real browser at 375x800. -->
    <Teleport to="body">
      <ConfirmDialog
        v-if="effectiveCanManage"
        :open="panel.pendingSoleEveryone.value !== null"
        :title="t('acl.guard.everyoneSoleManage.title')"
        :message="t('acl.guard.everyoneSoleManage.message')"
        :checkbox-label="t('acl.guard.everyoneSoleManage.acknowledge')"
        :confirm-label="t('acl.guard.everyoneSoleManage.confirm')"
        :danger="true"
        :loading="panel.isSaving.value"
        layer-class="z-[60]"
        @close="panel.cancelSoleEveryoneManage()"
        @confirm="onConfirmSoleEveryone"
      />
    </Teleport>

    <ConfirmDialog
      v-if="effectiveCanManage"
      :open="pendingRemove !== null"
      :title="t('acl.remove.title')"
      :message="t('acl.remove.message', { label: pendingRemove ? subjectLabel(pendingRemove) : '' })"
      :confirm-label="t('acl.remove.confirm')"
      :danger="true"
      :loading="removing"
      @close="pendingRemove = null"
      @confirm="onConfirmRemove"
    />
  </div>
</template>
