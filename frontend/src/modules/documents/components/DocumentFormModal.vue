<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { z } from 'zod'
import Button from '@/components/ui/Button.vue'
import Modal from '@/components/ui/Modal.vue'
import UploadZone from '@/modules/documents/components/UploadZone.vue'
import FolderTreeSelect from '@/modules/folders/components/FolderTreeSelect.vue'
import { useDocumentStore } from '@/modules/documents/store/useDocumentStore'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import { useTypeStore } from '@/modules/types/store/useDocumentTypeStore'
import type { Document, DocumentMetadata } from '@/modules/documents/model/document'
import type { DocumentType } from '@/modules/types/model/documentType'
import { DocumentApiError } from '@/modules/documents/service/documentService'

const props = withDefaults(
  defineProps<{ open: boolean; editing: Document | null; presetTypes?: DocumentType[]; initialFile?: File | null }>(),
  { presetTypes: undefined, initialFile: null },
)
const emit = defineEmits<{ (e: 'close'): void; (e: 'saved', document: Document): void }>()

const { t } = useI18n()
const docStore = useDocumentStore()
const typeStore = useTypeStore()
const folderStore = useFolderStore()

const form = reactive({ title: '', description: '', documentTypeId: '', parentFolderId: null as string | null })
const metadata = ref<DocumentMetadata>({})
const selectedFile = ref<File | null>(null)
const uploadProgress = ref(0)
const uploadError = ref('')
const fieldErrors = reactive({ title: '', description: '', metadata: '', file: '', parentFolder: '' })
const submitError = ref('')
const submitInfo = ref('')
const isSubmitting = ref(false)
const titleInput = ref<HTMLInputElement | null>(null)

const isEdit = computed(() => props.editing !== null)

const availableTypes = computed<DocumentType[]>(() => {
  if (props.presetTypes) return props.presetTypes
  return typeStore.page.content
})

const selectedType = computed<DocumentType | null>(() => {
  if (!form.documentTypeId) return null
  return availableTypes.value.find((type) => type.id === form.documentTypeId) ?? null
})

const schemaFields = computed(() => {
  const fields = selectedType.value?.schema?.fields
  return Array.isArray(fields) ? fields : []
})

const titleSchema = z.object({
  title: z.string().min(2, 'validation.min').max(200, 'validation.max'),
  description: z.string().max(1000, 'validation.max').optional(),
})

function resetForm(): void {
  form.title = props.editing?.title ?? ''
  form.description = props.editing?.description ?? ''
  form.documentTypeId = props.editing?.documentTypeId ?? ''
  form.parentFolderId = props.editing?.parentFolderId ?? folderStore.lastVisitedId
  metadata.value = props.editing?.metadata ? { ...props.editing.metadata } : {}
  selectedFile.value = props.initialFile ?? null
  uploadProgress.value = 0
  uploadError.value = ''
  fieldErrors.title = ''
  fieldErrors.description = ''
  fieldErrors.metadata = ''
  fieldErrors.file = ''
  fieldErrors.parentFolder = ''
  submitError.value = ''
  submitInfo.value = ''
}

watch(
  () => props.initialFile,
  (file) => {
    if (props.open && file) {
      selectedFile.value = file
      uploadError.value = ''
      fieldErrors.file = ''
    }
  },
)

watch(
  () => props.open,
  (open) => {
    if (open) {
      resetForm()
      void nextTick(() => titleInput.value?.focus())
    }
  },
  { immediate: true },
)

watch(
  () => form.documentTypeId,
  () => {
    metadata.value = {}
    fieldErrors.metadata = ''
  },
)

function metadataValue(key: string): string {
  const value = metadata.value[key]
  return value === null || value === undefined ? '' : String(value)
}

function setMetadataValue(key: string, raw: string, kind: string): void {
  if (raw === '') {
    metadata.value = { ...metadata.value, [key]: null }
    return
  }
  if (kind === 'NUMBER') {
    const parsed = Number(raw)
    metadata.value = { ...metadata.value, [key]: Number.isFinite(parsed) ? parsed : raw }
    return
  }
  metadata.value = { ...metadata.value, [key]: raw }
}

