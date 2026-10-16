<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { ArrowUp, Download, FileText, Folder as FolderIcon, FolderLock, FolderPlus, LayoutGrid, List, Pencil, Shield, SlidersHorizontal, Trash2, Upload } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import BaseDataTable, { type DataTableColumn } from '@/components/ui/BaseDataTable.vue'
import Badge from '@/components/ui/Badge.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import { ROW_ACTION_TARGET_SIZE, useRowActionRevealClass } from '@/components/ui/dataTableCompact'
import { recoveryForErrorKey } from '@/lib/errorRecovery'
import { rootRepairHintKey } from '@/modules/drive/model/driveErrors'
import FolderBreadcrumb from '@/modules/folders/components/FolderBreadcrumb.vue'
import FolderFormModal from '@/modules/folders/components/FolderFormModal.vue'
import FolderDeleteModal from '@/modules/folders/components/FolderDeleteModal.vue'
import DocumentFormModal from '@/modules/documents/components/DocumentFormModal.vue'
import AclPanel from '@/modules/acl/components/AclPanel.vue'
import { useAclStore } from '@/modules/acl/store/useAclStore'
import { hasDriveRead, useDriveBrowse } from '@/modules/drive/composables/useDriveBrowse'
import { useDriveActions } from '@/modules/drive/composables/useDriveActions'
import { useTypeStore } from '@/modules/types/store/useDocumentTypeStore'

const props = withDefaults(defineProps<{ id?: string }>(), { id: undefined })
const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const drive = useDriveBrowse()
const actions = useDriveActions(drive, router)
const typeStore = useTypeStore()
const acl = useAclStore()
const filtersOpen = ref(false)
const deleteConflict = ref(false)
const routeId = computed(() => (props.id ?? route.params.id ?? null) as string | null)
const quick = drive.quick
const globalQuery = drive.globalQuery
const fromPath = computed(() => (drive.currentId.value ? `/drive/${drive.currentId.value}` : '/drive'))
const advancedCount = computed(() => (drive.globalAdvancedActive.value ? [drive.globalStatus.value, drive.globalTypeId.value, drive.globalDateFrom.value, drive.globalDateTo.value].filter((v) => v !== '').length : 0))
const columns = computed<DataTableColumn[]>(() => [
  { key: 'name', label: t('drive.columns.name') },
  { key: 'version', label: t('drive.columns.version') },
  { key: 'status', label: t('drive.columns.status') },
  { key: 'publisher', label: t('drive.columns.publisher') },
  { key: 'updated', label: t('drive.columns.updated') },
  { key: 'actions', label: t('drive.columns.actions') },
])
const rows = computed<Record<string, unknown>[]>(() => drive.entries.value
  // Defesa em profundidade: backend filtra com enforcement ON; UI nunca exibe sem-READ.
  .filter((entry) => hasDriveRead(entry))
  .map((e) => ({ ...e, updated: e.updatedAt ?? '—' })))
const isFreshEmpty = computed(() => !drive.isLoading.value && !drive.listError.value && rows.value.length === 0 && quick.value.trim() === '' && !drive.globalActive.value)
/** REQ-B-01/03: the pinned personal card shows only on the home; inside it, the common list is the area's content. */
const isHome = computed(() => drive.currentId.value === null)
const pinnedPersonal = computed(() => (isHome.value ? drive.personalFolder.value : null))
/** REQ-A-03: the CTA label is the same word at the root and inside a folder; only the key is scoped. */
const createFolderLabelKey = computed(() => (isHome.value ? 'drive.actions.createRootFolder' : 'drive.newFolder'))
/** REQ-B-10: the personal area has its own empty copy (its CTA stays the toolbar's "Nova pasta"). */
const personalEmpty = computed(() => isFreshEmpty.value && drive.isPersonalArea.value)
/**
 * UX-B83-P1-02 / P1-03 / C1 — the five listing states are mutually exclusive, and every consequence of a
 * failed load is derived from this one flag instead of being re-decided at each place that renders:
 *
 * - the empty state is suppressed, because "Crie uma pasta" is an invitation whose success depends on
 *   the resource that just failed;
 * - creating a folder and uploading are blocked, with the reason next to the controls, for the same
 *   reason (UX-R05: no CTA whose success depends on the resource that failed stays enabled);
 * - the recovery offered is chosen by the error's code (UX-R06), not by the fact that an error exists.
 *
 * C1: it reads `listError` and **only** `listError`. It used to read the single shared `error`, which
 * `searchGlobal` also wrote — so a failed global search disarmed "Nova pasta" on a Drive that had
 * loaded fine, under a reason ("a criação fica disponível quando o Drive carregar") the screen had just
 * proved false.
 */
