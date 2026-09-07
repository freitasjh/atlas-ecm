<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Save } from 'lucide-vue-next'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import StepIdentification from '@/modules/auth/components/StepIdentification.vue'
import StepContact from '@/modules/auth/components/StepContact.vue'
import StepAddress from '@/modules/auth/components/StepAddress.vue'
import StepAdmin from '@/modules/auth/components/StepAdmin.vue'
import { useRegisterWizard } from '@/modules/auth/composables/useRegisterWizard'
import { stripDigits } from '@/modules/auth/model/masks'
import { isI18nKey } from '@/modules/auth/model/i18nKey'
import type { CompanySaveDTO } from '@/modules/auth/model/dtos'
import { CompanyService } from '@/modules/company/service/companyService'
import { useCompanyStore } from '@/modules/company/store/useCompanyStore'
import { useToast } from '@/composables/useToast'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const toast = useToast()
const wizard = useRegisterWizard()
const store = useCompanyStore()
const companyService = new CompanyService()

const isEdit = computed(() => route.name === 'company-edit')
const companyId = computed(() => (typeof route.params.id === 'string' ? route.params.id : ''))
const loading = ref(false)
const loadError = ref<string | null>(null)
const saving = ref(false)
const saveError = ref<string | null>(null)

const title = computed(() => (isEdit.value ? t('company.form.titleEdit') : t('company.form.titleNew')))

function fillFromCompany(): void {
  const company = store.current
  if (!company) return
  wizard.identification.type = company.type ?? 'LEGAL_ENTITY'
  wizard.identification.document = company.document ?? ''
  wizard.identification.legalName = company.legalName ?? ''
  wizard.identification.tradeName = company.tradeName ?? ''
  wizard.identification.slug = company.slug ?? ''
  wizard.identification.slugEdited = true
  wizard.contact.mainEmail = company.mainEmail ?? ''
  wizard.contact.phone = company.phone ?? ''
  wizard.contact.cellPhone = company.cellPhone ?? ''
  wizard.contact.website = company.website ?? ''
  const address = company.address ?? {}
  wizard.address.street = address.street ?? ''
  wizard.address.number = address.number ?? ''
  wizard.address.complement = address.complement ?? ''
  wizard.address.neighborhood = address.neighborhood ?? ''
  wizard.address.city = address.city ?? ''
  wizard.address.state = address.state ?? ''
  wizard.address.zipCode = address.zipCode ?? ''
  wizard.address.country = address.country ?? ''
}

onMounted(() => {
  if (!isEdit.value) return
  loading.value = true
  loadError.value = null
  void store.loadById(companyId.value).then(() => {
    loading.value = false
    if (store.current) fillFromCompany()
    else loadError.value = 'company.form.loadError'
  })
})

function buildCompanyPayload(): CompanySaveDTO {
  const payload: CompanySaveDTO = {
    legalName: wizard.identification.legalName.trim(),
    tradeName: wizard.identification.tradeName.trim(),
    document: stripDigits(wizard.identification.document),
    type: wizard.identification.type,
  }
  const slug = wizard.identification.slug.trim().toLowerCase()
  if (slug !== '') payload.slug = slug
  if (wizard.contact.mainEmail.trim() !== '') payload.mainEmail = wizard.contact.mainEmail.trim()
  if (stripDigits(wizard.contact.phone) !== '') payload.phone = wizard.contact.phone.trim()
  if (stripDigits(wizard.contact.cellPhone) !== '') payload.cellPhone = wizard.contact.cellPhone.trim()
  if (wizard.contact.website.trim() !== '') payload.website = wizard.contact.website.trim()
  const filled = [wizard.address.street, wizard.address.city, wizard.address.state, wizard.address.zipCode]
    .some((field) => field.trim() !== '')
  if (filled) {
    payload.address = {
      street: wizard.address.street.trim(),
      city: wizard.address.city.trim(),
      state: wizard.address.state.trim().toUpperCase(),
      zipCode: stripDigits(wizard.address.zipCode),
      ...(wizard.address.number.trim() !== '' ? { number: wizard.address.number.trim() } : {}),
      ...(wizard.address.complement.trim() !== '' ? { complement: wizard.address.complement.trim() } : {}),
      ...(wizard.address.neighborhood.trim() !== '' ? { neighborhood: wizard.address.neighborhood.trim() } : {}),
      ...(wizard.address.country.trim() !== '' ? { country: wizard.address.country.trim() } : {}),
    }
  }
  return payload
}

async function onCreate(): Promise<void> {
  const outcome = await wizard.submit()
  if (outcome.type === 'created') {
    toast.push(t('company.form.created'), 'success')
    await router.push({ name: 'companies' })
  }
}

async function onUpdate(): Promise<void> {
  saveError.value = null
  for (let index = 0; index < 3; index += 1) {
    if (!wizard.validateStep(index)) return
  }
  saving.value = true
  try {
    await companyService.update(companyId.value, buildCompanyPayload())
    toast.push(t('company.form.updated'), 'success')
    await router.push({ name: 'companies' })
  } catch {
    saveError.value = 'company.form.saveError'
  } finally {
    saving.value = false
  }
}

