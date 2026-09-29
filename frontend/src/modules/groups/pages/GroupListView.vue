<script setup lang="ts">
import { ROW_ACTION_TARGET_SIZE, useRowActionRevealClass } from '@/components/ui/dataTableCompact'
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Ban, Pencil, Plus, RotateCcw, SlidersHorizontal, Trash2, Users } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import type { FilterTag } from '@/components/ui/FilterTags.vue'
import BaseDataTable, { type DataTableColumn } from '@/components/ui/BaseDataTable.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import GroupFormModal from '@/modules/groups/components/GroupFormModal.vue'
import GroupMembersDrawer from '@/modules/groups/components/GroupMembersDrawer.vue'
import { useGroupStore } from '@/modules/groups/store/useGroupStore'
import { isSystemGroup, type Group } from '@/modules/groups/model/group'

// UX-B83-P1-01: a card-linha não tem hover, então as ações da linha ficam sempre visíveis abaixo de 768px.
const rowActionReveal = useRowActionRevealClass()

const { t } = useI18n()
const store = useGroupStore()

const filter = reactive({ q: '', status: '', type: '' })
const quick = ref('')
const size = ref(20)
const filtersOpen = ref(false)
const modalOpen = ref(false)
const editing = ref<Group | null>(null)
const drawerOpen = ref(false)
const drawerGroup = ref<Group | null>(null)
const deleteTarget = ref<Group | null>(null)
const deleteForceRequired = computed(() => (deleteTarget.value?.memberCount ?? 0) > 0)
const isDeleting = ref(false)
const actionError = ref<string | null>(null)

const globalFilterFields = ['name', 'code', 'description']

const columns = computed<DataTableColumn[]>(() => [
  { key: 'name', label: t('groups.list.columns.name') },
  { key: 'code', label: t('groups.list.columns.code') },
  { key: 'type', label: t('groups.list.columns.type') },
  { key: 'status', label: t('groups.list.columns.status') },
  { key: 'memberCount', label: t('groups.list.columns.members') },
  { key: 'actions', label: t('groups.list.columns.actions') },
])

const filteredRows = computed<Record<string, unknown>[]>(() => {
  const q = quick.value.trim().toLowerCase()
  const content = store.page.content as unknown as Record<string, unknown>[]
  if (!q) return content
  return content.filter((row) =>
    globalFilterFields.some((field) => String(row[field] ?? '').toLowerCase().includes(q)),
  )
})

const totalPages = computed(() =>
  Number.isFinite(store.page.totalPages) ? Math.max(store.page.totalPages, 1) : 1,
)
const currentPage = computed(() =>
  Number.isFinite(store.page.number) && store.page.number >= 0 ? store.page.number + 1 : 1,
)

const hasActiveFilters = computed(() =>
  [filter.q, filter.status, filter.type, quick.value].some((value) => value.trim() !== ''),
)
const isFreshEmpty = computed(
  () => !store.isLoading && !store.error && filteredRows.value.length === 0 && !hasActiveFilters.value,
)

const activeTags = computed<FilterTag[]>(() => {
  const tags: FilterTag[] = []
  if (filter.q.trim() !== '') {
    tags.push({ key: 'q', label: `${t('groups.list.filters.q')}: ${filter.q.trim()}` })
  }
  if (filter.type !== '') {
    tags.push({ key: 'type', label: t(`groups.badges.${filter.type}`) })
  }
  if (filter.status !== '') {
    tags.push({ key: 'status', label: t(`groups.badges.${filter.status}`) })
  }
  return tags
})

function displayName(row: Record<string, unknown>): string {
  return String(row.name ?? row.code ?? row.id)
}

function asGroup(row: Record<string, unknown>): Group {
  return row as unknown as Group
}

async function search(): Promise<void> {
  await store.fetchPage({
    q: filter.q.trim() || undefined,
    status: (filter.status || undefined) as Group['status'] | undefined,
    type: (filter.type || undefined) as Group['type'] | undefined,
    page: 0,
    size: size.value,
  })
}

