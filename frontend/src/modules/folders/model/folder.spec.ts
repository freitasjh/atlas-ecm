import { describe, expect, it } from 'vitest'
import {
  breadcrumbOverflow,
  collectDescendantIds,
  emptyFolderPage,
  isRoot,
  normalizeFolderPage,
  resolveTopLevelId,
  type Folder,
} from '@/modules/folders/model/folder'

/**
 * `GET /folders/{id}` still answers 200 for the root row (IT-29: hidden is not deleted), so
 * `isRoot` has a real caller - `FolderListView.canRename` - and this shape is a real payload. It is
 * NOT the shape of a listing: RF-01 (L1) removed the root from `tree`, `filter`, `children` and
 * `breadcrumb`, and the listing fixtures below are built accordingly.
 */
const root: Folder = {
  id: 'root-1',
  parentId: null,
  code: 'ROOT',
  name: 'Raiz',
  path: '/root-1/',
  depth: 0,
  createdBy: null,
  createdAt: null,
  updatedAt: null,
}

const child: Folder = {
  id: 'c-1',
  parentId: 'root-1',
  code: 'CUSTOM',
  name: 'Contratos',
  path: '/root-1/c-1/',
  depth: 1,
  createdBy: null,
  createdAt: null,
  updatedAt: null,
}

describe('folder model', () => {
  it('detects root folders', () => {
    expect(isRoot(root)).toBe(true)
    expect(isRoot(child)).toBe(false)
  })

  it('normalizes partial page payloads without NaN', () => {
    const page = normalizeFolderPage({ content: [child] })
    expect(page.content).toHaveLength(1)
    expect(Number.isFinite(page.number)).toBe(true)
    expect(Number.isFinite(page.totalPages)).toBe(true)
    expect(page.totalElements).toBe(1)
  })

  it('returns an empty page for nullish payloads', () => {
    expect(emptyFolderPage().content).toEqual([])
    expect(normalizeFolderPage(null).totalElements).toBe(0)
  })

  it('collects descendant ids from a tree node', () => {
    const node = { id: 'a', parentId: 'root-1', name: 'A', depth: 1, children: [{ id: 'b', parentId: 'a', name: 'B', depth: 2, children: [{ id: 'c', parentId: 'b', name: 'C', depth: 3 }] }] }
    expect(collectDescendantIds(node)).toEqual(['b', 'c'])
  })

  // RF-01 / L1 (review 🔴-01): the root id is derivable as the parent of any first-level folder, and
  // that derivation is the only thing keeping "move to the first level" reachable from the UI.
  it('resolves the top-level destination from the parent of a first-level node', () => {
    expect(resolveTopLevelId([{ id: 'a', parentId: 'root-1', name: 'A', depth: 1 }])).toBe('root-1')
    expect(
      resolveTopLevelId([
        { id: 'a', parentId: 'root-1', name: 'A', depth: 1, children: [{ id: 'b', parentId: 'a', name: 'B', depth: 2 }] },
        { id: 'c', parentId: 'root-1', name: 'C', depth: 1 },
      ]),
    ).toBe('root-1')
  })

  it('returns null when no first-level node exposes the root, instead of guessing', () => {
    expect(resolveTopLevelId([])).toBeNull()
    expect(resolveTopLevelId([{ id: 'b', parentId: 'a', name: 'B', depth: 2 }])).toBeNull()
    expect(resolveTopLevelId([{ id: 'a', parentId: null, name: 'A', depth: 1 }])).toBeNull()
  })

  it('collapses breadcrumb overflow beyond 4 levels', () => {
    // A trail after RF-01/L1 starts on a first-level folder - there is no root crumb to keep.
    const firstCrumb: Folder = { ...child, id: 'top' }
    const trail = [firstCrumb, { ...child, id: 'l1' }, { ...child, id: 'l2' }, { ...child, id: 'l3' }, { ...child, id: 'l4' }, { ...child, id: 'l5' }]
    const visible = breadcrumbOverflow(trail)
    expect(visible[0]).toBe(trail[0])
    expect(visible.some((f) => f.id === 'ellipsis')).toBe(true)
    expect(visible.slice(-3).map((f) => f.id)).toEqual(['l3', 'l4', 'l5'])
  })

  it('keeps short breadcrumbs intact', () => {
    const trail = [{ ...child, id: 'top' }, { ...child, id: 'l1' }]
    expect(breadcrumbOverflow(trail)).toEqual(trail)
  })
})
