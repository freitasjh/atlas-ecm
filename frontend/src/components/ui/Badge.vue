<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{ variant?: 'system' | 'custom' | 'active' | 'blocked' | 'warning' | 'default'; dot?: boolean }>(),
  { variant: 'default', dot: false },
)

const classes = computed(() => {
  switch (props.variant) {
    case 'system':
      return 'bg-cyan-100 text-cyan-800 dark:bg-cyan-950 dark:text-cyan-300'
    case 'custom':
      return 'bg-zinc-100 text-zinc-700 dark:bg-zinc-800 dark:text-zinc-200'
    case 'active':
      return 'bg-green-100 text-green-800 dark:bg-green-950 dark:text-green-300'
    case 'blocked':
      return 'bg-red-100 text-red-800 dark:bg-red-950 dark:text-red-300'
    case 'warning':
      return 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
    default:
      return 'bg-zinc-100 text-zinc-700 dark:bg-zinc-800 dark:text-zinc-200'
  }
})
</script>

<template>
  <span class="inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-medium" :class="classes">
    <span v-if="dot" data-testid="badge-dot" class="h-1.5 w-1.5 rounded-full bg-current" aria-hidden="true" />
    <slot />
  </span>
</template>
