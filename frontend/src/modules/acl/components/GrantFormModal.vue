<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Button from '@/components/ui/Button.vue'
import Modal from '@/components/ui/Modal.vue'
import Badge from '@/components/ui/Badge.vue'
import { ChevronDown, TriangleAlert, X } from 'lucide-vue-next'
import type { AclGrant, AclGrantInput, AclLevel, AclSubjectCandidate, AclSubjectType } from '@/modules/acl/model/acl'
import { ACL_LEVELS, ACL_SUBJECTS, aclLevelTypography, aclLevelVariant, toCumulativePermissions } from '@/modules/acl/model/acl'
import { useGrantCandidates } from '@/modules/acl/composables/useGrantCandidates'

const props = withDefaults(
  defineProps<{
    open: boolean
    editing?: AclGrant | null
    candidates?: AclSubjectCandidate[]
    saving?: boolean
    /** Refusal decided by the panel (duplicate subject), shown inline next to the local errors. */
    externalError?: string | null
    /**
     * An outcome the panel announced while this dialog is up. Handed to this dialog's single sink
     * instead of the panel's, so the message is spoken from the layer the user is looking at and is
     * still spoken only once. `null` for anything announced before the dialog opened.
     */
    pendingAnnouncement?: { seq: number; message: string } | null
  }>(),
  { editing: null, candidates: () => [], saving: false, externalError: null, pendingAnnouncement: null },
)

const emit = defineEmits<{ (e: 'close'): void; (e: 'save', input: AclGrantInput): void; (e: 'clear-error'): void }>()

const { t } = useI18n()
const searchId = 'grant-search'
const subjectIdFieldId = 'grant-subject-id'
const everyoneConfirmId = 'grant-everyone-confirm'
const subjectKindLegendId = 'grant-subject-kind-legend'
const advancedToggleId = 'grant-advanced-toggle'
const advancedRegionId = 'grant-advanced-region'
const subjectIdLockedHintId = 'grant-subject-id-locked-hint'

const subjectType = ref<AclSubjectType>('USER')
const query = ref('')
const selectedId = ref('')
const selectedLabel = ref('')
/** True when the search produced the identifier, which makes the raw field a read-only echo. */
const subjectIdFromSearch = ref(false)
const advancedOpen = ref(false)
const levels = ref<AclLevel[]>(['READ'])
const everyoneConfirmed = ref(false)
const formError = ref('')
const levelRefs = ref<Record<string, HTMLInputElement | null>>({})

const grantSearch = useGrantCandidates()

const hasOverride = computed(() => props.candidates.length > 0)
const isEveryone = computed(() => subjectType.value === 'EVERYONE')
const everyoneManage = computed(() => isEveryone.value && levels.value.includes('MANAGE'))
const levelIds = computed<Record<AclLevel, string>>(() => ({
  READ: 'grant-level-READ',
  WRITE: 'grant-level-WRITE',
  DELETE: 'grant-level-DELETE',
  MANAGE: 'grant-level-MANAGE',
}))

function setLevelRef(level: AclLevel, element: unknown): void {
  levelRefs.value[level] = (element as HTMLInputElement | null) ?? null
}

/** READ is the base capability; turning it off clears every level that depends on it. */
function toggleLevel(level: AclLevel, checked: boolean): void {
  if (checked) {
    levels.value = toCumulativePermissions([...levels.value, level])
  } else {
    const cut = ACL_LEVELS.indexOf(level)
    levels.value = levels.value.filter((current) => ACL_LEVELS.indexOf(current) < cut)
  }
  clearErrors()
}

function clearErrors(): void {
  formError.value = ''
  emit('clear-error')
}

function onLevelKeydown(event: KeyboardEvent, index: number): void {
  // The level grid is 2x2: horizontal arrows move one cell, vertical arrows move a full row.
  const deltas: Record<string, number> = { ArrowRight: 1, ArrowLeft: -1, ArrowDown: 2, ArrowUp: -2 }
  const delta = deltas[event.key]
  if (delta === undefined) return
  event.preventDefault()
  const next = (index + delta + ACL_LEVELS.length) % ACL_LEVELS.length
  levelRefs.value[ACL_LEVELS[next] as AclLevel]?.focus()
}

