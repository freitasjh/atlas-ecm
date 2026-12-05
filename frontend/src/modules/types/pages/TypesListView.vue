<script setup lang="ts">
import { ROW_ACTION_TARGET_SIZE, useRowActionRevealClass } from '@/components/ui/dataTableCompact'
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Pencil, Plus, SlidersHorizontal, Trash2 } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import type { FilterTag } from '@/components/ui/FilterTags.vue'
import BaseDataTable, { type DataTableColumn } from '@/components/ui/BaseDataTable.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import TypeFormModal from '@/modules/types/components/TypeFormModal.vue'
import { useTypeStore } from '@/modules/types/store/useDocumentTypeStore'
import type { DocumentType, TypeFilter } from '@/modules/types/model/documentType'

// UX-B83-P1-01: a card-linha não tem hover, então as ações da linha ficam sempre visíveis abaixo de 768px.
const rowActionReveal = useRowActionRevealClass()

const { t } = useI18n()
const store = useTypeStore()

const filter = reactive({ q: '', status: '' })
const quick = ref('')
const size = ref(20)
const filtersOpen = ref(false)
const modalOpen = ref(false)
const editing = ref<DocumentType | null>(null)
const deleteTarget = ref<DocumentType | null>(null)
const isDeleting = ref(false)
const actionError = ref<string | null>(null)
const loadingEditId = ref<string | null>(null)
const detailErrorRow = ref<Record<string, unknown> | null>(null)
const listError = ref<string | null>(null)

const globalFilterFields = ['code', 'name', 'description']

const columns = computed<DataTableColumn[]>(() => [
  { key: 'code', label: t('types.list.columns.code') },
  { key: 'name', label: t('types.list.columns.name') },
  { key: 'status', label: t('types.list.columns.status') },
  { key: 'documentCount', label: t('types.list.columns.documents') },
  { key: 'actions', label: t('types.list.columns.actions') },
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
  [filter.q, filter.status, quick.value].some((value) => value.trim() !== ''),
)
const isFreshEmpty = computed(
  () => !store.isLoading && !listError.value && filteredRows.value.length === 0 && !hasActiveFilters.value,
)

const activeTags = computed<FilterTag[]>(() => {
  const tags: FilterTag[] = []
  if (filter.q.trim() !== '') {
    tags.push({ key: 'q', label: `${t('types.list.filters.q')}: ${filter.q.trim()}` })
  }
  if (filter.status !== '') {
    tags.push({ key: 'status', label: t(`types.badges.${filter.status}`) })
  }
  return tags
})

function displayName(row: Record<string, unknown>): string {
  return String(row.name ?? row.code ?? row.id)
}

function asType(row: Record<string, unknown>): DocumentType {
  return row as unknown as DocumentType
}

async function fetchList(filter: TypeFilter): Promise<void> {
  await store.fetchPage(filter)
  listError.value = store.error
}

async function search(): Promise<void> {
  await fetchList({
    q: filter.q.trim() || undefined,
    status: (filter.status || undefined) as DocumentType['status'] | undefined,
    page: 0,
    size: size.value,
  })
}

async function reset(): Promise<void> {
  filter.q = ''
  filter.status = ''
  quick.value = ''
  await fetchList({ page: 0, size: size.value })
}

async function removeTag(key: string): Promise<void> {
  if (key === 'q') filter.q = ''
  if (key === 'status') filter.status = ''
  await search()
}

async function goToPage(page: number): Promise<void> {
  await fetchList({ ...store.lastFilter, page, size: size.value })
}

function onFiltersKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') filtersOpen.value = false
}

function openCreate(): void {
  detailErrorRow.value = null
  editing.value = null
  modalOpen.value = true
}

async function openEdit(row: Record<string, unknown>): Promise<void> {
  // listagem '/filter' devolve fields:null — detalhe por id é a fonte do schema.
  if (loadingEditId.value !== null) return
  const id = asType(row).id
  loadingEditId.value = id
  try {
    const detail = await store.loadById(id)
    if (!detail || detail.id !== id) {
      detailErrorRow.value = row
      return
    }
    detailErrorRow.value = null
    editing.value = detail
    modalOpen.value = true
  } finally {
    loadingEditId.value = null
  }
}

async function onSaved(): Promise<void> {
  modalOpen.value = false
  editing.value = null
  await fetchList(store.lastFilter)
}

function askDelete(row: Record<string, unknown>): void {
  deleteTarget.value = asType(row)
}

async function confirmDelete(): Promise<void> {
  if (!deleteTarget.value) return
  isDeleting.value = true
  actionError.value = null
  const target = deleteTarget.value
  const ok = await store.removeType(target.id, target.documentCount > 0)
  isDeleting.value = false
  if (!ok) {
    actionError.value = store.error ? `types.errors.${store.error}` : 'types.list.actionError'
    return
  }
  listError.value = store.error
  deleteTarget.value = null
}

onMounted(() => {
  void fetchList({ page: 0, size: size.value })
})
</script>

