<script setup lang="ts">
/**
 * Destination selector of a document.
 *
 * RF-01 (feature 022, lote L1): the physical root is not a node of `tree` any more, so this
 * component has no root branch to disable and no root sentence to print. It used to render the root
 * as a disabled option and to print the "a raiz e so navegacao" hint unconditionally - after L1 that
 * text described something that is not on the screen, which is a lie the user reads. The absence is
 * the affordance: every option here is a real, writable folder, and the backend refuses the root as
 * a document parent anyway (RootCannotContainDocuments).
 */
import { computed, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import type { FolderTreeNode } from '@/modules/folders/model/folder'

const props = withDefaults(
  defineProps<{ modelValue: string | null; error?: string; disabled?: boolean; id?: string }>(),
  { error: '', disabled: false, id: 'parentFolder' },
)
const emit = defineEmits<{ (e: 'update:modelValue', value: string | null): void }>()

const { t } = useI18n()
const store = useFolderStore()

function flatten(list: FolderTreeNode[], out: Array<{ id: string; name: string; depth: number }> = []): Array<{ id: string; name: string; depth: number }> {
  for (const node of list) {
    // ADR-025 / G8: `displayName ?? name` — the personal folder never shows its physical suffix.
    out.push({ id: node.id, name: node.displayName ?? node.name, depth: node.depth })
    flatten(node.children ?? [], out)
  }
  return out
}

const flatNodes = computed(() => flatten(store.tree))

const selected = computed<string>({
  get: () => props.modelValue ?? '',
  set: (value: string) => emit('update:modelValue', value === '' ? null : value),
})

onMounted(() => {
  if (store.tree.length === 0) void store.fetchTree()
})
</script>

<template>
  <div class="flex flex-col gap-1">
    <select
      :id="id"
      v-model="selected"
      :disabled="disabled"
      :aria-label="t('folders.docForm.parentFolder')"
      :aria-invalid="error !== ''"
      :aria-describedby="error ? `${id}-error` : undefined"
      class="min-h-[44px] rounded-xl border border-zinc-300 bg-white px-3 py-2 text-sm focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
    >
      <option value="">{{ t('folders.docForm.selectPlaceholder') }}</option>
      <option
        v-for="node in flatNodes"
        :key="node.id"
        :value="node.id"
        :data-testid="`treeselect-${node.id}`"
      >
        {{ `${'— '.repeat(node.depth)}${node.name}` }}
      </option>
    </select>
    <span v-if="error" :id="`${id}-error`" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(error) }}</span>
  </div>
</template>
