<script setup lang="ts">
import { ROW_ACTION_TARGET_SIZE, useRowActionRevealClass } from '@/components/ui/dataTableCompact'
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { Ban, Pencil, Plus, RotateCcw, SlidersHorizontal } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import type { FilterTag } from '@/components/ui/FilterTags.vue'
import BaseDataTable, { type DataTableColumn } from '@/components/ui/BaseDataTable.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import { useCompanyStore } from '@/modules/company/store/useCompanyStore'
import type { Company, CompanyStatus } from '@/modules/company/model/company'

// UX-B83-P1-01: a card-linha não tem hover, então as ações da linha ficam sempre visíveis abaixo de 768px.
const rowActionReveal = useRowActionRevealClass()

const { t } = useI18n()
const router = useRouter()
const store = useCompanyStore()

const filter = reactive({ q: '', status: '', type: '' })
const quick = ref('')
const size = ref(20)
const filtersOpen = ref(false)
const statusTarget = ref<Company | null>(null)
const isChangingStatus = ref(false)
const actionError = ref<string | null>(null)

const globalFilterFields = ['tradeName', 'legalName', 'document', 'slug', 'city']

const columns = computed<DataTableColumn[]>(() => [
  { key: 'tradeName', label: t('company.list.columns.tradeName') },
  { key: 'document', label: t('company.list.columns.document') },
  { key: 'status', label: t('company.list.columns.status') },
  { key: 'type', label: t('company.list.columns.type') },
  { key: 'city', label: t('company.list.columns.city') },
  { key: 'actions', label: t('company.list.columns.actions') },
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
    tags.push({ key: 'q', label: `${t('company.list.filters.q')}: ${filter.q.trim()}` })
  }
  if (filter.status !== '') {
    tags.push({ key: 'status', label: t(`company.badges.${filter.status}`) })
  }
  if (filter.type !== '') {
    tags.push({ key: 'type', label: t(`company.types.${filter.type}`) })
  }
  return tags
})

const suspending = computed(() => statusTarget.value?.status === 'ACTIVE')

function displayName(row: Record<string, unknown>): string {
  return String(row.tradeName ?? row.legalName ?? row.id)
}

function asCompany(row: Record<string, unknown>): Company {
  return row as unknown as Company
}

function statusVariant(status: unknown): 'active' | 'blocked' | 'warning' | 'default' {
  if (status === 'ACTIVE') return 'active'
  if (status === 'PENDING_APPROVAL') return 'warning'
  if (status === 'INACTIVE' || status === 'SUSPENDED') return 'blocked'
  return 'default'
}

function cityLabel(row: Record<string, unknown>): string {
  const address = row.address as { city?: string | null } | null | undefined
  const city = address?.city ?? (typeof row.city === 'string' ? row.city : null)
  return city && city.trim() !== '' ? city : '—'
}

