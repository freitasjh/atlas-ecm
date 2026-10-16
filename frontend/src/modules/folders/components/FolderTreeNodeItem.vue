<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ChevronRight, Folder, FolderOpen } from 'lucide-vue-next'
import type { FolderTreeNode } from '@/modules/folders/model/folder'

const props = withDefaults(
  defineProps<{ node: FolderTreeNode; selectedId: string | null; level: number; expandedIds: string[]; loadingIds?: Set<string> }>(),
  { loadingIds: () => new Set<string>() },
)
const emit = defineEmits<{ (e: 'select', id: string): void; (e: 'toggle', id: string): void }>()

const { t } = useI18n()

const children = computed(() => props.node.children ?? [])
const hasChildren = computed(() => children.value.length > 0)
const isSelected = computed(() => props.selectedId === props.node.id)
const expanded = computed(() => props.expandedIds.includes(props.node.id))
const loading = computed(() => props.loadingIds?.has(props.node.id) ?? false)

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter' || event.key === ' ') {
    event.preventDefault()
    emit('select', props.node.id)
  } else if (event.key === 'ArrowRight') {
    event.preventDefault()
    if (!expanded.value) emit('toggle', props.node.id)
  } else if (event.key === 'ArrowLeft') {
    event.preventDefault()
    if (expanded.value) emit('toggle', props.node.id)
  }
}
</script>

<template>
  <div
    role="treeitem"
    :data-testid="`folder-node-${node.id}`"
    :aria-selected="isSelected"
    :aria-expanded="hasChildren ? expanded : undefined"
    :aria-level="level"
    tabindex="0"
    class="flex min-h-[44px] cursor-pointer items-center gap-1 rounded-xl px-2 py-2 text-sm focus-visible:outline-pulse"
    :class="isSelected ? 'bg-zinc-900 text-white dark:bg-white dark:text-zinc-900' : 'hover:bg-zinc-100 dark:hover:bg-zinc-800'"
    @click="emit('select', node.id)"
    @keydown="onKeydown($event)"
  >
    <button
      v-if="hasChildren"
      type="button"
      :aria-label="expanded ? t('folders.tree.collapse') : t('folders.tree.expand')"
      class="flex min-h-[44px] min-w-[44px] items-center justify-center rounded-lg"
      @click.stop="emit('toggle', node.id)"
    >
      <ChevronRight class="h-4 w-4 transition-transform" :class="expanded ? 'rotate-90' : ''" aria-hidden="true" />
    </button>
    <span v-else class="w-[44px]" aria-hidden="true" />
    <component :is="expanded || isSelected ? FolderOpen : Folder" class="h-4 w-4 shrink-0" aria-hidden="true" />
    <span class="truncate">{{ node.displayName ?? node.name }}</span>
    <span v-if="loading" role="status" class="ml-auto text-xs opacity-70">{{ t('common.actions.loading') }}</span>
  </div>
  <ul v-if="expanded && hasChildren" role="group" class="ml-6 flex flex-col gap-0.5 border-l border-zinc-200 pl-2 dark:border-zinc-800">
    <li v-for="child in children" :key="child.id">
      <FolderTreeNodeItem
        :node="child"
        :selected-id="selectedId"
        :level="level + 1"
        :expanded-ids="expandedIds"
        :loading-ids="loadingIds"
        @select="emit('select', $event)"
        @toggle="emit('toggle', $event)"
      />
    </li>
  </ul>
</template>
