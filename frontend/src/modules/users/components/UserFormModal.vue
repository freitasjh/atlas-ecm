<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { z } from 'zod'
import Button from '@/components/ui/Button.vue'
import Modal from '@/components/ui/Modal.vue'
import { UserService, UserApiError } from '@/modules/users/service/userService'
import { ASSIGNABLE_ROLES, type CompanyUser } from '@/modules/users/model/user'

const props = defineProps<{ open: boolean; editing: CompanyUser | null }>()
const emit = defineEmits<{ (e: 'close'): void; (e: 'saved', user: CompanyUser): void }>()

const { t } = useI18n()
const service = new UserService()

const form = reactive({ name: '', email: '', roleIds: [] as string[] })
const fieldErrors = reactive({ name: '', email: '', roleIds: '' })
const submitError = ref('')
const isSubmitting = ref(false)
const nameInput = ref<HTMLInputElement | null>(null)

const isEdit = computed(() => props.editing !== null)

const schema = computed(() =>
  isEdit.value
    ? z.object({
        name: z.string().min(2, 'validation.min').max(120, 'validation.max'),
        roleIds: z.array(z.string()).min(1, 'validation.required'),
      })
    : z.object({
        name: z.string().min(2, 'validation.min').max(120, 'validation.max'),
        email: z.string().min(1, 'validation.required').email('validation.email'),
        roleIds: z.array(z.string()).min(1, 'validation.required'),
      }),
)

function resetForm(): void {
  form.name = props.editing?.name ?? ''
  form.email = ''
  form.roleIds = []
  fieldErrors.name = ''
  fieldErrors.email = ''
  fieldErrors.roleIds = ''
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

function toggleRole(role: string, checked: boolean): void {
  form.roleIds = checked ? [...form.roleIds, role] : form.roleIds.filter((r) => r !== role)
}

async function onSubmit(): Promise<void> {
  fieldErrors.name = ''
  fieldErrors.email = ''
  fieldErrors.roleIds = ''
  submitError.value = ''
  const parsed = schema.value.safeParse(
    isEdit.value ? { name: form.name.trim(), roleIds: form.roleIds } : { name: form.name.trim(), email: form.email.trim(), roleIds: form.roleIds },
  )
  if (!parsed.success) {
    for (const issue of parsed.error.issues) {
      const field = String(issue.path[0] ?? '')
      if (field === 'name' && !fieldErrors.name) fieldErrors.name = issue.message
      if (field === 'email' && !fieldErrors.email) fieldErrors.email = issue.message
      if (field === 'roleIds' && !fieldErrors.roleIds) fieldErrors.roleIds = issue.message
    }
    return
  }
  isSubmitting.value = true
  try {
    const saved = isEdit.value
      ? await service.update((props.editing as CompanyUser).id, { name: form.name.trim(), roleIds: form.roleIds })
      : await service.create({ name: form.name.trim(), email: form.email.trim(), roleIds: form.roleIds })
    emit('saved', saved)
  } catch (err: unknown) {
    if (err instanceof UserApiError && err.status === 409) {
      fieldErrors.email = 'users.form.emailTaken'
    } else {
      submitError.value = 'users.form.saveError'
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
  <Modal :open="open" :title="isEdit ? t('users.form.titleEdit') : t('users.form.titleNew')" @close="close">
      <p class="mt-1 text-sm text-zinc-500">{{ t('users.form.subtitle') }}</p>

      <form class="mt-4 flex flex-col gap-3" novalidate @submit.prevent="onSubmit">
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('users.form.name') }}</span>
          <input
            ref="nameInput"
            v-model="form.name"
            type="text"
            name="name"
            autocomplete="off"
            :aria-label="t('users.form.name')"
            :aria-invalid="fieldErrors.name !== ''"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span v-if="fieldErrors.name" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.name) }}</span>
        </label>

        <label v-if="!isEdit" class="flex flex-col gap-1 text-sm">
          <span>{{ t('users.form.email') }}</span>
          <input
            v-model="form.email"
            type="email"
            name="email"
            autocomplete="off"
            :aria-label="t('users.form.email')"
            :aria-invalid="fieldErrors.email !== ''"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
          <span v-if="fieldErrors.email" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.email) }}</span>
        </label>

        <fieldset class="flex flex-col gap-2 text-sm">
          <legend>{{ t('users.form.roles') }}</legend>
          <label v-for="role in ASSIGNABLE_ROLES" :key="role" class="inline-flex min-h-[44px] cursor-pointer items-center gap-2">
            <input
              type="checkbox"
              :name="`role-${role}`"
              :value="role"
              :checked="form.roleIds.includes(role)"
              :aria-label="t(`users.roles.${role}`)"
              class="h-5 w-5 accent-pulse"
              @change="toggleRole(role, ($event.target as HTMLInputElement).checked)"
            />
            <span>{{ t(`users.roles.${role}`) }}</span>
          </label>
          <span v-if="fieldErrors.roleIds" role="alert" class="text-xs text-red-600 dark:text-red-400">{{ t(fieldErrors.roleIds) }}</span>
        </fieldset>

        <p v-if="submitError" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ t(submitError) }}
        </p>

        <div class="mt-1 flex flex-wrap justify-end gap-2">
          <Button variant="ghost" type="button" class="min-h-[44px]" :aria-label="t('common.actions.cancel')" :disabled="isSubmitting" @click="close">
            {{ t('common.actions.cancel') }}
          </Button>
          <Button type="submit" class="min-h-[44px]" :disabled="isSubmitting" :aria-busy="isSubmitting">
            {{ isSubmitting ? t('users.form.saving') : t('users.form.save') }}
          </Button>
        </div>
      </form>
  </Modal>
</template>
