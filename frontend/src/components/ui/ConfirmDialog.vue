<script setup lang="ts">
import { ref, toRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Button from '@/components/ui/Button.vue'
import { useFocusTrap } from '@/composables/useFocusTrap'

const props = withDefaults(
  defineProps<{
    open: boolean
    title: string
    message: string
    confirmLabel?: string
    checkboxLabel?: string
    danger?: boolean
    loading?: boolean
    /**
     * The overlay's stacking layer. `z-50` is the default and matches `Modal.vue`, so the dialogs
     * that are never stacked over the grant form keep behaving exactly as before.
     *
     * <p>The one that IS stacked over it — the FE-02 sole-EVERYONE gate, which opens while the grant
     * form stays open — has to be given a higher layer. `GrantFormModal`'s `Modal` teleports to
     * `body` and this dialog renders inline inside the panel, so at equal `z-index` the teleported
     * form paints <em>over</em> the gate: the a11y tree announces the gate, the checkbox toggles, and
     * the confirm button sits underneath the form's own "Salvar". A gate nobody can confirm is
     * decoration, and it fails silently. Found in H3 at 375x800; the fix is a layer, not a
     * reorder.</p>
     */
    layerClass?: string
  }>(),
  { confirmLabel: '', checkboxLabel: '', danger: false, loading: false, layerClass: 'z-50' },
)

const emit = defineEmits<{ (e: 'close'): void; (e: 'confirm', acknowledged: boolean): void }>()

const { t } = useI18n()
const acknowledged = ref(false)

const { onKeydown } = useFocusTrap(
  () => document.querySelector<HTMLElement>('[data-testid="confirm-dialog-panel"]'),
  toRef(props, 'open'),
  { initialSelector: '[data-testid="confirm-dialog-button"]', onEscape: () => emit('close') },
)

watch(
  () => props.open,
  (open) => {
    if (open) {
      acknowledged.value = false
    }
  },
  { immediate: true },
)

function confirm(): void {
  emit('confirm', acknowledged.value)
}
</script>

<template>
  <div v-if="open" :class="['fixed inset-0 flex items-end justify-center bg-black/40 p-4 sm:items-center', layerClass]" @click.self="emit('close')" @keydown="onKeydown">
    <div
      role="dialog"
      aria-modal="true"
      data-testid="confirm-dialog-panel"
      aria-labelledby="confirm-dialog-title"
      aria-describedby="confirm-dialog-message"
      class="w-full max-w-md rounded-2xl border border-zinc-200 bg-white p-5 shadow-xl dark:border-zinc-800 dark:bg-zinc-900"
    >
      <h2 id="confirm-dialog-title" class="font-display text-lg font-bold">{{ title }}</h2>
      <p id="confirm-dialog-message" class="mt-1 text-sm text-zinc-500">{{ message }}</p>
      <label v-if="checkboxLabel" class="mt-3 inline-flex min-h-[44px] cursor-pointer items-center gap-2 text-sm">
        <input
          v-model="acknowledged"
          type="checkbox"
          name="acknowledge"
          :aria-label="checkboxLabel"
          class="h-5 w-5 accent-pulse"
        />
        <span>{{ checkboxLabel }}</span>
      </label>
      <div class="mt-4 flex flex-wrap justify-end gap-2">
        <Button variant="ghost" type="button" class="min-h-[44px]" :aria-label="t('common.actions.cancel')" :disabled="loading" @click="emit('close')">
          {{ t('common.actions.cancel') }}
        </Button>
        <Button
          type="button"
          data-testid="confirm-dialog-button"
          class="min-h-[44px]"
          :variant="danger ? 'danger' : 'primary'"
          :disabled="loading || (checkboxLabel !== '' && !acknowledged)"
          :aria-busy="loading"
          :aria-label="confirmLabel || t('common.actions.save')"
          @click="confirm"
        >
          {{ confirmLabel || t('common.actions.save') }}
        </Button>
      </div>
    </div>
  </div>
</template>