function resetFromEditing(): void {
  const editing = props.editing
  subjectType.value = editing?.subjectType ?? 'USER'
  levels.value =
    editing && editing.level && editing.level !== 'unknown' ? toCumulativePermissions([editing.level]) : ['READ']
  selectedId.value = editing?.subjectUserId ?? editing?.subjectGroupId ?? ''
  selectedLabel.value = editing?.subjectLabel ?? ''
  // The disclosure is a fallback, not the main path: it starts closed on every open.
  subjectIdFromSearch.value = false
  advancedOpen.value = false
  // Editing an EVERYONE grant still requires a fresh explicit confirmation: the stored grant proves
  // someone confirmed once, not that this escalation was read.
  everyoneConfirmed.value = false
  query.value = ''
  formError.value = ''
  emit('clear-error')
}

watch(
  () => props.open,
  (open) => {
    if (open) resetFromEditing()
  },
  { immediate: true },
)

watch(
  () => props.editing,
  () => {
    if (props.open) resetFromEditing()
  },
)

const filteredCandidates = computed(() => {
  if (hasOverride.value) {
    const q = query.value.trim().toLowerCase()
    if (q === '') return props.candidates.slice(0, 8)
    return props.candidates.filter((c) => c.label.toLowerCase().includes(q)).slice(0, 8)
  }
  return grantSearch.candidates.value
})

const isSearching = computed(() => !hasOverride.value && grantSearch.isSearching.value)
const searchError = computed(() => (hasOverride.value ? null : grantSearch.searchError.value))

const searchDisabled = computed(() => isEveryone.value)

function refreshCandidates(): void {
  if (hasOverride.value) return
  if (isEveryone.value) {
    grantSearch.clear()
    return
  }
  void grantSearch.search(subjectType.value, query.value)
}

function selectSubject(type: AclSubjectType): void {
  subjectType.value = type
  selectedId.value = ''
  selectedLabel.value = ''
  subjectIdFromSearch.value = false
  query.value = ''
  // A previous subject selection must never leak into a public EVERYONE grant.
  if (type !== 'EVERYONE') everyoneConfirmed.value = false
  clearErrors()
  refreshCandidates()
}

watch(
  () => props.open,
  (open) => {
    if (open) refreshCandidates()
  },
  { immediate: true },
)

watch(subjectType, () => {
  refreshCandidates()
})

watch(query, (value) => {
  if (hasOverride.value) return
  if (isEveryone.value) return
  grantSearch.searchDebounced(subjectType.value, value)
})

// Any change to the subject being granted retires a refusal that no longer describes the payload.
watch(selectedId, () => {
  if (formError.value !== '' || props.externalError !== null) clearErrors()
})

function chooseCandidate(candidate: AclSubjectCandidate): void {
  selectedId.value = candidate.id
  selectedLabel.value = candidate.label
  subjectIdFromSearch.value = true
  query.value = ''
  clearErrors()
}

function clearSelection(): void {
  selectedId.value = ''
  selectedLabel.value = ''
  subjectIdFromSearch.value = false
  clearErrors()
}

function onSubjectIdTyped(): void {
  // Hand-editing the identifier takes the field back from the search.
  subjectIdFromSearch.value = false
}

function onEveryoneConfirm(checked: boolean): void {
  everyoneConfirmed.value = checked
  if (checked) clearErrors()
}

const visibleError = computed(() => formError.value || props.externalError || '')

/**
 * The one and only announcement destination in this dialog (UX-R01 / DEC-A11Y-05). Every visible
 * counterpart below is a decorative `role="note"`: a `role="alert"` that fires on mount re-spoke
 * the EVERYONE notice every time the card appeared, and a second `aria-live` next to it made the
 * same message speak twice. Refusal first — it is the only message that is the user's own action
 * failing — then the search, then the pending confirmation.
 */
const modalAnnouncement = computed(() => {
  // A panel outcome wins: it is the authoritative account of the write the user just attempted.
  if (props.pendingAnnouncement) return props.pendingAnnouncement.message
  if (visibleError.value) return t(visibleError.value)
  if (searchError.value) return t(searchError.value)
  if (isEveryone.value && !everyoneConfirmed.value) return t('acl.form.everyoneConfirmRequired')
  if (isSearching.value) return t('acl.form.searching')
  return ''
})

