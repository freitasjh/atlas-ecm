<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { isI18nKey } from '@/modules/auth/model/i18nKey'
import { maskDocument, stripDigits } from '@/modules/auth/model/masks'

const { t } = useI18n()

interface IdentificationDraft {
  type: 'LEGAL_ENTITY' | 'INDIVIDUAL'
  document: string
  legalName: string
  tradeName: string
  slug: string
  slugEdited: boolean
}

const props = defineProps<{ draft: IdentificationDraft; errors: Record<string, string> }>()

function onTypeChange(type: 'LEGAL_ENTITY' | 'INDIVIDUAL'): void {
  props.draft.type = type
  props.draft.document = maskDocument(stripDigits(props.draft.document), type)
}

function onDocumentInput(event: Event): void {
  const target = event.target as HTMLInputElement
  target.value = maskDocument(target.value, props.draft.type)
  props.draft.document = target.value
}

function onSlugInput(event: Event): void {
  const target = event.target as HTMLInputElement
  props.draft.slug = target.value.toLowerCase()
  props.draft.slugEdited = true
}

function errorMessage(key: string): string {
  const raw = props.errors[key]
  if (!raw) return ''
  return isI18nKey(raw) ? t(raw) : raw
}
</script>

<template>
  <fieldset class="flex flex-col gap-4">
    <legend class="font-display text-lg font-semibold">{{ t('auth.register.steps.identification') }}</legend>
    <div class="flex gap-2" role="radiogroup" :aria-label="t('company.fields.type')">
      <button
        type="button"
        role="radio"
        :aria-checked="draft.type === 'LEGAL_ENTITY'"
        :aria-label="t('company.types.LEGAL_ENTITY')"
        :class="draft.type === 'LEGAL_ENTITY' ? 'bg-pulse text-pulse-foreground' : 'border border-zinc-300 dark:border-zinc-700'"
        class="rounded-xl px-4 py-2 text-sm font-medium focus-visible:outline-pulse"
        @click="onTypeChange('LEGAL_ENTITY')"
      >
        {{ t('company.types.LEGAL_ENTITY') }}
      </button>
      <button
        type="button"
        role="radio"
        :aria-checked="draft.type === 'INDIVIDUAL'"
        :aria-label="t('company.types.INDIVIDUAL')"
        :class="draft.type === 'INDIVIDUAL' ? 'bg-pulse text-pulse-foreground' : 'border border-zinc-300 dark:border-zinc-700'"
        class="rounded-xl px-4 py-2 text-sm font-medium focus-visible:outline-pulse"
        @click="onTypeChange('INDIVIDUAL')"
      >
        {{ t('company.types.INDIVIDUAL') }}
      </button>
    </div>
    <label class="flex flex-col gap-1 text-sm">
      <span>{{ t('company.fields.document') }}</span>
      <input
        :value="draft.document"
        type="text"
        name="document"
        inputmode="numeric"
        autocomplete="off"
        :aria-label="t('company.fields.document')"
        :aria-describedby="errors.document ? 'err-document' : undefined"
        :aria-invalid="Boolean(errors.document)"
        :placeholder="draft.type === 'LEGAL_ENTITY' ? '00.000.000/0000-00' : '000.000.000-00'"
        class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        @input="onDocumentInput"
      />
      <span v-if="errors.document" id="err-document" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('document') }}</span>
    </label>
    <label class="flex flex-col gap-1 text-sm">
      <span>{{ t('company.fields.legalName') }}</span>
      <input
        v-model="draft.legalName"
        type="text"
        name="legalName"
        autocomplete="organization"
        :aria-label="t('company.fields.legalName')"
        :aria-describedby="errors.legalName ? 'err-legalName' : undefined"
        :aria-invalid="Boolean(errors.legalName)"
        class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
      />
      <span v-if="errors.legalName" id="err-legalName" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('legalName') }}</span>
    </label>
    <label class="flex flex-col gap-1 text-sm">
      <span>{{ t('company.fields.tradeName') }}</span>
      <input
        v-model="draft.tradeName"
        type="text"
        name="tradeName"
        autocomplete="organization"
        :aria-label="t('company.fields.tradeName')"
        :aria-describedby="errors.tradeName ? 'err-tradeName' : undefined"
        :aria-invalid="Boolean(errors.tradeName)"
        class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
      />
      <span v-if="errors.tradeName" id="err-tradeName" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('tradeName') }}</span>
    </label>
    <label class="flex flex-col gap-1 text-sm">
      <span>{{ t('company.fields.slug') }}</span>
      <input
        :value="draft.slug"
        type="text"
        name="slug"
        autocapitalize="none"
        spellcheck="false"
        :aria-label="t('company.fields.slug')"
        :aria-describedby="errors.slug ? 'err-slug' : 'slug-hint'"
        :aria-invalid="Boolean(errors.slug)"
        placeholder="atlas-ltda"
        class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        @input="onSlugInput"
      />
      <span id="slug-hint" class="text-zinc-500">atlas.ecm/c/{{ draft.slug || '…' }} · {{ t('auth.register.slugHint') }}</span>
      <span v-if="errors.slug" id="err-slug" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('slug') }}</span>
    </label>
  </fieldset>
</template>
