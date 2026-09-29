import { describe, expect, it, vi, beforeEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { http } from '@/lib/axios'
import { useFolderStore } from '@/modules/folders/store/useFolderStore'
import type { Folder } from '@/modules/folders/model/folder'

const folder: Folder = {
  id: 'f1',
  parentId: 'root-1',
  code: 'CUSTOM',
  name: 'Contratos',
  path: '/root-1/f1/',
  depth: 1,
  createdBy: null,
  createdAt: null,
  updatedAt: null,
}

describe('useFolderStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
  })

  it('loads tree and tracks loading state', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: [{ id: 'top-1', parentId: 'root-1', name: 'Contratos', depth: 1 }] } as never)
    const store = useFolderStore()
    const promise = store.fetchTree()
    expect(store.isLoading).toBe(true)
    await promise
    expect(store.isLoading).toBe(false)
    expect(store.tree).toHaveLength(1)
    expect(store.error).toBeNull()
  })

  it('selects a folder and loads breadcrumb plus children', async () => {
    vi.spyOn(http, 'get')
      .mockResolvedValueOnce({ data: folder } as never)
      .mockResolvedValueOnce({ data: [folder] } as never)
      .mockResolvedValueOnce({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 } } as never)
    const store = useFolderStore()
    await store.select('f1')
    expect(store.current?.id).toBe('f1')
    expect(store.breadcrumb).toHaveLength(1)
    expect(store.lastVisitedId).toBe('f1')
    expect(localStorage.getItem('folders.lastVisitedId')).toBe('f1')
  })

  it('surfaces server error codes on failure', async () => {
    vi.spyOn(http, 'post').mockRejectedValue({ response: { status: 409, data: { message: 'x', code: 'FOLDER_NAME_CONFLICT' } } })
    const store = useFolderStore()
    const created = await store.createFolder({ name: 'Dup' })
    expect(created).toBeNull()
    expect(store.error).toBe('FOLDER_NAME_CONFLICT')
  })

  it('restores last visited folder from storage', () => {
    localStorage.setItem('folders.lastVisitedId', 'f9')
    const store = useFolderStore()
    expect(store.lastVisitedId).toBe('f9')
  })

  it('attaches lazy children immutably via attachChildren', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: [{ id: 'top-1', parentId: 'root-1', name: 'Contratos', depth: 1 }] } as never)
    const store = useFolderStore()
    await store.fetchTree()
    const before = store.tree[0]
    store.attachChildren('top-1', [{ ...folder, id: 'f2', parentId: 'top-1', name: 'RH', depth: 2 }])
    expect(store.tree[0]?.children).toHaveLength(1)
    expect(store.tree[0]?.children?.[0]?.id).toBe('f2')
    expect(store.tree[0]).not.toBe(before)
    expect(before?.children).toBeUndefined()
  })

  it('ignores attachChildren for unknown parent', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: [{ id: 'top-1', parentId: 'root-1', name: 'Contratos', depth: 1 }] } as never)
    const store = useFolderStore()
    await store.fetchTree()
    store.attachChildren('missing', [{ ...folder, id: 'f2', parentId: 'missing', name: 'RH', depth: 1 }])
    expect(store.tree[0]?.children).toBeUndefined()
  })
})