const loadFailed = computed(() => drive.listError.value !== null)
const listRecovery = computed(() => recoveryForErrorKey(drive.listError.value))
const searchRecovery = computed(() => recoveryForErrorKey(drive.searchError.value))
const escalateOpen = ref(false)
/**
 * The search banner keeps its **own** escalation disclosure. Sharing one `ref` with the listing banner
 * would open the other banner's hint too, and the two `aria-controls` ids would collide, so a screen
 * with both failures would announce one answer twice.
 */
const searchEscalateOpen = ref(false)
const reasonId = 'drive-new-folder-reason'
const uploadReasonId = 'drive-upload-reason'
const escalateId = 'drive-escalate-hint'
const searchEscalateId = 'drive-search-escalate-hint'
/**
 * FE-01: the step is per CAUSE, not per banner. The five root causes have five different repairs,
 * and `browse.recovery.escalate` ("check with the company administrator") was wrong for four of
 * them: the administrator has no action on a provisioning failure, and for the self-caused one the
 * administrator is most likely the user reading the screen.
 */
const listHintKey = computed(() => rootRepairHintKey(drive.listError.value))
const searchHintKey = computed(() => rootRepairHintKey(drive.searchError.value))
/**
 * Below 768 the listing is a card per row and there is no hover to reveal an action, so the reveal
 * has to be unconditional. `opacity-0` still hit-tests: a hidden trigger measures and clicks, which
 * is exactly the "looks fixed, stays unreachable" shape UX-B83-P1-01 was reported for.
 *
 * The class string comes from `useRowActionRevealClass()` rather than being rewritten here: the sixth
 * consumer is exactly the one that had drifted, and a copy of a shared constant is a constant that
 * will drift again.
 */
const rowActionRevealClass = useRowActionRevealClass()
function openCreateFolder(): void {
  if (loadFailed.value) return
  actions.openCreateFolder()
}
/** C3: the upload shares the listing's fate, so it gets the same guard as the drop zone. */
function openUpload(): void {
  if (loadFailed.value) return
  actions.openUpload()
}
const uploadDisabledTitle = computed(() => {
  if (loadFailed.value) return t('browse.errors.createBlocked')
  if (!drive.currentId.value) return t('drive.uploadNeedsFolder')
  return undefined
})
const parentId = computed<string | null>(() => {
  const trail = drive.breadcrumb.value
  if (trail.length === 0) return null
  if (trail.length === 1) return null
  return (trail[trail.length - 2] as { id: string }).id
})
async function syncFromRoute(): Promise<void> { await drive.load(routeId.value) }
onMounted(() => { void syncFromRoute() })
watch(routeId, () => { void syncFromRoute() })
watch(filtersOpen, (open) => {
  if (open && typeStore.page.content.length === 0) void typeStore.fetchPage({ page: 0, size: 100 })
})
async function navigateTo(id: string | null): Promise<void> {
  filtersOpen.value = false
  if (id === null) await router.push({ name: 'drive' })
  else await router.push({ name: 'drive-detail', params: { id } })
}
async function goUp(): Promise<void> { await navigateTo(parentId.value) }
/** REQ-B-02: entering the pinned personal card is a plain navigation to the personal folder. */
async function openPersonal(): Promise<void> {
  const node = pinnedPersonal.value
  if (node) await navigateTo(node.id)
}
async function searchGlobal(): Promise<void> {
  // A new attempt closes a disclosure from the previous failure: leaving it open would show the
  // guidance for a failure that no longer exists.
  searchEscalateOpen.value = false
  await drive.searchGlobal()
  filtersOpen.value = false
}
async function clearAdvanced(): Promise<void> {
  globalQuery.value = ''
  drive.clearGlobal()
  filtersOpen.value = false
  await drive.reload()
}
function statusVariant(status: unknown): 'active' | 'blocked' | 'system' {
  if (status === 'PUBLISHED') return 'active'
  if (status === 'ARCHIVED') return 'blocked'
  return 'system'
}
function onDrop(event: DragEvent): void {
  event.preventDefault()
  // C3 (UX-R05): a dropped file opens a modal whose POST lands on the same resource that just failed
  // to load, so the upload is refused at the door rather than after a round trip. Dropping still
  // cancels the browser's default, so the browser never navigates to the file either.
  if (loadFailed.value) return
  const files = event.dataTransfer?.files
  if (files && files.length > 0) {
    const first = files[0]
    if (first) actions.droppedFile.value = first
    actions.openUpload()
  }
}
function onDragOver(event: DragEvent): void { event.preventDefault() }
function onFiltersKeydown(event: KeyboardEvent): void { if (event.key === 'Escape') filtersOpen.value = false }
/**
 * ADR-025 / UX-PARECER R4: management is never assumed. The old default was `true` when the payload
 * carried neither `canManage` nor an effective level, so "Permissões" appeared on rows the user
 * cannot manage. An absent payload now fails closed to `false` — the backend is the source of
 * `canManage`, and hiding a management action is the safe direction.
 */
