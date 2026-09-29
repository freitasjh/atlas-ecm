<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ChevronLeft, ChevronRight } from 'lucide-vue-next'

const props = withDefaults(
  defineProps<{
    current: number
    total: number
    disabled?: boolean
    showInfo?: boolean
  }>(),
  { disabled: false, showInfo: true },
)

const emit = defineEmits<{
  (e: 'prev'): void
  (e: 'next'): void
  (e: 'change', page: number): void
}>()

const { t } = useI18n()

const isFirst = computed(() => props.current <= 1)
const isLast = computed(() => props.current >= props.total)

function prev(): void {
  if (isFirst.value || props.disabled) return
  emit('prev')
  emit('change', props.current - 1)
}

function next(): void {
  if (isLast.value || props.disabled) return
  emit('next')
  emit('change', props.current + 1)
}
</script>

<template>
  <nav :aria-label="t('common.pagination.label')" class="flex flex-wrap items-center justify-between gap-3">
    <p v-if="showInfo" data-testid="pagination-info" class="text-sm text-zinc-500" aria-live="polite">
      {{ t('common.pagination.pageOf', { current, total }) }}
    </p>
    <div class="flex items-center gap-2">
      <button
        type="button"
        data-testid="pagination-prev"
        :disabled="isFirst || disabled"
        :aria-label="t('common.actions.previous')"
        class="inline-flex min-h-[44px] min-w-[44px] items-center justify-center gap-1 rounded-xl border border-zinc-300 px-3 py-2 text-sm font-medium focus-visible:outline-pulse disabled:cursor-not-allowed disabled:opacity-50 dark:border-zinc-700"
        @click="prev"
      >
        <ChevronLeft class="h-4 w-4" aria-hidden="true" />
        {{ t('common.actions.previous') }}
      </button>
      <button
        type="button"
        data-testid="pagination-next"
        :disabled="isLast || disabled"
        :aria-label="t('common.actions.next')"
        class="inline-flex min-h-[44px] min-w-[44px] items-center justify-center gap-1 rounded-xl border border-zinc-300 px-3 py-2 text-sm font-medium focus-visible:outline-pulse disabled:cursor-not-allowed disabled:opacity-50 dark:border-zinc-700"
        @click="next"
      >
        {{ t('common.actions.next') }}
        <ChevronRight class="h-4 w-4" aria-hidden="true" />
      </button>
    </div>
  </nav>
</template>
