<script setup lang="ts">
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ChevronDown, Search, SlidersHorizontal, X } from 'lucide-vue-next'
import { useDebouncedSearch } from '@/composables/useDebouncedSearch'

export interface FilterTag {
  key: string
  label: string
  value?: string
}

const props = withDefaults(
  defineProps<{
    searchPlaceholder: string
    modelValue?: string
    tags?: FilterTag[]
    expandable?: boolean
    defaultOpen?: boolean
  }>(),
  { modelValue: '', tags: () => [], expandable: false, defaultOpen: false },
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'search', value: string): void
  (e: 'remove-tag', key: string): void
  (e: 'clear-all'): void
}>()

const { t } = useI18n()
const { raw, debounced } = useDebouncedSearch(300)
const open = ref(props.defaultOpen)

raw.value = props.modelValue

watch(
  () => props.modelValue,
  (value) => {
    if (value !== raw.value) raw.value = value
  },
)

watch(debounced, (value) => {
  emit('update:modelValue', value)
  emit('search', value)
})

function onInput(event: Event): void {
  raw.value = (event.target as HTMLInputElement).value
}

function toggle(): void {
  open.value = !open.value
}
</script>

<template>
  <div class="flex flex-col gap-3">
    <div class="flex flex-wrap items-center gap-2">
      <label class="relative min-w-0 flex-1 basis-64">
        <Search class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-zinc-400" aria-hidden="true" />
        <input
          type="search"
          :value="raw"
          :placeholder="searchPlaceholder"
          :aria-label="searchPlaceholder"
          class="min-h-[44px] w-full rounded-xl border border-zinc-300 bg-white py-2 pl-9 pr-3 text-body focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          @input="onInput"
        />
      </label>
      <button
        v-if="expandable"
        type="button"
        data-testid="filter-tags-toggle"
        :aria-expanded="open"
        :aria-label="open ? t('common.filterTags.collapse') : t('common.filterTags.expand')"
        class="inline-flex min-h-[44px] items-center gap-2 rounded-xl px-3 py-2 text-sm font-medium focus-visible:outline-pulse"
        @click="toggle"
      >
        <SlidersHorizontal class="h-4 w-4" aria-hidden="true" />
        <ChevronDown class="h-4 w-4 transition-transform" :class="open ? 'rotate-180' : ''" aria-hidden="true" />
      </button>
    </div>

    <div v-if="!expandable || open" :class="expandable ? '' : 'grid gap-3 sm:grid-cols-2 lg:grid-cols-4'">
      <slot />
    </div>

    <div v-if="tags.length > 0" class="flex flex-wrap items-center gap-2" aria-live="polite">
      <span class="text-caption text-zinc-500">{{ t('common.filterTags.activeFilters') }}</span>
      <span
        v-for="tag in tags"
        :key="tag.key"
        data-testid="filter-tag"
        class="inline-flex min-h-[32px] items-center gap-1.5 rounded-full bg-pulse/10 px-2.5 py-1 text-xs font-medium text-pulse dark:bg-pulse/20"
      >
        {{ tag.label }}
        <button
          type="button"
          data-testid="filter-tag-remove"
          :aria-label="t('common.filterTags.removeTag', { label: tag.label })"
          class="inline-flex h-5 w-5 items-center justify-center rounded-full hover:bg-pulse/20 focus-visible:outline-pulse"
          @click="emit('remove-tag', tag.key)"
        >
          <X class="h-3.5 w-3.5" aria-hidden="true" />
        </button>
      </span>
      <button
        type="button"
        data-testid="filter-tags-clear"
        class="inline-flex min-h-[32px] items-center rounded-full px-2.5 py-1 text-xs font-medium text-zinc-500 underline-offset-2 hover:underline focus-visible:outline-pulse"
        @click="emit('clear-all')"
      >
        {{ t('common.filterTags.clearAll') }}
      </button>
    </div>
  </div>
</template>