function onSubmit(): void {
  if (isEdit.value) void onUpdate()
  else void onCreate()
}

function goBack(): void {
  void router.push({ name: 'companies' })
}
</script>

<template>
  <section class="mx-auto w-full max-w-5xl" :aria-label="title">
    <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
      <div>
        <h1 class="font-display text-2xl font-bold">{{ title }}</h1>
        <p class="mt-1 text-sm text-zinc-500">{{ t('company.form.subtitle') }}</p>
      </div>
      <Button variant="ghost" type="button" :aria-label="t('company.form.back')" @click="goBack">
        <span class="inline-flex items-center gap-2">
          <ArrowLeft class="h-4 w-4" aria-hidden="true" />
          {{ t('company.form.back') }}
        </span>
      </Button>
    </div>

    <p v-if="loadError" role="alert" class="mb-4 rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t(loadError) }}
    </p>

    <Card v-if="!loading">
      <div class="pulse-accent-bar mb-4" aria-hidden="true" />
      <nav class="mb-6 flex gap-2 overflow-x-auto pb-1" :aria-label="t('company.form.titleNew')">
        <a href="#company-section-identification" class="whitespace-nowrap rounded-xl border border-zinc-300 px-3 py-2 text-sm focus-visible:outline-pulse dark:border-zinc-700">{{ t('auth.register.steps.identification') }}</a>
        <a href="#company-section-contact" class="whitespace-nowrap rounded-xl border border-zinc-300 px-3 py-2 text-sm focus-visible:outline-pulse dark:border-zinc-700">{{ t('auth.register.steps.contact') }}</a>
        <a href="#company-section-address" class="whitespace-nowrap rounded-xl border border-zinc-300 px-3 py-2 text-sm focus-visible:outline-pulse dark:border-zinc-700">{{ t('auth.register.steps.address') }}</a>
        <a v-if="!isEdit" href="#company-section-access" class="whitespace-nowrap rounded-xl border border-zinc-300 px-3 py-2 text-sm focus-visible:outline-pulse dark:border-zinc-700">{{ t('auth.register.steps.access') }}</a>
      </nav>
      <form class="flex flex-col gap-8" @submit.prevent="onSubmit">
        <div v-if="wizard.formError.value || saveError" role="alert" aria-live="assertive" class="rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ saveError ? t(saveError) : isI18nKey(wizard.formError.value ?? '') ? t(wizard.formError.value ?? '') : wizard.formError.value }}
        </div>

        <section id="company-section-identification" :aria-label="t('auth.register.steps.identification')" class="scroll-mt-4">
          <h2 class="font-display text-lg font-semibold">{{ t('auth.register.steps.identification') }}</h2>
          <div class="mt-3">
            <StepIdentification :draft="wizard.identification" :errors="wizard.fieldErrors.value" />
          </div>
        </section>

        <section id="company-section-contact" :aria-label="t('auth.register.steps.contact')" class="scroll-mt-4">
          <h2 class="font-display text-lg font-semibold">{{ t('auth.register.steps.contact') }}</h2>
          <div class="mt-3">
            <StepContact :draft="wizard.contact" :errors="wizard.fieldErrors.value" />
          </div>
        </section>

        <section id="company-section-address" :aria-label="t('auth.register.steps.address')" class="scroll-mt-4">
          <h2 class="font-display text-lg font-semibold">{{ t('auth.register.steps.address') }}</h2>
          <div class="mt-3">
            <StepAddress :draft="wizard.address" :errors="wizard.fieldErrors.value" />
          </div>
        </section>

        <section v-if="!isEdit" id="company-section-access" :aria-label="t('auth.register.steps.access')" class="scroll-mt-4">
          <h2 class="font-display text-lg font-semibold">{{ t('auth.register.steps.access') }}</h2>
          <div class="mt-3">
            <StepAdmin :draft="wizard.admin" :errors="wizard.fieldErrors.value" />
          </div>
        </section>

        <div class="flex flex-col-reverse gap-3 sm:flex-row sm:items-center sm:justify-end">
          <Button variant="ghost" type="button" class="min-h-[44px] w-full sm:w-auto" :aria-label="t('company.form.cancel')" @click="goBack">
            {{ t('company.form.cancel') }}
          </Button>
          <Button
            variant="primary"
            type="submit"
            class="min-h-[44px] w-full sm:w-auto"
            :disabled="wizard.isSubmitting.value || saving"
            :aria-busy="wizard.isSubmitting.value || saving"
            :aria-label="t('company.form.save')"
          >
            <span class="inline-flex items-center gap-2">
              <Save class="h-4 w-4" aria-hidden="true" />
              {{ wizard.isSubmitting.value || saving ? t('company.form.saving') : t('company.form.save') }}
            </span>
          </Button>
        </div>
      </form>
      <div aria-live="polite" class="sr-only">
        <span v-for="item in toast.items.value" :key="item.id">{{ item.message }}</span>
      </div>
    </Card>
  </section>
</template>
