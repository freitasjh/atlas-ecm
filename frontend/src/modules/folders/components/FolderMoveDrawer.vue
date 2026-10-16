<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Move } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import { collectDescendantIds, resolveTopLevelId, type FolderTreeNode } from '@/modules/folders/model/folder'
import { FolderApiError } from '@/modules/folders/service/folderService'

const props = withDefaults(
  defineProps<{ open: boolean; folderId: string; folderName: string; currentParentId: string | null; hasExplicitGrants?: boolean }>(),
  { hasExplicitGrants: false },
)
const emit = defineEmits<{ (e: 'close'): void; (e: 'moved', id: string): void; (e: 'noop'): void; (e: 'explicit-move', id: string): void }>()

const { t } = useI18n()
const store = useFolderStore()

const destinationId = ref<string | null>(null)
const submitError = ref('')
const isSubmitting = ref(false)

function flatten(list: FolderTreeNode[], out: Array<{ id: string; name: string; depth: number }> = []): Array<{ id: string; name: string; depth: number }> {
  for (const node of list) {
    // ADR-025 / G8: `displayName ?? name` — the personal folder never shows its physical suffix.
    out.push({ id: node.id, name: node.displayName ?? node.name, depth: node.depth })
    flatten(node.children ?? [], out)
  }
  return out
}

const flatNodes = computed(() => flatten(store.tree))

/**
 * L1 / RF-01 (review 🔴-01) - "top level" destination.
 *
 * The root is no longer a node of `tree`, but the backend still takes a real `destinationParentId`
 * and the top of the tree is a legal destination: it is the root row itself. So the drawer gets a
 * **synthetic first entry** whose value is the root id, derived from the tree
 * ({@link resolveTopLevelId}).
 *
 * It is a synthetic *destination*, not a synthetic *node*: it is not part of `flatNodes`, it is not
 * a tree row, and it carries no id that any listing can return. It is deliberately **not** labelled
 * with the root's name - the root has no user-facing name in this product - and it never becomes
 * the selected value unless the user picks it, so `noop` (destination === current parent) keeps
 * working for a folder that is already on the first level.
 */
const topLevelId = computed<string | null>(() => resolveTopLevelId(store.tree))

const excludedIds = computed<Set<string>>(() => {
  const excluded = new Set<string>([props.folderId])
  const node = findNode(store.tree, props.folderId)
  if (node) {
    for (const id of collectDescendantIds(node)) excluded.add(id)
  }
  return excluded
})

function findNode(list: FolderTreeNode[], target: string): FolderTreeNode | null {
  for (const node of list) {
    if (node.id === target) return node
    const found = findNode(node.children ?? [], target)
    if (found) return found
  }
  return null
}

function isDisabled(id: string): boolean {
  return excludedIds.value.has(id)
}

const showAclWarning = computed(
  () => destinationId.value !== null && destinationId.value !== props.currentParentId && props.hasExplicitGrants,
)

const confirmVariant = computed(() => (showAclWarning.value ? 'danger' : 'primary'))

onMounted(() => {
  if (store.tree.length === 0) void store.fetchTree()
})

watch(
  () => props.open,
  (open) => {
    if (open) {
      destinationId.value = null
      submitError.value = ''
    }
  },
  { immediate: true },
)

async function onConfirm(): Promise<void> {
  if (!destinationId.value) return
  if (destinationId.value === props.currentParentId) {
    emit('noop')
    return
  }
  submitError.value = ''
  isSubmitting.value = true
  try {
    const moved = await store.moveFolder(props.folderId, { destinationParentId: destinationId.value })
    if (moved) {
      if (props.hasExplicitGrants) emit('explicit-move', moved.id)
      emit('moved', moved.id)
    } else {
      const code = store.error ?? ''
      if (code === 'CYCLIC_MOVE') submitError.value = 'folders.errors.cyclic'
      else submitError.value = code ? `folders.errors.${code}` : 'folders.move.saveError'
    }
  } catch (err: unknown) {
    submitError.value = err instanceof FolderApiError && err.code ? `folders.errors.${err.code}` : 'folders.move.saveError'
  } finally {
    isSubmitting.value = false
  }
}

function close(): void {
  emit('close')
}
</script>

