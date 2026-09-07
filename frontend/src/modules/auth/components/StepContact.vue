<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { isI18nKey } from '@/modules/auth/model/i18nKey'
import { maskPhone } from '@/modules/auth/model/masks'

const { t } = useI18n()

interface ContactDraft {
  mainEmail: string
  phone: string
  cellPhone: string
  website: string
}

defineProps<{ draft: ContactDraft; errors: Record<string, string> }>()

function maskPhoneInput(draft: ContactDraft, key: 'phone' | 'cellPhone', event: Event): void {
  const target = event.target as HTMLInputElement
  target.value = maskPhone(target.value)
  draft[key] = target.value
}

function errorMessage(errors: Record<string, string>, key: string): string {
  const raw = errors[key]
  if (!raw) return ''
  return isI18nKey(raw) ? t(raw) : raw
}
</script>

<template>
  <fieldset class="flex flex-col gap-4">
    <legend class="font-display text-lg font-semibold">{{ t('auth.register.steps.contact') }}</legend>
    <label class="flex flex-col gap-1 text-sm">
      <span>{{ t('company.fields.mainEmail') }}</span>
      <input
        v-model="draft.mainEmail"
        type="email"
        name="mainEmail"
        autocomplete="email"
        :aria-label="t('company.fields.mainEmail')"
        :aria-describedby="errors.mainEmail ? 'err-mainEmail' : undefined"
        :aria-invalid="Boolean(errors.mainEmail)"
        class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
      />
      <span v-if="errors.mainEmail" id="err-mainEmail" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage(errors, 'mainEmail') }}</span>
    </label>
    <div class="grid gap-4 sm:grid-cols-2">
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.phone') }}</span>
        <input
          :value="draft.phone"
          type="tel"
          name="phone"
          autocomplete="tel"
          :aria-label="t('company.fields.phone')"
          :aria-describedby="errors.phone ? 'err-phone' : undefined"
          :aria-invalid="Boolean(errors.phone)"
          placeholder="(11) 3333-3333"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          @input="maskPhoneInput(draft, 'phone', $event)"
        />
        <span v-if="errors.phone" id="err-phone" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage(errors, 'phone') }}</span>
      </label>
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.cellPhone') }}</span>
        <input
          :value="draft.cellPhone"
          type="tel"
          name="cellPhone"
          autocomplete="tel"
          :aria-label="t('company.fields.cellPhone')"
          :aria-describedby="errors.cellPhone ? 'err-cellPhone' : undefined"
          :aria-invalid="Boolean(errors.cellPhone)"
          placeholder="(11) 99999-9999"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          @input="maskPhoneInput(draft, 'cellPhone', $event)"
        />
        <span v-if="errors.cellPhone" id="err-cellPhone" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage(errors, 'cellPhone') }}</span>
      </label>
    </div>
    <label class="flex flex-col gap-1 text-sm">
      <span>{{ t('company.fields.website') }}</span>
      <input
        v-model="draft.website"
        type="url"
        name="website"
        inputmode="url"
        autocapitalize="none"
        spellcheck="false"
        :aria-label="t('company.fields.website')"
        :aria-describedby="errors.website ? 'err-website' : undefined"
        :aria-invalid="Boolean(errors.website)"
        placeholder="https://"
        class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
      />
      <span v-if="errors.website" id="err-website" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage(errors, 'website') }}</span>
    </label>
  </fieldset>
</template>
