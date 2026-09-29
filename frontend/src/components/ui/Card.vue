<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(defineProps<{ variant?: 'default' | 'metric' | 'table'; hover?: boolean }>(), {
  variant: 'default',
  hover: false,
})

const classes = computed(() => {
  const base =
    'rounded-2xl border border-zinc-200 bg-white dark:border-zinc-800 dark:bg-zinc-900'
  const hover = props.hover ? 'transition-shadow hover:shadow-lg' : ''
  if (props.variant === 'metric') return `${base} p-5 shadow-md ${hover}`
  if (props.variant === 'table') return `${base} overflow-hidden shadow-sm ${hover}`
  return `${base} p-6 shadow-sm ${hover}`
})
</script>

<template>
  <div :class="classes">
    <slot />
  </div>
</template>