<template>
  <div v-if="open" class="fixed inset-0 z-50 flex justify-end bg-black/40" @click.self="close">
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="folder-move-title"
      class="flex h-full w-full max-w-md flex-col bg-white shadow-xl dark:bg-zinc-900"
    >
      <div class="border-b border-zinc-200 p-5 dark:border-zinc-800">
        <h2 id="folder-move-title" class="font-display text-lg font-bold">{{ t('folders.move.title') }}</h2>
        <p class="mt-1 text-sm text-zinc-500">{{ t('folders.move.subtitle', { name: folderName }) }}</p>
      </div>

      <div class="flex-1 overflow-y-auto p-5">
        <fieldset>
          <legend class="text-sm font-semibold">{{ t('folders.move.destination') }}</legend>
          <ul class="mt-2 flex flex-col gap-1" role="radiogroup" :aria-label="t('folders.move.destination')">
            <li v-if="topLevelId" data-testid="move-dest-top-level-item">
              <label
                class="flex min-h-[44px] cursor-pointer items-center gap-2 rounded-xl px-2 py-2 text-sm hover:bg-zinc-100 dark:hover:bg-zinc-800"
                style="padding-left: 8px"
              >
                <input
                  type="radio"
                  name="move-destination"
                  data-testid="move-dest-top-level"
                  :value="topLevelId"
                  :aria-label="t('folders.move.topLevel')"
                  :checked="destinationId === topLevelId"
                  class="h-4 w-4"
                  @change="destinationId = topLevelId"
                />
                <span class="font-medium">{{ t('folders.move.topLevel') }}</span>
              </label>
            </li>
            <li v-else data-testid="move-dest-top-level-unavailable" class="px-2 py-2 text-xs text-zinc-500">
              {{ t('folders.move.topLevelUnavailable') }}
            </li>
            <li v-for="node in flatNodes" :key="node.id">
              <label
                class="flex min-h-[44px] cursor-pointer items-center gap-2 rounded-xl px-2 py-2 text-sm"
                :class="isDisabled(node.id) ? 'opacity-40' : 'hover:bg-zinc-100 dark:hover:bg-zinc-800'"
                :style="{ paddingLeft: `${node.depth * 16 + 8}px` }"
              >
                <input
                  type="radio"
                  name="move-destination"
                  :data-testid="`move-dest-${node.id}`"
                  :value="node.id"
                  :disabled="isDisabled(node.id)"
                  :aria-label="node.name"
                  :aria-disabled="isDisabled(node.id)"
                  :title="isDisabled(node.id) ? t('folders.move.excludedHint') : undefined"
                  :checked="destinationId === node.id"
                  class="h-4 w-4"
                  @change="destinationId = node.id"
                />
                <span>{{ node.name }}</span>
              </label>
            </li>
          </ul>
        </fieldset>

        <div
          v-if="showAclWarning"
          data-testid="move-acl-warning"
          role="alert"
          aria-live="assertive"
          class="mt-3 rounded-xl border border-amber-300 bg-amber-50 p-3 dark:border-amber-800 dark:bg-amber-950"
        >
          <p class="text-sm font-semibold text-amber-800 dark:text-amber-200">{{ t('folders.move.aclWarningTitle') }}</p>
          <p class="mt-0.5 text-[13px] text-amber-700 dark:text-amber-300">{{ t('folders.move.aclWarning') }}</p>
        </div>

        <p v-if="submitError" role="alert" class="mt-3 rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ t(submitError) }}
        </p>
      </div>

      <div class="flex flex-wrap justify-end gap-2 border-t border-zinc-200 p-4 dark:border-zinc-800">
        <Button variant="ghost" size="sm" type="button" :aria-label="t('common.actions.cancel')" :disabled="isSubmitting" @click="close">
          {{ t('common.actions.cancel') }}
        </Button>
        <Button type="button" data-testid="move-confirm" :variant="confirmVariant" :disabled="isSubmitting || !destinationId" @click="onConfirm">
          <Move class="h-4 w-4" aria-hidden="true" />
          {{ isSubmitting ? t('folders.move.saving') : t('folders.move.confirm') }}
        </Button>
      </div>
    </div>
  </div>
</template>
