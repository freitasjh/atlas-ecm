<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { SlidersHorizontal } from 'lucide-vue-next'

const props = withDefaults(
  defineProps<{ loading?: boolean; collapsible?: boolean; defaultOpen?: boolean }>(),
  { loading: false, collapsible: false, defaultOpen: false },
)
defineEmits<{ (e: 'submit'): void; (e: 'reset'): void }>()

const { t } = useI18n()
const open = ref(props.defaultOpen)

function toggle(): void {
  open.value = !open.value
}
</script>

<template>
  <form role="search" class="flex flex-col gap-3" @submit.prevent="$emit('submit')" @reset.prevent="$emit('reset')">
    <button
      v-if="collapsible"
      type="button"
      :aria-expanded="open"
      :aria-label="open ? t('common.actions.hideFilters') : t('common.actions.showFilters')"
      class="inline-flex min-h-[44px] items-center gap-2 self-start rounded-xl px-3 py-2 text-sm font-medium focus-visible:outline-pulse md:hidden"
      @click="toggle"
    >
      <SlidersHorizontal class="h-4 w-4" aria-hidden="true" />
      {{ open ? t('common.actions.hideFilters') : t('common.actions.showFilters') }}
    </button>
    <div :class="collapsible && !open ? 'hidden md:grid' : 'grid'" class="gap-3 sm:grid-cols-2 lg:grid-cols-4">
      <slot />
    </div>
    <div class="flex flex-wrap gap-2">
      <slot name="actions" />
    </div>
  </form>
</template>
