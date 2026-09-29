<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { Building2, LogOut } from 'lucide-vue-next'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { useSessionStore } from '@/modules/auth/store/useSessionStore'
import type { CompanyOption } from '@/modules/auth/service/authService'
import { useToast } from '@/composables/useToast'
import { sanitizeRedirect } from '@/router/guards'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const session = useSessionStore()
const toast = useToast()

const manualId = ref('')
const selectingId = ref<string | null>(null)
const error = ref<string | null>(null)

const canEnterDirectly = computed(() => auth.isPlatformAdmin && auth.accessToken !== null)

interface ListedCompany {
  id: string
  name?: string
  slug?: string
}

const hasServerList = computed(() => auth.availableCompanies.length > 0)

const listedCompanies = computed<ListedCompany[]>(() => {
  if (hasServerList.value) {
    return auth.availableCompanies.map((company: CompanyOption) => ({
      id: company.id,
      name: company.tradeName ?? undefined,
      slug: company.slug ?? undefined,
    }))
  }
  return session.knownCompanies.map((company) => ({ id: company.id, name: company.name, slug: company.slug }))
})

function displayName(company: ListedCompany): string {
  if (company.name) return company.name
  return session.displayNameFor(company.id)
}

onMounted(() => {
  if (hasServerList.value) return
  for (const company of session.knownCompanies) {
    if (!company.name) void session.ensureCompanyName(company.id)
  }
})

function targetAfterSelect(): string {
  const redirect = sanitizeRedirect(route.query.redirect) ?? session.pendingRedirect
  return redirect ?? auth.defaultLanding
}

async function select(id: string): Promise<void> {
  const trimmed = id.trim()
  if (!trimmed || selectingId.value) return
  const credentials = auth.pendingCredentials
  if (!credentials) {
    await router.push({ name: 'login', query: { redirect: targetAfterSelect() } })
    return
  }
  selectingId.value = trimmed
  error.value = null
  const listed = listedCompanies.value.find((company) => company.id === trimmed)
  const outcome = await auth.loginAs({ email: credentials.email, password: credentials.password, companyId: trimmed })
  selectingId.value = null
  if (outcome.type === 'authenticated') {
    session.rememberCompany({ id: trimmed, name: listed?.name, slug: listed?.slug })
    session.setPendingRedirect(null)
    await router.push(targetAfterSelect())
    return
  }
  if (outcome.type === 'partial') {
    error.value = 'auth.errors.invalidCredentials'
    return
  }
  const status = auth.lastError?.status
  if (status === 423) toast.push(t('auth.errors.locked'), 'error')
  else if (status === 429) toast.push(t('auth.errors.rateLimited'), 'error')
  else error.value = auth.lastError?.message ?? 'common.actions.error'
}

async function logout(): Promise<void> {
  auth.logout()
  await router.push({ name: 'login' })
}

async function enterDirectly(): Promise<void> {
  session.setPendingRedirect(null)
  await router.push(targetAfterSelect())
}
</script>

<template>
  <Card>
    <div class="pulse-accent-bar mb-4" aria-hidden="true" />
    <h1 class="font-display text-2xl font-bold">{{ t('auth.selectCompany.title') }}</h1>
    <p class="mt-1 text-sm text-zinc-500">{{ t(hasServerList ? 'auth.selectCompany.chooseFromList' : 'auth.selectCompany.noListHint') }}</p>

    <div v-if="canEnterDirectly" class="mt-6 flex flex-col gap-2 rounded-2xl border border-pulse/40 bg-pulse/5 p-4">
      <p class="text-sm text-zinc-600 dark:text-zinc-300">{{ t('auth.selectCompany.adminDirectHint') }}</p>
      <Button variant="primary" type="button" :aria-label="t('auth.selectCompany.continueDirect')" @click="enterDirectly">
        {{ t('auth.selectCompany.continueDirect') }}
      </Button>
    </div>

    <form class="mt-6 flex flex-col gap-3" @submit.prevent="select(manualId)">
      <label class="flex flex-col gap-1 text-sm">
        <span>{{ t('auth.selectCompany.companyIdManual') }}</span>
        <input
          v-model="manualId"
          type="text"
          name="companyId"
          autocomplete="off"
          spellcheck="false"
          :aria-label="t('auth.selectCompany.companyIdManual')"
          :placeholder="t('auth.selectCompany.companyIdManual')"
          class="rounded-xl border border-zinc-300 bg-white px-3 py-2 focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        />
      </label>
      <Button variant="primary" type="submit" :disabled="selectingId !== null || manualId.trim().length === 0" :aria-busy="selectingId !== null">
        {{ selectingId !== null ? t('auth.selectCompany.selecting') : t('auth.selectCompany.submit') }}
      </Button>
    </form>

    <p v-if="error" role="alert" aria-live="assertive" class="mt-3 text-sm text-red-600">{{ t(error) }}</p>

    <h2 v-if="hasServerList" class="mt-6 font-display text-sm font-semibold uppercase tracking-wide text-zinc-500">
      {{ t('auth.selectCompany.listTitle') }}
    </h2>
    <div v-if="listedCompanies.length > 0" class="mt-3 grid gap-3">
      <button
        v-for="company in listedCompanies"
        :key="company.id"
        type="button"
        :disabled="selectingId !== null"
        :aria-label="displayName(company)"
        class="flex items-center gap-3 rounded-2xl border border-zinc-200 bg-white p-4 text-left shadow-sm focus-visible:outline-pulse dark:border-zinc-800 dark:bg-zinc-900"
        @click="select(company.id)"
      >
        <span class="flex h-10 w-10 items-center justify-center rounded-full bg-pulse font-display text-lg font-bold text-white" aria-hidden="true">
          {{ displayName(company).charAt(0).toUpperCase() }}
        </span>
        <span class="min-w-0 flex-1">
          <span class="block truncate font-medium">{{ displayName(company) }}</span>
          <span v-if="company.slug" class="block truncate text-sm text-zinc-500">{{ company.slug }}</span>
        </span>
        <Building2 v-if="selectingId !== company.id" class="h-4 w-4 text-zinc-400" aria-hidden="true" />
        <span v-else class="text-sm text-zinc-500" aria-busy="true">{{ t('auth.selectCompany.selecting') }}</span>
      </button>
    </div>
    <p v-else class="mt-6 text-sm text-zinc-500">{{ t('auth.selectCompany.empty') }}</p>

    <button
      type="button"
      :aria-label="t('auth.selectCompany.useAnotherAccount')"
      class="mt-6 inline-flex items-center gap-2 text-sm text-zinc-500 underline"
      @click="logout"
    >
      <LogOut class="h-4 w-4" aria-hidden="true" />
      {{ t('auth.selectCompany.useAnotherAccount') }}
    </button>
  </Card>
</template>
