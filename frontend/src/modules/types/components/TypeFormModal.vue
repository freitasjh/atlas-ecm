<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { z } from 'zod'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import Modal from '@/components/ui/Modal.vue'
import { useTypeStore } from '@/modules/types/store/useDocumentTypeStore'
import { normalizeUpperSnake, type DocumentType, type TypeField, type TypeFieldKind } from '@/modules/types/model/documentType'

const props = defineProps<{ open: boolean; editing: DocumentType | null }>()
const emit = defineEmits<{ (e: 'close'): void; (e: 'saved', type: DocumentType): void }>()

const { t } = useI18n()
const store = useTypeStore()

const form = reactive({ code: '', name: '', description: '', status: 'ACTIVE' as 'ACTIVE' | 'BLOCKED' })
const fields = ref<TypeField[]>([])
const removedKeys = ref<string[]>([])
const fieldErrors = reactive({ code: '', name: '', description: '', schema: '' })
const submitError = ref('')
const isSubmitting = ref(false)
const codeInput = ref<HTMLInputElement | null>(null)
const newOption = ref('')

const isEdit = computed(() => props.editing !== null)

const fieldKinds: TypeFieldKind[] = ['TEXT', 'NUMBER', 'DATE', 'ENUM']

const schema = z.object({
  name: z.string().min(2, 'validation.min').max(120, 'validation.max'),
  description: z.string().max(1000, 'validation.max').optional(),
  code: z.string().min(2, 'validation.min').max(60, 'validation.max'),
})

function copyFields(source: TypeField[] | undefined): TypeField[] {
  return Array.isArray(source)
    ? source.map((field) => ({ ...field, options: field.options ? [...field.options] : undefined }))
    : []
}

function resetForm(): void {
  form.code = ''
  form.name = props.editing?.name ?? ''
  form.description = props.editing?.description ?? ''
  form.status = props.editing?.status ?? 'ACTIVE'
  fields.value = copyFields(props.editing?.schema?.fields)
  removedKeys.value = []
  fieldErrors.code = ''
  fieldErrors.name = ''
  fieldErrors.description = ''
  fieldErrors.schema = ''
  submitError.value = ''
  newOption.value = ''}

watch(
  () => props.open,
  (open) => {
    if (open) {
      resetForm()
      void nextTick(() => codeInput.value?.focus())
    }
  },
  { immediate: true },
)

function addField(): void {
  fields.value.push({ key: `campo_${fields.value.length + 1}`, label: '', type: 'TEXT', required: false })
}

function removeField(index: number): void {
  const field = fields.value[index]
  if (isEdit.value && field && !removedKeys.value.includes(field.key)) {
    removedKeys.value.push(field.key)
  }
  fields.value.splice(index, 1)
}

function addOption(index: number): void {
  const value = newOption.value.trim()
  if (!value) return
  const field = fields.value[index]
  field.options = [...(field.options ?? []), value]
  newOption.value = ''
}

function onCodeInput(): void {
  form.code = normalizeUpperSnake(form.code)
}

