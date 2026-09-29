<script setup lang="ts">
import { ROW_ACTION_TARGET_SIZE, useRowActionRevealClass } from '@/components/ui/dataTableCompact'
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Ban, Pencil, Plus, RotateCcw, SlidersHorizontal, Trash2 } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import BaseDataTable, { type DataTableColumn } from '@/components/ui/BaseDataTable.vue'
import type { FilterTag } from '@/components/ui/FilterTags.vue'
import UserFormModal from '@/modules/users/components/UserFormModal.vue'
import { useUserStore } from '@/modules/users/store/useUserStore'
import type { CompanyUser } from '@/modules/users/model/user'

// UX-B83-P1-01: a card-linha não tem hover, então as ações da linha ficam sempre visíveis abaixo de 768px.
const rowActionReveal = useRowActionRevealClass()

const { t } = useI18n()
const store = useUserStore()

const filter = reactive({ search: '', status: '' })
const quick = ref('')
const size = ref(20)
const filtersOpen = ref(false)
const modalOpen = ref(false)
const editing = ref<CompanyUser | null>(null)
const pendingRemoveId = ref<string | null>(null)
const actionError = ref<string | null>(null)

const globalFilterFields = ['name', 'email']

const columns = computed<DataTableColumn[]>(() => [
  { key: 'name', label: t('users.list.columns.name') },
  { key: 'email', label: t('users.list.columns.email') },
  { key: 'status', label: t('users.list.columns.status') },
  { key: 'actions', label: t('users.list.columns.actions') },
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
  [filter.search, filter.status, quick.value].some((value) => value.trim() !== ''),
)
const isFreshEmpty = computed(
  () => !store.isLoading && !store.error && filteredRows.value.length === 0 && !hasActiveFilters.value,
)

const activeTags = computed<FilterTag[]>(() => {
  const tags: FilterTag[] = []
  if (filter.search.trim() !== '') {
    tags.push({ key: 'search', label: `${t('users.list.filters.search')}: ${filter.search.trim()}` })
  }
  if (filter.status !== '') {
    tags.push({ key: 'status', label: t(`users.status.${filter.status}`) })
  }
  return tags
})

function statusLabel(status: unknown): string {
  return typeof status === 'string' && status ? t(`users.status.${status}`) : '—'
}

function displayName(row: Record<string, unknown>): string {
  return String(row.name ?? row.email ?? row.id)
}

async function search(): Promise<void> {
  await store.fetchPage({
    search: filter.search.trim() || undefined,
    status: (filter.status || undefined) as CompanyUser['status'] | undefined,
    page: 0,
    size: size.value,
  })
}

async function reset(): Promise<void> {
  filter.search = ''
  filter.status = ''
  quick.value = ''
  await store.fetchPage({ page: 0, size: size.value })
}

async function removeTag(key: string): Promise<void> {
  if (key === 'search') filter.search = ''
  if (key === 'status') filter.status = ''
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
  editing.value = row as unknown as CompanyUser
  modalOpen.value = true
}

async function onSaved(): Promise<void> {
  modalOpen.value = false
  editing.value = null
  await store.fetchPage(store.lastFilter)
}

async function toggleBlock(row: Record<string, unknown>): Promise<void> {
  actionError.value = null
  const id = String(row.id)
  const result =
    row.status === 'BLOCKED' ? await store.unblockMember(id) : await store.blockMember(id)
  if (!result) actionError.value = 'users.list.actionError'
}

async function remove(row: Record<string, unknown>): Promise<void> {
  const id = String(row.id)
  if (pendingRemoveId.value !== id) {
    pendingRemoveId.value = id
    return
  }
  pendingRemoveId.value = null
  actionError.value = null
  const ok = await store.removeMember(id)
  if (!ok) actionError.value = 'users.list.actionError'
}

onMounted(() => {
  void store.fetchPage({ page: 0, size: size.value })
})
</script>

<template>
  <section class="flex flex-col gap-2" :aria-label="t('users.list.title')">
    <h1 class="sr-only">{{ t('users.list.title') }}</h1>
    <div data-testid="users-toolbar" class="relative flex h-[52px] items-center gap-2">
      <input
        v-model="quick"
        type="search"
        name="quick-search"
        :placeholder="t('users.list.searchPlaceholder')"
        :aria-label="t('users.list.searchPlaceholder')"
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
      <Button type="button" :aria-label="t('users.list.new')" @click="openCreate">
        <Plus class="h-4 w-4" aria-hidden="true" />
        {{ t('users.list.new') }}
      </Button>
      <div
        v-if="filtersOpen"
        data-testid="users-filters-popover"
        role="dialog"
        :aria-label="t('drive.filters')"
        class="absolute left-0 top-full z-20 mt-1 w-72 rounded-xl border border-zinc-200 bg-white p-3 shadow-xl dark:border-zinc-800 dark:bg-zinc-900"
        @keydown="onFiltersKeydown"
      >
        <label class="flex flex-col gap-1 text-[13px]">
          <span>{{ t('users.list.filters.search') }}</span>
          <input
            v-model="filter.search"
            type="text"
            name="search"
            autocomplete="off"
            :aria-label="t('users.list.filters.search')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2.5 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <label class="mt-2 flex flex-col gap-1 text-[13px]">
          <span>{{ t('users.list.filters.status') }}</span>
          <select
            v-model="filter.status"
            name="status"
            :aria-label="t('users.list.filters.status')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('users.list.filters.all') }}</option>
            <option v-for="s in ['PENDING_INVITE', 'ACTIVE', 'BLOCKED', 'REMOVED', 'SUSPENDED']" :key="s" :value="s">
              {{ t(`users.status.${s}`) }}
            </option>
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
      {{ t('users.list.showing', { count: filteredRows.length, total: store.page.totalElements }) }}
    </p>

    <p v-if="store.error" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t('users.list.loadError') }}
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
      :empty-message="t('users.list.empty')"
      :empty-title="isFreshEmpty ? t('users.list.emptyFresh') : t('users.list.empty')"
      :empty-hint="isFreshEmpty ? t('users.list.emptyFreshHint') : t('users.list.emptyHint')"
      :pagination="{ current: currentPage, total: totalPages }"
      :page-info="t('users.list.pageOf', { current: currentPage, total: totalPages })"
      :global-filter-fields="globalFilterFields"
      @prev="goToPage(currentPage - 2)"
      @next="goToPage(currentPage)"
    >
      <template #cell:status="{ value }">
        <span class="inline-flex rounded-full bg-zinc-100 px-2 py-0.5 text-[11px] font-medium text-zinc-700 dark:bg-zinc-800 dark:text-zinc-200">
          {{ statusLabel(value) }}
        </span>
      </template>
      <template #cell:actions="{ row }">
        <span class="inline-flex items-center gap-1" :class="rowActionReveal">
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
            v-if="row.status !== 'REMOVED'"
            type="button"
            :aria-label="`${row.status === 'BLOCKED' ? t('users.list.unblock') : t('users.list.block')}: ${displayName(row)}`"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-pulse hover:underline focus-visible:opacity-100 focus-visible:outline-pulse"
            :class="ROW_ACTION_TARGET_SIZE"
            @click="toggleBlock(row)"
          >
            <RotateCcw v-if="row.status === 'BLOCKED'" class="h-3.5 w-3.5" aria-hidden="true" />
            <Ban v-else class="h-3.5 w-3.5" aria-hidden="true" />
            {{ row.status === 'BLOCKED' ? t('users.list.unblock') : t('users.list.block') }}
          </button>
          <button
            v-if="row.status !== 'REMOVED'"
            type="button"
            :aria-label="`${pendingRemoveId === String(row.id) ? t('users.list.confirmRemove') : t('users.list.remove')}: ${displayName(row)}`"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-red-600 hover:underline focus-visible:opacity-100 focus-visible:outline-pulse dark:text-red-400"
            :class="ROW_ACTION_TARGET_SIZE"
            @click="remove(row)"
          >
            <Trash2 class="h-3.5 w-3.5" aria-hidden="true" />
            {{ pendingRemoveId === String(row.id) ? t('users.list.confirmRemove') : t('users.list.remove') }}
          </button>
        </span>
      </template>
      <template #empty-actions>
        <Button v-if="isFreshEmpty" type="button" :aria-label="t('users.list.new')" @click="openCreate">
          <Plus class="h-4 w-4" aria-hidden="true" />
          {{ t('users.list.new') }}
        </Button>
      </template>
    </BaseDataTable>

    <UserFormModal :open="modalOpen" :editing="editing" @close="modalOpen = false" @saved="onSaved" />
  </section>
</template>