<template>
  <section class="flex flex-col gap-2" :aria-label="t('types.list.title')">
    <h1 class="sr-only">{{ t('types.list.title') }}</h1>
    <div data-testid="types-toolbar" class="relative flex h-[52px] items-center gap-2">
      <input
        v-model="quick"
        type="search"
        name="quick-search"
        :placeholder="t('types.list.searchPlaceholder')"
        :aria-label="t('types.list.searchPlaceholder')"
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
      <Button type="button" :aria-label="t('types.list.new')" @click="openCreate">
        <Plus class="h-4 w-4" aria-hidden="true" />
        {{ t('types.list.new') }}
      </Button>
      <div
        v-if="filtersOpen"
        data-testid="types-filters-popover"
        role="dialog"
        :aria-label="t('drive.filters')"
        class="absolute left-0 top-full z-20 mt-1 w-72 rounded-xl border border-zinc-200 bg-white p-3 shadow-xl dark:border-zinc-800 dark:bg-zinc-900"
        @keydown="onFiltersKeydown"
      >
        <label class="flex flex-col gap-1 text-[13px]">
          <span>{{ t('types.list.filters.q') }}</span>
          <input
            v-model="filter.q"
            type="text"
            name="q"
            autocomplete="off"
            :aria-label="t('types.list.filters.q')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2.5 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <label class="mt-2 flex flex-col gap-1 text-[13px]">
          <span>{{ t('types.list.filters.status') }}</span>
          <select
            v-model="filter.status"
            name="status"
            :aria-label="t('types.list.filters.status')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('types.list.filters.all') }}</option>
            <option value="ACTIVE">{{ t('types.badges.ACTIVE') }}</option>
            <option value="BLOCKED">{{ t('types.badges.BLOCKED') }}</option>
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
      {{ t('types.list.showing', { count: filteredRows.length, total: store.page.totalElements }) }}
    </p>

    <p v-if="listError" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t('types.list.loadError') }}
      <button type="button" class="underline focus-visible:outline-pulse" @click="search">{{ t('common.actions.retry') }}</button>
    </p>

    <p v-if="detailErrorRow" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t('types.list.detailLoadError') }}
      <button type="button" class="underline focus-visible:outline-pulse disabled:opacity-50" :disabled="loadingEditId !== null" @click="openEdit(detailErrorRow)">{{ t('common.actions.retry') }}</button>
    </p>

    <p v-if="actionError" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t(actionError) }}
    </p>

    <BaseDataTable
      :columns="columns"
      :rows="filteredRows"
      :loading="store.isLoading"
      density="compact"
      :empty-message="t('types.list.empty')"
      :empty-title="isFreshEmpty ? t('types.list.emptyFresh') : t('types.list.empty')"
      :empty-hint="isFreshEmpty ? t('types.list.emptyFreshHint') : ''"
      :pagination="{ current: currentPage, total: totalPages }"
      :page-info="t('types.list.pageOf', { current: currentPage, total: totalPages })"
      :global-filter-fields="globalFilterFields"
      @prev="goToPage(currentPage - 2)"
      @next="goToPage(currentPage)"
    >
      <template #cell:code="{ value }">
        <span class="font-mono text-[13px]">{{ value }}</span>
      </template>
      <template #cell:status="{ value }">
        <Badge :variant="value === 'ACTIVE' ? 'active' : 'blocked'">{{ t(`types.badges.${value}`) }}</Badge>
      </template>
      <template #cell:actions="{ row }">
        <span class="inline-flex items-center gap-1" :class="rowActionReveal">
          <button
            type="button"
            :aria-label="`${t('common.actions.edit')}: ${displayName(row)}`"
            :disabled="loadingEditId !== null"
            :aria-busy="loadingEditId === row.id"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-pulse hover:underline focus-visible:opacity-100 focus-visible:outline-pulse disabled:opacity-50"
            :class="ROW_ACTION_TARGET_SIZE"
            @click="openEdit(row)"
          >
            <Pencil class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('common.actions.edit') }}
          </button>
          <button
            type="button"
            :aria-label="`${t('types.list.delete')}: ${displayName(row)}`"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-red-600 hover:underline focus-visible:opacity-100 focus-visible:outline-pulse dark:text-red-400"
            :class="ROW_ACTION_TARGET_SIZE"
            @click="askDelete(row)"
          >
            <Trash2 class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('types.list.delete') }}
          </button>
        </span>
      </template>
      <template #empty-actions>
        <Button v-if="isFreshEmpty" type="button" :aria-label="t('types.list.new')" @click="openCreate">
          <Plus class="h-4 w-4" aria-hidden="true" />
          {{ t('types.list.new') }}
        </Button>
      </template>
    </BaseDataTable>

    <TypeFormModal :open="modalOpen" :editing="editing" @close="modalOpen = false" @saved="onSaved" />
    <ConfirmDialog
      :open="deleteTarget !== null"
      :title="t('types.delete.title')"
      :message="(deleteTarget?.documentCount ?? 0) > 0 ? t('types.delete.inUse', { count: deleteTarget?.documentCount ?? 0, name: deleteTarget?.name ?? '' }) : t('types.delete.confirm', { name: deleteTarget?.name ?? '' })"
      :confirm-label="t('types.list.delete')"
      :checkbox-label="(deleteTarget?.documentCount ?? 0) > 0 ? t('types.delete.forceAcknowledge') : ''"
      :danger="true"
      :loading="isDeleting"
      @close="deleteTarget = null"
      @confirm="confirmDelete"
    />
  </section>
</template>
