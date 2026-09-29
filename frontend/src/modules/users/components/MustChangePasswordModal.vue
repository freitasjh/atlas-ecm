<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { KeyRound, LogOut } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { usePasswordChangeStore } from '@/modules/users/store/usePasswordChangeStore'
import { scorePassword, usePasswordStrength } from '@/modules/users/composables/usePasswordStrength'

const emit = defineEmits<{ (e: 'changed'): void; (e: 'logged-out'): void }>()

const { t } = useI18n()
const auth = useAuthStore()
const mcp = usePasswordChangeStore()

const oldPassword = ref('')
const newPassword = ref('')
const confirmPassword = ref('')
const inlineError = ref('')
const oldInput = ref<HTMLInputElement | null>(null)

const visible = computed(() => mcp.isRequired && auth.isAuthenticated)
const { score } = usePasswordStrength(newPassword)

watch(visible, (show) => {
  if (show) {
    oldPassword.value = ''
    newPassword.value = ''
    confirmPassword.value = ''
    inlineError.value = ''
    void nextTick(() => oldInput.value?.focus())
  }
})

function strengthLabel(value: number): string {
  return t(`auth.password.strength.${value}`)
}

async function onSubmit(): Promise<void> {
  inlineError.value = ''
  if (newPassword.value !== confirmPassword.value) {
    inlineError.value = 'validation.match'
    return
  }
  if (scorePassword(newPassword.value) < 3) {
    inlineError.value = 'validation.weakPassword'
    return
  }
  try {
    await mcp.submitChange({ oldPassword: oldPassword.value, newPassword: newPassword.value })
    emit('changed')
  } catch {
    inlineError.value = mcp.error ?? 'auth.passwordChange.error'
  }
}

function logout(): void {
  auth.logout()
  mcp.clear()
  emit('logged-out')
}
</script>

<template>
  <div v-if="visible" class="fixed inset-0 z-[60] flex items-end justify-center bg-black/60 p-4 sm:items-center">
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="password-change-title"
      aria-describedby="password-change-body"
      class="w-full max-w-md rounded-2xl border border-zinc-200 bg-white p-5 shadow-xl dark:border-zinc-800 dark:bg-zinc-900"
    >
      <h2 id="password-change-title" class="flex items-center gap-2 font-display text-lg font-bold">
        <KeyRound class="h-5 w-5" aria-hidden="true" />
        {{ t('auth.passwordChange.title') }}
      </h2>
      <p id="password-change-body" class="mt-1 text-sm text-zinc-500">{{ t('auth.passwordChange.body') }}</p>

      <form class="mt-4 flex flex-col gap-3" novalidate @submit.prevent="onSubmit">
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('auth.passwordChange.oldPassword') }}</span>
          <input
            ref="oldInput"
            v-model="oldPassword"
            type="password"
            name="oldPassword"
            autocomplete="current-password"
            :aria-label="t('auth.passwordChange.oldPassword')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('auth.passwordChange.newPassword') }}</span>
          <input
            v-model="newPassword"
            type="password"
            name="newPassword"
            autocomplete="new-password"
            :aria-label="t('auth.passwordChange.newPassword')"
            :aria-describedby="'password-strength'"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>
        <div id="password-strength" class="flex items-center gap-1" aria-live="polite" :aria-label="strengthLabel(score)">
          <span
            v-for="segment in [0, 1, 2, 3]"
            :key="segment"
            aria-hidden="true"
            class="h-1.5 flex-1 rounded-full"
            :class="segment < score ? 'bg-pulse' : 'bg-zinc-200 dark:bg-zinc-700'"
          />
          <span class="ml-2 text-xs text-zinc-500">{{ strengthLabel(score) }}</span>
        </div>
        <p class="text-xs text-zinc-500">{{ t('auth.password.hint') }}</p>
        <label class="flex flex-col gap-1 text-sm">
          <span>{{ t('auth.passwordChange.confirmPassword') }}</span>
          <input
            v-model="confirmPassword"
            type="password"
            name="confirmPassword"
            autocomplete="new-password"
            :aria-label="t('auth.passwordChange.confirmPassword')"
            class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>

        <p v-if="inlineError" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ t(inlineError) }}
        </p>

        <div class="mt-1 flex flex-wrap justify-between gap-2">
          <Button variant="ghost" type="button" class="min-h-[44px]" :aria-label="t('auth.passwordChange.logoutWithoutChange')" @click="logout">
            <span class="inline-flex items-center gap-2">
              <LogOut class="h-4 w-4" aria-hidden="true" />
              {{ t('auth.passwordChange.logout') }}
            </span>
          </Button>
          <Button type="submit" class="min-h-[44px]" :disabled="mcp.isLoading" :aria-busy="mcp.isLoading">
            {{ mcp.isLoading ? t('auth.passwordChange.changing') : t('auth.passwordChange.submit') }}
          </Button>
        </div>
      </form>
    </div>
  </div>
</template>
