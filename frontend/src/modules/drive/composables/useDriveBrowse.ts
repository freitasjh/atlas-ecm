import { computed, ref } from 'vue'
import { useFolderService } from '@/modules/folders/service/folderService'
import { useDocumentService } from '@/modules/documents/service/documentService'
import type { Document, DocumentStatus } from '@/modules/documents/model/document'
import { emptyDocumentPage } from '@/modules/documents/model/document'
import { emptyFolderPage, type Folder, type FolderPage, type FolderTreeNode } from '@/modules/folders/model/folder'
import type { DocumentPage } from '@/modules/documents/model/document'
import { driveFailure } from '@/modules/drive/model/driveErrors'

export interface DriveFolderEntry {
  kind: 'folder'
  id: string
  name: string
  updatedAt: string | null
  effectivePermission?: string | null
  canManage?: boolean | null
  /** ADR-025: walk-up — true for the personal area and its subtree (rows of the area). */
  personal?: boolean
}

export interface DriveDocumentEntry {
  kind: 'document'
  id: string
  name: string
  status: DocumentStatus
  currentVersion: number
  createdBy: string | null
  updatedAt: string | null
  effectivePermission?: string | null
  canManage?: boolean | null
  /** ADR-025: walk-up — true for a document inside the personal area. */
  personal?: boolean
}

export type DriveEntry = DriveFolderEntry | DriveDocumentEntry
export type DriveViewMode = 'list' | 'grid'

export function isDriveEntry(value: unknown): value is DriveEntry {
  if (typeof value !== 'object' || value === null) return false
  const candidate = value as Record<string, unknown>
  return (
    (candidate.kind === 'folder' || candidate.kind === 'document') &&
    typeof candidate.id === 'string' &&
    typeof candidate.name === 'string'
  )
}

export function toDriveEntry(row: Record<string, unknown>): DriveEntry | null {
  return isDriveEntry(row) ? row : null
}

/**
 * The Drive home lists the tree **flattened**: each node followed by its descendants.
 *
 * `GET /folders/tree?depth=1` already nests the direct children inside `children` — the backend
 * builds the parent link and returns it (`FolderServiceImpl.tree`), and `depth=1` resolves to
 * `root.depth + 1`, which is exactly one level below the provisioned root. This used to read only the
 * top-level array and never look at `children`, and the folder the home creates is posted with
 * `parentId = null` — so it lands one level below that root, **in the payload and off the screen**.
 * The screen that creates did not show what it created, at any viewport, and the user had to click
 * into "Raiz" to find it. That was a frontend mapping defect, not a backend one.
 *
 * The criterion is the parecer's: 375×800 is the first viewport, and the user must not need a click to
 * see what they just made. So the children are listed beside their parent rather than hidden behind it.
 *
 * Recursive so that a deeper answer is not silently truncated, and deliberately not a reason to ask
 * for a bigger `depth`: how much the API returns is the backend's budget, not the UI's to widen.
 */
export function flattenDriveTree(nodes: FolderTreeNode[]): FolderTreeNode[] {
  const out: FolderTreeNode[] = []
  for (const node of nodes) {
    out.push(node)
    const children = Array.isArray(node.children) ? node.children : []
    for (const child of flattenDriveTree(children)) out.push(child)
  }
  return out
}

const VIEW_MODE_KEY = 'drive.viewMode'

const READ_RANK: Record<string, number> = {
  READ: 1,
  WRITE: 2,
  DELETE: 3,
  MANAGE: 4,
  ADMIN: 4,
  OWNER: 4,
}

function rankAtLeastRead(raw: unknown): boolean {
  // undefined = campo ausente (payload legado / enforcement OFF): backend é o gate, exibe.
  if (raw === undefined) return true
  // null explícito (ou tipo inesperado) = sem READ efetivo: oculta como defesa.
  if (typeof raw !== 'string') return false
  return (READ_RANK[raw.toUpperCase()] ?? 0) >= READ_RANK.READ
}

export function hasDriveRead(source: unknown): boolean {
  if (typeof source !== 'object' || source === null) return false
  const record = source as Record<string, unknown>
  if ('effectivePermission' in record) return rankAtLeastRead(record.effectivePermission)
  return rankAtLeastRead(record.permission)
}

function permOrUndef(source: unknown): string | null | undefined {
  const record = source as Record<string, unknown>
  const raw = 'effectivePermission' in record ? record.effectivePermission : record.permission
  if (raw === undefined) return undefined
  return typeof raw === 'string' ? raw : null
}

