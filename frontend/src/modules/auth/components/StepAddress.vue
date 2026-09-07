<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { isI18nKey } from '@/modules/auth/model/i18nKey'
import { maskCep, stripDigits } from '@/modules/auth/model/masks'
import { fetchAddressByCep } from '@/modules/auth/service/viaCepService'

const { t } = useI18n()

interface AddressDraft {
  zipCode: string
  street: string
  number: string
  complement: string
  neighborhood: string
  city: string
  state: string
  country: string
}

const props = defineProps<{ draft: AddressDraft; errors: Record<string, string> }>()

const viaCepFailed = ref(false)
const viaCepLoading = ref(false)
const filledByCep = ref(false)
let debounce: ReturnType<typeof setTimeout> | null = null
let requestId = 0

onUnmounted(() => {
  if (debounce) clearTimeout(debounce)
})

function onCepInput(event: Event): void {
  const target = event.target as HTMLInputElement
  target.value = maskCep(target.value)
  props.draft.zipCode = target.value
  viaCepFailed.value = false
  if (debounce) clearTimeout(debounce)
  if (stripDigits(target.value).length !== 8) return
  debounce = setTimeout(() => void lookupCep(stripDigits(target.value)), 500)
}

async function lookupCep(cep: string): Promise<void> {
  requestId += 1
  const current = requestId
  viaCepLoading.value = true
  const found = await fetchAddressByCep(cep)
  if (current !== requestId) return
  viaCepLoading.value = false
  if (!found) {
    viaCepFailed.value = true
    filledByCep.value = false
    return
  }
  viaCepFailed.value = false
  filledByCep.value = true
  if (found.street) props.draft.street = found.street
  if (found.neighborhood) props.draft.neighborhood = found.neighborhood
  if (found.city) props.draft.city = found.city
  if (found.state) props.draft.state = found.state
}

watch(
  () => [props.draft.street, props.draft.city, props.draft.state] as const,
  () => {
    if (filledByCep.value) filledByCep.value = false
  },
)

function errorMessage(key: string): string {
  const raw = props.errors[key]
  if (!raw) return ''
  return isI18nKey(raw) ? t(raw) : raw
}
</script>

<template>
  <fieldset class="flex flex-col gap-4">
    <legend class="font-display text-lg font-semibold">{{ t('auth.register.steps.address') }}</legend>
    <div class="grid gap-4 sm:grid-cols-2">
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.address.zipCode') }}</span>
        <input
          :value="draft.zipCode"
          type="text"
          name="zipCode"
          inputmode="numeric"
          autocomplete="postal-code"
          :aria-label="t('company.fields.address.zipCode')"
          :aria-describedby="errors.zipCode ? 'err-zipCode' : 'viacep-status'"
          :aria-invalid="Boolean(errors.zipCode)"
          placeholder="00000-000"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          @input="onCepInput"
        />
        <span id="viacep-status" class="text-zinc-500" aria-live="polite">
          <span v-if="viaCepLoading">{{ t('auth.register.searchingCep') }}</span>
          <span v-else-if="viaCepFailed" role="alert">{{ t('auth.register.viacepFailed') }}</span>
        </span>
        <span v-if="errors.zipCode" id="err-zipCode" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('zipCode') }}</span>
      </label>
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.address.country') }}</span>
        <input
          v-model="draft.country"
          type="text"
          name="country"
          autocomplete="country-name"
          :aria-label="t('company.fields.address.country')"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
      </label>
    </div>
    <div class="grid gap-4 sm:grid-cols-3">
      <label class="flex flex-col gap-1 text-sm sm:col-span-2">
        <span>{{ t('company.fields.address.street') }}</span>
        <input
          v-model="draft.street"
          type="text"
          name="street"
          autocomplete="street-address"
          :aria-label="t('company.fields.address.street')"
          :aria-describedby="errors.street ? 'err-street' : undefined"
          :aria-invalid="Boolean(errors.street)"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
        <span v-if="errors.street" id="err-street" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('street') }}</span>
      </label>
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.address.number') }}</span>
        <input
          v-model="draft.number"
          type="text"
          name="number"
          inputmode="text"
          autocomplete="off"
          :aria-label="t('company.fields.address.number')"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
      </label>
    </div>
    <div class="grid gap-4 sm:grid-cols-2">
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.address.complement') }}</span>
        <input
          v-model="draft.complement"
          type="text"
          name="complement"
          autocomplete="off"
          :aria-label="t('company.fields.address.complement')"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
      </label>
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.address.neighborhood') }}</span>
        <input
          v-model="draft.neighborhood"
          type="text"
          name="neighborhood"
          autocomplete="address-level2"
          :aria-label="t('company.fields.address.neighborhood')"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
      </label>
    </div>
    <div class="grid gap-4 sm:grid-cols-2">
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.address.city') }}</span>
        <input
          v-model="draft.city"
          type="text"
          name="city"
          autocomplete="address-level2"
          :aria-label="t('company.fields.address.city')"
          :aria-describedby="errors.city ? 'err-city' : undefined"
          :aria-invalid="Boolean(errors.city)"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
        <span v-if="errors.city" id="err-city" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('city') }}</span>
      </label>
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('company.fields.address.state') }}</span>
        <input
          v-model="draft.state"
          type="text"
          name="state"
          maxlength="2"
          autocapitalize="characters"
          autocomplete="address-level1"
          :aria-label="t('company.fields.address.state')"
          :aria-describedby="errors.state ? 'err-state' : undefined"
          :aria-invalid="Boolean(errors.state)"
          placeholder="SP"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 uppercase focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
        <span v-if="errors.state" id="err-state" role="alert" aria-live="assertive" class="text-red-600">{{ errorMessage('state') }}</span>
      </label>
    </div>
  </fieldset>
</template>
