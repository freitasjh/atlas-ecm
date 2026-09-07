<script setup lang="ts">
export interface DataTableColumn {
  key: string
  label: string
}

defineProps<{
  columns: DataTableColumn[]
  rows: Record<string, unknown>[]
  loading?: boolean
  emptyMessage: string
  globalFilterFields?: string[]
}>()
</script>

<template>
  <div class="overflow-x-auto rounded-2xl border border-zinc-200 dark:border-zinc-800">
    <table class="w-full min-w-[720px] text-left text-sm md:min-w-0">
      <thead>
        <tr class="border-b border-zinc-200 bg-zinc-50 dark:border-zinc-800 dark:bg-zinc-900">
          <th
            v-for="column in columns"
            :key="column.key"
            scope="col"
            class="px-4 py-2.5 font-semibold text-zinc-600 dark:text-zinc-300"
          >
            {{ column.label }}
          </th>
        </tr>
      </thead>
      <tbody>
        <tr v-if="loading">
          <td :colspan="columns.length" class="px-4 py-8 text-center text-zinc-500" aria-busy="true">
            <span class="inline-block h-5 w-5 animate-spin rounded-full border-2 border-zinc-300 border-t-pulse" aria-hidden="true" />
          </td>
        </tr>
        <tr v-else-if="rows.length === 0">
          <td :colspan="columns.length" class="px-4 py-8 text-center text-zinc-500">
            {{ emptyMessage }}
          </td>
        </tr>
        <template v-else>
          <tr
            v-for="(row, index) in rows"
            :key="String(row.id ?? index)"
            class="border-b border-zinc-100 last:border-0 hover:bg-zinc-50 dark:border-zinc-800 dark:hover:bg-zinc-900"
            data-testid="data-row"
          >
            <td v-for="column in columns" :key="column.key" class="px-4 py-2.5">
              <slot :name="`cell:${column.key}`" :row="row" :value="row[column.key]">
                {{ row[column.key] ?? '—' }}
              </slot>
            </td>
          </tr>
        </template>
      </tbody>
    </table>
  </div>
</template>