const saveDisabled = computed(() => props.saving || (isEveryone.value && !everyoneConfirmed.value))
const includedLevelsLabel = computed(() =>
  ACL_LEVELS.filter((level) => levels.value.includes(level))
    .map((level) => t(`acl.levels.${level}`))
    .join(' · '),
)

type BadgeVariant = 'default' | 'system' | 'custom' | 'active' | 'blocked' | 'warning'

function levelVariant(level: AclLevel): BadgeVariant {
  const variant = aclLevelVariant(level)
  return variant === 'unknown' ? 'custom' : variant
}

function onSave(): void {
  formError.value = ''
  if (!isEveryone.value && selectedId.value.trim() === '') {
    formError.value = 'acl.form.required'
    return
  }
  if (levels.value.length === 0) {
    formError.value = 'acl.form.required'
    return
  }
  if (isEveryone.value && !everyoneConfirmed.value) {
    formError.value = 'acl.form.everyoneConfirmRequired'
    return
  }
  const input: AclGrantInput = {
    subjectType: subjectType.value,
    subjectUserId: subjectType.value === 'USER' ? selectedId.value.trim() : null,
    subjectGroupId: subjectType.value === 'GROUP' ? selectedId.value.trim() : null,
    permissions: toCumulativePermissions(levels.value),
  }
  if (isEveryone.value) input.confirmPublicExposure = true
  emit('save', input)
}
</script>

