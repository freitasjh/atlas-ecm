<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { isI18nKey } from '@/modules/auth/model/i18nKey'
import { passwordScore } from '@/modules/auth/model/schemas'

const { t } = useI18n()

interface AdminDraft {
  name: string
  email: string
  password: string
  confirm: string
  terms: boolean
}

const props = defineProps<{ draft: AdminDraft; errors: Record<string, string> }>()

const score = computed(() => passwordScore(props.draft.password))
const strengthLabel = computed(() => t(`auth.password.strength.${score.value}`))
const barColor = computed(() => {
  if (score.value <= 1) return 'bg-red-500'
  if (score.value === 2) return 'bg-amber-500'
  if (score.value === 3) return 'bg-lime-500'
  return 'bg-emerald-500'
})

function errorMessage(key: string): string {
  const raw = props.errors[key]
  if (!raw) return ''
  return isI18nKey(raw) ? t(raw) : raw
}
</script>

<template>
  <fieldset class="flex flex-col gap-4">
    <legend class="font-display text-lg font-semibold">{{ t('auth.register.steps.access') }}</legend>
    <div class="grid gap-4 sm:grid-cols-2">
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.adminName') }}</span>
        <input
          v-model="draft.name"
          type="text"
          name="adminName"
          autocomplete="name"
          :aria-label="t('company.fields.adminName')"
          :aria-describedby="errors.name ? 'err-adminName' : undefined"
          :aria-invalid="Boolean(errors.name)"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
        <span v-if="errors.name" id="err-adminName" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('name') }}</span>
      </label>
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.adminEmail') }}</span>
        <input
          v-model="draft.email"
          type="email"
          name="adminEmail"
          autocomplete="email"
          :aria-label="t('company.fields.adminEmail')"
          :aria-describedby="errors.email ? 'err-adminEmail' : undefined"
          :aria-invalid="Boolean(errors.email)"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
        <span v-if="errors.email" id="err-adminEmail" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('email') }}</span>
      </label>
    </div>
    <div class="grid gap-4 sm:grid-cols-2">
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.password') }}</span>
        <input
          v-model="draft.password"
          type="password"
          name="password"
          autocomplete="new-password"
          :aria-label="t('company.fields.password')"
          :aria-describedby="errors.password ? 'err-password' : 'password-strength'"
          :aria-invalid="Boolean(errors.password)"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
        <span v-if="errors.password" id="err-password" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('password') }}</span>
      </label>
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.confirm') }}</span>
        <input
          v-model="draft.confirm"
          type="password"
          name="confirm"
          autocomplete="new-password"
          :aria-label="t('company.fields.confirm')"
          :aria-describedby="errors.confirm ? 'err-confirm' : undefined"
          :aria-invalid="Boolean(errors.confirm)"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
        <span v-if="errors.confirm" id="err-confirm" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('confirm') }}</span>
      </label>
    </div>
    <div id="password-strength" aria-live="polite" class="flex flex-col gap-1">
      <div class="flex h-2 gap-1" aria-hidden="true">
        <span v-for="index in 4" :key="index" :class="index <= score ? barColor : 'bg-zinc-200 dark:bg-zinc-700'" class="h-full flex-1 rounded-full" />
      </div>
      <span class="text-sm text-zinc-500">{{ strengthLabel }} · {{ t('auth.password.hint') }}</span>
    </div>
    <label class="flex items-start gap-2 text-sm">
      <input
        v-model="draft.terms"
        type="checkbox"
        name="terms"
        :aria-label="t('auth.register.terms')"
        :aria-describedby="errors.terms ? 'err-terms' : undefined"
        :aria-invalid="Boolean(errors.terms)"
        class="mt-1 h-4 w-4 accent-[#f97316]"
      />
      <span>{{ t('auth.register.terms') }}</span>
    </label>
    <span v-if="errors.terms" id="err-terms" role="alert" aria-live="assertive" class="text-sm text-red-600">{{ errorMessage('terms') }}</span>
  </fieldset>
</template>
