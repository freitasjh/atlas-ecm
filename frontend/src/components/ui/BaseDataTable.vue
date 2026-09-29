<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ChevronLeft, ChevronRight, Inbox } from 'lucide-vue-next'
import { useDataTableCompact } from '@/components/ui/dataTableCompact'

export interface DataTableColumn {
  key: string
  label: string
}

export interface DataTablePagination {
  current: number
  total: number
}

const props = withDefaults(
  defineProps<{
    columns: DataTableColumn[]
    rows: Record<string, unknown>[]
    loading?: boolean
    emptyMessage: string
    globalFilterFields?: string[]
    skeletonRows?: number
    emptyTitle?: string
    emptyHint?: string
    pagination?: DataTablePagination
    pageInfo?: string
    density?: 'default' | 'compact'
    /**
     * UX-B83-P1-02 — the listing failed, so there is nothing to be "empty" about. The empty state is
     * an invitation to create an item, and an invitation whose success depends on the resource that
     * just failed to load is a dead end wearing a call to action. The host decides: only a failure it
     * knows how to name sets this.
     */
    emptySuppressed?: boolean
  }>(),
  {
    loading: false,
    globalFilterFields: () => [],
    skeletonRows: 3,
    emptyTitle: '',
    emptyHint: '',
    pageInfo: '',
    density: 'default',
    emptySuppressed: false,
  },
)

defineEmits<{ (e: 'prev'): void; (e: 'next'): void }>()

const { t } = useI18n()

/**
 * Below 768px the listing becomes a card per row. The breakpoint is read in JavaScript, not in a
 * `md:` class, on purpose: rendering both layouts at once would put a `display:none` twin of every
 * action in the DOM. A hidden twin still carries the row's `data-testid`, so a reachability probe
 * would measure a target that cannot be hit and the layout would be "fixed" only on screen.
 */
const isCompact = useDataTableCompact()
const isWide = computed(() => !isCompact.value)

const showEmpty = computed(() => props.rows.length === 0 && !props.emptySuppressed)
</script>

