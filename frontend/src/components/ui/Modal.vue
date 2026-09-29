<script setup lang="ts">
import { computed, toRef, useId, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { X } from 'lucide-vue-next'
import { useFocusTrap } from '@/composables/useFocusTrap'

const props = withDefaults(
  defineProps<{
    open: boolean
    title: string
    size?: 'sm' | 'md' | 'lg'
    closeOnBackdrop?: boolean
  }>(),
  { size: 'md', closeOnBackdrop: true },
)

const emit = defineEmits<{ (e: 'close'): void }>()

const { t } = useI18n()
const titleId = useId()

const sizeClass = computed(() => {
  if (props.size === 'sm') return 'max-w-sm'
  if (props.size === 'lg') return 'max-w-3xl'
  return 'max-w-md'
})

const { onKeydown } = useFocusTrap(
  () => document.querySelector<HTMLElement>('[data-testid="modal-panel"]'),
  toRef(props, 'open'),
  { initialSelector: '[data-testid="modal-close"]', onEscape: () => emit('close') },
)

function lockScroll(locked: boolean): void {
  if (typeof document === 'undefined') return
  document.body.style.overflow = locked ? 'hidden' : ''
}

watch(
  () => props.open,
  (open) => lockScroll(open),
  { immediate: true },
)

function onBackdropClick(): void {
  if (props.closeOnBackdrop) emit('close')
}
</script>

<template>
  <Teleport to="body">
    <div v-if="open" data-testid="modal-backdrop" class="fixed inset-0 z-50 flex items-end justify-center bg-black/50 p-4 backdrop-blur-sm sm:items-center" @click.self="onBackdropClick">
      <Transition
        appear
        enter-active-class="transition duration-200 ease-out"
        enter-from-class="translate-y-4 opacity-0 sm:translate-y-0"
        enter-to-class="translate-y-0 opacity-100"
        leave-active-class="transition duration-150 ease-in"
        leave-from-class="translate-y-0 opacity-100"
        leave-to-class="translate-y-4 opacity-0"
      >
        <div
          v-if="open"
          data-testid="modal-panel"
          role="dialog"
          aria-modal="true"
          :aria-labelledby="titleId"
          :class="sizeClass"
          class="w-full rounded-xl border border-zinc-200 bg-white p-5 shadow-xl dark:border-zinc-800 dark:bg-zinc-900"
          @keydown="onKeydown"
        >
          <div class="flex items-start justify-between gap-3">
            <h2 :id="titleId" class="text-display-lg">{{ title }}</h2>
            <button
              type="button"
              data-testid="modal-close"
              :aria-label="t('common.modal.close')"
              class="inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-lg hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800"
              @click="emit('close')"
            >
              <X class="h-5 w-5" aria-hidden="true" />
            </button>
          </div>
          <div class="mt-3 text-body">
            <slot />
          </div>
          <div v-if="$slots.footer" class="mt-4 flex flex-wrap justify-end gap-2">
            <slot name="footer" />
          </div>
        </div>
      </Transition>
    </div>
  </Teleport>
</template>
