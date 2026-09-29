<script setup lang="ts">
import { ROW_ACTION_TARGET_SIZE, useRowActionRevealClass } from '@/components/ui/dataTableCompact'
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Eye, FileUp, Pencil, Plus, SlidersHorizontal, Trash2 } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import type { FilterTag } from '@/components/ui/FilterTags.vue'
import BaseDataTable, { type DataTableColumn } from '@/components/ui/BaseDataTable.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import DocumentFormModal from '@/modules/documents/components/DocumentFormModal.vue'
import { useDocumentStore } from '@/modules/documents/store/useDocumentStore'
import { useTypeStore } from '@/modules/types/store/useDocumentTypeStore'
import { useDebouncedSearch } from '@/modules/documents/composables/useDebouncedSearch'
import { metadataTop3, type Document } from '@/modules/documents/model/document'

// UX-B83-P1-01: a card-linha não tem hover, então as ações da linha ficam sempre visíveis abaixo de 768px.
const rowActionReveal = useRowActionRevealClass()

const { t } = useI18n()
const store = useDocumentStore()
const typeStore = useTypeStore()

const filter = reactive({ q: '', status: '', documentTypeId: '', dateFrom: '', dateTo: '' })
const quick = ref('')
const size = ref(20)
const filtersOpen = ref(false)
const modalOpen = ref(false)
const editing = ref<Document | null>(null)
const deleteTarget = ref<Document | null>(null)
const isDeleting = ref(false)
const actionError = ref<string | null>(null)

const globalFilterFields = ['title', 'description', 'typeCode', 'typeName']

const columns = computed<DataTableColumn[]>(() => [
  { key: 'title', label: t('documents.list.columns.title') },
  { key: 'typeCode', label: t('documents.list.columns.type') },
  { key: 'status', label: t('documents.list.columns.status') },
  { key: 'currentVersion', label: t('documents.list.columns.version') },
  { key: 'metadata', label: t('documents.list.columns.metadata') },
  { key: 'updatedAt', label: t('documents.list.columns.updatedAt') },
  { key: 'actions', label: t('documents.list.columns.actions') },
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
  [filter.q, filter.status, filter.documentTypeId, filter.dateFrom, filter.dateTo, quick.value].some(
    (value) => value.trim() !== '',
  ),
)
const isFreshEmpty = computed(
  () => !store.isLoading && !store.error && filteredRows.value.length === 0 && !hasActiveFilters.value,
)

const activeTags = computed<FilterTag[]>(() => {
  const tags: FilterTag[] = []
  if (filter.q.trim() !== '') {
    tags.push({ key: 'q', label: `${t('documents.list.filters.q')}: ${filter.q.trim()}` })
  }
  if (filter.status !== '') {
    tags.push({ key: 'status', label: t(`documents.status.${filter.status}`) })
  }
  if (filter.documentTypeId !== '') {
    const typeName = typeStore.page.content.find((type) => type.id === filter.documentTypeId)?.name ?? filter.documentTypeId
    tags.push({ key: 'documentTypeId', label: `${t('documents.list.filters.type')}: ${typeName}` })
  }
  if (filter.dateFrom !== '') {
    tags.push({ key: 'dateFrom', label: `${t('documents.fields.dateFrom')}: ${filter.dateFrom}` })
  }
  if (filter.dateTo !== '') {
    tags.push({ key: 'dateTo', label: `${t('documents.fields.dateTo')}: ${filter.dateTo}` })
  }
  return tags
})

const debounced = useDebouncedSearch(() => {
  void search()
}, 300)

onUnmounted(() => {
  debounced.cancel()
})

function onFiltersKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') filtersOpen.value = false
}

function displayName(row: Record<string, unknown>): string {
  return String(row.title ?? row.id)
}

function asDocument(row: Record<string, unknown>): Document {
  return row as unknown as Document
}

function rowMetadata(row: Record<string, unknown>): { key: string; value: string }[] {
  return metadataTop3((row.metadata ?? null) as Document['metadata'])
}

function statusVariant(status: unknown): 'active' | 'blocked' | 'system' {
  if (status === 'PUBLISHED') return 'active'
  if (status === 'ARCHIVED') return 'blocked'
  return 'system'
}

async function search(): Promise<void> {
  await store.fetchPage({
    q: filter.q.trim() || undefined,
    status: (filter.status || undefined) as Document['status'] | undefined,
    documentTypeId: filter.documentTypeId || undefined,
    dateFrom: filter.dateFrom || undefined,
    dateTo: filter.dateTo || undefined,
    page: 0,
    size: size.value,
  })
}

