<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { CloudUpload, FileText, X } from 'lucide-vue-next'
import { validateFile, type UploadValidationError } from '@/modules/documents/composables/useUploadValidation'

const props = withDefaults(
  defineProps<{ modelValue: File | null; progress?: number; error?: string; disabled?: boolean }>(),
  { progress: 0, error: '', disabled: false },
)
const emit = defineEmits<{ (e: 'update:modelValue', file: File | null): void; (e: 'validation-error', code: Exclude<UploadValidationError, null>): void }>()

const { t } = useI18n()
const inputRef = ref<HTMLInputElement | null>(null)
const isDragging = ref(false)
const localError = ref('')
const isChecking = ref(false)

const displayError = computed(() => props.error || localError.value)
const percent = computed(() => Math.min(Math.max(props.progress, 0), 100))

watch(
  () => props.modelValue,
  () => {
    localError.value = ''
  },
)

function openPicker(): void {
  if (props.disabled) return
  inputRef.value?.click()
}

async function accept(file: File | null): Promise<void> {
  if (!file || props.disabled) return
  localError.value = ''
  isChecking.value = true
  try {
    const invalid = await validateFile(file)
    if (invalid) {
      emit('validation-error', invalid)
      localError.value = invalid === 'FILE_TOO_LARGE' ? 'documents.errors.FILE_TOO_LARGE' : 'documents.errors.UNSUPPORTED_MEDIA'
      return
    }
    emit('update:modelValue', file)
  } finally {
    isChecking.value = false
  }
}

function onInput(event: Event): void {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0] ?? null
  void accept(file)
  input.value = ''
}

function onDrop(event: DragEvent): void {
  event.preventDefault()
  isDragging.value = false
  const file = event.dataTransfer?.files?.[0] ?? null
  void accept(file)
}

function remove(): void {
  emit('update:modelValue', null)
  localError.value = ''
}

function fileLabel(file: File): string {
  const kb = file.size / 1024
  const size = kb >= 1024 ? `${(kb / 1024).toFixed(1)} MB` : `${Math.max(kb, 0.1).toFixed(1)} KB`
  return `${file.name} · ${size}`
}
</script>

<template>
  <div class="flex flex-col gap-2">
    <span class="text-sm font-medium">{{ t('documents.upload.title') }}</span>
    <div
      role="button"
      tabindex="0"
      :aria-label="t('documents.upload.browse')"
      :aria-disabled="disabled"
      :class="[isDragging ? 'border-pulse bg-pulse/5' : 'border-zinc-300 dark:border-zinc-700', 'flex min-h-[120px] cursor-pointer flex-col items-center justify-center gap-2 rounded-2xl border-2 border-dashed bg-white p-4 text-center focus-visible:outline-pulse dark:bg-zinc-900']"
      @click="openPicker"
      @keydown.enter.prevent="openPicker"
      @keydown.space.prevent="openPicker"
      @dragover.prevent="isDragging = true"
      @dragleave.prevent="isDragging = false"
      @drop="onDrop"
    >
      <CloudUpload class="h-6 w-6 text-pulse" aria-hidden="true" />
      <p class="text-sm">{{ isDragging ? t('documents.upload.dropHere') : t('documents.upload.hint') }}</p>
      <p class="text-xs text-zinc-500">PDF · PNG · JPG · TXT · DOCX</p>
      <input ref="inputRef" type="file" class="sr-only" accept=".pdf,.png,.jpg,.jpeg,.txt,.docx" :disabled="disabled" :aria-label="t('documents.upload.browse')" @change="onInput" />
    </div>

    <div v-if="modelValue" class="flex items-center gap-2 rounded-xl border border-zinc-200 p-2 text-sm dark:border-zinc-800">
      <FileText class="h-4 w-4 shrink-0 text-pulse" aria-hidden="true" />
      <span class="min-w-0 flex-1 truncate">{{ fileLabel(modelValue) }}</span>
      <button
        type="button"
        data-testid="upload-remove"
        :aria-label="t('documents.upload.remove')"
        class="inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-lg text-red-600 focus-visible:outline-pulse dark:text-red-400"
        @click="remove"
      >
        <X class="h-4 w-4" aria-hidden="true" />
      </button>
    </div>

    <div v-if="percent > 0 && percent < 100" class="flex flex-col gap-1" role="progressbar" :aria-valuenow="percent" aria-valuemin="0" aria-valuemax="100" :aria-label="t('documents.upload.progress', { percent })">
      <div class="h-2 overflow-hidden rounded-full bg-zinc-200 dark:bg-zinc-800">
        <div class="h-full rounded-full bg-pulse transition-all" :style="{ width: `${percent}%` }" />
      </div>
      <span class="text-xs text-zinc-500">{{ t('documents.upload.progress', { percent }) }}</span>
    </div>

    <p v-if="isChecking" class="text-xs text-zinc-500" aria-live="polite">{{ t('common.actions.loading') }}</p>
    <p v-if="displayError" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(displayError) }}</p>
  </div>
</template>
