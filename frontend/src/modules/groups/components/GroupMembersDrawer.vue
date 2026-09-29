<script setup lang="ts">
import { computed, ref, toRef, watch } from 'vue'
import { useFocusTrap } from '@/composables/useFocusTrap'
import { useI18n } from 'vue-i18n'
import { Search, UserPlus, X } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import MemberSearchCombobox from '@/modules/groups/components/MemberSearchCombobox.vue'
import { useGroupStore } from '@/modules/groups/store/useGroupStore'
import { useToast } from '@/composables/useToast'
import { GroupApiError } from '@/modules/groups/service/groupService'
import type { Group, GroupMember } from '@/modules/groups/model/group'
import type { CompanyUser } from '@/modules/users/model/user'

const props = defineProps<{ open: boolean; group: Group | null }>()
const emit = defineEmits<{ (e: 'close'): void }>()

const { t } = useI18n()
const store = useGroupStore()
const toast = useToast()

const search = ref('')
const selected = ref<CompanyUser | null>(null)
const actionError = ref('')
const isAdding = ref(false)
const pendingRemove = ref<GroupMember | null>(null)
const isRemoving = ref(false)
const comboboxRef = ref<InstanceType<typeof MemberSearchCombobox> | null>(null)
const drawerPanel = ref<HTMLElement | null>(null)

const { onKeydown } = useFocusTrap(() => drawerPanel.value, toRef(props, 'open'), {
  onEscape: () => {
    if (pendingRemove.value === null) emit('close')
  },
})

let errorTimer: ReturnType<typeof setTimeout> | null = null

function flashError(key: string): void {
  actionError.value = key
  if (errorTimer !== null) clearTimeout(errorTimer)
  errorTimer = setTimeout(() => {
    actionError.value = ''
    errorTimer = null
  }, 5000)
}

const excludeIds = computed(() => store.members.map((m) => m.companyUserId))

const filteredMembers = computed(() => {
  const q = search.value.trim().toLowerCase()
  if (!q) return store.members
  return store.members.filter((m) =>
    [m.userName ?? '', m.userEmail ?? ''].some((v) => v.toLowerCase().includes(q)),
  )
})

watch(
  () => [props.open, props.group?.id],
  ([open, id]) => {
    if (open && typeof id === 'string') {
      search.value = ''
      selected.value = null
      actionError.value = ''
      pendingRemove.value = null
      void store.fetchMembers(id)
    }
  },
  { immediate: true },
)

watch([search, selected], () => {
  if (actionError.value !== '') {
    actionError.value = ''
    if (errorTimer !== null) {
      clearTimeout(errorTimer)
      errorTimer = null
    }
  }
})

function initialOf(name: string | null): string {
  return (name ?? '?').trim().charAt(0).toUpperCase() || '?'
}

function onCandidateSelected(user: CompanyUser): void {
  selected.value = user
}

function mapAddError(err: unknown): string {
  if (err instanceof GroupApiError) {
    if (err.code === 'ALREADY_MEMBER' || err.status === 409) return 'members.errors.ALREADY_MEMBER'
    if (err.code === 'MEMBER_INACTIVE' || err.status === 422) return 'members.errors.MEMBER_INACTIVE'
  }
  const code = store.error
  if (code === 'ALREADY_MEMBER') return 'members.errors.ALREADY_MEMBER'
  if (code === 'MEMBER_INACTIVE') return 'members.errors.MEMBER_INACTIVE'
  return 'members.addError'
}

async function addSelected(): Promise<void> {
  if (!props.group || selected.value === null || isAdding.value) return
  const userId = selected.value.id
  isAdding.value = true
  try {
    const added = await store.addGroupMember(props.group.id, userId)
    if (added === null) {
      flashError(mapAddError(new GroupApiError(0, store.error ?? 'request-failed', store.error ?? undefined)))
    } else {
      toast.push(t('members.added'), 'success')
      selected.value = null
      comboboxRef.value?.clear()
      comboboxRef.value?.focus()
    }
  } catch (err: unknown) {
    flashError(mapAddError(err))
  } finally {
    isAdding.value = false
  }
}

function askRemove(member: GroupMember): void {
  pendingRemove.value = member
}

function mapRemoveError(err: unknown): string {
  if (err instanceof GroupApiError) {
    if (err.code === 'LAST_ADMIN') return 'members.errors.LAST_ADMIN'
    if (err.status === 409 && err.code === 'LAST_ADMIN') return 'members.errors.LAST_ADMIN'
  }
  const code = typeof err === 'string' ? err : store.error
  if (code === 'LAST_ADMIN') return 'members.errors.LAST_ADMIN'
  return 'members.removeError'
}

async function confirmRemove(): Promise<void> {
  if (!props.group || pendingRemove.value === null || isRemoving.value) return
  const target = pendingRemove.value
  isRemoving.value = true
  try {
    const ok = await store.removeGroupMember(props.group.id, target.companyUserId)
    if (!ok) {
      flashError(mapRemoveError(store.error))
      return
    }
    toast.push(t('members.removed'), 'success')
    pendingRemove.value = null
  } catch (err: unknown) {
    flashError(mapRemoveError(err))
  } finally {
    isRemoving.value = false
  }
}
</script>

