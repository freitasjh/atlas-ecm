<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    variant?: 'primary' | 'secondary' | 'ghost' | 'danger'
    size?: 'xs' | 'sm' | 'md' | 'lg'
    type?: 'button' | 'submit' | 'reset'
    disabled?: boolean
    loading?: boolean
  }>(),
  { variant: 'primary', size: 'md', type: 'button', disabled: false, loading: false },
)

const variantClass = computed(() => {
  if (props.variant === 'danger') return 'bg-red-600 text-white hover:brightness-110 dark:bg-red-700'
  if (props.variant === 'secondary')
    return 'bg-zinc-100 text-zinc-800 hover:bg-zinc-200 dark:bg-zinc-800 dark:text-zinc-100 dark:hover:bg-zinc-700'
  if (props.variant === 'ghost') return 'bg-transparent text-current hover:bg-zinc-100 dark:hover:bg-zinc-800'
  return 'bg-pulse text-pulse-foreground hover:brightness-110'
})

const sizeClass = computed(() => {
  if (props.size === 'xs') return 'min-h-[28px] px-2.5 py-1 text-[13px] leading-5'
  if (props.size === 'sm') return 'min-h-[36px] px-3 py-1.5 text-sm'
  if (props.size === 'lg') return 'min-h-[52px] px-6 py-3 text-base'
  return 'min-h-[44px] px-4 py-2 text-sm'
})

const hitClass = computed(() => (props.size === 'xs' ? 'relative before:absolute before:-inset-2 before:content-[""]' : ''))
</script>

<template>
  <button
    :type="type"
    :disabled="disabled || loading"
    :aria-busy="loading"
    :aria-disabled="disabled || loading"
    :class="[variantClass, sizeClass, hitClass]"
    class="inline-flex items-center justify-center gap-2 rounded-xl font-medium focus-visible:outline-pulse disabled:cursor-not-allowed disabled:opacity-60"
  >
    <span
      v-if="loading"
      data-testid="button-spinner"
      class="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent"
      aria-hidden="true"
    />
    <slot />
  </button>
</template>
