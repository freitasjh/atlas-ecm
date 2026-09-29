<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Search } from 'lucide-vue-next'
import { GroupService } from '@/modules/groups/service/groupService'
import { MEMBER_SEARCH_MIN_CHARS, useMemberSearch } from '@/modules/groups/composables/useMemberSearch'
import type { CompanyUser } from '@/modules/users/model/user'

let listboxSeq = 0

const props = withDefaults(
  defineProps<{
    excludeIds?: string[]
    disabled?: boolean
    service?: GroupService
  }>(),
  { excludeIds: () => [], disabled: false, service: undefined },
)

const emit = defineEmits<{ (e: 'select', user: CompanyUser): void }>()

const { t } = useI18n()
const { query, candidates, rawCount, isSearching, searchError, clear } = useMemberSearch({
  excludeIds: () => props.excludeIds,
  ...(props.service !== undefined ? { service: props.service } : {}),
})

const isOpen = ref(false)
const activeIndex = ref(-1)
const inputRef = ref<HTMLInputElement | null>(null)
const listboxId = `member-candidates-${(listboxSeq += 1)}`

const showMinHint = computed(() => query.value.trim().length === 1)
const showNoResults = computed(
  () =>
    isOpen.value &&
    !isSearching.value &&
    searchError.value === null &&
    query.value.trim().length >= MEMBER_SEARCH_MIN_CHARS &&
    candidates.value.length === 0 &&
    rawCount.value === 0,
)
const showAllAdded = computed(
  () =>
    isOpen.value &&
    !isSearching.value &&
    searchError.value === null &&
    query.value.trim().length >= MEMBER_SEARCH_MIN_CHARS &&
    candidates.value.length === 0 &&
    rawCount.value > 0,
)

watch(query, (value) => {
  isOpen.value = value.trim().length >= 1
  activeIndex.value = -1
  if (value.trim().length === 0) isOpen.value = false
})

watch(candidates, () => {
  activeIndex.value = -1
  if (query.value.trim().length >= MEMBER_SEARCH_MIN_CHARS) isOpen.value = true
})

function closeListbox(): void {
  isOpen.value = false
  activeIndex.value = -1
}

function choose(user: CompanyUser): void {
  emit('select', user)
}

function onInputKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && isOpen.value) {
    event.stopPropagation()
    closeListbox()
    return
  }
  if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    event.preventDefault()
    if (candidates.value.length === 0) return
    isOpen.value = true
    if (event.key === 'ArrowDown') {
      activeIndex.value = activeIndex.value >= candidates.value.length - 1 ? 0 : activeIndex.value + 1
    } else {
      activeIndex.value = activeIndex.value <= 0 ? candidates.value.length - 1 : activeIndex.value - 1
    }
    void nextTick(() => {
      document.getElementById(`${listboxId}-option-${activeIndex.value}`)?.scrollIntoView({ block: 'nearest' })
    })
    return
  }
  if (event.key === 'Home' && candidates.value.length > 0) {
    event.preventDefault()
    activeIndex.value = 0
    return
  }
  if (event.key === 'End' && candidates.value.length > 0) {
    event.preventDefault()
    activeIndex.value = candidates.value.length - 1
    return
  }
  if (event.key === 'Enter' && activeIndex.value >= 0 && activeIndex.value < candidates.value.length) {
    event.preventDefault()
    const user = candidates.value[activeIndex.value]
    if (user) choose(user)
    return
  }
  if (event.key === 'Tab') closeListbox()
}

function onOptionClick(user: CompanyUser): void {
  choose(user)
}

function focus(): void {
  inputRef.value?.focus()
}

onBeforeUnmount(() => {
  closeListbox()
})

defineExpose({ clear, focus, query })
</script>

<template>
  <div class="flex flex-col gap-1">
    <div class="relative">
      <Search
        class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-zinc-400"
        aria-hidden="true"
      />
      <input
        ref="inputRef"
        v-model="query"
        type="search"
        name="member-combobox"
        autocomplete="off"
        role="combobox"
        :aria-expanded="isOpen"
        :aria-controls="listboxId"
        :aria-activedescendant="activeIndex >= 0 ? `${listboxId}-option-${activeIndex}` : undefined"
        aria-autocomplete="list"
        :placeholder="t('members.drawer.search')"
        :aria-label="t('members.drawer.search')"
        :disabled="disabled"
        class="min-h-[44px] w-full rounded-xl border border-zinc-300 bg-white py-2 pl-9 pr-3 text-sm focus-visible:outline-pulse dark:border-zinc-700 dark:bg-zinc-900"
        @keydown="onInputKeydown"
        @focus="query.trim().length >= 1 ? (isOpen = true) : undefined"
      />
      <ul
        v-if="isOpen && (isSearching || candidates.length > 0 || showNoResults || showAllAdded || showMinHint || searchError)"
        :id="listboxId"
        role="listbox"
        :aria-label="t('members.drawer.select')"
        class="absolute z-10 mt-1 max-h-60 w-full overflow-y-auto rounded-xl border border-zinc-200 bg-white shadow-lg dark:border-zinc-700 dark:bg-zinc-900"
      >
        <template v-if="isSearching">
          <li aria-hidden="true" class="flex flex-col gap-2 p-3" data-testid="member-skeleton">
            <span class="h-10 animate-pulse rounded-lg bg-zinc-200 dark:bg-zinc-800" />
            <span class="h-10 animate-pulse rounded-lg bg-zinc-200 dark:bg-zinc-800" />
            <span class="h-10 animate-pulse rounded-lg bg-zinc-200 dark:bg-zinc-800" />
          </li>
          <li role="presentation" class="sr-only" aria-live="polite">{{ t('common.actions.loading') }}</li>
        </template>
        <template v-else-if="searchError">
          <li role="alert" class="p-3 text-sm text-red-600 dark:text-red-400">{{ t('members.addError') }}</li>
        </template>
        <template v-else-if="showMinHint">
          <li role="presentation" class="p-3 text-sm text-zinc-500">{{ t('members.drawer.minLength') }}</li>
        </template>
        <template v-else-if="showAllAdded">
          <li role="presentation" class="p-3 text-sm text-zinc-500">{{ t('members.drawer.allAdded') }}</li>
        </template>
        <template v-else-if="showNoResults">
          <li role="presentation" class="p-3 text-sm text-zinc-500">{{ t('members.drawer.noResults') }}</li>
        </template>
        <template v-else>
          <li
            v-for="(user, index) in candidates"
            :id="`${listboxId}-option-${index}`"
            :key="user.id"
            role="option"
            :aria-selected="index === activeIndex"
            :data-testid="`candidate-${user.id}`"
            tabindex="-1"
            class="flex min-h-[44px] cursor-pointer items-center gap-3 px-3 py-2 text-sm hover:bg-zinc-100 focus-visible:outline-pulse dark:hover:bg-zinc-800"
            :class="index === activeIndex ? 'bg-zinc-100 dark:bg-zinc-800' : ''"
            @click="onOptionClick(user)"
            @mousemove="activeIndex = index"
          >
            <span
              class="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-pulse font-semibold text-pulse-foreground"
              aria-hidden="true"
            >
              {{ (user.name ?? '?').trim().charAt(0).toUpperCase() || '?' }}
            </span>
            <span class="min-w-0 flex-1">
              <span class="block truncate font-medium">{{ user.name ?? '—' }}</span>
              <span class="block truncate text-xs text-zinc-500">{{ user.email ?? '—' }}</span>
            </span>
          </li>
        </template>
      </ul>
    </div>
  </div>
</template>
