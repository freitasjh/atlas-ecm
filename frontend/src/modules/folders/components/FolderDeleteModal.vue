<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { TriangleAlert } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import Modal from '@/components/ui/Modal.vue'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import { FolderApiError } from '@/modules/folders/service/folderService'

const props = withDefaults(
  defineProps<{ open: boolean; folderId: string; folderName: string; childCount?: number; documentCount?: number; serverConflict?: boolean }>(),
  { childCount: 0, documentCount: 0, serverConflict: false },
)
const emit = defineEmits<{ (e: 'close'): void; (e: 'deleted', id: string): void; (e: 'moveDocs', id: string): void }>()

const { t } = useI18n()
const store = useFolderStore()

const force = ref(false)
const confirmText = ref('')
const submitError = ref('')
const isSubmitting = ref(false)

const hasContent = computed(() => props.childCount > 0 || props.documentCount > 0 || props.serverConflict)
const confirmKeyword = computed(() => t('folders.delete.confirmTextKeyword'))
const confirmEnabled = computed(() => (!hasContent.value || !force.value ? true : confirmText.value.trim().toUpperCase() === confirmKeyword.value))

watch(
  () => props.open,
  (open) => {
    if (open) {
      force.value = false
      confirmText.value = ''
      submitError.value = ''
    }
  },
  { immediate: true },
)

async function onConfirm(): Promise<void> {
  submitError.value = ''
  isSubmitting.value = true
  try {
    const ok = await store.removeFolder(props.folderId, hasContent.value ? force.value : false)
    if (ok) {
      emit('deleted', props.folderId)
    } else {
      const code = store.error ?? ''
      if (code === 'FOLDER_NOT_EMPTY') submitError.value = 'folders.errors.notEmpty'
      else if (code === 'FOLDER_HAS_DOCUMENTS') submitError.value = 'folders.errors.hasDocuments'
      else if (code === 'ROOT_IMMUTABLE') submitError.value = 'folders.errors.rootImmutable'
      else submitError.value = code ? `folders.errors.${code}` : 'folders.delete.saveError'
    }
  } catch (err: unknown) {
    submitError.value = err instanceof FolderApiError && err.code ? `folders.errors.${err.code}` : 'folders.delete.saveError'
  } finally {
    isSubmitting.value = false
  }
}

function close(): void {
  emit('close')
}
</script>

<template>
  <Modal :open="open" :title="t('folders.delete.title')" @close="close">
      <div class="flex items-start gap-3">
        <TriangleAlert class="mt-0.5 h-5 w-5 shrink-0 text-amber-600 dark:text-amber-400" aria-hidden="true" />
        <div>
          <p class="mt-1 text-sm text-zinc-500">{{ t('folders.delete.confirm', { name: folderName }) }}</p>
        </div>
      </div>

      <div v-if="hasContent" role="alert" class="mt-3 rounded-xl border border-amber-300 bg-amber-50 p-3 text-sm text-amber-800 dark:border-amber-800 dark:bg-amber-950 dark:text-amber-200">
        <p class="font-semibold">{{ t('folders.delete.notEmptyTitle') }}</p>
        <p class="mt-1">{{ t('folders.delete.notEmptyBody', { children: childCount, documents: documentCount }) }}</p>
      </div>

      <label v-if="hasContent" class="mt-3 flex min-h-[44px] cursor-pointer items-center gap-2 text-sm">
        <input
          type="checkbox"
          data-testid="folder-delete-force-toggle"
          :checked="force"
          class="h-4 w-4"
          :aria-label="t('folders.delete.force')"
          @change="force = ($event.target as HTMLInputElement).checked"
        />
        <span>{{ t('folders.delete.force') }}</span>
      </label>

      <label v-if="hasContent && force" class="mt-2 flex flex-col gap-1 text-sm">
        <span>{{ t('folders.delete.confirmTextHint') }}</span>
        <input
          v-model="confirmText"
          type="text"
          data-testid="folder-delete-confirm-text"
          autocomplete="off"
          :aria-label="t('folders.delete.confirmTextHint')"
          :placeholder="t('folders.delete.confirmTextKeyword')"
          class="min-h-[44px] rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
      </label>

      <p v-if="submitError" role="alert" class="mt-3 rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
        {{ t(submitError) }}
      </p>

      <div class="mt-4 flex flex-wrap justify-end gap-2">
        <Button v-if="hasContent" variant="ghost" size="sm" type="button" data-testid="folder-delete-move-docs" :disabled="isSubmitting" @click="emit('moveDocs', folderId)">
          {{ t('folders.delete.moveDocs') }}
        </Button>
        <Button variant="ghost" size="sm" type="button" data-testid="folder-delete-cancel" :aria-label="t('common.actions.cancel')" :disabled="isSubmitting" @click="close">
          {{ t('common.actions.cancel') }}
        </Button>
        <Button type="button" data-testid="folder-delete-confirm" variant="danger" class="min-h-[44px]" :disabled="isSubmitting || !confirmEnabled" @click="onConfirm">
          {{ isSubmitting ? t('folders.delete.deleting') : t('folders.delete.confirmButton') }}
        </Button>
      </div>
  </Modal>
</template>
