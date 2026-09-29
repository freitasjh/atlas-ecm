<script setup lang="ts">
import { computed, ref, toRef, watch } from 'vue'
import { useFocusTrap } from '@/composables/useFocusTrap'
import { useI18n } from 'vue-i18n'
import { Download, History, RotateCcw, X } from 'lucide-vue-next'
import Badge from '@/components/ui/Badge.vue'
import Button from '@/components/ui/Button.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import { useDocumentService } from '@/modules/documents/service/documentService'
import { shortHash, type DocumentVersion } from '@/modules/documents/model/document'

const props = withDefaults(
  defineProps<{ open: boolean; documentId: string; archived?: boolean; versions?: DocumentVersion[]; loading?: boolean }>(),
  { archived: false, versions: () => [], loading: false },
)
const emit = defineEmits<{ (e: 'close'): void; (e: 'restored', version: DocumentVersion): void }>()

const { t } = useI18n()
const service = useDocumentService()

const restoreTarget = ref<DocumentVersion | null>(null)
const isRestoring = ref(false)
const isDownloading = ref<string | null>(null)
const actionError = ref('')
const actionInfo = ref('')
const etags = ref<Record<number, string>>({})
const drawerPanel = ref<HTMLElement | null>(null)

const { onKeydown } = useFocusTrap(() => drawerPanel.value, toRef(props, 'open'), {
  onEscape: () => {
    if (restoreTarget.value === null) emit('close')
  },
})

const sorted = computed(() => [...props.versions].sort((a, b) => b.version - a.version))

const locked = computed(() => props.archived)

function formatSize(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
  return `${(bytes / 1024).toFixed(1)} KB`
}

function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  try {
    return new Date(value).toLocaleString()
  } catch {
    return String(value)
  }
}

function askRestore(version: DocumentVersion): void {
  if (locked.value) return
  restoreTarget.value = version
}

async function confirmRestore(): Promise<void> {
  if (!restoreTarget.value) return
  isRestoring.value = true
  actionError.value = ''
  actionInfo.value = ''
  try {
    const restored = await service.restore(props.documentId, restoreTarget.value.version)
    restoreTarget.value = null
    actionInfo.value = 'documents.versions.restored'
    emit('restored', restored)
  } catch {
    actionError.value = 'documents.versions.restoreError'
  } finally {
    isRestoring.value = false
  }
}

async function download(version: DocumentVersion): Promise<void> {
  if (locked.value) return
  isDownloading.value = `v${version.version}`
  actionError.value = ''
  try {
    const result = await service.download(props.documentId, version.version, etags.value[version.version])
    if (result.notModified) {
      actionInfo.value = 'documents.versions.restored'
      return
    }
    if (result.etag) etags.value = { ...etags.value, [version.version]: result.etag }
    if (result.blob) {
      const url = URL.createObjectURL(result.blob)
      const link = document.createElement('a')
      link.href = url
      link.download = `document-v${version.version}`
      link.click()
      URL.revokeObjectURL(url)
    }
  } catch {
    actionError.value = 'documents.versions.restoreError'
  } finally {
    isDownloading.value = null
  }
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      actionError.value = ''
      actionInfo.value = ''
      restoreTarget.value = null
    }
  },
)
</script>