<template>
  <div v-if="open && group" class="fixed inset-0 z-50" @click.self="emit('close')">
    <div class="absolute inset-0 bg-black/40" aria-hidden="true" @click="emit('close')" />
    <aside
      ref="drawerPanel"
      role="dialog"
      aria-modal="true"
      data-testid="group-members-panel"
      aria-labelledby="group-members-title"
      class="absolute right-0 top-0 flex h-full w-full max-w-[480px] flex-col border-l border-zinc-200 bg-white shadow-xl dark:border-zinc-800 dark:bg-zinc-900"
      @keydown="onKeydown"
    >
      <div class="flex items-start justify-between gap-3 border-b border-zinc-200 p-4 dark:border-zinc-800">
        <div class="min-w-0">
          <h2 id="group-members-title" class="font-display truncate text-lg font-bold">{{ group.name }}</h2>
          <div class="mt-1 flex flex-wrap items-center gap-2">
            <Badge :variant="group.type === 'SYSTEM' ? 'system' : 'custom'">{{ t(`groups.badges.${group.type}`) }}</Badge>
            <Badge :variant="group.status === 'ACTIVE' ? 'active' : 'blocked'">{{ t(`groups.badges.${group.status}`) }}</Badge>
            <span class="font-mono text-xs text-zinc-500">{{ group.code }}</span>
          </div>
        </div>
        <button
          type="button"
          :aria-label="t('common.actions.cancel')"
          class="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-xl text-zinc-600 focus-visible:outline-pulse dark:text-zinc-300"
          @click="emit('close')"
        >
          <X class="h-5 w-5" aria-hidden="true" />
        </button>
      </div>

      <div class="flex flex-1 flex-col gap-3 overflow-y-auto p-4">
        <label class="relative block text-sm">
          <span class="sr-only">{{ t('members.search') }}</span>
          <Search class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-zinc-400" aria-hidden="true" />
          <input
            v-model="search"
            type="search"
            name="member-search"
            autocomplete="off"
            :placeholder="t('members.search')"
            :aria-label="t('members.search')"
            class="h-7 w-full rounded-lg border border-zinc-300 bg-white pl-9 pr-3 text-[13px] focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
          />
        </label>

        <p v-if="actionError" role="alert" aria-live="assertive" class="rounded-xl border border-red-300 bg-red-50 p-3 text-sm text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ t(actionError) }}
        </p>

        <p class="text-sm text-zinc-500" aria-live="polite">
          {{ t('members.count', { count: store.membersTotal }) }}
        </p>

        <ul v-if="filteredMembers.length > 0" class="flex flex-col gap-2" :aria-label="t('members.title')">
          <li
            v-for="member in filteredMembers"
            :key="member.companyUserId"
            class="flex items-center gap-2 rounded-2xl border border-zinc-200 p-2.5 text-[13px] dark:border-zinc-800"
          >
            <span class="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-pulse font-semibold text-pulse-foreground" aria-hidden="true">
              {{ initialOf(member.userName) }}
            </span>
            <span class="min-w-0 flex-1">
              <span class="block truncate text-sm font-medium">{{ member.userName ?? '—' }}</span>
              <span class="block truncate text-xs text-zinc-500">{{ member.userEmail ?? '—' }}</span>
            </span>
            <button
              type="button"
              :data-testid="`remove-${member.companyUserId}`"
              :aria-label="`${t('members.remove')}: ${member.userName ?? member.companyUserId}`"
              class="inline-flex min-h-[32px] items-center justify-center rounded-lg px-1.5 text-[13px] text-red-600 hover:underline focus-visible:outline-pulse dark:text-red-400"
              @click="askRemove(member)"
            >
              {{ t('members.remove') }}
            </button>
          </li>
        </ul>
        <p v-else class="rounded-2xl border border-dashed border-zinc-300 p-6 text-sm text-zinc-500 dark:border-zinc-700">
          {{ t('members.empty') }}
        </p>

        <div class="mt-auto border-t border-zinc-200 pt-3 dark:border-zinc-800">
          <div class="flex flex-col gap-2">
            <span class="text-sm font-medium">{{ t('members.drawer.select') }}</span>
            <MemberSearchCombobox
              ref="comboboxRef"
              :exclude-ids="excludeIds"
              :disabled="isAdding"
              @select="onCandidateSelected"
            />
            <p v-if="selected" class="truncate text-sm text-zinc-600 dark:text-zinc-300" aria-live="polite">
              {{ selected.name ?? selected.email }}
            </p>
            <Button
              type="button"
              data-testid="add-member"
              class="min-h-[44px]"
              :disabled="isAdding || selected === null"
              :aria-busy="isAdding"
              :aria-label="t('members.drawer.addUser')"
              @click="addSelected"
            >
              <span class="inline-flex items-center gap-2">
                <UserPlus class="h-4 w-4" aria-hidden="true" />
                {{ isAdding ? t('members.drawer.adding') : t('members.drawer.addUser') }}
              </span>
            </Button>
          </div>
        </div>
      </div>
    </aside>
    <ConfirmDialog
      :open="pendingRemove !== null"
      :title="t('members.confirmRemoveTitle')"
      :message="t('members.confirmRemove', { name: pendingRemove?.userName ?? pendingRemove?.companyUserId ?? '' })"
      :confirm-label="t('members.remove')"
      :danger="true"
      :loading="isRemoving"
      @close="pendingRemove = null"
      @confirm="confirmRemove"
    />
  </div>
</template>