async function reset(): Promise<void> {
  filter.q = ''
  filter.status = ''
  filter.documentTypeId = ''
  filter.dateFrom = ''
  filter.dateTo = ''
  quick.value = ''
  await store.fetchPage({ page: 0, size: size.value })
}

async function removeTag(key: string): Promise<void> {
  if (key === 'q') filter.q = ''
  if (key === 'status') filter.status = ''
  if (key === 'documentTypeId') filter.documentTypeId = ''
  if (key === 'dateFrom') filter.dateFrom = ''
  if (key === 'dateTo') filter.dateTo = ''
  await search()
}

async function goToPage(page: number): Promise<void> {
  await store.fetchPage({ ...store.lastFilter, page, size: size.value })
}

function openCreate(): void {
  editing.value = null
  modalOpen.value = true
}

function openEdit(row: Record<string, unknown>): void {
  editing.value = asDocument(row)
  modalOpen.value = true
}

async function onSaved(): Promise<void> {
  modalOpen.value = false
  editing.value = null
  await store.fetchPage(store.lastFilter)
}

function askDelete(row: Record<string, unknown>): void {
  deleteTarget.value = asDocument(row)
}

async function confirmDelete(): Promise<void> {
  if (!deleteTarget.value) return
  isDeleting.value = true
  actionError.value = null
  const target = deleteTarget.value
  const ok = await store.removeDocument(target.id, target.status !== 'DRAFT')
  isDeleting.value = false
  if (!ok) {
    actionError.value = store.error ? `documents.errors.${store.error}` : 'documents.list.actionError'
    return
  }
  deleteTarget.value = null
}

onMounted(() => {
  void store.fetchPage({ page: 0, size: size.value })
  if (typeStore.page.content.length === 0) void typeStore.fetchPage({ page: 0, size: 100 })
})
</script>