<template>
  <div v-if="open" class="fixed inset-0 z-50" role="presentation">
    <div class="absolute inset-0 bg-black/40" aria-hidden="true" @click="emit('close')" />
    <aside
      ref="drawerPanel"
      role="dialog"
      aria-modal="true"
      data-testid="versions-drawer-panel"
      aria-labelledby="versions-drawer-title"
      tabindex="-1"
      class="absolute right-0 top-0 flex h-full w-full max-w-[480px] flex-col border-l border-zinc-200 bg-white shadow-xl focus-visible:outline-pulse dark:border-zinc-800 dark:bg-zinc-900"
      @keydown="onKeydown"
    >
      <div class="flex items-center gap-2 border-b border-zinc-200 p-4 dark:border-zinc-800">
        <History class="h-5 w-5 text-pulse" aria-hidden="true" />
        <h2 id="versions-drawer-title" class="font-display text-lg font-bold">{{ t('documents.versions.title') }}</h2>
        <button
          type="button"
          :aria-label="t('common.actions.cancel')"
          class="ml-auto inline-flex min-h-[44px] min-w-[44px] items-center justify-center rounded-xl text-zinc-500 focus-visible:outline-pulse"
          @click="emit('close')"
        >
          <X class="h-5 w-5" aria-hidden="true" />
        </button>
      </div>

      <p v-if="locked" role="note" class="m-4 rounded-xl border border-amber-300 bg-amber-50 p-3 text-sm text-amber-800 dark:border-amber-800 dark:bg-amber-950 dark:text-amber-200">
        {{ t('documents.versions.archivedLocked') }}
      </p>

      <div class="flex-1 overflow-y-auto p-4">
        <p v-if="loading" class="text-sm text-zinc-500" aria-live="polite">{{ t('common.actions.loading') }}</p>
        <p v-else-if="sorted.length === 0" class="text-sm text-zinc-500">{{ t('documents.versions.empty') }}</p>
        <ol v-else class="flex flex-col gap-3">
          <li v-for="version in sorted" :key="version.version" class="rounded-2xl border border-zinc-200 p-3 dark:border-zinc-800">
            <div class="flex flex-wrap items-center gap-2">
              <Badge variant="custom">v{{ version.version }}</Badge>
              <Badge v-if="version.current" variant="active">{{ t('documents.versions.current') }}</Badge>
              <span class="ml-auto font-mono text-xs text-zinc-500" :title="version.contentHash">{{ shortHash(version.contentHash) }}</span>
            </div>
            <dl class="mt-2 grid grid-cols-2 gap-1 text-xs text-zinc-500">
              <div><dt class="sr-only">size</dt><dd>{{ formatSize(version.sizeBytes) }}</dd></div>
              <div><dt class="sr-only">mime</dt><dd class="truncate">{{ version.mimeType }}</dd></div>
              <div><dt class="sr-only">by</dt><dd class="truncate">{{ version.createdBy ?? '—' }}</dd></div>
              <div><dt class="sr-only">at</dt><dd>{{ formatDate(version.createdAt) }}</dd></div>
            </dl>
            <p v-if="version.comment" class="mt-1 text-xs text-zinc-500">{{ version.comment }}</p>
            <div class="mt-2 flex flex-wrap gap-2">
              <Button
                type="button"
                variant="ghost"
                size="xs"
                :disabled="locked || isDownloading !== null"
                :title="locked ? t('documents.versions.archivedLocked') : t('documents.versions.download')"
                :aria-label="`${t('documents.versions.download')}: v${version.version}`"
                @click="download(version)"
              >
                <span class="inline-flex items-center gap-1">
                  <Download class="h-4 w-4" aria-hidden="true" />
                  {{ t('documents.versions.download') }}
                </span>
              </Button>
              <Button
                type="button"
                variant="ghost"
                size="xs"
                :disabled="locked || isRestoring"
                :title="locked ? t('documents.versions.archivedLocked') : t('documents.versions.restore')"
                :aria-label="`${t('documents.versions.restore')}: v${version.version}`"
                @click="askRestore(version)"
              >
                <span class="inline-flex items-center gap-1">
                  <RotateCcw class="h-4 w-4" aria-hidden="true" />
                  {{ t('documents.versions.restore') }}
                </span>
              </Button>
            </div>
          </li>
        </ol>
        <p v-if="actionInfo" role="status" class="mt-2 rounded-xl border border-cyan-300 bg-cyan-50 p-2.5 text-[13px] text-cyan-800 dark:border-cyan-800 dark:bg-cyan-950 dark:text-cyan-200">
          {{ t(actionInfo) }}
        </p>
        <p v-if="actionError" role="alert" class="mt-2 rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
          {{ t(actionError) }}
        </p>
      </div>

      <ConfirmDialog
        :open="restoreTarget !== null"
        :title="t('documents.versions.restoreTitle')"
        :message="t('documents.versions.restoreConfirm', { version: restoreTarget?.version ?? '' })"
        :confirm-label="t('documents.versions.restore')"
        :danger="true"
        :loading="isRestoring"
        @close="restoreTarget = null"
        @confirm="confirmRestore"
      />
    </aside>
  </div>
</template>
