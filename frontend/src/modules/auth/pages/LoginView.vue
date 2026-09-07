<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { Building2, FileCheck2, LogIn, Mail, Lock, Moon, ShieldCheck, Sun } from 'lucide-vue-next'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { useSessionStore } from '@/modules/auth/store/useSessionStore'
import { useToast } from '@/composables/useToast'
import { useTheme } from '@/composables/useTheme'
import { sanitizeRedirect } from '@/router/guards'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const session = useSessionStore()
const toast = useToast()
const theme = useTheme()

const email = ref('')
const password = ref('')
const companyId = ref('')
const countdown = ref(0)
let countdownTimer: ReturnType<typeof setInterval> | null = null

onUnmounted(() => {
  if (countdownTimer) {
    clearInterval(countdownTimer)
    countdownTimer = null
  }
})

onMounted(() => {
  theme.init()
  const prefill = route.query.email
  if (typeof prefill === 'string' && prefill.includes('@')) email.value = prefill
})

function startCountdown(seconds: number): void {
  countdown.value = seconds
  if (countdownTimer) clearInterval(countdownTimer)
  countdownTimer = setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0 && countdownTimer) {
      clearInterval(countdownTimer)
      countdownTimer = null
    }
  }, 1000)
}

function targetAfterAuth(): string {
  const redirect = sanitizeRedirect(route.query.redirect)
  return redirect ?? auth.defaultLanding
}

async function onSubmit(): Promise<void> {
  const outcome = await auth.login({
    email: email.value,
    password: password.value,
    companyId: companyId.value.trim() ? companyId.value.trim() : null,
  })
  if (outcome.type === 'authenticated') {
    session.setPendingRedirect(null)
    await router.push(targetAfterAuth())
    return
  }
  if (outcome.type === 'partial') {
    session.setPendingRedirect(targetAfterAuth())
    await router.push({ name: 'select-company', query: { redirect: targetAfterAuth() } })
    return
  }
  const err = auth.lastError
  if (err?.status === 423) {
    const seconds = err.retryAfterSeconds ?? 900
    startCountdown(seconds)
    toast.push(t('auth.errors.lockedCountdown', { seconds }), 'error')
  } else if (err?.status === 429) {
    const seconds = err.retryAfterSeconds ?? 60
    startCountdown(seconds)
    toast.push(t('auth.errors.rateLimitedCountdown', { seconds }), 'error')
  }
}
</script>

