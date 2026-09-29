<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { z } from 'zod'
import Button from '@/components/ui/Button.vue'
import Modal from '@/components/ui/Modal.vue'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import { FolderApiError } from '@/modules/folders/service/folderService'
import type { Folder } from '@/modules/folders/model/folder'

const props = withDefaults(defineProps<{ open: boolean; editing: Folder | null; parentId?: string | null }>(), { parentId: null })
const emit = defineEmits<{ (e: 'close'): void; (e: 'saved', folder: Folder): void }>()

const { t } = useI18n()
const store = useFolderStore()

const form = reactive({ name: '' })
const fieldError = ref('')
const submitError = ref('')
const isSubmitting = ref(false)
const nameInput = ref<HTMLInputElement | null>(null)

const isEdit = computed(() => props.editing !== null)

const nameSchema = z
  .string()
  .trim()
  .min(2, 'validation.min')
  .max(120, 'validation.max')
  .refine((value) => !value.includes('/'), 'folders.errors.noSlash')

function resetForm(): void {
  form.name = props.editing?.name ?? ''
  fieldError.value = ''
  submitError.value = ''
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      resetForm()
      void nextTick(() => nameInput.value?.focus())
    }
  },
  { immediate: true },
)

async function onSubmit(): Promise<void> {
  fieldError.value = ''
  submitError.value = ''
  const parsed = nameSchema.safeParse(form.name)
  if (!parsed.success) {
    fieldError.value = parsed.error.issues[0]?.message ?? 'validation.required'
    return
  }
  isSubmitting.value = true
  try {
    const saved = isEdit.value
      ? await store.renameFolder((props.editing as Folder).id, { name: parsed.data })
      : await store.createFolder({ name: parsed.data, parentId: props.parentId })
    if (saved) {
      emit('saved', saved)
    } else {
      const code = store.error ?? ''
      if (code === 'FOLDER_NAME_CONFLICT') fieldError.value = 'folders.errors.nameConflict'
      else submitError.value = code ? `folders.errors.${code}` : 'folders.form.saveError'
    }
  } catch (err: unknown) {
    submitError.value = err instanceof FolderApiError && err.code ? `folders.errors.${err.code}` : 'folders.form.saveError'
  } finally {
    isSubmitting.value = false
  }
}

function close(): void {
  emit('close')
}
</script>

<template>
  <Modal :open="open" :title="isEdit ? t('folders.form.titleEdit') : t('folders.form.titleNew')" @close="close">
      <p class="mt-1 text-sm text-zinc-500">{{ t('folders.form.subtitle') }}</p>

      <form class="mt-4 flex flex-col gap-3" novalidate @submit.prevent="onSubmit">
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('folders.form.name') }} ({{ form.name.trim().length }}/120)</span>
          <input
            ref="nameInput"
            v-model="form.name"
            type="text"
            name="name"
            autocomplete="off"
            maxlength="120"
            :aria-label="t('folders.form.name')"
            :aria-invalid="fieldError !== ''"
            class="min-h-[44px] rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span v-if="fieldError" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldError) }}</span>
        </label>

        <p v-if="submitError" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ t(submitError) }}
        </p>

        <div class="mt-1 flex flex-wrap justify-end gap-2">
          <Button variant="ghost" size="sm" type="button" data-testid="folder-form-cancel" :aria-label="t('common.actions.cancel')" :disabled="isSubmitting" @click="close">
            {{ t('common.actions.cancel') }}
          </Button>
          <Button type="submit" class="min-h-[44px]" :disabled="isSubmitting" :aria-busy="isSubmitting">
            {{ isSubmitting ? t('folders.form.saving') : t('folders.form.save') }}
          </Button>
        </div>
      </form>
  </Modal>
</template>
