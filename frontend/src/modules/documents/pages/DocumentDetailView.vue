<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Download, History, Pencil, Trash2 } from 'lucide-vue-next'
import Card from '@/components/ui/Card.vue'
import Button from '@/components/ui/Button.vue'
import Badge from '@/components/ui/Badge.vue'
import ConfirmDialog from '@/components/ui/ConfirmDialog.vue'
import DocumentFormModal from '@/modules/documents/components/DocumentFormModal.vue'
import VersionsDrawer from '@/modules/documents/components/VersionsDrawer.vue'
import { useDocumentStore } from '@/modules/documents/store/useDocumentStore'
import { metadataTop3 } from '@/modules/documents/model/document'
import { useDocumentService } from '@/modules/documents/service/documentService'

const props = defineProps<{ id: string }>()

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const store = useDocumentStore()
const service = useDocumentService()

const drawerOpen = ref(false)
const editOpen = ref(false)
const deleteOpen = ref(false)
const isDeleting = ref(false)
const isDownloading = ref(false)
const actionError = ref<string | null>(null)
const actionInfo = ref<string | null>(null)

const currentDoc = computed(() => store.current)
const isArchived = computed(() => currentDoc.value?.status === 'ARCHIVED')

const metadataEntries = computed(() => metadataTop3(currentDoc.value?.metadata ?? null))

const backTarget = computed(() => {
  const from = route.query.from
  const candidate = Array.isArray(from) ? from[0] : from
  if (typeof candidate === 'string' && candidate.startsWith('/drive')) return candidate
  return '/drive'
})

function statusVariant(status: unknown): 'active' | 'blocked' | 'system' {
  if (status === 'PUBLISHED') return 'active'
  if (status === 'ARCHIVED') return 'blocked'
  return 'system'
}

async function reload(): Promise<void> {
  await store.loadById(props.id)
  await store.fetchVersions(props.id)
}

async function changeStatus(to: 'PUBLISHED' | 'ARCHIVED'): Promise<void> {
  actionError.value = null
  actionInfo.value = null
  const updated = await store.changeStatus(props.id, to)
  if (!updated) actionError.value = store.error ? `documents.errors.${store.error}` : 'documents.list.actionError'
}

async function downloadCurrent(): Promise<void> {
  isDownloading.value = true
  actionError.value = null
  try {
    const result = await service.download(props.id, undefined)
    if (result.blob) {
      const url = URL.createObjectURL(result.blob)
      const link = document.createElement('a')
      link.href = url
      link.download = `${store.current?.title ?? 'document'}-v${store.current?.currentVersion ?? 1}`
      link.click()
      URL.revokeObjectURL(url)
    }
  } catch {
    actionError.value = 'documents.list.actionError'
  } finally {
    isDownloading.value = false
  }
}

async function confirmDelete(): Promise<void> {
  isDeleting.value = true
  actionError.value = null
  const ok = await store.removeDocument(props.id, store.current?.status !== 'DRAFT')
  isDeleting.value = false
  if (!ok) {
    actionError.value = store.error ? `documents.errors.${store.error}` : 'documents.list.actionError'
    return
  }
  deleteOpen.value = false
  await router.push(backTarget.value)
}

async function onRestored(): Promise<void> {
  actionInfo.value = 'documents.versions.restored'
  await reload()
}

async function onSaved(): Promise<void> {
  editOpen.value = false
  await reload()
}

function goBack(): void {
  void router.push(backTarget.value)
}

onMounted(() => {
  void reload()
})
</script>

