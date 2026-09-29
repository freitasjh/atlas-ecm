<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRoute, useRouter } from 'vue-router'
import { FileText, FolderPlus, Move, Pencil, Trash2 } from 'lucide-vue-next'
import Button from '@/components/ui/Button.vue'
import Card from '@/components/ui/Card.vue'
import BaseDataTable, { type DataTableColumn } from '@/components/ui/BaseDataTable.vue'
import { useToast } from '@/composables/useToast'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import { useFolderService } from '@/modules/folders/service/folderService'
import FolderTreeView from '@/modules/folders/components/FolderTreeView.vue'
import FolderBreadcrumb from '@/modules/folders/components/FolderBreadcrumb.vue'
import FolderFormModal from '@/modules/folders/components/FolderFormModal.vue'
import FolderMoveDrawer from '@/modules/folders/components/FolderMoveDrawer.vue'
import FolderDeleteModal from '@/modules/folders/components/FolderDeleteModal.vue'
import { isRoot } from '@/modules/folders/model/folder'
import type { DocumentPage } from '@/modules/documents/model/document'
import { emptyDocumentPage } from '@/modules/documents/model/document'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const store = useFolderStore()
const service = useFolderService()
const toast = useToast()

const formOpen = ref(false)
const formParentId = ref<string | null>(null)
const renaming = ref(false)
const moveOpen = ref(false)
const deleteOpen = ref(false)
const deleteConflict = ref(false)
const folderDocs = ref<DocumentPage>(emptyDocumentPage())
const docsLoading = ref(false)

const selectedId = computed(() => (route.params.id as string | undefined) ?? store.current?.id ?? null)
const current = computed(() => store.current)
const canRename = computed(() => current.value !== null && !isRoot(current.value))

const docColumns = computed<DataTableColumn[]>(() => [
  { key: 'title', label: t('documents.list.columns.title') },
  { key: 'updatedAt', label: t('documents.list.columns.updatedAt') },
])

const docRows = computed<Record<string, unknown>[]>(() =>
  folderDocs.value.content.map((doc) => ({ ...doc, updatedAt: doc.updatedAt ?? '—' })),
)

async function loadDocs(id: string): Promise<void> {
  docsLoading.value = true
  try {
    folderDocs.value = await service.documents(id, 0, 20)
  } catch {
    folderDocs.value = emptyDocumentPage()
  } finally {
    docsLoading.value = false
  }
}

async function selectFolder(id: string | null): Promise<void> {
  if (id === null) {
    await router.push({ name: 'drive' })
    return
  }
  if (id === route.params.id) return
  await router.push({ name: 'drive-detail', params: { id } })
}

async function syncFromRoute(): Promise<void> {
  const id = route.params.id as string | undefined
  if (id) {
    await store.select(id)
    await loadDocs(id)
  } else {
    store.clearSelection()
    folderDocs.value = emptyDocumentPage()
  }
}

onMounted(() => {
  void syncFromRoute()
})

watch(
  () => route.params.id,
  () => {
    void syncFromRoute()
  },
)

function openCreate(): void {
  formParentId.value = selectedId.value
  renaming.value = false
  formOpen.value = true
}

function openRename(): void {
  renaming.value = true
  formOpen.value = true
}

function onSaved(): void {
  formOpen.value = false
  toast.push(t('folders.form.saved'), 'success')
  if (selectedId.value) void store.select(selectedId.value)
}

function onMoved(): void {
  moveOpen.value = false
  toast.push(t('folders.move.moved'), 'success')
}

function onMoveNoop(): void {
  moveOpen.value = false
  toast.push(t('folders.move.noop'), 'info')
}

function onDeleted(): void {
  deleteOpen.value = false
  deleteConflict.value = false
  toast.push(t('folders.delete.deleted'), 'success')
  void router.push({ name: 'drive' })
}

async function onDelete409(): Promise<void> {
  deleteConflict.value = true
}
</script>