function boolOrNull(source: unknown, key: string): boolean | null {
  const value = (source as Record<string, unknown>)[key]
  return typeof value === 'boolean' ? value : null
}

export function useDriveBrowse() {
  const folderService = useFolderService()
  const documentService = useDocumentService()

  const currentId = ref<string | null>(null)
  const current = ref<Folder | null>(null)
  /**
   * ADR-025 / UX REQ-B-01: the personal area is a **pinned** target on the home, not a common row.
   * It is discovered from the tree (the node carrying the walk-up `personal` flag) and rendered as a
   * card; `current.personal` then tells whether the folder being viewed is inside it.
   */
  const personalFolder = ref<FolderTreeNode | null>(null)
  const breadcrumb = ref<Folder[]>([])
  const folders = ref<FolderPage>(emptyFolderPage())
  const documents = ref<DocumentPage>(emptyDocumentPage())
  const isLoading = ref(false)
  /**
   * The id of the folder the last `load` **attempted**, which is not the same as `currentId`: on a
   * failure `currentId` is cleared (nothing is claiming a folder is open) while the retry still has to
   * repeat that exact request. `reload()` reads this instead of `currentId`, so a failed folder
   * retries the folder rather than silently falling back to the root.
   */
  let lastAttemptedId: string | null = null
  /**
   * UX-B83-C1: the listing error and the global-search error are **two different failures**, so they
   * are two different refs. Sharing one `error` made a 5xx on a cross-tenant search disarm "Nova
   * pasta" on a Drive that had loaded perfectly, and the reason it showed next to the control — "a
   * criação fica disponível quando o Drive carregar" — was then a claim the screen itself had just
   * contradicted. Every consequence of a failed *load* is derived from `listError` alone.
   */
  const listError = ref<string | null>(null)
  const searchError = ref<string | null>(null)
  const quick = ref('')
  const viewMode = ref<DriveViewMode>(
    localStorage.getItem(VIEW_MODE_KEY) === 'grid' ? 'grid' : 'list',
  )
  const globalQuery = ref('')
  const globalStatus = ref('')
  const globalTypeId = ref('')
  const globalDateFrom = ref('')
  const globalDateTo = ref('')
  const globalResults = ref<Document[]>([])
  const globalSearching = ref(false)
  const globalActive = ref(false)

  const globalAdvancedActive = computed(
    () => globalStatus.value !== '' || globalTypeId.value !== '' || globalDateFrom.value !== '' || globalDateTo.value !== '',
  )

  /** ADR-025: the folder currently open is inside the personal area (walk-up). Home is never it. */
  const isPersonalArea = computed(() => current.value?.personal === true)

  const entries = computed<DriveEntry[]>(() => {
    const q = quick.value.trim().toLowerCase()
    const folderEntries: DriveFolderEntry[] = [...folders.value.content]
      .filter((folder) => hasDriveRead(folder))
      .sort((a, b) => a.name.localeCompare(b.name))
      .map((folder) => ({
        kind: 'folder',
        id: folder.id,
        name: folder.name,
        updatedAt: folder.updatedAt ?? null,
        effectivePermission: permOrUndef(folder),
        canManage: boolOrNull(folder, 'canManage'),
        personal: folder.personal === true,
      }))
    const docEntries: DriveDocumentEntry[] = [...documents.value.content]
      .filter((doc) => hasDriveRead(doc))
      .sort((a, b) => a.title.localeCompare(b.title))
      .map((doc) => ({
        kind: 'document',
        id: doc.id,
        name: doc.title,
        status: doc.status,
        currentVersion: doc.currentVersion,
        createdBy: doc.createdBy ?? null,
        updatedAt: doc.updatedAt ?? null,
        effectivePermission: permOrUndef(doc),
        canManage: boolOrNull(doc, 'canManage'),
        personal: doc.personal === true,
      }))
    const all: DriveEntry[] = [...folderEntries, ...docEntries]
    if (!q) return all
    return all.filter((entry) => entry.name.toLowerCase().includes(q))
  })

  function setViewMode(mode: DriveViewMode): void {
    viewMode.value = mode
    localStorage.setItem(VIEW_MODE_KEY, mode)
  }

  async function load(id?: string | null): Promise<void> {
    const target = id ?? null
    lastAttemptedId = target
    currentId.value = target
    clearGlobal()
    isLoading.value = true
    listError.value = null
    try {
      if (!target) {
        // Flattened, not top-level-only: see `flattenDriveTree`. A child in the payload that no
        // mapping reads is a folder the user cannot see after creating it.
        const nodes = flattenDriveTree(await folderService.tree(1))
        const visible = nodes.filter((node) => hasDriveRead(node))
        // ADR-025 / REQ-B-03: the pinned personal node never renders as a common row. On the home
        // only the personal folder itself can carry the walk-up flag (its descendants are deeper).
        personalFolder.value = visible.find((node) => node.personal === true) ?? null
        const common = visible.filter((node) => node.personal !== true)
        folders.value = {
          content: common.map((node) => ({
            id: node.id,
            parentId: node.parentId,
            code: 'CUSTOM' as const,
            name: node.name,
            path: '',
            depth: node.depth,
            // Same null/undefined contract as permOrUndef elsewhere: null is an explicit "no READ"
            // (filtered out above), undefined is an absent legacy field and stays visible.
            effectivePermission: permOrUndef(node),
            personal: node.personal === true,
            displayName: node.displayName,
            canManage: node.canManage,
          })),
          totalElements: common.length,
          totalPages: common.length > 0 ? 1 : 0,
          number: 0,
          size: 100,
        }
        documents.value = emptyDocumentPage()
        breadcrumb.value = []
        current.value = null
      } else {
        const [found, crumbs, kids, docs] = await Promise.all([
          folderService.findById(target),
          folderService.breadcrumb(target),
          folderService.children(target, 0, 100),
          folderService.documents(target, 0, 100),
        ])
        current.value = found
        breadcrumb.value = crumbs
        folders.value = kids
        documents.value = docs
      }
    } catch (err: unknown) {
      listError.value = driveFailure(err).key
      // 🟢-1: nothing is loaded, so nothing may claim a folder is open. `currentId` used to survive
      // the catch — `load` assigns it before the request — and the only thing hiding that was every
      // consumer also gating on `listError`.
      currentId.value = null
      folders.value = emptyFolderPage()
      documents.value = emptyDocumentPage()
      breadcrumb.value = []
      current.value = null
      // Nothing loaded, so no pinned target may claim to exist either.
      personalFolder.value = null
    } finally {
      isLoading.value = false
    }
  }

  async function reload(): Promise<void> {
    await load(lastAttemptedId)
  }

  async function searchGlobal(): Promise<void> {
    const q = globalQuery.value.trim()
    if (!q && !globalAdvancedActive.value) {
      clearGlobal()
      return
    }
    globalSearching.value = true
    // C1: cleared on the way in *and* on the way out, so a search that now works stops being an error.
    searchError.value = null
    try {
      const page = await documentService.filter({
        q: q || undefined,
        status: (globalStatus.value || undefined) as Document['status'] | undefined,
        documentTypeId: globalTypeId.value || undefined,
        dateFrom: globalDateFrom.value || undefined,
        dateTo: globalDateTo.value || undefined,
        page: 0,
        size: 20,
      })
      globalResults.value = page.content.filter((doc) => hasDriveRead(doc))
      globalActive.value = true
    } catch (err: unknown) {
      // The listing's own `driveFailure` would say "could not load the Drive", which is false here:
      // the Drive under this search is loaded and rendered. A 401 still means "show nothing", the
      // interceptor already handled it.
      //
      // 🟡-1: only the **transient** half is relabelled. Collapsing every key to `drive.searchError`
      // — which `RECOVERY_BY_ERROR_KEY` classifies `retry` — offered a "Tentar novamente" on a
      // 403/404 and on a `ROOT_REPAIR_REQUIRED`, and both repeat the identical refusal. That is the
      // P1-04 defect one level down, and the key the shared table already knows how to recover from
      // is the one to keep.
      const failure = driveFailure(err)
      searchError.value = failure.key === null ? null : failure.key === 'drive.loadError' ? 'drive.searchError' : failure.key
      globalResults.value = []
      globalActive.value = true
    } finally {
      globalSearching.value = false
    }
  }

  function clearGlobal(): void {
    globalActive.value = false
    globalResults.value = []
    globalSearching.value = false
    // C1: leaving the search also leaves its failure, for the same reason the success path does.
    searchError.value = null
    globalStatus.value = ''
    globalTypeId.value = ''
    globalDateFrom.value = ''
    globalDateTo.value = ''
  }

  return {
    currentId,
    current,
    personalFolder,
    isPersonalArea,
    breadcrumb,
    folders,
    documents,
    entries,
    isLoading,
    listError,
    searchError,
    quick,
    viewMode,
    globalQuery,
    globalStatus,
    globalTypeId,
    globalDateFrom,
    globalDateTo,
    globalAdvancedActive,
    globalResults,
    globalSearching,
    globalActive,
    load,
    reload,
    searchGlobal,
    clearGlobal,
    setViewMode,
  }
}