async function onSubmit(): Promise<void> {
  fieldErrors.code = ''
  fieldErrors.name = ''
  fieldErrors.description = ''
  fieldErrors.schema = ''
  submitError.value = ''
  const raw = isEdit.value
    ? { name: form.name.trim(), description: form.description.trim() || undefined, code: 'XX' }
    : { name: form.name.trim(), description: form.description.trim() || undefined, code: form.code.trim() }
  const parsed = schema.safeParse(raw)
  if (!parsed.success) {
    for (const issue of parsed.error.issues) {
      const field = String(issue.path[0] ?? '')
      if (field === 'name' && !fieldErrors.name) fieldErrors.name = issue.message
      if (field === 'description' && !fieldErrors.description) fieldErrors.description = issue.message
      if (field === 'code' && !fieldErrors.code) fieldErrors.code = issue.message
    }
    if (!isEdit.value && !fieldErrors.code && !raw.code) fieldErrors.code = 'validation.required'
    if (parsed.success === false && fieldErrors.name === '' && fieldErrors.code === '' && fieldErrors.description === '') fieldErrors.name = 'validation.required'
    return
  }
  if (!isEdit.value) {
    const seen = new Set<string>()
    for (const field of fields.value) {
      if (!field.key.trim() || !field.label.trim()) {
        fieldErrors.schema = 'types.errors.SCHEMA_INVALID'
        return
      }
      if (seen.has(field.key.trim())) {
        fieldErrors.schema = 'types.errors.SCHEMA_INVALID'
        return
      }
      seen.add(field.key.trim())
      if (field.type === 'ENUM' && (!field.options || field.options.length === 0)) {
        fieldErrors.schema = 'types.errors.SCHEMA_INVALID'
        return
      }
    }
  }
  isSubmitting.value = true
  try {
    const payload = {
      name: form.name.trim(),
      description: form.description.trim() || undefined,
      status: form.status,
    }
    const saved = isEdit.value
      ? await store.updateType((props.editing as DocumentType).id, payload)
      : await store.createType({
          ...payload,
          code: form.code.trim(),
          schema: { fields: fields.value.map((field) => ({ ...field, key: field.key.trim(), label: field.label.trim() })) },
        })
    if (!saved) {
      submitError.value = store.error ? `types.errors.${store.error}` : 'types.form.saveError'
      return
    }
    if (isEdit.value) {
      for (const key of removedKeys.value) {
        const removed = await store.removeFieldFromType(saved.id, key)
        if (!removed) {
          const failedCode = store.error
          const detail = await store.loadById(saved.id)
          if (detail) {
            fields.value = copyFields(detail.schema.fields)
            removedKeys.value = []
          }
          submitError.value = failedCode ? `types.errors.${failedCode}` : 'types.form.saveError'
          return
        }
      }
    }
    emit('saved', saved)
  } catch {
    submitError.value = 'types.form.saveError'
  } finally {
    isSubmitting.value = false
  }
}

function close(): void {
  emit('close')
}
</script>

