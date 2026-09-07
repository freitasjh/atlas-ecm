<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { ArrowLeft, ArrowRight, Building2, Check } from 'lucide-vue-next'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import StepIdentification from '@/modules/auth/components/StepIdentification.vue'
import StepContact from '@/modules/auth/components/StepContact.vue'
import StepAddress from '@/modules/auth/components/StepAddress.vue'
import StepAdmin from '@/modules/auth/components/StepAdmin.vue'
import { WIZARD_STEPS, useRegisterWizard } from '@/modules/auth/composables/useRegisterWizard'
import { isI18nKey } from '@/modules/auth/model/i18nKey'
import { useToast } from '@/composables/useToast'

const { t } = useI18n()
const router = useRouter()
const toast = useToast()
const wizard = useRegisterWizard()
const stepTitleRef = ref<HTMLElement | null>(null)

const stepKeys = ['auth.register.steps.identification', 'auth.register.steps.contact', 'auth.register.steps.address', 'auth.register.steps.access'] as const

watch(
  () => wizard.step.value,
  () => {
    void nextTick(() => stepTitleRef.value?.focus())
  },
)

async function onFinish(): Promise<void> {
  const outcome = await wizard.submit()
  if (outcome.type === 'created') {
    toast.push(t('company.created'), 'success')
    await router.push({ name: 'login', query: { email: wizard.admin.email } })
    return
  }
  if (outcome.type === 'validation') {
    void nextTick(() => stepTitleRef.value?.focus())
  }
}
</script>

<template>
  <div class="mx-auto w-full max-w-5xl">
    <Card>
      <div class="pulse-accent-bar mb-4" aria-hidden="true" />
      <h1 ref="stepTitleRef" tabindex="-1" class="font-display text-2xl font-bold focus:outline-none">
        {{ t('auth.register.title') }}
      </h1>
      <p class="mt-1 text-sm text-zinc-500">{{ t('auth.register.stepOf', { current: wizard.step.value + 1, total: WIZARD_STEPS.length }) }}</p>

      <ol class="mt-4 grid grid-cols-4 gap-1" :aria-label="t('auth.register.title')">
        <li v-for="(key, index) in stepKeys" :key="key">
          <button
            type="button"
            :aria-current="index === wizard.step.value ? 'step' : undefined"
            :aria-label="t(key)"
            :disabled="wizard.isSubmitting.value"
            class="flex w-full flex-col items-center gap-1 rounded-xl px-1 py-2 text-xs focus-visible:outline-pulse sm:text-sm"
            :class="index === wizard.step.value ? 'bg-pulse font-semibold text-pulse-foreground' : index < wizard.step.value ? 'text-pulse' : 'text-zinc-400'"
            @click="wizard.goTo(index)"
          >
            <Check v-if="index < wizard.step.value" class="h-4 w-4" aria-hidden="true" />
            <span class="truncate">{{ t(key) }}</span>
          </button>
        </li>
      </ol>

      <div class="mt-6 grid gap-6 lg:grid-cols-[1fr_240px]">
        <form @submit.prevent="wizard.step.value === WIZARD_STEPS.length - 1 ? onFinish() : wizard.next()">
          <div v-if="wizard.formError.value" role="alert" aria-live="assertive" class="mb-4 rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
            {{ isI18nKey(wizard.formError.value) ? t(wizard.formError.value) : wizard.formError.value }}
          </div>
          <KeepAlive>
            <StepIdentification v-if="wizard.step.value === 0" :draft="wizard.identification" :errors="wizard.fieldErrors.value" />
            <StepContact v-else-if="wizard.step.value === 1" :draft="wizard.contact" :errors="wizard.fieldErrors.value" />
            <StepAddress v-else-if="wizard.step.value === 2" :draft="wizard.address" :errors="wizard.fieldErrors.value" />
            <StepAdmin v-else :draft="wizard.admin" :errors="wizard.fieldErrors.value" />
          </KeepAlive>
          <div class="mt-6 flex items-center justify-between gap-3">
            <Button v-if="wizard.step.value > 0" variant="ghost" type="button" :disabled="wizard.isSubmitting.value" :aria-label="t('auth.register.back')" @click="wizard.back()">
              <span class="inline-flex items-center gap-2"><ArrowLeft class="h-4 w-4" aria-hidden="true" />{{ t('auth.register.back') }}</span>
            </Button>
            <span v-else />
            <Button
              variant="primary"
              type="submit"
              :disabled="wizard.isSubmitting.value"
              :aria-busy="wizard.isSubmitting.value"
              :aria-label="wizard.step.value === WIZARD_STEPS.length - 1 ? t('auth.register.finish') : t('auth.register.next')"
            >
              <span class="inline-flex items-center gap-2">
                {{ wizard.isSubmitting.value ? t('auth.register.submitting') : wizard.step.value === WIZARD_STEPS.length - 1 ? t('auth.register.finish') : t('auth.register.next') }}
                <ArrowRight v-if="wizard.step.value < WIZARD_STEPS.length - 1" class="h-4 w-4" aria-hidden="true" />
              </span>
            </Button>
          </div>
        </form>

        <aside class="rounded-2xl border border-zinc-200 bg-zinc-50 p-4 text-sm dark:border-zinc-800 dark:bg-zinc-900" :aria-label="t('auth.register.summary')">
          <h2 class="font-display font-semibold">{{ t('auth.register.summary') }}</h2>
          <dl class="mt-2 flex flex-col gap-1 text-zinc-600 dark:text-zinc-300">
            <div class="flex justify-between gap-2"><dt class="truncate">{{ t('company.fields.tradeName') }}</dt><dd class="truncate font-medium">{{ wizard.identification.tradeName || '—' }}</dd></div>
            <div class="flex justify-between gap-2"><dt class="truncate">{{ t('company.fields.document') }}</dt><dd class="truncate font-medium">{{ wizard.identification.document || '—' }}</dd></div>
            <div class="flex justify-between gap-2"><dt class="truncate">{{ t('company.fields.slug') }}</dt><dd class="truncate font-medium">c/{{ wizard.identification.slug || '…' }}</dd></div>
            <div class="flex justify-between gap-2"><dt class="truncate">{{ t('company.fields.mainEmail') }}</dt><dd class="truncate font-medium">{{ wizard.contact.mainEmail || '—' }}</dd></div>
          </dl>
          <p class="mt-3 flex items-center gap-2 text-zinc-500">
            <Building2 class="h-4 w-4" aria-hidden="true" />
            {{ t('auth.register.noAutoLogin') }}
          </p>
        </aside>
      </div>

      <p class="mt-6 text-center text-sm text-zinc-500">
        {{ t('auth.register.haveAccount') }}
        <RouterLink to="/login" class="text-pulse underline">{{ t('auth.register.loginLink') }}</RouterLink>
      </p>
      <div aria-live="polite" class="sr-only">
        <span v-for="item in toast.items.value" :key="item.id">{{ item.message }}</span>
      </div>
    </Card>
  </div>
</template>
