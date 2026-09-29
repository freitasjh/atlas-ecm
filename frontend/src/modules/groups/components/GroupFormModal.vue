<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { z } from 'zod'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import Modal from '@/components/ui/Modal.vue'
import { GroupService, GroupApiError } from '@/modules/groups/service/groupService'
import { isSystemGroup, type Group } from '@/modules/groups/model/group'

const props = defineProps<{ open: boolean; editing: Group | null }>()
const emit = defineEmits<{ (e: 'close'): void; (e: 'saved', group: Group): void }>()

const { t } = useI18n()
const service = new GroupService()

const form = reactive({ name: '', description: '', code: '' })
const fieldErrors = reactive({ name: '', description: '', code: '' })
const submitError = ref('')
const isSubmitting = ref(false)
const nameInput = ref<HTMLInputElement | null>(null)

const isEdit = computed(() => props.editing !== null)
const isSystem = computed(() => (props.editing ? isSystemGroup(props.editing) : false))

const schema = computed(() =>
  isEdit.value
    ? z.object({
        name: z.string().min(2, 'validation.min').max(120, 'validation.max'),
        description: z.string().max(500, 'validation.max').optional(),
      })
    : z.object({
        name: z.string().min(2, 'validation.min').max(120, 'validation.max'),
        description: z.string().max(500, 'validation.max').optional(),
        code: z.string().min(2, 'validation.min').max(60, 'validation.max'),
      }),
)

function resetForm(): void {
  form.name = props.editing?.name ?? ''
  form.description = props.editing?.description ?? ''
  form.code = ''
  fieldErrors.name = ''
  fieldErrors.description = ''
  fieldErrors.code = ''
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
  fieldErrors.name = ''
  fieldErrors.description = ''
  fieldErrors.code = ''
  submitError.value = ''
  if (isSystem.value) return
  const raw = isEdit.value
    ? { name: form.name.trim(), description: form.description.trim() || undefined }
    : { name: form.name.trim(), description: form.description.trim() || undefined, code: form.code.trim() }
  const parsed = schema.value.safeParse(raw)
  if (!parsed.success) {
    for (const issue of parsed.error.issues) {
      const field = String(issue.path[0] ?? '')
      if (field === 'name' && !fieldErrors.name) fieldErrors.name = issue.message
      if (field === 'description' && !fieldErrors.description) fieldErrors.description = issue.message
      if (field === 'code' && !fieldErrors.code) fieldErrors.code = issue.message
    }
    return
  }
  isSubmitting.value = true
  try {
    const saved = isEdit.value
      ? await service.update((props.editing as Group).id, {
          name: form.name.trim(),
          description: form.description.trim() || undefined,
        })
      : await service.create({
          name: form.name.trim(),
          description: form.description.trim() || undefined,
          code: form.code.trim(),
        })
    emit('saved', saved)
  } catch (err: unknown) {
    if (err instanceof GroupApiError && (err.status === 409 || err.code === 'GROUP_CODE_EXISTS')) {
      fieldErrors.code = 'groups.errors.GROUP_CODE_EXISTS'
    } else if (err instanceof GroupApiError && err.code === 'SYSTEM_IMMUTABLE') {
      submitError.value = 'groups.errors.SYSTEM_IMMUTABLE'
    } else {
      submitError.value = 'groups.form.saveError'
    }
  } finally {
    isSubmitting.value = false
  }
}

function close(): void {
  emit('close')
}
</script>

<template>
  <Modal :open="open" :title="isEdit ? t('groups.form.titleEdit') : t('groups.form.titleNew')" @close="close">
      <div v-if="isEdit && editing" class="flex flex-wrap items-center gap-2">
        <Badge :variant="editing.type === 'SYSTEM' ? 'system' : 'custom'">
          {{ t(`groups.badges.${editing.type}`) }}
        </Badge>
      </div>
      <p class="mt-1 text-sm text-zinc-500">{{ t('groups.form.subtitle') }}</p>
      <p v-if="isSystem" role="note" class="mt-3 rounded-xl border border-cyan-300 bg-cyan-50 p-3 text-sm text-cyan-800 dark:border-cyan-800 dark:bg-cyan-950 dark:text-cyan-200">
        {{ t('groups.form.systemLocked') }}
      </p>

      <form class="mt-4 flex flex-col gap-3" novalidate @submit.prevent="onSubmit">
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('groups.fields.name') }} ({{ form.name.trim().length }}/120)</span>
          <input
            ref="nameInput"
            v-model="form.name"
            type="text"
            name="name"
            autocomplete="off"
            :disabled="isSystem"
            :aria-label="t('groups.fields.name')"
            :aria-invalid="fieldErrors.name !== ''"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse disabled:opacity-50 dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span v-if="fieldErrors.name" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.name) }}</span>
        </label>

        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('groups.fields.description') }} ({{ form.description.trim().length }}/500)</span>
          <textarea
            v-model="form.description"
            name="description"
            rows="3"
            :disabled="isSystem"
            :aria-label="t('groups.fields.description')"
            :aria-invalid="fieldErrors.description !== ''"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse disabled:opacity-50 dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span v-if="fieldErrors.description" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.description) }}</span>
        </label>

        <label v-if="!isEdit" class="flex flex-col gap-1 text-sm">
          <span>{{ t('groups.fields.code') }}</span>
          <input
            v-model="form.code"
            type="text"
            name="code"
            autocomplete="off"
            :aria-label="t('groups.fields.code')"
            :aria-invalid="fieldErrors.code !== ''"
            :aria-describedby="'group-code-hint'"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 font-mono uppercase focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span id="group-code-hint" class="text-xs text-zinc-500">{{ t('groups.form.codeHint') }}</span>
          <span v-if="fieldErrors.code" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.code) }}</span>
        </label>
        <p v-else class="flex items-center gap-2 text-sm text-zinc-500" :title="t('groups.form.codeImmutable')">
          <span class="font-mono">{{ editing?.code }}</span>
          <span class="text-xs">({{ t('groups.form.codeImmutable') }})</span>
        </p>

        <p v-if="submitError" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ t(submitError) }}
        </p>

        <div class="mt-1 flex flex-wrap justify-end gap-2">
          <Button variant="ghost" type="button" class="min-h-[44px]" :aria-label="t('common.actions.cancel')" :disabled="isSubmitting" @click="close">
            {{ t('common.actions.cancel') }}
          </Button>
          <Button type="submit" class="min-h-[44px]" :disabled="isSubmitting || isSystem" :aria-busy="isSubmitting">
            {{ isSubmitting ? t('groups.form.saving') : t('groups.form.save') }}
          </Button>
        </div>
      </form>
  </Modal>
</template>
