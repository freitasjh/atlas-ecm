<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { Building2, ChevronsLeft, ChevronsRight, HardDrive, LayoutDashboard, LogOut, Menu, Moon, Sun, Tags, Users, UsersRound, X } from 'lucide-vue-next'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { useSessionStore } from '@/modules/auth/store/useSessionStore'
import { useTheme } from '@/composables/useTheme'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const session = useSessionStore()
const theme = useTheme()

const collapsed = ref(false)
const mobileOpen = ref(false)

function closeMobileMenu(): void {
  mobileOpen.value = false
}

watch(
  () => route.name,
  () => {
    mobileOpen.value = false
  },
)

theme.init()

const navItems = computed(() => {
  const items = [{ to: '/dashboard', label: t('nav.dashboard'), icon: LayoutDashboard, name: 'dashboard' }]
  if (auth.isPlatformAdmin) {
    items.push({ to: '/companies', label: t('nav.companies'), icon: Building2, name: 'companies' })
  }
  if (session.hasContext || !auth.isPlatformAdmin) {
    items.push({ to: '/users', label: t('nav.users'), icon: Users, name: 'users' })
    items.push({ to: '/groups', label: t('nav.groups'), icon: UsersRound, name: 'groups' })
    items.push({ to: '/drive', label: t('nav.drive'), icon: HardDrive, name: 'drive' })
    items.push({ to: '/types', label: t('nav.types'), icon: Tags, name: 'types' })
  }
  return items
})

function isActive(name: string): boolean {
  const current = String(route.name ?? '')
  if (name === 'companies') return current === 'companies' || current === 'company-new' || current === 'company-edit'
  if (name === 'users') return current === 'users'
  if (name === 'groups') return current === 'groups'
  if (name === 'documents') return false
  if (name === 'drive') return current === 'drive' || current === 'drive-detail' || current === 'document-detail' || current === 'folders' || current === 'folder-detail'
  if (name === 'types') return current === 'types'
  return current === name
}

const currentCompanyDisplay = computed(() => session.currentCompanyName ?? '—')

onMounted(() => {
  const id = session.currentCompany?.id
  if (id && !session.currentCompany?.name) void session.ensureCompanyName(id)
})

async function logout(): Promise<void> {
  auth.logout()
  await router.push({ name: 'login' })
}
</script>