function resolveRowCanManage(row: Record<string, unknown>): boolean {
  const direct = row.canManage ?? row.can_manage
  if (typeof direct === 'boolean') return direct
  const level = row.effectivePermission ?? row.effective_permission ?? row.permission
  if (typeof level === 'string') {
    const upper = level.toUpperCase()
    return upper === 'MANAGE' || upper === 'ADMIN' || upper === 'OWNER'
  }
  return false
}

/**
 * REQ-B-06 / SPEC §12.1: "Permissões" is hidden for the whole personal subtree. The gate is
 * `rowCanManage && !personal`, where `personal` is the API's walk-up flag — never `rowCanManage`
 * alone, which would still offer sharing inside "Meus Documentos".
 *
 * 🟡-1: the management half is the ROW's capability (`resolveRowCanManage`, fail-closed), never the
 * store's optimistic global flag `acl.canManage` (default `true`). Reading the global flag offered
 * "Permissões" on every row before the panel was ever opened, including rows the backend answered
 * `canManage: false` for.
 */
function canShowPermissions(row: Record<string, unknown>): boolean {
  return resolveRowCanManage(row) && row.personal !== true
}
function openPermissions(row: Record<string, unknown>): void {
  const kind = String(row.kind ?? '')
  acl.openPanel({
    resourceType: kind === 'document' ? 'document' : 'folder',
    resourceId: String(row.id ?? ''),
    resourceName: String(row.name ?? ''),
    resourcePath: drive.breadcrumb.value.map((b) => String((b as { name: string }).name)).join(' / '),
    canManage: resolveRowCanManage(row),
    personal: row.personal === true,
  })
  actions.closeMenu()
}
</script>