<template>
  <div class="rounded-2xl border border-zinc-200 dark:border-zinc-800">
    <div
      v-if="loading"
      role="progressbar"
      :aria-label="t('common.table.loadingData')"
      class="h-0.5 w-full animate-pulse bg-pulse"
      aria-hidden="false"
    />
    <div v-if="isWide" class="overflow-x-auto">
      <table class="w-full min-w-[720px] text-left md:min-w-0" :class="density === 'compact' ? 'text-[13px]' : 'text-sm'" :aria-busy="loading">
        <thead>
          <tr class="border-b border-zinc-200 bg-zinc-50 dark:border-zinc-800 dark:bg-zinc-900">
            <th
              v-for="column in columns"
              :key="column.key"
              scope="col"
              :class="density === 'compact' ? 'px-3 py-1.5' : 'px-4 py-2.5'"
              class="font-semibold text-zinc-600 dark:text-zinc-300"
            >
              {{ column.label }}
            </th>
          </tr>
        </thead>
        <tbody>
          <template v-if="loading">
            <tr v-for="n in skeletonRows" :key="`skeleton-${n}`" data-testid="skeleton-row" aria-hidden="true">
              <td v-for="column in columns" :key="column.key" class="px-4 py-2.5">
                <span class="block h-4 w-3/4 animate-pulse rounded-md bg-zinc-200 dark:bg-zinc-800" />
              </td>
            </tr>
          </template>
          <tr v-else-if="showEmpty" data-testid="data-row-empty">
            <td :colspan="columns.length" class="px-4 py-8 text-center">
              <div class="mx-auto flex max-w-sm flex-col items-center gap-2">
                <Inbox data-testid="table-empty-icon" class="h-8 w-8 text-zinc-300 dark:text-zinc-700" aria-hidden="true" />
                <p class="font-medium text-zinc-700 dark:text-zinc-200">{{ emptyTitle || emptyMessage }}</p>
                <p v-if="emptyHint" class="text-sm text-zinc-500">{{ emptyHint }}</p>
                <div v-if="$slots['empty-actions']" class="mt-1">
                  <slot name="empty-actions" />
                </div>
              </div>
            </td>
          </tr>
          <template v-else>
            <tr
              v-for="(row, index) in rows"
              :key="String(row.id ?? index)"
              class="group border-b border-zinc-100 last:border-0 hover:bg-zinc-50 dark:border-zinc-800 dark:hover:bg-zinc-900"
              :class="density === 'compact' ? 'min-h-[40px]' : ''"
              data-testid="data-row"
            >
              <td v-for="column in columns" :key="column.key" :class="density === 'compact' ? 'px-3 py-2' : 'px-4 py-2.5'">
                <slot :name="`cell:${column.key}`" :row="row" :value="row[column.key]">
                  {{ row[column.key] ?? '—' }}
                </slot>
              </td>
            </tr>
          </template>
        </tbody>
      </table>
    </div>
    <!-- Narrow layout: one card per row. Every cell is labelled, values wrap, and the action cell is
         the last thing in the card so it stays on screen without horizontal scrolling (UX-R08). -->
    <ul v-else data-testid="row-card-list" class="flex flex-col gap-2 p-2" :aria-busy="loading">
      <template v-if="loading">
        <li
          v-for="n in skeletonRows"
          :key="`skeleton-${n}`"
          data-testid="skeleton-row"
          aria-hidden="true"
          class="flex flex-col gap-2 rounded-xl border border-zinc-200 p-3 dark:border-zinc-800"
        >
          <span v-for="column in columns" :key="column.key" class="block h-4 w-3/4 animate-pulse rounded-md bg-zinc-200 dark:bg-zinc-800" />
        </li>
      </template>
      <li
        v-else-if="showEmpty"
        data-testid="row-card-empty"
        class="flex flex-col items-center gap-2 rounded-xl px-4 py-8 text-center"
      >
        <Inbox data-testid="table-empty-icon" class="h-8 w-8 text-zinc-300 dark:text-zinc-700" aria-hidden="true" />
        <p class="font-medium text-zinc-700 dark:text-zinc-200">{{ emptyTitle || emptyMessage }}</p>
        <p v-if="emptyHint" class="text-sm text-zinc-500">{{ emptyHint }}</p>
        <div v-if="$slots['empty-actions']" class="mt-1">
          <slot name="empty-actions" />
        </div>
      </li>
      <template v-else>
        <li
          v-for="(row, index) in rows"
          :key="String(row.id ?? index)"
          data-testid="row-card"
          class="flex flex-col gap-2 rounded-xl border border-zinc-200 p-3 dark:border-zinc-800"
        >
          <div
            v-for="column in columns"
            :key="column.key"
            :data-testid="`card-cell-${column.key}`"
            class="flex flex-wrap items-baseline gap-x-2 gap-y-1"
          >
            <span class="w-28 shrink-0 text-xs font-medium uppercase tracking-wide text-zinc-500 dark:text-zinc-400">
              {{ column.label }}
            </span>
            <!-- `[&>*]:flex-wrap` is not decoration: a host renders its actions as one unsplittable
                 `inline-flex` child (three buttons + gaps), and without this the cell runs past the
                 card edge — measured at `right=402` in a 375 viewport on /usuarios and /grupos.
                 The action would exist, be hit-testable, and be off-screen: P1-01 one level down. -->
            <div class="min-w-0 flex-1 text-sm [&>*]:flex-wrap">
              <slot :name="`cell:${column.key}`" :row="row" :value="row[column.key]">
                {{ row[column.key] ?? '—' }}
              </slot>
            </div>
          </div>
        </li>
      </template>
    </ul>
    <div
      v-if="pagination"
      data-testid="table-pagination"
      class="flex flex-wrap items-center justify-between gap-3 border-t border-zinc-200 px-4 py-2.5 dark:border-zinc-800"
    >
      <p class="text-sm text-zinc-500" aria-live="polite">{{ pageInfo }}</p>
      <div class="flex items-center gap-2">
        <button
          type="button"
          data-testid="table-prev"
          :disabled="pagination.current <= 1"
          :aria-label="t('common.actions.previous')"
          class="inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-lg border border-zinc-300 px-2 py-1 focus-visible:outline-pulse disabled:cursor-not-allowed disabled:opacity-50 dark:border-zinc-700"
          @click="$emit('prev')"
        >
          <ChevronLeft class="h-4 w-4" aria-hidden="true" />
        </button>
        <button
          type="button"
          data-testid="table-next"
          :disabled="pagination.current >= pagination.total"
          :aria-label="t('common.actions.next')"
          class="inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-lg border border-zinc-300 px-2 py-1 focus-visible:outline-pulse disabled:cursor-not-allowed disabled:opacity-50 dark:border-zinc-700"
          @click="$emit('next')"
        >
          <ChevronRight class="h-4 w-4" aria-hidden="true" />
        </button>
      </div>
    </div>
  </div>
</template>