<template>
  <div class="flex min-h-screen bg-[#fafafa] dark:bg-zinc-950">
    <div
      v-if="mobileOpen"
      class="fixed inset-0 z-30 bg-black/40 md:hidden"
      aria-hidden="true"
      @click="closeMobileMenu"
    />
    <aside
      :aria-label="t('nav.menu')"
      :class="[mobileOpen ? 'translate-x-0' : '-translate-x-full md:translate-x-0', collapsed ? 'md:w-16' : 'md:w-60']"
      class="fixed inset-y-0 left-0 z-40 flex w-64 flex-col border-r border-zinc-200 bg-white transition-all dark:border-zinc-800 dark:bg-zinc-900 md:sticky md:top-0 md:h-screen"
    >
      <div class="pulse-accent-bar" aria-hidden="true" />
      <div class="flex items-center gap-2 p-3">
        <span class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-pulse text-pulse-foreground">
          <Building2 class="h-4 w-4" aria-hidden="true" />
        </span>
        <span v-if="!collapsed" class="font-display truncate font-bold">{{ t('common.app.name') }}</span>
        <button
          type="button"
          :aria-label="t('nav.closeMenu')"
          class="ml-auto inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-xl text-zinc-600 focus-visible:outline-pulse md:hidden dark:text-zinc-300"
          @click="closeMobileMenu"
        >
          <X class="h-5 w-5" aria-hidden="true" />
        </button>
      </div>
      <nav class="flex flex-1 flex-col gap-1 p-3" :aria-label="t('nav.menu')">
        <RouterLink
          v-for="item in navItems"
          :key="item.name"
          :to="item.to"
          :aria-current="isActive(item.name) ? 'page' : undefined"
          :title="collapsed ? item.label : undefined"
          class="flex min-h-[44px] items-center gap-3 rounded-xl px-3 py-2 text-sm focus-visible:outline-pulse"
          :class="isActive(item.name) ? 'bg-pulse font-semibold text-pulse-foreground' : 'text-zinc-600 hover:bg-zinc-100 dark:text-zinc-300 dark:hover:bg-zinc-800'"
          @click="closeMobileMenu"
        >
          <component :is="item.icon" class="h-4 w-4 shrink-0" aria-hidden="true" />
          <span v-if="!collapsed" class="truncate">{{ item.label }}</span>
        </RouterLink>
      </nav>
      <div class="flex flex-col gap-1 border-t border-zinc-200 p-3 dark:border-zinc-800">
        <button
          type="button"
          :aria-label="t('dashboard.logout')"
          :title="collapsed ? t('dashboard.logout') : undefined"
          class="flex items-center gap-3 rounded-xl px-3 py-2 text-sm text-zinc-600 hover:bg-zinc-100 focus-visible:outline-pulse dark:text-zinc-300 dark:hover:bg-zinc-800"
          @click="logout"
        >
          <LogOut class="h-4 w-4 shrink-0" aria-hidden="true" />
          <span v-if="!collapsed" class="truncate">{{ t('dashboard.logout') }}</span>
        </button>
        <button
          type="button"
          :aria-label="collapsed ? t('nav.expand') : t('nav.collapse')"
          :aria-expanded="!collapsed"
          class="flex items-center gap-3 rounded-xl px-3 py-2 text-sm text-zinc-600 hover:bg-zinc-100 focus-visible:outline-pulse dark:text-zinc-300 dark:hover:bg-zinc-800"
          @click="collapsed = !collapsed"
        >
          <ChevronsLeft v-if="!collapsed" class="h-4 w-4 shrink-0" aria-hidden="true" />
          <ChevronsRight v-else class="h-4 w-4 shrink-0" aria-hidden="true" />
          <span v-if="!collapsed" class="truncate">{{ t('nav.collapse') }}</span>
        </button>
      </div>
    </aside>
    <div class="flex min-w-0 flex-1 flex-col">
      <header class="flex h-14 items-center justify-between gap-3 border-b border-zinc-200 px-4 dark:border-zinc-800">
        <div class="flex min-w-0 items-center gap-2">
          <button
            type="button"
            :aria-label="mobileOpen ? t('nav.closeMenu') : t('nav.openMenu')"
            :aria-expanded="mobileOpen"
            class="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-xl text-zinc-600 focus-visible:outline-pulse md:hidden dark:text-zinc-300"
            @click="mobileOpen = !mobileOpen"
          >
            <X v-if="mobileOpen" class="h-5 w-5" aria-hidden="true" />
            <Menu v-else class="h-5 w-5" aria-hidden="true" />
          </button>
          <p class="min-w-0 truncate text-sm text-zinc-500">
            {{ t('dashboard.company.current') }}:
            <strong class="text-zinc-900 dark:text-zinc-100">{{ currentCompanyDisplay }}</strong>
          </p>
        </div>
        <button
          type="button"
          :aria-label="t('common.actions.theme')"
          :aria-pressed="theme.isDark.value"
          class="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-zinc-300 text-zinc-600 focus-visible:outline-pulse dark:border-zinc-700 dark:text-zinc-300"
          @click="theme.toggle()"
        >
          <Moon v-if="!theme.isDark.value" class="h-4 w-4" aria-hidden="true" />
          <Sun v-else class="h-4 w-4" aria-hidden="true" />
        </button>
      </header>
      <main id="main-content" tabindex="-1" class="flex-1 p-4 md:p-6">
        <RouterView />
      </main>
    </div>
  </div>
</template>