async function reset(): Promise<void> {
  filter.q = ''
  filter.status = ''
  filter.type = ''
  quick.value = ''
  await store.fetchPage({ page: 0, size: size.value })
}

async function removeTag(key: string): Promise<void> {
  if (key === 'q') filter.q = ''
  if (key === 'status') filter.status = ''
  if (key === 'type') filter.type = ''
  await search()
}

async function goToPage(page: number): Promise<void> {
  await store.fetchPage({ ...store.lastFilter, page, size: size.value })
}

function onFiltersKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') filtersOpen.value = false
}

function openCreate(): void {
  editing.value = null
  modalOpen.value = true
}

function openEdit(row: Record<string, unknown>): void {
  editing.value = asGroup(row)
  modalOpen.value = true
}

function openMembers(row: Record<string, unknown>): void {
  drawerGroup.value = asGroup(row)
  drawerOpen.value = true
}

async function onSaved(): Promise<void> {
  modalOpen.value = false
  editing.value = null
  await store.fetchPage(store.lastFilter)
}

async function toggleBlock(row: Record<string, unknown>): Promise<void> {
  actionError.value = null
  const group = asGroup(row)
  const result =
    group.status === 'BLOCKED' ? await store.unblockGroup(group.id) : await store.blockGroup(group.id)
  if (!result) actionError.value = 'groups.list.actionError'
}

function askDelete(row: Record<string, unknown>): void {
  deleteTarget.value = asGroup(row)
}

async function confirmDelete(): Promise<void> {
  if (!deleteTarget.value) return
  isDeleting.value = true
  actionError.value = null
  const target = deleteTarget.value
  const ok = await store.removeGroup(target.id, target.memberCount > 0)
  isDeleting.value = false
  if (!ok) {
    actionError.value = 'groups.list.actionError'
    return
  }
  deleteTarget.value = null
}

onMounted(() => {
  void store.fetchPage({ page: 0, size: size.value })
})
</script>