<template>
  <section class="flex min-h-0 flex-1 flex-col gap-2 overflow-hidden" :aria-label="t('drive.title')" @drop="onDrop" @dragover="onDragOver">
    <h1 class="sr-only">{{ t('drive.title') }}</h1>
    <FolderBreadcrumb :trail="drive.breadcrumb.value" :loading="drive.isLoading.value && drive.breadcrumb.value.length === 0" @navigate="navigateTo" />
    <!-- REQ-B-01/02/03: the personal area as a PINNED card on the home, above "Área da empresa" and
         outside the common listing. `FolderLock` is NEUTRAL (zinc) on purpose: amber is the action
         token, and the personal area is context, not a call to action. -->
    <div v-if="pinnedPersonal" data-testid="drive-personal-section" class="shrink-0">
      <h2 class="mb-1.5 text-display-lg font-display">{{ t('drive.sections.personal') }}</h2>
      <button
        type="button"
        data-testid="drive-personal-card"
        :aria-label="t('drive.personal.open')"
        class="flex min-h-[44px] w-full items-center gap-3 rounded-2xl border border-zinc-200 p-3 text-left hover:bg-zinc-50 focus-visible:outline-pulse dark:border-zinc-800 dark:hover:bg-zinc-900"
        @click="openPersonal"
      >
        <FolderLock class="h-6 w-6 shrink-0 text-zinc-500 dark:text-zinc-400" aria-hidden="true" />
        <span class="flex min-w-0 flex-1 flex-col">
          <span class="truncate text-[15px] font-semibold">{{ pinnedPersonal.displayName ?? pinnedPersonal.name ?? t('drive.personal.title') }}</span>
          <span class="truncate text-[13px] text-zinc-500">{{ t('drive.personal.subtitle') }}</span>
        </span>
        <Badge variant="custom">{{ t('drive.personal.badge') }}</Badge>
      </button>
    </div>
    <!-- REQ-A-02: the home IS the root; the common listing gets its own section header. -->
    <h2 v-if="isHome" data-testid="drive-company-section" class="shrink-0 text-display-lg font-display">{{ t('drive.sections.company') }}</h2>
    <div data-testid="drive-toolbar" class="relative flex min-h-11 shrink-0 flex-wrap items-center gap-2 py-1 md:h-[52px] md:flex-nowrap md:py-0">
      <input v-model="quick" data-testid="drive-search" type="search" :placeholder="t('drive.quickPlaceholder')" :aria-label="t('drive.quickPlaceholder')" class="h-11 min-w-0 flex-1 rounded-lg border border-zinc-300 bg-white px-2.5 text-base focus-visible:outline-pulse md:h-7 md:text-[13px] dark:border-zinc-700 dark:bg-zinc-900" />
      <Button size="xs" variant="secondary" data-testid="drive-filters-btn" :aria-expanded="filtersOpen" aria-haspopup="dialog" :aria-label="t('drive.filters')" class="h-11 text-base md:h-7 md:text-[13px]" @click="filtersOpen = !filtersOpen">
        <SlidersHorizontal class="h-3.5 w-3.5" aria-hidden="true" />{{ t('drive.filters') }}
        <span v-if="advancedCount > 0" data-testid="drive-filters-count" class="rounded-full bg-pulse px-1.5 text-[11px] text-pulse-foreground">{{ advancedCount }}</span>
      </Button>
      <div class="inline-flex items-center rounded-lg border border-zinc-300 dark:border-zinc-700" role="group" :aria-label="t('browse.searchLabel')">
        <button type="button" data-testid="drive-view-list" :aria-pressed="drive.viewMode.value === 'list'" :aria-label="t('browse.listLabel')" class="inline-flex min-h-11 items-center px-2 focus-visible:outline-pulse md:min-h-[28px]" :class="drive.viewMode.value === 'list' ? 'bg-pulse text-pulse-foreground' : 'text-zinc-600 dark:text-zinc-300'" @click="drive.setViewMode('list')"><List class="h-3.5 w-3.5" aria-hidden="true" /></button>
        <button type="button" data-testid="drive-view-grid" :aria-pressed="drive.viewMode.value === 'grid'" :aria-label="t('browse.gridLabel')" class="inline-flex min-h-11 items-center px-2 focus-visible:outline-pulse md:min-h-[28px]" :class="drive.viewMode.value === 'grid' ? 'bg-pulse text-pulse-foreground' : 'text-zinc-600 dark:text-zinc-300'" @click="drive.setViewMode('grid')"><LayoutGrid class="h-3.5 w-3.5" aria-hidden="true" /></button>
      </div>
      <Button size="xs" variant="ghost" data-testid="drive-up" :disabled="parentId === null && drive.breadcrumb.value.length === 0" :aria-label="t('drive.up')" :title="t('drive.up')" class="h-11 min-w-11 text-base md:h-7 md:text-[13px]" @click="goUp"><ArrowUp class="h-3.5 w-3.5" aria-hidden="true" /></Button>
      <span class="hidden flex-1 md:block" aria-hidden="true" />
      <Button size="xs" variant="secondary" data-testid="drive-upload" :disabled="loadFailed || !drive.currentId.value" :title="uploadDisabledTitle" :aria-describedby="loadFailed ? uploadReasonId : undefined" :aria-label="t('drive.upload')" class="h-11 text-base md:h-7 md:text-[13px]" @click="openUpload"><Upload class="h-3.5 w-3.5" aria-hidden="true" />{{ t('drive.upload') }}</Button>
      <Button data-testid="drive-new-folder" :disabled="loadFailed" :aria-describedby="loadFailed ? reasonId : undefined" :aria-label="t(createFolderLabelKey)" class="h-11 text-base md:h-7 md:text-[13px]" @click="openCreateFolder"><FolderPlus class="h-4 w-4" aria-hidden="true" />{{ t(createFolderLabelKey) }}</Button>
      <Teleport to="body">
        <div v-if="filtersOpen" data-testid="drive-filters-backdrop" class="fixed inset-0 z-40" aria-hidden="true" @click="filtersOpen = false" />
      </Teleport>
      <Teleport to="body">
        <div v-if="filtersOpen" data-testid="drive-filters-popover" role="dialog" :aria-label="t('drive.filters')" class="fixed left-4 top-[132px] z-50 max-h-none w-72 overflow-visible rounded-xl border border-zinc-200 bg-white p-3 shadow-xl dark:border-zinc-800 dark:bg-zinc-900" @keydown="onFiltersKeydown">
          <label class="flex flex-col gap-1 text-[13px]"><span>{{ t('drive.globalSearch') }}</span>
            <input v-model="globalQuery" type="search" name="global" autocomplete="off" :placeholder="t('drive.globalPlaceholder')" :aria-label="t('drive.globalPlaceholder')" class="h-7 rounded-lg border border-zinc-300 bg-white px-2.5 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900" />
          </label>
          <label class="mt-2 flex flex-col gap-1 text-[13px]"><span>{{ t('documents.list.filters.status') }}</span>
            <select v-model="drive.globalStatus.value" name="drive-status" :aria-label="t('documents.list.filters.status')" class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900">
              <option value="">{{ t('documents.list.filters.all') }}</option>
              <option value="DRAFT">{{ t('documents.status.DRAFT') }}</option>
              <option value="PUBLISHED">{{ t('documents.status.PUBLISHED') }}</option>
              <option value="ARCHIVED">{{ t('documents.status.ARCHIVED') }}</option>
            </select>
          </label>
          <label class="mt-2 flex flex-col gap-1 text-[13px]"><span>{{ t('documents.list.filters.type') }}</span>
            <select v-model="drive.globalTypeId.value" name="drive-type" :aria-label="t('documents.list.filters.type')" class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900">
              <option value="">{{ t('documents.list.filters.all') }}</option>
              <option v-for="docType in typeStore.page.content" :key="docType.id" :value="docType.id">{{ docType.name }}</option>
            </select>
          </label>
          <div class="mt-2 grid grid-cols-2 gap-2">
            <label class="flex flex-col gap-1 text-[13px]"><span>{{ t('documents.fields.dateFrom') }}</span>
              <input v-model="drive.globalDateFrom.value" type="date" name="drive-date-from" :aria-label="t('documents.fields.dateFrom')" class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900" />
            </label>
            <label class="flex flex-col gap-1 text-[13px]"><span>{{ t('documents.fields.dateTo') }}</span>
              <input v-model="drive.globalDateTo.value" type="date" name="drive-date-to" :aria-label="t('documents.fields.dateTo')" class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900" />
            </label>
          </div>
          <div class="mt-2 flex gap-2">
            <Button size="xs" type="button" data-testid="drive-search-global-submit" :disabled="drive.globalSearching.value" :aria-busy="drive.globalSearching.value" @click="searchGlobal">{{ drive.globalSearching.value ? t('common.actions.loading') : t('drive.globalSearch') }}</Button>
            <Button size="xs" variant="ghost" type="button" @click="clearAdvanced">{{ t('common.actions.clear') }}</Button>
          </div>
        </div>
      </Teleport>
    </div>
    <!-- REQ-B-05: a persistent context banner while inside the personal area. `role="note"` (not an
         alert) keeps the screen's single live region intact; the border is neutral, never amber. -->
    <div
      v-if="drive.isPersonalArea.value"
      data-testid="drive-personal-banner"
      role="note"
      class="flex shrink-0 items-start gap-2 rounded-xl border border-zinc-200 bg-zinc-50 p-2.5 text-[13px] text-zinc-600 dark:border-zinc-800 dark:bg-zinc-900 dark:text-zinc-300"
    >
      <FolderLock class="mt-0.5 h-4 w-4 shrink-0 text-zinc-500 dark:text-zinc-400" aria-hidden="true" />
      <span><strong class="font-semibold">{{ t('drive.personal.bannerTitle') }}</strong> {{ t('drive.personal.bannerBody') }}</span>
    </div>
    <p class="text-[13px] text-zinc-500" aria-live="polite">{{ t('browse.resultsLabel', { count: rows.length }) }}</p>
    <!-- UX-R06: the recovery is chosen by the error's code. A retry is offered only where repeating
         the GET can resolve it; a provisioning failure has no retry at all, only the escalation. -->
    <div
      v-if="drive.listError.value"
      data-testid="drive-error"
      role="alert"
      class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950"
    >
      <p data-testid="drive-error-text">{{ t(drive.listError.value) }}</p>
      <div class="mt-1.5 flex flex-wrap items-center gap-3">
        <button
          v-if="listRecovery === 'retry'"
          type="button"
          data-testid="drive-retry"
          class="underline focus-visible:outline-pulse"
          @click="drive.reload()"
        >
          {{ t('common.actions.retry') }}
        </button>
        <button
          v-else-if="listRecovery === 'escalate'"
          type="button"
          data-testid="drive-escalate"
          :aria-expanded="escalateOpen"
          :aria-controls="escalateId"
          class="underline focus-visible:outline-pulse"
          @click="escalateOpen = !escalateOpen"
        >
          {{ t('browse.recovery.howToFix') }}
        </button>
      </div>
      <p
        v-if="listRecovery === 'escalate' && escalateOpen"
        :id="escalateId"
        data-testid="drive-escalate-hint"
        role="note"
        class="mt-1.5 text-zinc-700 dark:text-zinc-300"
      >
        {{ t(listHintKey) }}
        <!-- A RE-READ after the human repairs the root, not a retry: the GET is deterministic until
             then, which is why none of these six keys is `retry`. `min-h-11` is the 44px touch
             target, and it is a real button rather than an underline so it is reachable on mobile. -->
        <button
          type="button"
          data-testid="drive-escalate-recheck"
          class="mt-1.5 inline-flex min-h-11 items-center gap-1.5 rounded-lg px-2 font-medium text-pulse underline focus-visible:outline-pulse"
          @click="drive.reload()"
        >
          {{ t('browse.recovery.rootRecheck') }}
        </button>
      </p>
    </div>
    <!-- P1-03: the reason lives next to the control it explains, and is a note: the alert above is
         the one destination that announces this failure. C3 adds the same reason for "Enviar
         arquivo", whose POST targets the resource that just failed. -->
    <p v-if="loadFailed" :id="reasonId" data-testid="drive-new-folder-reason" role="note" class="text-[13px] text-zinc-500">
      {{ t('browse.errors.createBlocked') }}
    </p>
    <p v-if="loadFailed" :id="uploadReasonId" data-testid="drive-upload-reason" role="note" class="sr-only">
      {{ t('browse.errors.createBlocked') }}
    </p>
    <!-- C1: a failed global search is its own failure, with its own banner. It does not suppress the
         listing's empty state and it does not disarm any CTA — the listing underneath still loaded.
         The recovery is read from the same table, so a search that can be repeated offers the retry
         and a search that cannot would not. 🟡-1: this comment described the code for a round and the
         code did not do it — `searchGlobal` relabelled *every* failure as `drive.searchError`, so a
         403/404 and a `ROOT_REPAIR_REQUIRED` both rendered with a retry that repeats the identical
         refusal. The code was the half that was lying; it now keeps the deterministic key. -->
    <div
      v-if="drive.searchError.value"
      data-testid="drive-search-error"
      role="alert"
      class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950"
    >
      <p>{{ t(drive.searchError.value) }}</p>
      <!-- 🟡-4: the same table, and therefore the same third answer. The search banner only knew
           `retry` and `searchGlobal` only ever produced a transient key, so the two fitted together;
           the moment 🟡-1 made `searchGlobal` keep a deterministic key, an infrastructure failure on
           the search path fell into "reported, no retry, no escalate" — a dead end where the
           listing's identical failure offers the human. UX-R06: infraestrutura ⇒ sem retry, escalonar. -->
      <div class="mt-1.5 flex flex-wrap items-center gap-3">
        <button
          v-if="searchRecovery === 'retry'"
          type="button"
          data-testid="drive-search-retry"
          class="underline focus-visible:outline-pulse"
          @click="searchGlobal"
        >
          {{ t('common.actions.retry') }}
        </button>
        <button
          v-else-if="searchRecovery === 'escalate'"
          type="button"
          data-testid="drive-search-escalate"
          :aria-expanded="searchEscalateOpen"
          :aria-controls="searchEscalateId"
          class="underline focus-visible:outline-pulse"
          @click="searchEscalateOpen = !searchEscalateOpen"
        >
          {{ t('browse.recovery.howToFix') }}
        </button>
      </div>
      <p
        v-if="searchRecovery === 'escalate' && searchEscalateOpen"
        :id="searchEscalateId"
        data-testid="drive-search-escalate-hint"
        role="note"
        class="mt-1.5 text-zinc-700 dark:text-zinc-300"
      >
        {{ t(searchHintKey) }}
        <!-- The SEARCH is what failed here, so the re-read repeats the SEARCH. It used to call
             `drive.reload()`, which re-read the listing: on a repaired tenant the listing comes
             back fine, this banner does not move, and the user is told to press a button that does
             not touch the failure in front of them. The listing banner's twin is correct as it
             stands, because there the listing IS the failed request. -->
        <button
          type="button"
          data-testid="drive-search-escalate-recheck"
          class="mt-1.5 inline-flex min-h-11 items-center gap-1.5 rounded-lg px-2 font-medium text-pulse underline focus-visible:outline-pulse"
          @click="searchGlobal()"
        >
          {{ t('browse.recovery.rootRecheck') }}
        </button>
      </p>
    </div>
    <p v-if="actions.actionError.value" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">{{ t(actions.actionError.value) }}</p>
    <div v-if="drive.globalActive.value" class="rounded-xl border border-zinc-200 p-2.5 dark:border-zinc-800">
      <h2 class="mb-1.5 text-[13px] font-semibold">{{ t('drive.globalTitle') }}</h2>
      <ul v-if="drive.globalResults.value.length > 0" class="flex flex-col gap-1.5">
        <li v-for="doc in drive.globalResults.value" :key="doc.id" class="flex min-h-[40px] items-center gap-2 rounded-lg border border-zinc-200 px-2.5 text-[13px] dark:border-zinc-800"><FileText class="h-4 w-4 shrink-0 text-zinc-400" aria-hidden="true" /><RouterLink :to="{ name: 'document-detail', params: { id: doc.id }, query: { from: fromPath } }" class="truncate text-pulse hover:underline focus-visible:outline-pulse">{{ doc.title }}</RouterLink></li>
      </ul>
      <p v-else class="text-[13px] text-zinc-500">{{ t('drive.globalEmpty') }}</p>
    </div>
    <div v-if="drive.isLoading.value" role="status" :aria-label="t('common.actions.loading')" class="flex flex-col gap-1.5"><div v-for="i in [1, 2, 3]" :key="i" class="h-10 animate-pulse rounded-xl bg-zinc-200 dark:bg-zinc-800" /></div>
    <div v-else data-testid="drive-table-wrap" class="min-h-0 flex-1 overflow-auto">
      <BaseDataTable v-if="drive.viewMode.value === 'list'" :columns="columns" :rows="rows" density="compact" :empty-message="t(personalEmpty ? 'drive.personal.emptyTitle' : 'browse.empty')" :empty-title="t(personalEmpty ? 'drive.personal.emptyTitle' : 'browse.empty')" :empty-hint="t(personalEmpty ? 'drive.personal.emptyHint' : 'browse.emptyHint')" :empty-suppressed="loadFailed" :global-filter-fields="['name']">
        <template #cell:name="{ row }">
          <span class="inline-flex min-w-0 items-center gap-2"><FolderIcon v-if="row.kind === 'folder'" class="h-4 w-4 shrink-0 text-pulse" aria-hidden="true" /><FileText v-else class="h-4 w-4 shrink-0 text-zinc-400" aria-hidden="true" /><button type="button" class="inline-flex items-center justify-start rounded-lg px-1.5 text-left text-[13px] font-medium hover:underline focus-visible:outline-pulse" :class="ROW_ACTION_TARGET_SIZE" :aria-label="`${t('drive.open')}: ${String(row.name)}`" @click="actions.openRow(row)"><span class="truncate">{{ row.name }}</span></button></span>
        </template>
        <template #cell:version="{ row }"><span class="font-mono text-[13px] text-zinc-500">{{ row.kind === 'document' ? `v${String(row.currentVersion ?? 1)}` : '—' }}</span></template>
        <template #cell:status="{ row }">
          <Badge v-if="row.kind === 'folder'" variant="custom">{{ t('drive.kinds.folder') }}</Badge>
          <Badge v-else :variant="statusVariant(row.status)">{{ t(`documents.status.${String(row.status)}`) }}</Badge>
        </template>
        <template #cell:publisher="{ row }"><span class="text-[13px] text-zinc-500">{{ row.kind === 'document' ? String(row.createdBy ?? '—') : '—' }}</span></template>
        <template #cell:updated="{ value }"><span class="text-[13px] text-zinc-500">{{ value }}</span></template>
        <template #cell:actions="{ row }">
          <span class="relative inline-flex items-center" :class="rowActionRevealClass" @keydown="actions.onMenuKeydown($event)">
            <button type="button" :data-testid="`drive-menu-${String(row.id)}`" :aria-expanded="actions.openMenuId.value === String(row.id)" aria-haspopup="menu" :aria-label="`${t('drive.rowMenu')}: ${String(row.name)}`" class="inline-flex min-h-11 min-w-11 items-center justify-center rounded-lg px-1.5 text-[13px] focus-visible:outline-pulse focus-visible:opacity-100" @click="actions.toggleMenu(String(row.id), $event)">&#8942;</button>
            <Teleport to="body">
              <div v-if="actions.openMenuId.value === String(row.id)" data-testid="drive-menu-backdrop" class="fixed inset-0 z-40 bg-transparent" aria-hidden="true" @click="actions.closeMenu()" />
            </Teleport>
            <Teleport to="body">
              <span v-if="actions.openMenuId.value === String(row.id)" role="menu" :data-testid="`drive-row-menu-${String(row.id)}`" :style="actions.menuStyle.value" class="z-50 flex max-h-none w-56 origin-top-right flex-col gap-2 overflow-visible rounded-xl border border-zinc-200 bg-white p-2 opacity-100 shadow-xl dark:border-zinc-800 dark:bg-zinc-900">
                <button type="button" role="menuitem" class="min-h-11 rounded-lg px-3 text-left text-[13px] hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800" @click="actions.openRow(row)">{{ t('drive.open') }}</button>
                <button v-if="canShowPermissions(row)" type="button" role="menuitem" :data-testid="`drive-permissions-${String(row.id)}`" :title="t('drive.permissionsHint')" :aria-label="`${t('drive.permissions')}: ${String(row.name)}`" class="inline-flex min-h-11 min-w-11 items-center gap-2 rounded-lg px-3 text-left text-[13px] hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800" @click="openPermissions(row)"><Shield class="h-3.5 w-3.5" aria-hidden="true" />{{ t('drive.permissions') }}</button>
                <button v-if="row.kind === 'folder'" type="button" role="menuitem" class="inline-flex min-h-11 min-w-11 items-center gap-2 rounded-lg px-3 text-left text-[13px] hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800" @click="actions.openRenameRow(row)"><Pencil class="h-3.5 w-3.5" aria-hidden="true" />{{ t('drive.rename') }}</button>
                <button v-if="row.kind === 'folder'" type="button" role="menuitem" class="inline-flex min-h-11 min-w-11 items-center gap-2 rounded-lg px-3 text-left text-[13px] text-red-600 hover:bg-zinc-100 focus-visible:outline-pulse dark:text-red-400 dark:hover:bg-zinc-800" @click="actions.askDeleteFolderRow(row)"><Trash2 class="h-3.5 w-3.5" aria-hidden="true" />{{ t('drive.delete') }}</button>
                <button v-if="row.kind === 'document'" type="button" role="menuitem" class="inline-flex min-h-11 min-w-11 items-center gap-2 rounded-lg px-3 text-left text-[13px] hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800" @click="actions.downloadRow(row)"><Download class="h-3.5 w-3.5" aria-hidden="true" />{{ t('drive.download') }}</button>
                <button v-if="row.kind === 'document'" type="button" role="menuitem" class="inline-flex min-h-11 min-w-11 items-center gap-2 rounded-lg px-3 text-left text-[13px] text-red-600 hover:bg-zinc-100 focus-visible:outline-pulse dark:text-red-400 dark:hover:bg-zinc-800" @click="actions.askDeleteDocRow(row)"><Trash2 class="h-3.5 w-3.5" aria-hidden="true" />{{ t('drive.delete') }}</button>
              </span>
            </Teleport>
          </span>
        </template>
        <template #empty-actions><Button v-if="isFreshEmpty" type="button" :aria-label="t(createFolderLabelKey)" @click="openCreateFolder"><FolderPlus class="h-4 w-4" aria-hidden="true" />{{ t(createFolderLabelKey) }}</Button></template>
      </BaseDataTable>
      <ul v-else data-testid="drive-grid" class="grid grid-cols-2 gap-2.5 sm:grid-cols-3 lg:grid-cols-4">
        <li v-for="entry in drive.entries.value" :key="entry.id" class="flex min-h-[104px] flex-col items-start gap-1.5 rounded-2xl border border-zinc-200 p-2.5 dark:border-zinc-800"><FolderIcon v-if="entry.kind === 'folder'" class="h-5 w-5 text-pulse" aria-hidden="true" /><FileText v-else class="h-5 w-5 text-zinc-400" aria-hidden="true" /><button type="button" class="inline-flex w-full items-center rounded-lg px-1.5 text-left text-[13px] font-medium hover:underline focus-visible:outline-pulse" :class="ROW_ACTION_TARGET_SIZE" :aria-label="`${t('drive.open')}: ${entry.name}`" @click="actions.openEntry(entry)"><span class="truncate">{{ entry.name }}</span></button><span class="flex flex-wrap items-center gap-1.5"><Badge :variant="entry.kind === 'folder' ? 'custom' : 'system'">{{ entry.kind === 'folder' ? t('drive.kinds.folder') : t('drive.kinds.document') }}</Badge><span v-if="entry.kind === 'document'" class="font-mono text-xs text-zinc-500">v{{ entry.currentVersion }}</span><Badge v-if="entry.kind === 'document'" :variant="statusVariant(entry.status)">{{ t(`documents.status.${entry.status}`) }}</Badge></span></li>
      </ul>
      <div v-if="drive.viewMode.value === 'grid' && rows.length === 0 && !loadFailed" class="mt-2.5 flex flex-col items-start gap-1.5 rounded-2xl border border-dashed border-zinc-300 p-5 dark:border-zinc-700"><p class="text-[13px] font-medium">{{ t('browse.empty') }}</p><p class="text-[13px] text-zinc-500">{{ t('browse.emptyHint') }}</p></div>
    </div>
    <div v-if="actions.overlay.value" role="status" :aria-label="actions.overlay.value" data-testid="drive-overlay" class="fixed bottom-4 right-4 z-40 flex items-center gap-2 rounded-2xl border border-zinc-200 bg-white px-4 py-3 text-[13px] shadow-xl dark:border-zinc-800 dark:bg-zinc-900"><span class="inline-block h-5 w-5 animate-spin rounded-full border-2 border-zinc-300 border-t-pulse" aria-hidden="true" />{{ actions.overlay.value }}</div>
    <FolderFormModal :open="actions.folderModalOpen.value" :editing="actions.renamingFolder.value" :parent-id="actions.renamingFolder.value ? null : drive.currentId.value" @close="actions.folderModalOpen.value = false; actions.renamingFolder.value = null" @saved="actions.onFolderSaved()" />
    <FolderDeleteModal v-if="actions.deleteFolder.value && actions.deleteFolder.value.kind === 'folder'" :open="actions.deleteFolder.value !== null" :folder-id="actions.deleteFolder.value.id" :folder-name="actions.deleteFolder.value.name" :child-count="0" :document-count="0" :server-conflict="deleteConflict" @close="actions.deleteFolder.value = null" @deleted="actions.onFolderDeleted()" @move-docs="deleteConflict = true" />
    <DocumentFormModal :open="actions.uploadOpen.value" :editing="null" :initial-file="actions.droppedFile.value" @close="actions.onUploadClosed()" @saved="actions.onDocSaved()" />
    <ConfirmDialog :open="actions.deleteDoc.value !== null" :title="t('drive.delete')" :message="t('drive.deleteDocConfirm', { title: actions.deleteDoc.value?.name ?? '' })" :confirm-label="t('drive.delete')" :danger="true" :loading="actions.isDeleting.value" @close="actions.deleteDoc.value = null" @confirm="actions.confirmDeleteDoc()" />
    <AclPanel
      :open="acl.panelOpen"
      :resource-type="acl.resourceType"
      :resource-id="acl.resourceId"
      :resource-name="acl.resourceName"
      :resource-path="acl.resourcePath"
      :can-manage="acl.canManage"
      :personal="acl.personal"
      @close="acl.closePanel()"
    />
  </section>
</template>
