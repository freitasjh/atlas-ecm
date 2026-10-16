import { computed, onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import { useDocumentService } from '@/modules/documents/service/documentService'
import { useToast } from '@/composables/useToast'
import type { Folder } from '@/modules/folders/model/folder'
import type { DriveEntry } from '@/modules/drive/composables/useDriveBrowse'
import { toDriveEntry } from '@/modules/drive/composables/useDriveBrowse'

import type { Router } from 'vue-router'

interface DriveLike {
  currentId: { value: string | null }
  folders: { value: { content: Folder[] } }
  reload: () => Promise<void>
}

interface RouterLike {
  push: Router['push']
}

export function useDriveActions(drive: DriveLike, router: RouterLike) {
  const { t } = useI18n()
  const folderStore = useFolderStore()
  const documentService = useDocumentService()
  const toast = useToast()

  const folderModalOpen = ref(false)
  const renamingFolder = ref<Folder | null>(null)
  const deleteFolder = ref<DriveEntry | null>(null)
  const uploadOpen = ref(false)
  const droppedFile = ref<File | null>(null)
  const deleteDoc = ref<DriveEntry | null>(null)
  const isDeleting = ref(false)
  const actionError = ref<string | null>(null)
  const overlay = ref<string | null>(null)
  const openMenuId = ref<string | null>(null)
  const menuAnchor = ref<{ x: number; y: number } | null>(null)
  const menuTrigger = ref<HTMLElement | null>(null)
  const MENU_WIDTH = 224
  const MENU_GAP = 4

  function placeMenu(trigger: HTMLElement): void {
    const rect = trigger.getBoundingClientRect()
    const menuEl = typeof document !== 'undefined' ? document.querySelector('[role="menu"]') as HTMLElement | null : null
    const menuHeight = menuEl ? menuEl.offsetHeight : 180
    const maxLeft = Math.max(window.innerWidth - MENU_WIDTH - 8, 8)
    const left = Math.min(Math.max(rect.right - MENU_WIDTH, 8), maxLeft)
    let top = rect.bottom + MENU_GAP
    if (top + menuHeight > window.innerHeight - 8) {
      top = Math.max(rect.top - menuHeight - MENU_GAP, 8)
    }
    menuAnchor.value = { x: left, y: top }
  }

  function repositionMenu(): void {
    if (!openMenuId.value || !menuTrigger.value) return
    if (!menuTrigger.value.isConnected) {
      closeMenu()
      return
    }
    placeMenu(menuTrigger.value)
  }

  function onDocumentPointerDown(event: PointerEvent): void {
    if (!openMenuId.value) return
    const target = event.target as HTMLElement | null
    if (!target) return
    if (menuTrigger.value && (menuTrigger.value === target || menuTrigger.value.contains(target))) return
    const menuEl = typeof document !== 'undefined' ? document.querySelector('[role="menu"]') : null
    if (menuEl && (menuEl === target || menuEl.contains(target))) return
    closeMenu()
  }

  function onDocumentKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape' && openMenuId.value) {
      closeMenu(true)
    }
  }

  function onScrollResize(): void {
    repositionMenu()
  }

  watch(openMenuId, (open) => {
    if (typeof document === 'undefined') return
    if (open) {
      document.addEventListener('pointerdown', onDocumentPointerDown, true)
      document.addEventListener('keydown', onDocumentKeydown, true)
      window.addEventListener('scroll', onScrollResize, true)
      window.addEventListener('resize', onScrollResize)
    } else {
      document.removeEventListener('pointerdown', onDocumentPointerDown, true)
      document.removeEventListener('keydown', onDocumentKeydown, true)
      window.removeEventListener('scroll', onScrollResize, true)
      window.removeEventListener('resize', onScrollResize)
    }
  })

  onUnmounted(() => {
    if (typeof document === 'undefined') return
    document.removeEventListener('pointerdown', onDocumentPointerDown, true)
    document.removeEventListener('keydown', onDocumentKeydown, true)
    window.removeEventListener('scroll', onScrollResize, true)
    window.removeEventListener('resize', onScrollResize)
  })
  const menuStyle = computed(() => {
    if (menuAnchor.value) {
      return { position: 'fixed' as const, left: `${menuAnchor.value.x}px`, top: `${menuAnchor.value.y}px` }
    }
    return { position: 'fixed' as const, right: '16px', top: '160px' }
  })

  function toggleMenu(id: string, event?: MouseEvent): void {
    if (openMenuId.value === id) {
      closeMenu(true)
      return
    }
    openMenuId.value = id
    const target = (event?.currentTarget ?? null) as HTMLElement | null
    if (target) {
      menuTrigger.value = target
      placeMenu(target)
    } else {
      menuTrigger.value = null
      menuAnchor.value = null
    }
  }

  function closeMenu(returnFocus = false): void {
    openMenuId.value = null
    menuAnchor.value = null
    if (returnFocus && menuTrigger.value && menuTrigger.value.isConnected) {
      menuTrigger.value.focus()
    }
    menuTrigger.value = null
  }

  function onMenuKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape') closeMenu(true)
  }

  function openCreateFolder(): void {
    renamingFolder.value = null
    folderModalOpen.value = true
  }

  async function openRename(entry: DriveEntry): Promise<void> {
    closeMenu()
    if (entry.kind !== 'folder') return
    const local = drive.folders.value.content.find((item) => item.id === entry.id) ?? null
    renamingFolder.value = local
    folderModalOpen.value = true
  }

  async function openRenameRow(row: Record<string, unknown>): Promise<void> {
    const entry = toDriveEntry(row)
    if (entry) await openRename(entry)
  }

  async function withOverlay(key: string, task: () => Promise<void>): Promise<void> {
    overlay.value = t(key)
    try {
      await task()
    } finally {
      overlay.value = null
    }
  }

  /**
   * REQ-A-09: creating and renaming a folder are not uploads. Sharing `drive.uploaded` here told the
   * user a folder had been "uploaded", which is a different operation on a different resource.
   */
  async function onFolderSaved(): Promise<void> {
    const wasRename = renamingFolder.value !== null
    folderModalOpen.value = false
    renamingFolder.value = null
    await withOverlay('drive.uploading', () => drive.reload())
    toast.push(t(wasRename ? 'drive.folderRenamed' : 'drive.folderCreated'), 'success')
  }

  function askDeleteFolder(entry: DriveEntry): void {
    closeMenu()
    deleteFolder.value = entry
  }

  function askDeleteFolderRow(row: Record<string, unknown>): void {
    const entry = toDriveEntry(row)
    if (entry && entry.kind === 'folder') askDeleteFolder(entry)
  }

  async function onFolderDeleted(): Promise<void> {
    deleteFolder.value = null
    await withOverlay('drive.uploading', () => drive.reload())
    toast.push(t('drive.deletedFolder'), 'success')
  }

  function openUpload(): void {
    if (drive.currentId.value) folderStore.lastVisitedId = drive.currentId.value
    uploadOpen.value = true
  }

  async function onDocSaved(): Promise<void> {
    uploadOpen.value = false
    droppedFile.value = null
    await withOverlay('drive.uploading', () => drive.reload())
    toast.push(t('drive.uploaded'), 'success')
  }

  function onUploadClosed(): void {
    uploadOpen.value = false
    droppedFile.value = null
  }

  function askDeleteDoc(entry: DriveEntry): void {
    closeMenu()
    deleteDoc.value = entry
  }

  function askDeleteDocRow(row: Record<string, unknown>): void {
    const entry = toDriveEntry(row)
    if (entry && entry.kind === 'document') askDeleteDoc(entry)
  }

  async function confirmDeleteDoc(): Promise<void> {
    if (!deleteDoc.value) return
    isDeleting.value = true
    actionError.value = null
    const target = deleteDoc.value
    try {
      await documentService.remove(target.id)
      deleteDoc.value = null
      toast.push(t('drive.deletedDocument'), 'success')
      await drive.reload()
    } catch {
      actionError.value = 'drive.actionError'
    } finally {
      isDeleting.value = false
    }
  }

  async function downloadDoc(entry: DriveEntry): Promise<void> {
    closeMenu()
    actionError.value = null
    try {
      const result = await documentService.download(entry.id)
      if (result.blob) {
        const url = URL.createObjectURL(result.blob)
        const anchor = document.createElement('a')
        anchor.href = url
        anchor.download = entry.name
        document.body.appendChild(anchor)
        anchor.click()
        anchor.remove()
        URL.revokeObjectURL(url)
      }
    } catch {
      actionError.value = 'drive.actionError'
    }
  }

  async function downloadRow(row: Record<string, unknown>): Promise<void> {
    const entry = toDriveEntry(row)
    if (entry && entry.kind === 'document') await downloadDoc(entry)
  }

  async function openEntry(entry: DriveEntry): Promise<void> {
    const from = drive.currentId.value ? `/drive/${drive.currentId.value}` : '/drive'
    closeMenu()
    if (entry.kind === 'folder') {
      if (entry.id === null) await router.push({ name: 'drive' })
      else await router.push({ name: 'drive-detail', params: { id: entry.id } })
    } else {
      await router.push({ name: 'document-detail', params: { id: entry.id }, query: { from } })
    }
  }

  async function openRow(row: Record<string, unknown>): Promise<void> {
    const entry = toDriveEntry(row)
    if (entry) await openEntry(entry)
  }

  return {
    folderModalOpen,
    renamingFolder,
    deleteFolder,
    uploadOpen,
    droppedFile,
    deleteDoc,
    isDeleting,
    actionError,
    overlay,
    openMenuId,
    menuAnchor,
    menuTrigger,
    menuStyle,
    closeMenu,
    toggleMenu,
    repositionMenu,
    onMenuKeydown,
    openCreateFolder,
    openRename,
    openRenameRow,
    onFolderSaved,
    askDeleteFolder,
    askDeleteFolderRow,
    onFolderDeleted,
    openUpload,
    onDocSaved,
    onUploadClosed,
    askDeleteDoc,
    askDeleteDocRow,
    confirmDeleteDoc,
    downloadDoc,
    downloadRow,
    openEntry,
    openRow,
  }
}