<template>
  <section class="flex flex-col gap-2" :aria-label="t('groups.list.title')">
    <h1 class="sr-only">{{ t('groups.list.title') }}</h1>
    <div data-testid="groups-toolbar" class="relative flex h-[52px] items-center gap-2">
      <input
        v-model="quick"
        type="search"
        name="quick-search"
        :placeholder="t('groups.list.searchPlaceholder')"
        :aria-label="t('groups.list.searchPlaceholder')"
        class="h-7 min-w-0 flex-1 rounded-lg border border-zinc-300 bg-white px-2.5 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
      />
      <Button
        size="xs"
        variant="secondary"
        data-testid="filter-tags-toggle"
        :aria-expanded="filtersOpen"
        aria-haspopup="dialog"
        :aria-label="t('drive.filters')"
        @click="filtersOpen = !filtersOpen"
      >
        <SlidersHorizontal class="h-3.5 w-3.5" aria-hidden="true" />{{ t('drive.filters') }}
        <span v-if="activeTags.length > 0" data-testid="filter-count" class="rounded-full bg-pulse px-1.5 text-[11px] text-pulse-foreground">{{ activeTags.length }}</span>
      </Button>
      <span class="flex-1" aria-hidden="true" />
      <Button type="button" :aria-label="t('groups.list.new')" @click="openCreate">
        <Plus class="h-4 w-4" aria-hidden="true" />
        {{ t('groups.list.new') }}
      </Button>
      <div
        v-if="filtersOpen"
        data-testid="groups-filters-popover"
        role="dialog"
        :aria-label="t('drive.filters')"
        class="absolute left-0 top-full z-20 mt-1 w-72 rounded-xl border border-zinc-200 bg-white p-3 shadow-xl dark:border-zinc-800 dark:bg-zinc-900"
        @keydown="onFiltersKeydown"
      >
        <label class="flex flex-col gap-1 text-[13px]">
          <span>{{ t('groups.list.filters.q') }}</span>
          <input
            v-model="filter.q"
            type="text"
            name="q"
            autocomplete="off"
            :aria-label="t('groups.list.filters.q')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2.5 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <label class="mt-2 flex flex-col gap-1 text-[13px]">
          <span>{{ t('groups.list.filters.type') }}</span>
          <select
            v-model="filter.type"
            name="type"
            :aria-label="t('groups.list.filters.type')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('groups.list.filters.all') }}</option>
            <option value="SYSTEM">{{ t('groups.badges.SYSTEM') }}</option>
            <option value="CUSTOM">{{ t('groups.badges.CUSTOM') }}</option>
          </select>
        </label>
        <label class="mt-2 flex flex-col gap-1 text-[13px]">
          <span>{{ t('groups.list.filters.status') }}</span>
          <select
            v-model="filter.status"
            name="status"
            :aria-label="t('groups.list.filters.status')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('groups.list.filters.all') }}</option>
            <option value="ACTIVE">{{ t('groups.badges.ACTIVE') }}</option>
            <option value="BLOCKED">{{ t('groups.badges.BLOCKED') }}</option>
          </select>
        </label>
        <div class="mt-2 flex gap-2">
          <Button size="xs" type="button" :disabled="store.isLoading" :aria-busy="store.isLoading" @click="search">
            {{ store.isLoading ? t('common.actions.loading') : t('common.actions.search') }}
          </Button>
          <Button size="xs" variant="ghost" type="button" :disabled="store.isLoading" @click="reset">
            {{ t('common.actions.clear') }}
          </Button>
        </div>
      </div>
    </div>

    <div v-if="activeTags.length > 0" class="flex flex-wrap items-center gap-1.5" aria-live="polite">
      <span class="text-[11px] text-zinc-500">{{ t('common.filterTags.activeFilters') }}</span>
      <span
        v-for="tag in activeTags"
        :key="tag.key"
        data-testid="filter-tag"
        class="inline-flex min-h-[28px] items-center gap-1 rounded-full bg-pulse/10 px-2 py-0.5 text-[11px] font-medium text-pulse dark:bg-pulse/20"
      >
        {{ tag.label }}
        <button
          type="button"
          data-testid="filter-tag-remove"
          :aria-label="t('common.filterTags.removeTag', { label: tag.label })"
          class="inline-flex h-5 w-5 items-center justify-center rounded-full hover:bg-pulse/20 focus-visible:outline-pulse"
          @click="removeTag(tag.key)"
        >
          ×
        </button>
      </span>
      <button
        type="button"
        data-testid="filter-tags-clear"
        class="inline-flex min-h-[28px] items-center rounded-full px-2 text-[11px] font-medium text-zinc-500 underline-offset-2 hover:underline focus-visible:outline-pulse"
        @click="reset"
      >
        {{ t('common.filterTags.clearAll') }}
      </button>
    </div>

    <p class="text-[13px] text-zinc-500" aria-live="polite">
      {{ t('groups.list.showing', { count: filteredRows.length, total: store.page.totalElements }) }}
    </p>

    <p v-if="store.error" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t('groups.list.loadError') }}
      <button type="button" class="underline focus-visible:outline-pulse" @click="search">{{ t('common.actions.retry') }}</button>
    </p>

    <p v-if="actionError" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t(actionError) }}
    </p>

    <BaseDataTable
      :columns="columns"
      :rows="filteredRows"
      :loading="store.isLoading"
      density="compact"
      :empty-message="t('groups.list.empty')"
      :empty-title="isFreshEmpty ? t('groups.list.emptyFresh') : t('groups.list.empty')"
      :empty-hint="isFreshEmpty ? t('groups.list.emptyFreshHint') : t('groups.list.emptyHint')"
      :pagination="{ current: currentPage, total: totalPages }"
      :page-info="t('groups.list.pageOf', { current: currentPage, total: totalPages })"
      :global-filter-fields="globalFilterFields"
      @prev="goToPage(currentPage - 2)"
      @next="goToPage(currentPage)"
    >
        <template #cell:type="{ value }">
          <Badge :variant="value === 'SYSTEM' ? 'system' : 'custom'">{{ t(`groups.badges.${value}`) }}</Badge>
        </template>
        <template #cell:status="{ value }">
          <Badge :variant="value === 'ACTIVE' ? 'active' : 'blocked'">{{ t(`groups.badges.${value}`) }}</Badge>
        </template>
        <template #cell:memberCount="{ row, value }">
          <button
            type="button"
            :data-testid="`members-${String(row.id)}`"
            :aria-label="`${t('groups.list.members')}: ${displayName(row)}`"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 font-mono text-[13px] text-pulse underline-offset-2 hover:underline focus-visible:outline-pulse"
            :class="ROW_ACTION_TARGET_SIZE"
            @click="openMembers(row)"
          >
            <Users class="h-3.5 w-3.5" aria-hidden="true" />
            {{ value }}
          </button>
        </template>
        <template #cell:actions="{ row }">
          <span v-if="!isSystemGroup(asGroup(row))" class="inline-flex items-center gap-1" :class="rowActionReveal">
            <button
              type="button"
              :aria-label="`${t('common.actions.edit')}: ${displayName(row)}`"
              class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-pulse hover:underline focus-visible:opacity-100 focus-visible:outline-pulse"
              :class="ROW_ACTION_TARGET_SIZE"
              @click="openEdit(row)"
            >
              <Pencil class="h-3.5 w-3.5" aria-hidden="true" />
              {{ t('common.actions.edit') }}
            </button>
            <button
              type="button"
              :aria-label="`${asGroup(row).status === 'BLOCKED' ? t('groups.list.unblock') : t('groups.list.block')}: ${displayName(row)}`"
              class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-pulse hover:underline focus-visible:opacity-100 focus-visible:outline-pulse"
              :class="ROW_ACTION_TARGET_SIZE"
              @click="toggleBlock(row)"
            >
              <RotateCcw v-if="asGroup(row).status === 'BLOCKED'" class="h-3.5 w-3.5" aria-hidden="true" />
              <Ban v-else class="h-3.5 w-3.5" aria-hidden="true" />
              {{ asGroup(row).status === 'BLOCKED' ? t('groups.list.unblock') : t('groups.list.block') }}
            </button>
            <button
              type="button"
              :aria-label="`${t('groups.list.delete')}: ${displayName(row)}`"
              class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-red-600 hover:underline focus-visible:opacity-100 focus-visible:outline-pulse dark:text-red-400"
              :class="ROW_ACTION_TARGET_SIZE"
              @click="askDelete(row)"
            >
              <Trash2 class="h-3.5 w-3.5" aria-hidden="true" />
              {{ t('groups.list.delete') }}
            </button>
          </span>
          <span v-else class="text-[11px] text-zinc-400">—</span>
        </template>
        <template #empty-actions>
          <Button v-if="isFreshEmpty" type="button" :aria-label="t('groups.list.new')" @click="openCreate">
            <Plus class="h-4 w-4" aria-hidden="true" />
            {{ t('groups.list.new') }}
          </Button>
        </template>
      </BaseDataTable>

    <GroupFormModal :open="modalOpen" :editing="editing" @close="modalOpen = false" @saved="onSaved" />
    <GroupMembersDrawer :open="drawerOpen" :group="drawerGroup" @close="drawerOpen = false" />
    <ConfirmDialog
      :open="deleteTarget !== null"
      :title="t('groups.delete.title')"
      :message="deleteForceRequired ? t('groups.delete.withMembers', { count: deleteTarget?.memberCount ?? 0, name: deleteTarget?.name ?? '' }) : t('groups.delete.confirm', { name: deleteTarget?.name ?? '' })"
      :confirm-label="t('groups.list.delete')"
      :checkbox-label="deleteForceRequired ? t('groups.delete.forceAcknowledge') : ''"
      :danger="true"
      :loading="isDeleting"
      @close="deleteTarget = null"
      @confirm="confirmDelete"
    />
  </section>
</template>
