<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Folder, Plus } from 'lucide-vue-next'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import { useFolderService } from '@/modules/folders/service/folderService'
import type { FolderTreeNode } from '@/modules/folders/model/folder'
import Button from '@/components/ui/Button.vue'
import FolderTreeNodeItem from '@/modules/folders/components/FolderTreeNodeItem.vue'

const props = withDefaults(defineProps<{ selectedId: string | null; autoLoad?: boolean }>(), { autoLoad: true })
const emit = defineEmits<{ (e: 'select', id: string): void; (e: 'create'): void }>()

const { t } = useI18n()
const store = useFolderStore()
const service = useFolderService()
const expandedIds = ref<string[]>([])
const loadingIds = reactive<Set<string>>(new Set())

const nodes = computed<FolderTreeNode[]>(() => store.tree)

onMounted(() => {
  if (props.autoLoad && store.tree.length === 0) void store.fetchTree()
})

watch(
  () => nodes.value,
  (list) => {
    if (expandedIds.value.length === 0) {
      for (const node of list) expandedIds.value.push(node.id)
    }
  },
  { immediate: true },
)
watch(
  () => props.selectedId,
  (id) => {
    if (id) {
      for (const ancestor of findAncestors(nodes.value, id)) {
        if (!expandedIds.value.includes(ancestor)) expandedIds.value.push(ancestor)
      }
    }
  },
  { immediate: true },
)

function findAncestors(list: FolderTreeNode[], target: string, trail: string[] = []): string[] {
  for (const node of list) {
    if (node.id === target) return trail
    const found = findAncestors(node.children ?? [], target, [...trail, node.id])
    if (found.length > 0) return found
  }
  return []
}

function findNode(list: FolderTreeNode[], target: string): FolderTreeNode | null {
  for (const node of list) {
    if (node.id === target) return node
    const found = findNode(node.children ?? [], target)
    if (found) return found
  }
  return null
}

async function toggle(id: string): Promise<void> {
  const index = expandedIds.value.indexOf(id)
  if (index >= 0) {
    expandedIds.value.splice(index, 1)
    return
  }
  expandedIds.value.push(id)
  const node = findNode(nodes.value, id)
  if (node && (node.children ?? []).length === 0 && !loadingIds.has(id)) {
    loadingIds.add(id)
    try {
      const page = await service.children(id, 0, 100)
      store.attachChildren(id, page.content)
    } finally {
      loadingIds.delete(id)
    }
  }
}
</script>

<template>
  <div class="flex flex-col gap-2">
    <div v-if="store.isLoading && nodes.length === 0" data-testid="folder-tree-loading" class="flex flex-col gap-2" role="status" :aria-label="t('common.actions.loading')">
      <div v-for="i in [1, 2, 3, 4]" :key="i" class="h-9 animate-pulse rounded-xl bg-zinc-200 dark:bg-zinc-800" />
    </div>

    <div v-else-if="store.error && nodes.length === 0" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950 dark:text-red-200">
      {{ t('folders.list.loadError') }}
    </div>

    <div v-else-if="nodes.length === 0" class="flex flex-col items-center gap-2 rounded-2xl border border-dashed border-zinc-300 p-6 text-center dark:border-zinc-700">
      <Folder class="h-8 w-8 text-zinc-400" aria-hidden="true" />
      <p class="text-sm font-semibold">{{ t('folders.empty.title') }}</p>
      <p class="text-xs text-zinc-500">{{ t('folders.empty.hint') }}</p>
      <Button data-testid="folder-tree-empty-cta" class="min-h-[44px]" @click="emit('create')">
        <Plus class="h-4 w-4" aria-hidden="true" />
        {{ t('folders.actions.create') }}
      </Button>
    </div>

    <ul v-else role="tree" :aria-label="t('folders.tree.label')" class="flex flex-col gap-0.5">
      <li v-for="node in nodes" :key="node.id">
        <FolderTreeNodeItem
          :node="node"
          :selected-id="selectedId"
          :level="node.depth + 1"
          :expanded-ids="expandedIds"
          :loading-ids="loadingIds"
          @select="emit('select', $event)"
          @toggle="toggle($event)"
        />
      </li>
    </ul>
  </div>
</template>