<template>
  <section class="flex flex-col gap-2" :aria-label="t('documents.list.title')">
    <h1 class="sr-only">{{ t('documents.list.title') }}</h1>
    <div data-testid="docs-toolbar" class="relative flex h-[52px] items-center gap-2">
      <input
        v-model="quick"
        type="search"
        name="quick-search"
        :placeholder="t('documents.list.searchPlaceholder')"
        :aria-label="t('documents.list.searchPlaceholder')"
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
      <Button type="button" :aria-label="t('documents.list.new')" @click="openCreate">
        <Plus class="h-4 w-4" aria-hidden="true" />
        {{ t('documents.list.new') }}
      </Button>
      <div
        v-if="filtersOpen"
        data-testid="docs-filters-popover"
        role="dialog"
        :aria-label="t('drive.filters')"
        class="absolute left-0 top-full z-20 mt-1 w-72 rounded-xl border border-zinc-200 bg-white p-3 shadow-xl dark:border-zinc-800 dark:bg-zinc-900"
        @keydown="onFiltersKeydown"
      >
        <label class="flex flex-col gap-1 text-[13px]">
          <span>{{ t('documents.list.filters.q') }}</span>
          <input
            v-model="filter.q"
            type="text"
            name="q"
            autocomplete="off"
            :aria-label="t('documents.list.filters.q')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2.5 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
            @input="debounced.trigger"
          />
        </label>
        <label class="mt-2 flex flex-col gap-1 text-[13px]">
          <span>{{ t('documents.list.filters.status') }}</span>
          <select
            v-model="filter.status"
            name="status"
            :aria-label="t('documents.list.filters.status')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('documents.list.filters.all') }}</option>
            <option value="DRAFT">{{ t('documents.status.DRAFT') }}</option>
            <option value="PUBLISHED">{{ t('documents.status.PUBLISHED') }}</option>
            <option value="ARCHIVED">{{ t('documents.status.ARCHIVED') }}</option>
          </select>
        </label>
        <label class="mt-2 flex flex-col gap-1 text-[13px]">
          <span>{{ t('documents.list.filters.type') }}</span>
          <select
            v-model="filter.documentTypeId"
            name="documentTypeId"
            :aria-label="t('documents.list.filters.type')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('documents.list.filters.all') }}</option>
            <option v-for="type in typeStore.page.content" :key="type.id" :value="type.id">{{ type.name }}</option>
          </select>
        </label>
        <div class="mt-2 grid grid-cols-2 gap-2">
          <label class="flex flex-col gap-1 text-[13px]">
            <span>{{ t('documents.fields.dateFrom') }}</span>
            <input
              v-model="filter.dateFrom"
              type="date"
              name="dateFrom"
              :aria-label="t('documents.fields.dateFrom')"
              class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
            />
          </label>
          <label class="flex flex-col gap-1 text-[13px]">
            <span>{{ t('documents.fields.dateTo') }}</span>
            <input
              v-model="filter.dateTo"
              type="date"
              name="dateTo"
              :aria-label="t('documents.fields.dateTo')"
              class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
            />
          </label>
        </div>
        <div class="mt-2 flex gap-2">
          <Button size="xs" type="button" :disabled="store.isLoading" :aria-busy="store.isLoading" @click="search">
            {{ store.isLoading ? t('common.actions.loading') : t('documents.list.search') }}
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
      {{ t('documents.list.showing', { count: filteredRows.length, total: store.page.totalElements }) }}
    </p>

    <p v-if="store.error" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t('documents.list.loadError') }}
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
      :empty-message="t('documents.list.empty')"
      :empty-title="isFreshEmpty ? t('documents.list.emptyFresh') : t('documents.list.empty')"
      :empty-hint="isFreshEmpty ? t('documents.list.emptyFreshHint') : t('documents.list.emptyHint')"
      :pagination="{ current: currentPage, total: totalPages }"
      :page-info="t('documents.list.pageOf', { current: currentPage, total: totalPages })"
      :global-filter-fields="globalFilterFields"
      @prev="goToPage(currentPage - 2)"
      @next="goToPage(currentPage)"
    >
      <template #cell:typeCode="{ row, value }">
        <Badge variant="custom">{{ String(value ?? row.typeName ?? '—') }}</Badge>
      </template>
      <template #cell:status="{ value }">
        <Badge :variant="statusVariant(value)">{{ t(`documents.status.${value}`) }}</Badge>
      </template>
      <template #cell:currentVersion="{ value }">
        <span class="font-mono text-[13px]">v{{ value }}</span>
      </template>
      <template #cell:metadata="{ row }">
        <span class="inline-flex max-w-[220px] flex-wrap gap-1">
          <Badge v-for="entry in rowMetadata(row)" :key="entry.key" variant="system">{{ entry.key }}: {{ entry.value }}</Badge>
          <span v-if="rowMetadata(row).length === 0" class="text-[11px] text-zinc-400">—</span>
        </span>
      </template>
      <template #cell:actions="{ row }">
        <span class="inline-flex items-center gap-1" :class="rowActionReveal">
          <RouterLink
            :to="`/documents/${String(row.id)}`"
            :aria-label="`${t('documents.list.view')}: ${displayName(row)}`"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-pulse hover:underline focus-visible:opacity-100 focus-visible:outline-pulse"
            :class="ROW_ACTION_TARGET_SIZE"
          >
            <Eye class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('documents.list.view') }}
          </RouterLink>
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
          <RouterLink
            :to="`/documents/${String(row.id)}?newVersion=1`"
            :aria-label="`${t('documents.list.newVersion')}: ${displayName(row)}`"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-pulse hover:underline focus-visible:opacity-100 focus-visible:outline-pulse"
            :class="ROW_ACTION_TARGET_SIZE"
          >
            <FileUp class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('documents.list.newVersion') }}
          </RouterLink>
          <button
            type="button"
            :aria-label="`${t('documents.list.delete')}: ${displayName(row)}`"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-red-600 hover:underline focus-visible:opacity-100 focus-visible:outline-pulse dark:text-red-400"
            :class="ROW_ACTION_TARGET_SIZE"
            @click="askDelete(row)"
          >
            <Trash2 class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('documents.list.delete') }}
          </button>
        </span>
      </template>
      <template #empty-actions>
        <Button v-if="isFreshEmpty" type="button" :aria-label="t('documents.list.new')" @click="openCreate">
          <Plus class="h-4 w-4" aria-hidden="true" />
          {{ t('documents.list.new') }}
        </Button>
      </template>
    </BaseDataTable>

    <DocumentFormModal :open="modalOpen" :editing="editing" @close="modalOpen = false" @saved="onSaved" />
    <ConfirmDialog
      :open="deleteTarget !== null"
      :title="t('documents.list.delete')"
      :message="t('documents.detail.deleteConfirm', { title: deleteTarget?.title ?? '' })"
      :confirm-label="t('documents.list.delete')"
      :danger="true"
      :loading="isDeleting"
      @close="deleteTarget = null"
      @confirm="confirmDelete"
    />
  </section>
</template>