<template>
  <div class="flex min-h-screen w-full bg-[#fafafa] dark:bg-zinc-950">
    <aside
      class="relative hidden w-1/2 flex-col justify-between overflow-hidden bg-gradient-to-br from-[#f97316] via-[#c2410c] to-[#431407] p-10 text-white lg:flex"
      :aria-label="t('auth.login.brandTitle')"
    >
      <div class="pointer-events-none absolute inset-0 opacity-20" aria-hidden="true">
        <div class="absolute -left-20 -top-20 h-72 w-72 rounded-full bg-white/20 blur-3xl" />
        <div class="absolute -bottom-24 -right-16 h-80 w-80 rounded-full bg-black/30 blur-3xl" />
      </div>
      <div class="relative flex items-center gap-3">
        <span class="flex h-10 w-10 items-center justify-center rounded-2xl bg-white/15">
          <Building2 class="h-5 w-5" aria-hidden="true" />
        </span>
        <span class="font-display text-xl font-bold">{{ t('common.app.name') }}</span>
      </div>
      <div class="relative">
        <h1 class="font-display text-4xl font-bold leading-tight">{{ t('auth.login.brandTitle') }}</h1>
        <p class="mt-3 max-w-md text-white/80">{{ t('auth.login.brandSubtitle') }}</p>
        <ul class="mt-8 flex flex-col gap-5">
          <li class="flex items-start gap-3">
            <span class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-white/15">
              <Building2 class="h-4 w-4" aria-hidden="true" />
            </span>
            <span>
              <strong class="block font-display font-semibold">{{ t('auth.login.features.companies.title') }}</strong>
              <span class="text-sm text-white/75">{{ t('auth.login.features.companies.description') }}</span>
            </span>
          </li>
          <li class="flex items-start gap-3">
            <span class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-white/15">
              <ShieldCheck class="h-4 w-4" aria-hidden="true" />
            </span>
            <span>
              <strong class="block font-display font-semibold">{{ t('auth.login.features.security.title') }}</strong>
              <span class="text-sm text-white/75">{{ t('auth.login.features.security.description') }}</span>
            </span>
          </li>
          <li class="flex items-start gap-3">
            <span class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-white/15">
              <FileCheck2 class="h-4 w-4" aria-hidden="true" />
            </span>
            <span>
              <strong class="block font-display font-semibold">{{ t('auth.login.features.documents.title') }}</strong>
              <span class="text-sm text-white/75">{{ t('auth.login.features.documents.description') }}</span>
            </span>
          </li>
        </ul>
      </div>
      <p class="relative text-sm text-white/60">{{ t('common.app.name') }}</p>
    </aside>

    <div class="relative flex w-full flex-1 items-center justify-center p-6 lg:w-1/2">
      <button
        type="button"
        :aria-label="t('common.actions.theme')"
        :aria-pressed="theme.isDark.value"
        class="absolute right-4 top-4 inline-flex h-10 w-10 items-center justify-center rounded-xl border border-zinc-300 text-zinc-600 focus-visible:outline-pulse dark:border-zinc-700 dark:text-zinc-300"
        @click="theme.toggle()"
      >
        <Moon v-if="!theme.isDark.value" class="h-5 w-5" aria-hidden="true" />
        <Sun v-else class="h-5 w-5" aria-hidden="true" />
      </button>
      <div class="w-full max-w-md">
        <Card>
          <div class="pulse-accent-bar mb-4" aria-hidden="true" />
          <div class="mb-1 flex items-center gap-2 lg:hidden">
            <span class="flex h-8 w-8 items-center justify-center rounded-xl bg-pulse text-pulse-foreground">
              <Building2 class="h-4 w-4" aria-hidden="true" />
            </span>
            <span class="font-display font-bold">{{ t('common.app.name') }}</span>
          </div>
          <h1 class="font-display text-2xl font-bold">{{ t('auth.login.title') }}</h1>
          <form class="mt-6 flex flex-col gap-4" @submit.prevent="onSubmit">
            <label class="flex flex-col gap-1 text-sm">
              <span>{{ t('auth.login.email') }}</span>
              <span class="relative block">
                <Mail class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-zinc-400" aria-hidden="true" />
                <input
                  v-model="email"
                  type="email"
                  name="email"
                  required
                  autocomplete="email"
                  :aria-label="t('auth.login.email')"
                  class="w-full rounded-xl border border-zinc-300 bg-white py-2 pl-9 pr-3 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
                />
              </span>
            </label>
            <label class="flex flex-col gap-1 text-sm">
              <span>{{ t('auth.login.password') }}</span>
              <span class="relative block">
                <Lock class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-zinc-400" aria-hidden="true" />
                <input
                  v-model="password"
                  type="password"
                  name="password"
                  required
                  autocomplete="current-password"
                  :aria-label="t('auth.login.password')"
                  class="w-full rounded-xl border border-zinc-300 bg-white py-2 pl-9 pr-3 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
                />
              </span>
            </label>
            <details class="text-sm">
              <summary class="cursor-pointer text-zinc-500">{{ t('auth.login.advanced') }}</summary>
              <label class="mt-2 flex flex-col gap-1">
                <span>{{ t('auth.login.companyIdLabel') }}</span>
                <input
                  v-model="companyId"
                  type="text"
                  name="companyId"
                  inputmode="text"
                  autocomplete="off"
                  :aria-label="t('auth.login.companyIdLabel')"
                  :placeholder="t('auth.selectCompany.companyIdManual')"
                  class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
                />
              </label>
            </details>
            <p v-if="auth.lastError" role="alert" aria-live="assertive" class="text-sm text-red-600">
              {{
                auth.lastError.status === 423 && countdown > 0
                  ? t('auth.errors.lockedCountdown', { seconds: countdown })
                  : auth.lastError.status === 429 && countdown > 0
                    ? t('auth.errors.rateLimitedCountdown', { seconds: countdown })
                    : t(auth.lastError.message)
              }}
            </p>
            <Button variant="primary" type="submit" :disabled="auth.isSubmitting || countdown > 0" :aria-busy="auth.isSubmitting">
              <span class="inline-flex items-center gap-2">
                <LogIn class="h-4 w-4" aria-hidden="true" />
                {{ auth.isSubmitting ? t('auth.login.loggingIn') : t('auth.login.submit') }}
              </span>
            </Button>
          </form>
          <div aria-live="polite" class="sr-only">
            <span v-for="item in toast.items.value" :key="item.id">{{ item.message }}</span>
          </div>
        </Card>
      </div>
    </div>
  </div>
</template>
