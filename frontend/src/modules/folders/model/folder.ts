export type FolderCode = 'ROOT' | 'CUSTOM'

export interface Folder {
  id: string
  parentId: string | null
  code: FolderCode
  name: string
  path: string
  depth: number
  createdBy?: string | null
  createdAt?: string | null
  updatedAt?: string | null
  effectivePermission?: string | null
  /** ADR-025: walk-up flag — true for the personal area and every node of its subtree. */
  personal?: boolean
  /** ADR-025 / G8: label to show; "Meus Documentos" for the personal area, else the folder name. */
  displayName?: string
  /** ADR-025: explicit management signal; never assumed when the field is absent. */
  canManage?: boolean
}

export interface FolderTreeNode {
  id: string
  parentId: string | null
  name: string
  depth: number
  effectivePermission?: string | null
  /** ADR-025: walk-up personal-area flag. */
  personal?: boolean
  /** ADR-025 / G8: label to show; falls back to `name`. */
  displayName?: string
  /** ADR-025: explicit management signal. */
  canManage?: boolean
  children?: FolderTreeNode[]
}

export interface FolderPage {
  content: Folder[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export interface FolderFilter {
  name?: string
  page?: number
  size?: number
  sort?: string
}

export interface FolderSaveInput {
  name: string
  parentId?: string | null
}

export interface FolderUpdateInput {
  name: string
}

export interface FolderMoveInput {
  destinationParentId: string
}

export interface FolderDeleteInfo {
  childCount: number
  documentCount: number
}

export function isRoot(folder: Folder | FolderTreeNode): boolean {
  return (folder as Folder).code === 'ROOT' || folder.parentId === null
}

/**
 * L1 / RF-01 (review 🔴-01): the root stopped being a **node** of `tree`, but `move` still takes a
 * real `destinationParentId` and **moving a folder to the first level is a valid operation** - the
 * destination "top" *is* the root row. Hiding the row must not remove the user's ability to reach
 * it.
 *
 * The root id is not published by any endpoint (the SPEC declares "no new endpoint"), but it is
 * **derivable**: the parent of any first-level folder **is** the root, and `tree` (without a
 * `rootId`) always starts on the first level. So the first node of depth 1 names the root.
 *
 * Returns `null` when the tree exposes no first-level folder - the caller then does **not** offer a
 * broken "top level" destination. That residual gap is registered as named debt in DELTA-SPEC-022
 * §17.2: it needs the root id from the API, which is L6/L8 territory, not an L1 guess.
 */
export function resolveTopLevelId(tree: FolderTreeNode[]): string | null {
  for (const node of tree) {
    if (node.depth === 1 && typeof node.parentId === 'string' && node.parentId !== '') {
      return node.parentId
    }
  }
  return null
}

export function emptyFolderPage(): FolderPage {
  return { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 }
}

function toFinite(value: unknown): number | null {
  if (typeof value === 'number') return Number.isFinite(value) ? value : null
  if (typeof value === 'string' && value.trim() !== '') {
    const parsed = Number(value)
    return Number.isFinite(parsed) ? parsed : null
  }
  return null
}

export function normalizeFolderPage(raw: unknown): FolderPage {
  if (raw === null || raw === undefined || typeof raw !== 'object') return emptyFolderPage()
  const payload = raw as Record<string, unknown>
  const content = Array.isArray(payload.content) ? (payload.content as Folder[]) : []
  const nested = typeof payload.page === 'object' && payload.page !== null ? (payload.page as Record<string, unknown>) : {}
  const size = toFinite(payload.size) ?? toFinite(nested.size) ?? 20
  const safeSize = size > 0 ? Math.floor(size) : 20
  const number = toFinite(payload.number) ?? toFinite(nested.number) ?? 0
  const safeNumber = number >= 0 ? Math.floor(number) : 0
  const totalElements = toFinite(payload.totalElements) ?? toFinite(nested.totalElements) ?? content.length
  const safeTotal = totalElements >= 0 ? Math.floor(totalElements) : content.length
  const totalPages =
    toFinite(payload.totalPages) ??
    toFinite(nested.totalPages) ??
    (safeTotal === 0 ? 0 : Math.max(Math.ceil(safeTotal / safeSize), 1))
  return { content, totalElements: safeTotal, totalPages, number: safeNumber, size: safeSize }
}

export function collectDescendantIds(node: FolderTreeNode): string[] {
  const ids: string[] = []
  const children = node.children ?? []
  for (const child of children) {
    ids.push(child.id)
    ids.push(...collectDescendantIds(child))
  }
  return ids
}

export interface BreadcrumbItem extends Folder {
  id: string
}

export function breadcrumbOverflow(trail: Folder[]): Folder[] {
  if (trail.length <= 4) return trail
  const ellipsis: Folder = { id: 'ellipsis', parentId: null, code: 'CUSTOM', name: '...', path: '', depth: -1 }
  return [trail[0] as Folder, ellipsis, ...(trail.slice(-3) as Folder[])]
}
