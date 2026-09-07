<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { ChevronLeft, ChevronRight, Pencil, Plus, Search } from 'lucide-vue-next'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import BaseSearchFilter from '@/components/ui/BaseSearchFilter.vue'
import BaseDataTable, { type DataTableColumn } from '@/components/ui/BaseDataTable.vue'
import { useCompanyStore } from '@/modules/company/store/useCompanyStore'
import type { Company } from '@/modules/company/model/company'

const { t } = useI18n()
const router = useRouter()
const store = useCompanyStore()

const filter = reactive({
  name: '',
  document: '',
  slug: '',
  status: '',
  type: '',
  city: '',
  state: '',
})
const quick = ref('')
const size = ref(20)

const globalFilterFields = ['tradeName', 'legalName', 'document', 'slug', 'city']

const columns = computed<DataTableColumn[]>(() => [
  { key: 'tradeName', label: t('company.list.columns.tradeName') },
  { key: 'document', label: t('company.list.columns.document') },
  { key: 'slug', label: t('company.list.columns.slug') },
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

const totalPages = computed(() => Math.max(store.page.totalPages, 1))
const currentPage = computed(() => store.page.number + 1)

function statusLabel(status: unknown): string {
  return typeof status === 'string' && status ? t(`company.status.${status}`) : '—'
}

function typeLabel(type: unknown): string {
  return typeof type === 'string' && type ? t(`company.types.${type}`) : '—'
}

function cityLabel(row: Record<string, unknown>): string {
  const address = row.address as { city?: string | null } | null | undefined
  const city = address?.city ?? (typeof row.city === 'string' ? row.city : null)
  return city && city.trim() !== '' ? city : '—'
}

async function search(): Promise<void> {
  await store.fetchPage({
    name: filter.name.trim() || undefined,
    document: filter.document.trim() || undefined,
    slug: filter.slug.trim() || undefined,
    status: (filter.status || undefined) as Company['status'] | undefined,
    type: (filter.type || undefined) as Company['type'] | undefined,
    city: filter.city.trim() || undefined,
    state: filter.state.trim() || undefined,
    page: 0,
    size: size.value,
  })
}

async function reset(): Promise<void> {
  filter.name = ''
  filter.document = ''
  filter.slug = ''
  filter.status = ''
  filter.type = ''
  filter.city = ''
  filter.state = ''
  quick.value = ''
  await store.fetchPage({ page: 0, size: size.value })
}

async function goToPage(page: number): Promise<void> {
  await store.fetchPage({ ...store.lastFilter, page, size: size.value })
}

function edit(id: string): void {
  void router.push({ name: 'company-edit', params: { id } })
}

function create(): void {
  void router.push({ name: 'company-new' })
}

onMounted(() => {
  void store.fetchPage({ page: 0, size: size.value })
})
</script>

<template>
  <section class="flex flex-col gap-4" :aria-label="t('company.list.title')">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h1 class="font-display text-2xl font-bold">{{ t('company.list.title') }}</h1>
        <p class="mt-1 text-sm text-zinc-500">{{ t('company.list.subtitle') }}</p>
      </div>
      <Button type="button" class="min-h-[44px] w-full sm:w-auto" :aria-label="t('company.list.new')" @click="create">
        <span class="inline-flex items-center gap-2">
          <Plus class="h-4 w-4" aria-hidden="true" />
          {{ t('company.list.new') }}
        </span>
      </Button>
    </div>

    <Card>
      <BaseSearchFilter collapsible :loading="store.isLoading" @submit="search" @reset="reset">
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('company.list.filters.name') }}</span>
          <input
            v-model="filter.name"
            type="text"
            name="name"
            autocomplete="off"
            :aria-label="t('company.list.filters.name')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('company.list.filters.document') }}</span>
          <input
            v-model="filter.document"
            type="text"
            name="document"
            autocomplete="off"
            :aria-label="t('company.list.filters.document')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('company.list.filters.slug') }}</span>
          <input
            v-model="filter.slug"
            type="text"
            name="slug"
            autocomplete="off"
            :aria-label="t('company.list.filters.slug')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('company.list.filters.status') }}</span>
          <select
            v-model="filter.status"
            name="status"
            :aria-label="t('company.list.filters.status')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('company.list.filters.all') }}</option>
            <option v-for="s in ['ACTIVE', 'INACTIVE', 'SUSPENDED', 'PENDING_APPROVAL']" :key="s" :value="s">
              {{ t(`company.status.${s}`) }}
            </option>
          </select>
        </label>
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('company.list.filters.type') }}</span>
          <select
            v-model="filter.type"
            name="type"
            :aria-label="t('company.list.filters.type')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('company.list.filters.all') }}</option>
            <option v-for="ct in ['LEGAL_ENTITY', 'INDIVIDUAL']" :key="ct" :value="ct">
              {{ t(`company.types.${ct}`) }}
            </option>
          </select>
        </label>
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('company.list.filters.city') }}</span>
          <input
            v-model="filter.city"
            type="text"
            name="city"
            autocomplete="off"
            :aria-label="t('company.list.filters.city')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('company.list.filters.state') }}</span>
          <input
            v-model="filter.state"
            type="text"
            name="state"
            autocomplete="off"
            :aria-label="t('company.list.filters.state')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <template #actions>
          <Button type="submit" :disabled="store.isLoading" :aria-busy="store.isLoading">
            {{ store.isLoading ? t('common.actions.loading') : t('common.actions.search') }}
          </Button>
          <Button variant="ghost" type="reset" :disabled="store.isLoading">
            {{ t('common.actions.clear') }}
          </Button>
        </template>
      </BaseSearchFilter>
    </Card>

    <Card>
      <div class="mb-3 flex flex-wrap items-center justify-between gap-3">
        <label class="relative block w-full text-sm sm:max-w-xs">
          <span class="sr-only">{{ t('company.list.searchPlaceholder') }}</span>
          <Search class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-zinc-400" aria-hidden="true" />
          <input
            v-model="quick"
            type="search"
            name="quick"
            autocomplete="off"
            :placeholder="t('company.list.searchPlaceholder')"
            :aria-label="t('company.list.searchPlaceholder')"
            class="w-full rounded-xl border border-zinc-300 bg-white py-2 pl-9 pr-3 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <p class="text-sm text-zinc-500" aria-live="polite">
          {{ t('company.list.showing', { count: filteredRows.length, total: store.page.totalElements }) }}
        </p>
      </div>

      <p v-if="store.error" role="alert" class="mb-3 rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
        {{ t('company.list.loadError') }}
        <button type="button" class="underline" @click="search">{{ t('common.actions.retry') }}</button>
      </p>

      <BaseDataTable
        :columns="columns"
        :rows="filteredRows"
        :loading="store.isLoading"
        :empty-message="t('company.list.empty')"
        :global-filter-fields="globalFilterFields"
      >
        <template #cell:status="{ value }">
          <span class="inline-flex rounded-full bg-zinc-100 px-2.5 py-0.5 text-xs font-medium text-zinc-700 dark:bg-zinc-800 dark:text-zinc-200">
            {{ statusLabel(value) }}
          </span>
        </template>
        <template #cell:type="{ value }">
          {{ typeLabel(value) }}
        </template>
        <template #cell:city="{ row }">
          {{ cityLabel(row) }}
        </template>
        <template #cell:actions="{ row }">
          <button
            type="button"
            :aria-label="`${t('common.actions.edit')}: ${String(row.tradeName ?? row.id)}`"
            class="inline-flex min-h-[44px] min-w-[44px] items-center gap-1 rounded-lg px-2 py-1 text-sm text-pulse hover:underline focus-visible:outline-pulse"
            @click="edit(String(row.id))"
          >
            <Pencil class="h-4 w-4" aria-hidden="true" />
            {{ t('common.actions.edit') }}
          </button>
        </template>
      </BaseDataTable>
      <p v-if="!store.isLoading && filteredRows.length === 0 && !store.error" class="mt-2 text-sm text-zinc-500">
        {{ t('company.list.emptyHint') }}
      </p>

      <nav class="mt-4 flex flex-wrap items-center justify-between gap-3" :aria-label="t('company.list.title')">
        <Button variant="ghost" type="button" class="min-h-[44px]" :disabled="store.isLoading || currentPage <= 1" :aria-label="t('common.actions.previous')" @click="goToPage(currentPage - 2)">
          <span class="inline-flex items-center gap-1">
            <ChevronLeft class="h-4 w-4" aria-hidden="true" />
            {{ t('common.actions.previous') }}
          </span>
        </Button>
        <span class="text-sm text-zinc-500" aria-live="polite">
          {{ t('company.list.pageOf', { current: currentPage, total: totalPages }) }}
        </span>
        <Button variant="ghost" type="button" class="min-h-[44px]" :disabled="store.isLoading || currentPage >= totalPages" :aria-label="t('common.actions.next')" @click="goToPage(currentPage)">
          <span class="inline-flex items-center gap-1">
            {{ t('common.actions.next') }}
            <ChevronRight class="h-4 w-4" aria-hidden="true" />
          </span>
        </Button>
      </nav>
    </Card>
  </section>
</template>