<template>
  <section class="flex flex-col gap-2" :aria-label="t('documents.title')">
    <h1 class="sr-only">{{ t('documents.title') }}</h1>
    <div class="flex h-8 items-center gap-2">
      <Button variant="ghost" size="xs" type="button" :aria-label="t('documents.detail.back')" @click="goBack">
        <ArrowLeft class="h-3.5 w-3.5" aria-hidden="true" />
        {{ t('documents.detail.back') }}
      </Button>
    </div>

    <p v-if="store.error && !currentDoc" role="alert" class="rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
      {{ t('documents.list.loadError') }}
      <button type="button" class="underline focus-visible:outline-pulse" @click="reload">{{ t('common.actions.retry') }}</button>
    </p>

    <Card v-if="currentDoc">
      <div class="flex flex-wrap items-start justify-between gap-2">
        <div class="min-w-0">
          <h2 class="truncate text-lg font-bold">{{ currentDoc.title }}</h2>
          <p v-if="currentDoc.description" class="mt-0.5 text-[13px] text-zinc-500">{{ currentDoc.description }}</p>
          <div class="mt-1.5 flex flex-wrap items-center gap-1.5">
            <Badge :variant="statusVariant(currentDoc.status)">{{ t(`documents.status.${currentDoc.status}`) }}</Badge>
            <Badge v-if="currentDoc.typeCode" variant="custom">{{ currentDoc.typeCode }}</Badge>
            <span class="font-mono text-xs text-zinc-500">v{{ currentDoc.currentVersion }}</span>
          </div>
        </div>
        <div class="flex flex-wrap gap-1.5">
          <Button type="button" variant="ghost" size="xs" :aria-label="t('documents.detail.openVersions')" @click="drawerOpen = true">
            <History class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('documents.detail.openVersions') }}
          </Button>
          <Button type="button" variant="ghost" size="xs" :disabled="isDownloading" :aria-label="t('documents.detail.download')" @click="downloadCurrent">
            <Download class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('documents.detail.download') }}
          </Button>
          <Button type="button" variant="ghost" size="xs" :disabled="isArchived" :title="isArchived ? t('documents.versions.archivedLocked') : t('common.actions.edit')" :aria-label="t('common.actions.edit')" @click="editOpen = true">
            <Pencil class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('common.actions.edit') }}
          </Button>
          <Button type="button" variant="ghost" size="xs" class="text-red-600 dark:text-red-400" :aria-label="t('documents.list.delete')" @click="deleteOpen = true">
            <Trash2 class="h-3.5 w-3.5" aria-hidden="true" />
            {{ t('documents.list.delete') }}
          </Button>
        </div>
      </div>

      <div class="mt-2 flex flex-wrap gap-2">
        <Button v-if="currentDoc.status === 'DRAFT'" type="button" :disabled="store.isLoading" @click="changeStatus('PUBLISHED')">
          {{ t('documents.detail.publish') }}
        </Button>
        <Button v-if="currentDoc.status === 'PUBLISHED'" type="button" variant="ghost" size="sm" :disabled="store.isLoading" @click="changeStatus('ARCHIVED')">
          {{ t('documents.detail.archive') }}
        </Button>
      </div>

      <div class="mt-2.5">
        <h3 class="text-[13px] font-semibold">{{ t('documents.detail.metadataTitle') }}</h3>
        <ul v-if="metadataEntries.length > 0" class="mt-1.5 flex flex-wrap gap-1">
          <li v-for="entry in metadataEntries" :key="entry.key">
            <Badge variant="system">{{ entry.key }}: {{ entry.value }}</Badge>
          </li>
        </ul>
        <p v-else class="mt-1 text-[13px] text-zinc-500">{{ t('documents.detail.noMetadata') }}</p>
      </div>

      <p v-if="actionInfo" role="status" class="mt-2 rounded-xl border border-cyan-300 bg-cyan-50 p-2.5 text-[13px] text-cyan-800 dark:border-cyan-800 dark:bg-cyan-950 dark:text-cyan-200">
        {{ t(actionInfo) }}
      </p>
      <p v-if="actionError" role="alert" class="mt-2 rounded-xl border border-red-300 bg-red-50 p-2.5 text-[13px] text-red-700 dark:border-red-800 dark:bg-red-950">
        {{ t(actionError) }}
      </p>
    </Card>

    <VersionsDrawer
      :open="drawerOpen"
      :document-id="props.id"
      :archived="isArchived"
      :versions="store.versions"
      :loading="store.isLoading"
      @close="drawerOpen = false"
      @restored="onRestored"
    />
    <DocumentFormModal :open="editOpen" :editing="currentDoc" @close="editOpen = false" @saved="onSaved" />
    <ConfirmDialog
      :open="deleteOpen"
      :title="t('documents.list.delete')"
      :message="t('documents.detail.deleteConfirm', { title: currentDoc?.title ?? '' })"
      :confirm-label="t('documents.list.delete')"
      :danger="true"
      :loading="isDeleting"
      @close="deleteOpen = false"
      @confirm="confirmDelete"
    />
  </section>
</template>