function validateMetadata(): boolean {
  for (const field of schemaFields.value) {
    const value = metadata.value[field.key]
    const empty = value === null || value === undefined || value === ''
    if (field.required && empty) {
      fieldErrors.metadata = 'documents.errors.METADATA_INVALID'
      return false
    }
    if (!empty && field.type === 'ENUM' && field.options && !field.options.includes(String(value))) {
      fieldErrors.metadata = 'documents.errors.METADATA_INVALID'
      return false
    }
  }
  return true
}

function onValidationError(code: string): void {
  uploadError.value = code === 'FILE_TOO_LARGE' ? 'documents.errors.FILE_TOO_LARGE' : 'documents.errors.UNSUPPORTED_MEDIA'
}

async function onSubmit(): Promise<void> {
  fieldErrors.title = ''
  fieldErrors.description = ''
  fieldErrors.metadata = ''
  fieldErrors.file = ''
  fieldErrors.parentFolder = ''
  submitError.value = ''
  submitInfo.value = ''
  const parsed = titleSchema.safeParse({ title: form.title.trim(), description: form.description.trim() || undefined })
  if (!parsed.success) {
    for (const issue of parsed.error.issues) {
      const field = String(issue.path[0] ?? '')
      if (field === 'title' && !fieldErrors.title) fieldErrors.title = issue.message
      if (field === 'description' && !fieldErrors.description) fieldErrors.description = issue.message
    }
    return
  }
  if (!form.parentFolderId) {
    fieldErrors.parentFolder = 'folders.errors.PARENT_FOLDER_REQUIRED'
    return
  }
  if (!validateMetadata()) return
  if (!isEdit.value && !selectedFile.value) {
    fieldErrors.file = 'validation.required'
    return
  }
  isSubmitting.value = true
  try {
    const meta = form.documentTypeId ? { ...metadata.value } : undefined
    const saved = isEdit.value
      ? await docStore.updateDocument((props.editing as Document).id, {
          title: form.title.trim(),
          description: form.description.trim() || undefined,
          documentTypeId: form.documentTypeId || undefined,
          parentFolderId: form.parentFolderId,
          metadata: meta,
        })
      : await docStore.createDocument(
          {
            title: form.title.trim(),
            description: form.description.trim() || undefined,
            documentTypeId: form.documentTypeId || undefined,
            parentFolderId: form.parentFolderId,
            metadata: meta,
            file: selectedFile.value as File,
          },
          (percent) => {
            uploadProgress.value = percent
          },
        )
    if (saved) {
      if ((saved as Document).deduped) submitInfo.value = 'documents.form.deduped'
      emit('saved', saved)
    } else {
      const code = docStore.error ?? ''
      if (code === 'METADATA_INVALID') fieldErrors.metadata = 'documents.errors.METADATA_INVALID'
      else if (code === 'FILE_TOO_LARGE' || code === 'UNSUPPORTED_MEDIA') uploadError.value = `documents.errors.${code}`
      else if (code === 'PARENT_FOLDER_REQUIRED') fieldErrors.parentFolder = 'folders.errors.PARENT_FOLDER_REQUIRED'
      else if (code === 'ROOT_CANNOT_CONTAIN_DOCUMENTS') fieldErrors.parentFolder = 'folders.errors.ROOT_CANNOT_CONTAIN_DOCUMENTS'
      else submitError.value = code ? `documents.errors.${code}` : 'documents.form.saveError'
    }
  } catch (err: unknown) {
    submitError.value = err instanceof DocumentApiError && err.code ? `documents.errors.${err.code}` : 'documents.form.saveError'
  } finally {
    isSubmitting.value = false
  }
}

function close(): void {
  emit('close')
}

onMounted(() => {
  if (!props.presetTypes && typeStore.page.content.length === 0) void typeStore.fetchPage({ page: 0, size: 100 })
})
</script>