<template>
  <Modal :open="open" :title="isEdit ? t('types.form.titleEdit') : t('types.form.titleNew')" size="lg" @close="close">
      <div v-if="isEdit && editing" class="flex flex-wrap items-center gap-2">
        <Badge :variant="editing.status === 'ACTIVE' ? 'active' : 'blocked'">
          {{ t(`types.badges.${editing.status}`) }}
        </Badge>
      </div>
      <p class="mt-1 text-sm text-zinc-500">{{ t('types.form.subtitle') }}</p>

      <form class="mt-4 flex flex-col gap-3" novalidate @submit.prevent="onSubmit">
        <label v-if="!isEdit" class="flex flex-col gap-1 text-sm">
          <span>{{ t('types.fields.code') }}</span>
          <input
            ref="codeInput"
            v-model="form.code"
            type="text"
            name="code"
            autocomplete="off"
            :aria-label="t('types.fields.code')"
            :aria-invalid="fieldErrors.code !== ''"
            aria-describedby="type-code-hint"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 font-mono uppercase focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
            @input="onCodeInput"
          />
          <span id="type-code-hint" class="text-xs text-zinc-500">{{ t('types.form.codeHint') }}</span>
          <span v-if="fieldErrors.code" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.code) }}</span>
        </label>
        <p v-else class="flex items-center gap-2 text-sm text-zinc-500" :title="t('types.form.codeImmutable')">
          <span class="font-mono">{{ editing?.code }}</span>
          <span class="text-xs">({{ t('types.form.codeImmutable') }})</span>
        </p>

        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('types.fields.name') }} ({{ form.name.trim().length }}/120)</span>
          <input
            v-model="form.name"
            type="text"
            name="name"
            autocomplete="off"
            :aria-label="t('types.fields.name')"
            :aria-invalid="fieldErrors.name !== ''"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span v-if="fieldErrors.name" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.name) }}</span>
        </label>

        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('types.fields.description') }}</span>
          <textarea
            v-model="form.description"
            name="description"
            rows="2"
            :aria-label="t('types.fields.description')"
            :aria-invalid="fieldErrors.description !== ''"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span v-if="fieldErrors.description" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.description) }}</span>
        </label>

        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('types.fields.status') }}</span>
          <select
            v-model="form.status"
            name="status"
            :aria-label="t('types.fields.status')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          >
            <option value="ACTIVE">{{ t('types.badges.ACTIVE') }}</option>
            <option value="BLOCKED">{{ t('types.badges.BLOCKED') }}</option>
          </select>
        </label>

        <fieldset class="flex flex-col gap-2 rounded-xl border border-zinc-200 p-3 dark:border-zinc-800">
          <legend class="px-1 text-sm font-semibold">{{ t('types.form.schemaTitle') }}</legend>
          <p v-if="isEdit" class="text-xs text-zinc-500">{{ t('types.form.fieldsReadOnlyHint') }}</p>
          <div v-for="(field, index) in fields" :key="`field-${index}`" :data-testid="`type-field-${index}`" class="flex flex-col gap-2 rounded-xl bg-zinc-50 p-3 dark:bg-zinc-800/50">
            <div class="grid grid-cols-1 gap-2 sm:grid-cols-2">
              <label class="flex flex-col gap-1 text-xs">
                <span>{{ t('types.form.fieldKey') }}</span>
                <input v-model="field.key" type="text" :name="`field-key-${index}`" :aria-label="t('types.form.fieldKey')" :disabled="isEdit" class="rounded-lg border border-zinc-300 bg-white px-2 py-1.5 font-mono disabled:opacity-70 dark:border-zinc-700 dark:bg-zinc-900" />
              </label>
              <label class="flex flex-col gap-1 text-xs">
                <span>{{ t('types.form.fieldLabel') }}</span>
                <input v-model="field.label" type="text" :name="`field-label-${index}`" :aria-label="t('types.form.fieldLabel')" :disabled="isEdit" class="rounded-lg border border-zinc-300 bg-white px-2 py-1.5 disabled:opacity-70 dark:border-zinc-700 dark:bg-zinc-900" />
              </label>
              <label class="flex flex-col gap-1 text-xs">
                <span>{{ t('types.form.fieldType') }}</span>
                <select v-model="field.type" :name="`field-type-${index}`" :aria-label="t('types.form.fieldType')" :disabled="isEdit" class="rounded-lg border border-zinc-300 bg-white px-2 py-1.5 disabled:opacity-70 dark:border-zinc-700 dark:bg-zinc-900">
                  <option v-for="kind in fieldKinds" :key="kind" :value="kind">{{ t(`types.fieldTypes.${kind}`) }}</option>
                </select>
              </label>
              <label class="inline-flex min-h-[44px] cursor-pointer items-center gap-2 text-xs">
                <input v-model="field.required" type="checkbox" :name="`field-required-${index}`" :aria-label="t('types.form.fieldRequired')" :disabled="isEdit" class="h-5 w-5 accent-pulse disabled:opacity-70" />
                <span>{{ t('types.form.fieldRequired') }}</span>
              </label>
            </div>
            <div v-if="field.type === 'ENUM'" class="flex flex-col gap-1 text-xs">
              <span>{{ t('types.form.fieldOptions') }}: {{ (field.options ?? []).join(', ') }}</span>
              <div v-if="!isEdit" class="flex gap-2">
                <input v-model="newOption" type="text" :aria-label="t('types.form.fieldOptions')" class="flex-1 rounded-lg border border-zinc-300 bg-white px-2 py-1.5 dark:border-zinc-700 dark:bg-zinc-900" @keydown.enter.prevent="addOption(index)" />
                <Button type="button" variant="ghost" class="min-h-[44px]" @click="addOption(index)">{{ t('types.form.addOption') }}</Button>
              </div>
            </div>
            <Button v-if="!isEdit || !field.inherited" type="button" variant="ghost" class="min-h-[44px] self-start" :data-testid="`type-remove-field-${index}`" :aria-label="`${t('types.form.removeField')}: ${field.key}`" @click="removeField(index)">
              {{ t('types.form.removeField') }}
            </Button>
          </div>
          <Button v-if="!isEdit" type="button" variant="ghost" data-testid="type-field-add" class="min-h-[44px] self-start" @click="addField">
            {{ t('types.form.addField') }}
          </Button>
          <span v-if="fieldErrors.schema" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.schema) }}</span>
        </fieldset>

        <p v-if="submitError" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ t(submitError) }}
        </p>

        <div class="mt-1 flex flex-wrap justify-end gap-2">
          <Button variant="ghost" type="button" class="min-h-[44px]" :aria-label="t('common.actions.cancel')" :disabled="isSubmitting" @click="close">
            {{ t('common.actions.cancel') }}
          </Button>
          <Button type="submit" class="min-h-[44px]" :disabled="isSubmitting" :aria-busy="isSubmitting">
            {{ isSubmitting ? t('types.form.saving') : t('types.form.save') }}
          </Button>
        </div>
      </form>
  </Modal>
</template>
