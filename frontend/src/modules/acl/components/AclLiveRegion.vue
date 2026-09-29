<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'
import type { ToastKind } from '@/composables/useToast'

const props = defineProps<{
  announcement: { seq: number; message: string; kind: ToastKind } | null
}>()

/**
 * A live region only announces a *change* to its content after it is in the accessibility tree. A
 * region that is created already populated stays silent, so when this component is re-created (the
 * panel hands the region to the grant dialog and takes it back, so that no outcome is ever spoken
 * from behind the top layer's scrim) the message would be dropped on the floor. Filling on the tick
 * after mount turns that re-creation into a change, and the message survives the layer change.
 */
const shown = ref('')

function publish(): void {
  void nextTick(() => {
    shown.value = props.announcement?.message ?? ''
  })
}

onMounted(publish)
watch(() => props.announcement, publish)
</script>

<template>
  <!-- `aria-atomic="true"`: the region holds exactly ONE message, so "the whole region" and "that
       message" are the same thing, and atomic is what guarantees a reader gets the sentence whole
       rather than only the fragment that happened to change. It also makes the repeated-message
       case depend on the region contract instead of on the `:key` node swap below being noticed as
       an insertion — which is a browser behaviour, not a contract. -->
  <div data-testid="acl-toast-region" aria-live="polite" aria-atomic="true" class="sr-only">
    <span
      v-if="shown"
      :key="announcement?.seq"
      data-testid="acl-announcement"
      :data-kind="announcement?.kind"
      >{{ shown }}</span
    >
  </div>
</template>