<template>
  <Modal :open="open" :title="isEdit ? t('documents.form.titleEdit') : t('documents.form.titleNew')" size="lg" @close="close">
      <p class="mt-1 text-sm text-zinc-500">{{ t('documents.form.subtitle') }}</p>

      <form class="mt-4 flex flex-col gap-3" novalidate @submit.prevent="onSubmit">
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('documents.fields.title') }} ({{ form.title.trim().length }}/200)</span>
          <input
            ref="titleInput"
            v-model="form.title"
            type="text"
            name="title"
            autocomplete="off"
            :aria-label="t('documents.fields.title')"
            :aria-invalid="fieldErrors.title !== ''"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span v-if="fieldErrors.title" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.title) }}</span>
        </label>

        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('documents.fields.description') }} ({{ form.description.trim().length }}/1000)</span>
          <textarea
            v-model="form.description"
            name="description"
            rows="3"
            :aria-label="t('documents.fields.description')"
            :aria-invalid="fieldErrors.description !== ''"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span v-if="fieldErrors.description" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.description) }}</span>
        </label>

        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('documents.fields.type') }}</span>
          <select
            v-model="form.documentTypeId"
            name="documentTypeId"
            :aria-label="t('documents.fields.type')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="">{{ t('documents.list.filters.all') }}</option>
            <option v-for="type in availableTypes" :key="type.id" :value="type.id">{{ type.name }} ({{ type.code }})</option>
          </select>
        </label>

        <div class="flex flex-col gap-1 text-sm">
          <label :for="`doc-parentFolder`">{{ t('folders.docForm.parentFolder') }} *</label>
          <FolderTreeSelect id="doc-parentFolder" v-model="form.parentFolderId" :error="fieldErrors.parentFolder" />
        </div>

        <fieldset v-if="schemaFields.length > 0" class="flex flex-col gap-2 rounded-xl border border-zinc-200 p-3 dark:border-zinc-800">
          <legend class="px-1 text-sm font-semibold">{{ t('documents.fields.metadata') }}</legend>
          <div v-for="field in schemaFields" :key="field.key" class="flex flex-col gap-1 text-sm">
            <label class="flex flex-col gap-1">
              <span>{{ field.label }}<span v-if="field.required" aria-hidden="true"> *</span></span>
              <select
                v-if="field.type === 'ENUM'"
                :value="metadataValue(field.key)"
                :name="`meta-${field.key}`"
                :aria-label="field.label"
                :required="field.required"
                class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
                @change="setMetadataValue(field.key, ($event.target as HTMLSelectElement).value, field.type)"
              >
                <option value="">{{ t('documents.list.filters.all') }}</option>
                <option v-for="option in field.options ?? []" :key="option" :value="option">{{ option }}</option>
              </select>
              <input
                v-else
                :value="metadataValue(field.key)"
                :type="field.type === 'NUMBER' ? 'number' : field.type === 'DATE' ? 'date' : 'text'"
                :name="`meta-${field.key}`"
                :aria-label="field.label"
                :required="field.required"
                class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
                @input="setMetadataValue(field.key, ($event.target as HTMLInputElement).value, field.type)"
              />
            </label>
          </div>
          <span v-if="fieldErrors.metadata" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.metadata) }}</span>
        </fieldset>

        <UploadZone v-if="!isEdit" v-model="selectedFile" :progress="uploadProgress" :error="uploadError || fieldErrors.file" @validation-error="onValidationError" />

        <p v-if="submitInfo" role="status" class="rounded-xl border border-cyan-300 bg-cyan-50 p-3 text-sm text-cyan-800 dark:border-cyan-800 dark:bg-cyan-950 dark:text-cyan-200">
          {{ t(submitInfo) }}
        </p>
        <p v-if="submitError" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ t(submitError) }}
        </p>

        <div class="mt-1 flex flex-wrap justify-end gap-2">
          <Button variant="ghost" type="button" class="min-h-[44px]" :aria-label="t('common.actions.cancel')" :disabled="isSubmitting" @click="close">
            {{ t('common.actions.cancel') }}
          </Button>
          <Button type="submit" class="min-h-[44px]" :disabled="isSubmitting" :aria-busy="isSubmitting">
            {{ isSubmitting ? t('documents.form.saving') : t('documents.form.save') }}
          </Button>
        </div>
      </form>
  </Modal>
</template>