<template>
  <section data-testid="folders-layout" class="flex flex-col gap-2" :aria-label="t('folders.title')">
    <h1 class="sr-only">{{ t('folders.title') }}</h1>
    <div class="flex h-[52px] items-center gap-2">
      <span class="truncate text-[13px] font-semibold">{{ t('folders.title') }}</span>
      <span class="flex-1" aria-hidden="true" />
      <Button data-testid="folders-new" :aria-label="t('folders.actions.create')" @click="openCreate">
        <FolderPlus class="h-4 w-4" aria-hidden="true" />
        {{ t('folders.actions.create') }}
      </Button>
    </div>

    <FolderBreadcrumb :trail="store.breadcrumb" :loading="store.isLoading && store.breadcrumb.length === 0" @navigate="selectFolder" />

    <div class="grid gap-2 lg:grid-cols-[320px_1fr]">
      <Card class="p-2">
        <FolderTreeView :selected-id="selectedId" @select="selectFolder" @create="openCreate" />
      </Card>

      <Card class="p-2.5">
        <div v-if="!current" class="flex flex-col items-center gap-2 py-10 text-center">
          <FileText class="h-8 w-8 text-zinc-400" aria-hidden="true" />
          <p class="text-[13px] font-semibold">{{ t('folders.detail.selectHint') }}</p>
          <p class="text-xs text-zinc-500">{{ t('folders.detail.selectBody') }}</p>
        </div>

        <div v-else class="flex flex-col gap-2">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <h2 class="truncate text-[13px] font-semibold">{{ current.name }}</h2>
            <div class="flex flex-wrap gap-1.5">
              <Button v-if="canRename" variant="ghost" size="xs" :aria-label="t('folders.actions.rename')" @click="openRename">
                <Pencil class="h-3.5 w-3.5" aria-hidden="true" />
                {{ t('folders.actions.rename') }}
              </Button>
              <Button v-if="canRename" variant="ghost" size="xs" :aria-label="t('folders.actions.move')" @click="moveOpen = true">
                <Move class="h-3.5 w-3.5" aria-hidden="true" />
                {{ t('folders.actions.move') }}
              </Button>
              <Button v-if="canRename" variant="ghost" size="xs" :aria-label="t('folders.actions.delete')" @click="deleteOpen = true">
                <Trash2 class="h-3.5 w-3.5" aria-hidden="true" />
                {{ t('folders.actions.delete') }}
              </Button>
            </div>
          </div>

          <p v-if="docsLoading" role="status" class="text-[13px] text-zinc-500">
            {{ t('common.table.loadingData') }}
          </p>
          <p data-testid="folders-doc-count" class="text-[13px] text-zinc-500" aria-live="polite">
            {{ t('browse.resultsLabel', { count: folderDocs.totalElements }) }}
          </p>
          <BaseDataTable
            :columns="docColumns"
            :rows="docRows"
            :loading="docsLoading"
            density="compact"
            :empty-message="t('folders.detail.noDocuments')"
            :empty-title="t('folders.detail.noDocuments')"
            :global-filter-fields="['title']"
          >
            <template #cell:title="{ value }">
              <span class="inline-flex min-w-0 items-center gap-2">
                <FileText class="h-4 w-4 shrink-0 text-zinc-400" aria-hidden="true" />
                <span class="truncate text-[13px]">{{ value }}</span>
              </span>
            </template>
          </BaseDataTable>
        </div>
      </Card>
    </div>

    <FolderFormModal
      :open="formOpen"
      :editing="renaming ? current : null"
      :parent-id="renaming ? null : formParentId"
      @close="formOpen = false"
      @saved="onSaved"
    />
    <FolderMoveDrawer
      v-if="current"
      :open="moveOpen"
      :folder-id="current.id"
      :folder-name="current.name"
      :current-parent-id="current.parentId"
      @close="moveOpen = false"
      @moved="onMoved"
      @noop="onMoveNoop"
    />
    <FolderDeleteModal
      v-if="current"
      :open="deleteOpen"
      :folder-id="current.id"
      :folder-name="current.name"
      :child-count="store.children.totalElements"
      :document-count="folderDocs.totalElements"
      :server-conflict="deleteConflict"
      @close="deleteOpen = false"
      @deleted="onDeleted"
      @move-docs="onDelete409"
    />
  </section>
</template>