<template>
  <Modal
    :open="open"
    :title="editing ? t('acl.form.titleEdit') : t('acl.form.titleNew')"
    size="md"
    @close="emit('close')"
  >
    <div data-testid="grant-modal" class="flex flex-col">
      <!-- The single sink for this dialog: local messages and the panel's own outcomes both land
           here, so no message is ever spoken from behind this scrim and none is spoken twice. -->
      <p data-testid="grant-modal-live" aria-live="polite" class="sr-only">{{ modalAnnouncement }}</p>
      <div
        data-testid="grant-modal-body"
        class="flex max-h-[60vh] flex-col gap-4 overflow-y-auto pr-1 sm:max-h-[70vh]"
      >
      <fieldset>
        <legend :id="subjectKindLegendId" class="text-sm font-semibold">{{ t('acl.form.subjectKind') }}</legend>
        <div class="mt-2 grid grid-cols-3 gap-2" role="radiogroup" :aria-labelledby="subjectKindLegendId">
          <button
            v-for="subject in ACL_SUBJECTS"
            :key="subject"
            type="button"
            :data-testid="`grant-subject-${subject}`"
            role="radio"
            :aria-checked="subjectType === subject"
            :aria-label="t(`acl.subjects.${subject}`)"
            class="min-h-[44px] rounded-xl border p-2.5 text-left text-[13px] font-medium focus-visible:outline-pulse"
            :class="subjectType === subject ? 'border-pulse bg-pulse/10' : 'border-zinc-300 dark:border-zinc-700'"
            @click="selectSubject(subject)"
          >
            {{ t(`acl.subjects.${subject}`) }}
          </button>
        </div>
      </fieldset>

      <div
        v-if="isEveryone"
        data-testid="grant-everyone-warning"
        role="note"
        class="flex flex-col gap-2 rounded-xl border p-3 text-[13px]"
        :class="everyoneManage ? 'border-red-400 bg-red-50 text-red-700 dark:border-red-700 dark:bg-red-950' : 'border-amber-400 bg-amber-50 text-amber-900 dark:border-amber-700 dark:bg-amber-950'"
      >
        <p class="flex items-start gap-2 font-semibold">
          <TriangleAlert class="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{{ t('acl.subjects.EVERYONE') }}</span>
        </p>
        <p>{{ t('acl.form.everyoneHint') }}</p>
        <p v-if="everyoneManage" data-testid="grant-everyone-danger" class="font-semibold">
          {{ t('acl.form.everyoneDanger') }}
        </p>
        <p
          v-if="!everyoneConfirmed"
          data-testid="grant-everyone-confirm-required"
          role="note"
          class="text-[13px] font-medium"
        >
          {{ t('acl.form.everyoneConfirmRequired') }}
        </p>
        <label :for="everyoneConfirmId" class="flex min-h-11 cursor-pointer items-center gap-2 font-medium">
          <input
            :id="everyoneConfirmId"
            v-model="everyoneConfirmed"
            data-testid="grant-everyone-confirm"
            type="checkbox"
            name="everyone-confirm"
            class="h-4 w-4 focus-visible:outline-pulse"
            :aria-checked="everyoneConfirmed"
            @update:model-value="onEveryoneConfirm"
          />
          <span>{{ t('acl.form.everyoneConfirm') }}</span>
        </label>
      </div>

      <div>
        <label :for="searchId" class="flex flex-col gap-1 text-[13px]">
          <span class="font-semibold">{{ t('acl.form.subjectLabel') }}</span>
          <input
            :id="searchId"
            v-model="query"
            data-testid="grant-search"
            type="search"
            name="grant-search"
            :placeholder="t('acl.form.searchPlaceholder')"
            :aria-describedby="`${searchId}-hint`"
            :disabled="searchDisabled"
            class="h-9 rounded-lg border border-zinc-300 bg-white px-2.5 text-[13px] focus-visible:outline-pulse disabled:cursor-not-allowed disabled:opacity-50 dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <p v-if="searchDisabled" :id="`${searchId}-hint`" data-testid="grant-subject-search-hint" class="mt-1 text-[13px] text-zinc-500">
          {{ t('acl.form.everyoneHint') }}
        </p>
        <div v-if="selectedId" data-testid="grant-chip" class="mt-2 inline-flex items-center gap-1.5 rounded-full bg-zinc-100 px-2.5 py-1 text-xs font-medium dark:bg-zinc-800">
          <span>{{ selectedLabel || selectedId }}</span>
          <button
            type="button"
            data-testid="grant-chip-clear"
            :aria-label="t('common.actions.clear')"
            class="inline-flex min-h-11 min-w-11 items-center justify-center rounded-full hover:bg-zinc-200 focus-visible:outline-pulse dark:hover:bg-zinc-700"
            @click="clearSelection"
          >
            <X class="w-3 h-3" aria-hidden="true" />
          </button>
        </div>
        <ul v-else-if="!searchDisabled" class="mt-2 flex max-h-32 flex-col gap-1 overflow-y-auto" role="listbox" :aria-label="t('acl.form.subjectResults')">
          <li v-for="candidate in filteredCandidates" :key="candidate.id">
            <button
              type="button"
              :data-testid="`grant-candidate-${candidate.id}`"
              role="option"
              :aria-selected="false"
              class="flex min-h-11 w-full items-center rounded-lg px-2.5 text-left text-[13px] hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800"
              @click="chooseCandidate(candidate)"
            >
              {{ candidate.label }}
            </button>
          </li>
        </ul>
        <p v-if="isSearching" data-testid="grant-searching" role="note" class="mt-1 text-[13px] text-zinc-500">{{ t('acl.form.searching') }}</p>
        <p v-else-if="searchError" data-testid="grant-search-error" role="note" class="mt-1 text-[13px] text-red-600 dark:text-red-400">{{ t(searchError) }}</p>
        <p v-else-if="!searchDisabled && filteredCandidates.length === 0" class="mt-1 text-[13px] text-zinc-500">{{ t('acl.form.noCandidates') }}</p>

        <!-- P1-08 / UX-R12: the search is the main path and is always visible. The raw identifier
             is a legitimate integration fallback, so it is kept — behind a closed disclosure, and
             read-only once the search already defined the value. -->
        <button
          :id="advancedToggleId"
          type="button"
          data-testid="grant-advanced-toggle"
          class="mt-2 inline-flex min-h-11 w-full items-center justify-between gap-2 rounded-lg px-1 text-left text-[13px] font-medium hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800"
          :aria-expanded="advancedOpen"
          aria-controls="grant-advanced-region"
          @click="advancedOpen = !advancedOpen"
        >
          <span>{{ t('acl.form.advanced') }}</span>
          <ChevronDown
            class="h-4 w-4 shrink-0 transition-transform"
            :class="advancedOpen ? 'rotate-180' : ''"
            aria-hidden="true"
          />
        </button>
        <p :id="`${advancedToggleId}-hint`" class="mt-1 text-xs text-zinc-500">{{ t('acl.form.advancedHint') }}</p>
        <div v-if="advancedOpen" :id="advancedRegionId" class="mt-2">
          <label :for="subjectIdFieldId" class="flex flex-col gap-1 text-[13px]">
            <span>{{ t('acl.form.subjectIdLabel') }}</span>
            <input
              :id="subjectIdFieldId"
              v-model="selectedId"
              data-testid="grant-subject-id"
              type="text"
              name="grant-subject-id"
              inputmode="text"
              autocomplete="off"
              :disabled="searchDisabled"
              :readonly="subjectIdFromSearch"
              :aria-describedby="subjectIdFromSearch ? subjectIdLockedHintId : undefined"
              class="h-9 rounded-lg border border-zinc-300 bg-white px-2.5 font-mono text-[13px] focus-visible:outline-pulse disabled:cursor-not-allowed disabled:opacity-50 read-only:bg-zinc-50 dark:border-zinc-700 dark:bg-zinc-900 dark:read-only:bg-zinc-800"
              @input="onSubjectIdTyped"
            />
          </label>
          <p
            v-if="subjectIdFromSearch"
            :id="subjectIdLockedHintId"
            data-testid="grant-subject-id-locked-hint"
            class="mt-1 text-xs text-zinc-500"
          >
            {{ t('acl.form.subjectIdLocked') }}
          </p>
        </div>
      </div>

      <fieldset>
        <legend class="text-sm font-semibold">{{ t('acl.form.levelLabel') }}</legend>
        <div
          data-testid="grant-level-grid"
          role="group"
          :aria-label="t('acl.form.levelGroupLabel')"
          class="mt-2 grid grid-cols-2 gap-2"
        >
          <label
            v-for="(lv, index) in ACL_LEVELS"
            :key="lv"
            :for="levelIds[lv]"
            class="flex min-h-11 cursor-pointer items-center gap-2 rounded-xl border p-2.5 focus-within:outline-pulse"
            :class="levels.includes(lv) ? 'border-pulse bg-pulse/10' : 'border-zinc-300 dark:border-zinc-700'"
          >
            <input
              :id="levelIds[lv]"
              :ref="(element) => setLevelRef(lv, element)"
              :data-testid="`grant-level-${lv}`"
              type="checkbox"
              :name="`grant-level-${lv}`"
              class="h-4 w-4 shrink-0"
              :checked="levels.includes(lv)"
              :aria-checked="levels.includes(lv)"
              :aria-disabled="saving"
              @change="toggleLevel(lv, ($event.target as HTMLInputElement).checked)"
              @keydown="onLevelKeydown($event, index)"
            />
            <!-- UX-B83-P2-02: the same level cannot be amber here and green in the table, so both
                 surfaces use the neutral chip and let typography carry the rank. -->
            <Badge :variant="levelVariant(lv)" :class="aclLevelTypography(lv)">{{ t(`acl.levels.${lv}`) }}</Badge>
          </label>
        </div>
        <p class="mt-1.5 text-xs text-zinc-500">{{ t('acl.levels.hint') }}</p>
        <p data-testid="grant-level-included" class="mt-0.5 text-xs text-zinc-500">
          {{ t('acl.form.levelIncluded', { levels: includedLevelsLabel }) }}
        </p>
      </fieldset>

      <p
        v-if="visibleError"
        data-testid="grant-form-error"
        role="note"
        class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950"
      >
        {{ t(visibleError) }}
      </p>
      </div>
    </div>

    <template #footer>
      <Button variant="ghost" size="sm" type="button" data-testid="grant-cancel" :disabled="saving" @click="emit('close')">
        {{ t('common.actions.cancel') }}
      </Button>
      <Button
        size="sm"
        type="button"
        data-testid="grant-save"
        :loading="saving"
        :disabled="saveDisabled"
        @click="onSave"
      >
        {{ saving ? t('acl.form.saving') : t('acl.form.save') }}
      </Button>
    </template>
  </Modal>
</template>
