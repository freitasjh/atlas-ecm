import { ref } from 'vue'
import { defineStore } from 'pinia'
import { FolderApiError, useFolderService } from '@/modules/folders/service/folderService'
import {
  emptyFolderPage,
  type Folder,
  type FolderFilter,
  type FolderMoveInput,
  type FolderPage,
  type FolderSaveInput,
  type FolderTreeNode,
  type FolderUpdateInput,
} from '@/modules/folders/model/folder'

const LAST_VISITED_KEY = 'folders.lastVisitedId'

export const useFolderStore = defineStore('folders', () => {
  const tree = ref<FolderTreeNode[]>([])
  const current = ref<Folder | null>(null)
  const breadcrumb = ref<Folder[]>([])
  const children = ref<FolderPage>(emptyFolderPage())
  const isLoading = ref(false)
  const error = ref<string | null>(null)
  const lastVisitedId = ref<string | null>(localStorage.getItem(LAST_VISITED_KEY))
  const service = useFolderService()

  function toCode(err: unknown): string {
    if (err instanceof FolderApiError && err.code) return err.code
    return err instanceof Error ? err.message : 'request-failed'
  }

  async function fetchTree(depth = 2): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      tree.value = await service.tree(depth)
    } catch (err: unknown) {
      tree.value = []
      error.value = toCode(err)
    } finally {
      isLoading.value = false
    }
  }

  async function select(id: string): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      current.value = await service.findById(id)
      breadcrumb.value = await service.breadcrumb(id)
      children.value = await service.children(id, 0, 100)
      lastVisitedId.value = id
      localStorage.setItem(LAST_VISITED_KEY, id)
    } catch (err: unknown) {
      current.value = null
      error.value = toCode(err)
    } finally {
      isLoading.value = false
    }
  }

  function clearSelection(): void {
    current.value = null
    breadcrumb.value = []
    children.value = emptyFolderPage()
    error.value = null
  }

  async function createFolder(input: FolderSaveInput): Promise<Folder | null> {
    isLoading.value = true
    error.value = null
    try {
      const created = await service.create(input)
      await fetchTree()
      return created
    } catch (err: unknown) {
      error.value = toCode(err)
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function renameFolder(id: string, input: FolderUpdateInput): Promise<Folder | null> {
    isLoading.value = true
    error.value = null
    try {
      const renamed = await service.rename(id, input)
      if (current.value?.id === id) current.value = renamed
      await fetchTree()
      return renamed
    } catch (err: unknown) {
      error.value = toCode(err)
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function moveFolder(id: string, input: FolderMoveInput): Promise<Folder | null> {
    isLoading.value = true
    error.value = null
    try {
      const moved = await service.move(id, input)
      if (current.value?.id === id) {
        breadcrumb.value = await service.breadcrumb(id)
      }
      await fetchTree()
      return moved
    } catch (err: unknown) {
      error.value = toCode(err)
      return null
    } finally {
      isLoading.value = false
    }
  }

  async function removeFolder(id: string, force = false): Promise<boolean> {
    isLoading.value = true
    error.value = null
    try {
      await service.remove(id, force)
      if (current.value?.id === id) clearSelection()
      await fetchTree()
      return true
    } catch (err: unknown) {
      error.value = toCode(err)
      return false
    } finally {
      isLoading.value = false
    }
  }

  async function fetchChildren(id: string, page = 0, size = 100): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      children.value = await service.children(id, page, size)
    } catch (err: unknown) {
      children.value = emptyFolderPage()
      error.value = toCode(err)
    } finally {
      isLoading.value = false
    }
  }

  async function fetchPage(filter: FolderFilter): Promise<FolderPage> {
    try {
      return await service.filter(filter)
    } catch (err: unknown) {
      error.value = toCode(err)
      return emptyFolderPage()
    }
  }

  function attachChildren(parentId: string, folders: Folder[]): void {
    const nodes: FolderTreeNode[] = folders.map((f) => ({ id: f.id, parentId: f.parentId, name: f.name, depth: f.depth }))
    function attach(list: FolderTreeNode[]): FolderTreeNode[] {
      return list.map((node) => {
        if (node.id === parentId) return { ...node, children: nodes }
        if (node.children) return { ...node, children: attach(node.children) }
        return node
      })
    }
    tree.value = attach(tree.value)
  }

  return {
    tree,
    current,
    breadcrumb,
    children,
    isLoading,
    error,
    lastVisitedId,
    fetchTree,
    select,
    clearSelection,
    createFolder,
    renameFolder,
    moveFolder,
    removeFolder,
    fetchChildren,
    attachChildren,
    fetchPage,
  }
})