async function search(): Promise<void> {
  await store.fetchPage({
    name: filter.q.trim() || undefined,
    status: (filter.status || undefined) as CompanyStatus | undefined,
    type: (filter.type || undefined) as Company['type'] | undefined,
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

function edit(row: Record<string, unknown>): void {
  void router.push({ name: 'company-edit', params: { id: String(row.id) } })
}

function create(): void {
  void router.push({ name: 'company-new' })
}

function askStatusChange(row: Record<string, unknown>): void {
  statusTarget.value = asCompany(row)
}

async function confirmStatusChange(): Promise<void> {
  if (!statusTarget.value) return
  isChangingStatus.value = true
  actionError.value = null
  const target = statusTarget.value
  const next: CompanyStatus = target.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE'
  const ok = await store.patchCompanyStatus(target.id, next)
  isChangingStatus.value = false
  if (!ok) {
    actionError.value = 'company.list.actionError'
    return
  }
  statusTarget.value = null
}

onMounted(() => {
  void store.fetchPage({ page: 0, size: size.value })
})
</script>

<template>
  <section class="flex flex-col gap-2" :aria-label="t('company.list.title')">
    <h1 class="sr-only">{{ t('company.list.title') }}</h1>
    <div data-testid="company-toolbar" class="relative flex h-[52px] items-center gap-2">
      <input
        v-model="quick"
        type="search"
        name="quick-search"
        :placeholder="t('company.list.searchPlaceholder')"
        :aria-label="t('company.list.searchPlaceholder')"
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
      <Button type="button" :aria-label="t('company.list.new')" @click="create">
        <Plus class="h-3.5 w-3.5" aria-hidden="true" />
        {{ t('company.list.new') }}
      </Button>
      <div
        v-if="filtersOpen"
        data-testid="company-filters-popover"
        role="dialog"
        :aria-label="t('drive.filters')"
        class="absolute left-0 top-full z-20 mt-1 w-72 rounded-xl border border-zinc-200 bg-white p-3 shadow-xl dark:border-zinc-800 dark:bg-zinc-900"
        @keydown="onFiltersKeydown"
      >
        <label class="flex flex-col gap-1 text-[13px]">
          <span>{{ t('company.list.filters.q') }}</span>
          <input
            v-model="filter.q"
            type="text"
            name="q"
            autocomplete="off"
            :aria-label="t('company.list.filters.q')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2.5 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <label class="mt-2 flex flex-col gap-1 text-[13px]">
          <span>{{ t('company.list.filters.status') }}</span>
          <select
            v-model="filter.status"
            name="status"
            :aria-label="t('company.list.filters.status')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('company.list.filters.all') }}</option>
            <option v-for="s in ['ACTIVE', 'INACTIVE', 'SUSPENDED', 'PENDING_APPROVAL']" :key="s" :value="s">
              {{ t(`company.badges.${s}`) }}
            </option>
          </select>
        </label>
        <label class="mt-2 flex flex-col gap-1 text-[13px]">
          <span>{{ t('company.list.filters.type') }}</span>
          <select
            v-model="filter.type"
            name="type"
            :aria-label="t('company.list.filters.type')"
            class="h-7 rounded-lg border border-zinc-300 bg-white px-2 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('company.list.filters.all') }}</option>
            <option v-for="ct in ['LEGAL_ENTITY', 'INDIVIDUAL']" :key="ct" :value="ct">
              {{ t(`company.types.${ct}`) }}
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
      {{ t('company.list.showing', { count: filteredRows.length, total: store.page.totalElements }) }}
    </p>

    <p v-if="store.error" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t('company.list.loadError') }}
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
      :empty-message="t('company.list.empty')"
      :empty-title="isFreshEmpty ? t('company.list.emptyFresh') : t('company.list.empty')"
      :empty-hint="isFreshEmpty ? t('company.list.emptyFreshHint') : t('company.list.emptyHint')"
      :pagination="{ current: currentPage, total: totalPages }"
      :page-info="t('company.list.pageOf', { current: currentPage, total: totalPages })"
      :global-filter-fields="globalFilterFields"
      @prev="goToPage(currentPage - 2)"
      @next="goToPage(currentPage)"
    >
      <template #cell:status="{ value }">
        <Badge :variant="statusVariant(value)">{{ typeof value === 'string' && value ? t(`company.badges.${value}`) : '—' }}</Badge>
      </template>
      <template #cell:type="{ value }">
        <Badge>{{ typeof value === 'string' && value ? t(`company.types.${value}`) : '—' }}</Badge>
      </template>
      <template #cell:city="{ row }">
        {{ cityLabel(row) }}
      </template>
      <template #cell:actions="{ row }">
        <span class="inline-flex items-center gap-1" :class="rowActionReveal">
          <button
            type="button"
            :aria-label="`${t('common.actions.edit')}: ${displayName(row)}`"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-pulse hover:underline focus-visible:opacity-100 focus-visible:outline-pulse"
            :class="ROW_ACTION_TARGET_SIZE"
            @click="edit(row)"
          >
            <Pencil class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('common.actions.edit') }}
          </button>
          <button
            type="button"
            :aria-label="`${asCompany(row).status === 'ACTIVE' ? t('company.list.suspend') : t('company.list.activate')}: ${displayName(row)}`"
            class="inline-flex items-center gap-1 rounded-lg px-1.5 text-[13px] text-pulse hover:underline focus-visible:opacity-100 focus-visible:outline-pulse"
            :class="ROW_ACTION_TARGET_SIZE"
            @click="askStatusChange(row)"
          >
            <Ban v-if="asCompany(row).status === 'ACTIVE'" class="h-3.5 w-3.5" aria-hidden="true" />
            <RotateCcw v-else class="h-3.5 w-3.5" aria-hidden="true" />
            {{ asCompany(row).status === 'ACTIVE' ? t('company.list.suspend') : t('company.list.activate') }}
          </button>
        </span>
      </template>
      <template #empty-actions>
        <Button v-if="isFreshEmpty" type="button" :aria-label="t('company.list.new')" @click="create">
          <Plus class="h-3.5 w-3.5" aria-hidden="true" />
          {{ t('company.list.new') }}
        </Button>
      </template>
    </BaseDataTable>

    <ConfirmDialog
      :open="statusTarget !== null"
      :title="t('company.statusChange.title')"
      :message="suspending ? t('company.statusChange.suspend', { name: statusTarget?.tradeName ?? '' }) : t('company.statusChange.reactivate', { name: statusTarget?.tradeName ?? '' })"
      :confirm-label="suspending ? t('company.list.suspend') : t('company.list.activate')"
      :danger="suspending"
      :loading="isChangingStatus"
      @close="statusTarget = null"
      @confirm="confirmStatusChange"
    />
  </section>
</template>
