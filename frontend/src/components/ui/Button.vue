<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(defineProps<{ variant?: 'primary' | 'ghost'; type?: 'button' | 'submit' | 'reset'; disabled?: boolean }>(), {
  variant: 'primary',
  type: 'button',
  disabled: false,
})

const classes = computed(() =>
  props.variant === 'primary'
    ? 'bg-pulse text-pulse-foreground hover:brightness-110'
    : 'bg-transparent text-current',
)
</script>

<template>
  <button
    :type="type"
    :disabled="disabled"
    :class="classes"
    class="rounded-xl px-4 py-2 font-medium focus-visible:outline-pulse"
  >
    <slot />
  </button>
</template>
