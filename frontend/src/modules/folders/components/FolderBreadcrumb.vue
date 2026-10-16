<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ArrowLeft, ChevronRight } from 'lucide-vue-next'
import { breadcrumbOverflow, type Folder } from '@/modules/folders/model/folder'

const props = withDefaults(defineProps<{ trail: Folder[]; loading?: boolean }>(), { loading: false })
const emit = defineEmits<{ (e: 'navigate', id: string | null): void }>()

const { t } = useI18n()

const visible = computed<Folder[]>(() => breadcrumbOverflow(props.trail))
const currentId = computed(() => (props.trail.length > 0 ? (props.trail[props.trail.length - 1] as Folder).id : null))
const isAtRoot = computed(() => props.trail.length === 0)
const parent = computed<Folder | null>(() =>
  props.trail.length >= 2 ? (props.trail[props.trail.length - 2] as Folder) : null,
)
/**
 * ADR-025 / G8: the label of a crumb is `displayName ?? name`. The personal folder's physical
 * `name` carries the uniqueness suffix (`displayName + ' · ' + companyUserId`) and is never shown;
 * the API publishes the fixed `displayName` for the personal area.
 */
function label(item: Folder): string {
  return item.displayName ?? item.name
}

const parentName = computed(() => (parent.value ? label(parent.value) : t('folders.breadcrumb.root')))

function goRoot(): void {
  emit('navigate', null)
}

function goParent(): void {
  emit('navigate', parent.value ? parent.value.id : null)
}
</script>

<template>
  <nav :aria-label="t('folders.breadcrumb.label')" class="flex min-h-[40px] items-center md:min-h-[32px]">
    <div v-if="loading" data-testid="breadcrumb-loading" role="status" :aria-label="t('common.actions.loading')" class="h-5 w-40 animate-pulse rounded-lg bg-zinc-200 dark:bg-zinc-800" />
    <button
      v-else-if="!isAtRoot"
      type="button"
      data-testid="crumb-back"
      :aria-label="t('drive.breadcrumb.back', { name: parentName })"
      class="inline-flex min-h-[40px] items-center gap-1 rounded-lg px-2 text-[13px] font-medium text-zinc-700 hover:underline focus-visible:outline-pulse md:hidden dark:text-zinc-200"
      @click="goParent"
    >
      <ArrowLeft class="h-4 w-4" aria-hidden="true" />
      {{ parentName }}
    </button>
    <ol v-if="!loading" class="hidden flex-wrap items-center gap-1 text-[13px] md:flex">
      <li class="flex items-center gap-1">
        <button
          v-if="!isAtRoot"
          type="button"
          data-testid="crumb-root"
          class="min-h-[32px] rounded-lg px-2 text-zinc-600 hover:underline focus-visible:outline-pulse dark:text-zinc-300"
          @click="goRoot"
        >
          {{ t('folders.breadcrumb.root') }}
        </button>
        <span v-else aria-current="page" class="min-h-[32px] px-2 py-1 font-semibold">{{ t('folders.breadcrumb.root') }}</span>
      </li>
      <li v-for="(item, index) in visible" :key="`${item.id}-${index}`" class="flex items-center gap-1">
        <ChevronRight class="h-4 w-4 text-zinc-400" aria-hidden="true" />
        <span v-if="item.id === 'ellipsis'" aria-hidden="true" class="px-1 text-zinc-500">…</span>
        <button
          v-else-if="item.id !== currentId"
          type="button"
          :data-testid="`crumb-${item.id}`"
          class="min-h-[32px] rounded-lg px-2 text-zinc-600 hover:underline focus-visible:outline-pulse dark:text-zinc-300"
          @click="emit('navigate', item.id)"
        >
          {{ label(item) }}
        </button>
        <span v-else aria-current="page" class="min-h-[32px] px-2 py-1 font-semibold">{{ label(item) }}</span>
      </li>
    </ol>
  </nav>
</template>
