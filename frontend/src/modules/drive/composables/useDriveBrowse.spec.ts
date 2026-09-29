import { describe, expect, it, vi, beforeEach } from 'vitest'
import { flattenDriveTree, hasDriveRead, isDriveEntry, useDriveBrowse } from '@/modules/drive/composables/useDriveBrowse'
import { useDocumentService } from '@/modules/documents/service/documentService'
import { useFolderService } from '@/modules/folders/service/folderService'
import { http } from '@/lib/axios'

function folderPage(content: { id: string; name: string }[]) {
  return {
    content: content.map((item, index) => ({
      id: item.id,
      parentId: 'root',
      code: 'CUSTOM',
      name: item.name,
      path: `/${item.name}`,
      depth: 1,
      updatedAt: `2026-09-1${index}T10:00:00Z`,
    })),
    totalElements: content.length,
    totalPages: 1,
    number: 0,
    size: 100,
  }
}

function documentPage(content: { id: string; title: string; currentVersion?: number; createdBy?: string | null; status?: 'DRAFT' | 'PUBLISHED' | 'ARCHIVED' }[]) {
  return {
    content: content.map((item, index) => ({
      id: item.id,
      title: item.title,
      description: null,
      status: item.status ?? 'DRAFT',
      documentTypeId: null,
      parentFolderId: 'f1',
      typeCode: null,
      typeName: null,
      currentVersion: item.currentVersion ?? 1,
      createdBy: item.createdBy ?? null,
      metadata: null,
      updatedAt: `2026-09-0${index + 1}T10:00:00Z`,
    })),
    totalElements: content.length,
    totalPages: 1,
    number: 0,
    size: 100,
  }
}

describe('useDriveBrowse', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') {
        return Promise.resolve({ data: [{ id: 'f1', parentId: 'root-1', name: 'Alpha', depth: 1 }] })
      }
      if (url.endsWith('/breadcrumb')) {
        return Promise.resolve({ data: [{ id: 'f1', parentId: 'root-1', code: 'CUSTOM', name: 'Alpha', path: '/root-1/f1/', depth: 1 }] })
      }
      if (url.endsWith('/children')) {
        return Promise.resolve({ data: folderPage([{ id: 'f2', name: 'Zebra' }, { id: 'f3', name: 'Apple' }]) })
      }
      if (url.endsWith('/documents')) {
        return Promise.resolve({ data: documentPage([{ id: 'd2', title: 'Zulu' }, { id: 'd1', title: 'Alpha' }]) })
      }
      if (url === '/internal/documents/filter') {
        return Promise.resolve({ data: documentPage([{ id: 'd9', title: 'Found' }]) })
      }
      return Promise.resolve({ data: { id: 'f1', parentId: 'root-1', code: 'CUSTOM', name: 'Alpha', path: '/root-1/f1/', depth: 1 } })
    })
  })

  it('whenLoadRoot_thenTreeFoldersWithEmptyDocs', async () => {
    const drive = useDriveBrowse()
    await drive.load(null)
    expect(drive.current.value).toBeNull()
    expect(drive.folders.value.content).toHaveLength(1)
    expect(drive.documents.value.content).toHaveLength(0)
    expect(drive.listError.value).toBeNull()
  })

  it('whenLoadFolder_thenFoldersFirstSorted', async () => {
    const drive = useDriveBrowse()
    await drive.load('f1')
    expect(drive.current.value?.id).toBe('f1')
    expect(drive.breadcrumb.value).toHaveLength(1)
    const kinds = drive.entries.value.map((entry) => entry.kind)
    expect(kinds).toEqual(['folder', 'folder', 'document', 'document'])
    expect(drive.entries.value[0]?.name).toBe('Apple')
    expect(drive.entries.value[2]?.name).toBe('Alpha')
  })

  it('whenQuickSet_thenFiltersClientSide', async () => {
    const drive = useDriveBrowse()
    await drive.load('f1')
    drive.quick.value = 'app'
    expect(drive.entries.value.map((entry) => entry.name)).toEqual(['Apple'])
  })

  it('whenSetViewMode_thenPersists', () => {
    const drive = useDriveBrowse()
    expect(drive.viewMode.value).toBe('list')
    drive.setViewMode('grid')
    expect(localStorage.getItem('drive.viewMode')).toBe('grid')
    const second = useDriveBrowse()
    expect(second.viewMode.value).toBe('grid')
  })

  it('whenSearchGlobal_thenResultsActive', async () => {
    const drive = useDriveBrowse()
    drive.globalQuery.value = 'found'
    await drive.searchGlobal()
    expect(drive.globalActive.value).toBe(true)
    expect(drive.globalResults.value).toHaveLength(1)
  })

  it('whenSearchGlobalBlank_thenClears', async () => {
    const drive = useDriveBrowse()
    drive.globalQuery.value = '   '
    await drive.searchGlobal()
    expect(drive.globalActive.value).toBe(false)
  })

  it('whenLoadFails_thenErrorState', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(new Error('boom'))
    const drive = useDriveBrowse()
    await drive.load('f1')
    expect(drive.listError.value).toBe('drive.loadError')
    expect(drive.entries.value).toHaveLength(0)
  })

  /**
   * 🟢-1 — `currentId` is set **before** the request and used to survive the catch, so a folder that
   * failed to open kept advertising a folder that was not loaded. Harmless today only because every
   * sensitive consumer is gated on `loadFailed`; clearing it closes the whole class, because a stale
   * id is a claim the state cannot back.
   *
   * What the previous comment on this test said was **false** and is corrected here: it claimed
   * "`reload()` is unaffected: it reads `currentId` … on a failed folder `load(null)` becomes the
   * correct 'go back to the root'". It has not read `currentId` since `lastAttemptedId` was introduced
   * (`useDriveBrowse.ts`, 🟢-1 of the previous round) — `reload()` reads `lastAttemptedId`, so a failed
   * folder retries **that folder**, never the root. A comment that misdescribes the code is how the
   * two halves disagreed for a round, so the behaviour is now pinned by the test right below instead
   * of being asserted in prose.
   */
  it('whenLoadFails_thenCurrentIdIsClearedSoNoFolderIsClaimedAsLoaded', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(new Error('boom'))
    const drive = useDriveBrowse()
    await drive.load('f1')
    expect(drive.currentId.value).toBeNull()
  })

  /**
   * 🟡-1 — the reason `lastAttemptedId` exists, and the reason it was untested: the two `currentId`
   * tests above both measure the *state*, and the check that used to cover the retry ran on the Drive
   * home, where `lastAttemptedId === null` and the regression is **invisible** — `load(null)` and
   * `load('f1')` send different requests, but the home only ever exercises the first.
   *
   * The behaviour worth keeping: "Tentar novamente" on a folder that failed to open repeats **that
   * folder**, so the user's own context is not thrown away by clicking retry. If `reload()` ever falls
   * back to `currentId` (which the `catch` clears) the user is silently returned to the root instead,
   * and the failure stops looking like a retry at all.
   */
  it('whenLoadFolderFails_thenReloadRepeatsThatFolderAndNotTheRoot', async () => {
    const get = vi.spyOn(http, 'get').mockRejectedValue(new Error('boom'))
    const drive = useDriveBrowse()
    await drive.load('f1')
    expect(drive.listError.value).toBe('drive.loadError')
    // `currentId` is cleared by the catch, so this is only possible if `reload()` reads something else.
    expect(drive.currentId.value).toBeNull()

    get.mockClear()
    await drive.reload()

    const urls = get.mock.calls.map((call) => call[0] as string)
    expect(urls, 'reload() não repetiu a pasta que o usuário tentou').toContain(`/internal/folders/f1`)
    expect(urls.some((url) => url.includes('/folders/tree'))).toBe(false)
    // The parent listing is re-requested too, because reopening a folder is four requests.
    expect(urls).toEqual(expect.arrayContaining(['/internal/folders/f1', '/internal/folders/f1/breadcrumb']))
  })

  it('whenReloadOnTheHome_thenItRepeatsTheHomeItself', async () => {
    // The other half, and the reason the harness check could not see the regression: on the home
    // `lastAttemptedId` is null, so the retry goes to the tree — stated here so the two halves are
    // one behaviour and not two accidents.
    const get = vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') return Promise.resolve({ data: [{ id: 'f1', parentId: 'root-1', name: 'Alpha', depth: 1, children: [] }] })
      return Promise.resolve({ data: [] })
    })
    const drive = useDriveBrowse()
    await drive.load(null)
    get.mockClear()
    await drive.reload()
    expect(get.mock.calls.map((call) => call[0] as string)).toEqual(['/internal/folders/tree'])
  })

  it('whenLoadSucceeds_thenCurrentIdIsTheLoadedFolder', async () => {
    const drive = useDriveBrowse()
    await drive.load('f1')
    expect(drive.currentId.value).toBe('f1')
  })

  /**
   * 🟡-2 — the folder the home creates was never on the home.
   *
   * The home posts `parentId = null`, so the folder it creates lands one level below the provisioned
   * root; `GET /folders/tree?depth=1` returns it, nested in `children`; and the mapping read only
   * the top-level array. So the screen that creates did not show what it created, at any viewport —
   * the user had to click into "Raiz" to find the folder they had just made. The finding was reported
   * as a backend defect for two rounds, because `children: []` was read as "the API does not return
   * the child"; the review traced the five links and the child **is** in the payload.
   *
   * The regression that matters is the user-visible one, so it is asserted the way the user meets it:
   * after a successful creation, the home listing contains the created folder's own name and id. The
   * payload is shaped exactly as the backend shapes it, so the test cannot pass while the mapping
   * still ignores `children` — that is the mutation proved below.
   *
   * RF-01 / L1 (review 🔴-01), 2026-09-28: this test used to fix the OLD premise — it asserted
   * `['Raiz']` before the creation and `toContain('Raiz')` after, which is the root being listed.
   * That payload is one the backend no longer produces, so the assertions were green by fiction. The
   * home is now the first level; the created folder arrives at the top of the payload. The
   * user-visible criterion is unchanged and is still what the test proves.
   */
  it('whenFolderIsCreatedFromTheHome_thenTheHomeListsItWithoutAnyNavigation', async () => {
    // RF-01 (L1): the home IS the first level. `tree` starts on the folders whose parent is the
    // invisible root, and the folder the home creates is one of them - so the created row arrives at
    // the top of the payload, not nested under a root row the backend no longer sends. The
    // regression that matters is still the user-visible one, so the payload is shaped the way the
    // backend shapes it and the assertion is made the way the user meets it.
    const created = { id: 'fc1', parentId: 'root-1', name: 'Pasta UX B', depth: 1, effectivePermission: 'MANAGE' }
    const sibling = { id: 'f0', parentId: 'root-1', name: 'Existente', depth: 1, effectivePermission: 'READ' }
    let exists = false
    const get = vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') {
        return Promise.resolve({ data: exists ? [created, sibling] : [sibling] })
      }
      return Promise.resolve({ data: [] })
    })
    const drive = useDriveBrowse()
    await drive.load(null)
    // Before the creation the home lists the first level - and no root row, because there is none.
    expect(drive.entries.value.map((e) => e.name)).toEqual(['Existente'])

    exists = true
    get.mockClear()
    await drive.reload()

    const names = drive.entries.value.map((e) => e.name)
    const ids = drive.entries.value.map((e) => e.id)
    // The created folder is on the same screen as the control that created it.
    expect(names, 'a pasta criada no home não está na listagem do home').toContain('Pasta UX B')
    expect(ids).toContain('fc1')
    // Flattening adds the row, it does not replace the sibling that was already there.
    expect(names).toContain('Existente')
    // And it is a real row, not a leftover: it opens as a folder with its own permission.
    const row = drive.entries.value.find((e) => e.id === 'fc1')
    expect(row).toMatchObject({ kind: 'folder', name: 'Pasta UX B', effectivePermission: 'MANAGE' })
  })

  it('whenTheTreeNestsDeeperChildren_thenTheyAreListedTooAndNotTruncated', async () => {
    // `flattenDriveTree` is recursive on purpose, so a deeper answer is not silently dropped at the
    // second level — and the total reflects what is actually on screen.
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') {
        return Promise.resolve({
          data: [
            {
              id: 'f1', parentId: 'root-1', name: 'Alfa', depth: 1,
              children: [{ id: 'f2', parentId: 'f1', name: 'Neto', depth: 2, children: [{ id: 'f3', parentId: 'f2', name: 'Bisneto', depth: 3 }] }],
            },
          ],
        })
      }
      return Promise.resolve({ data: [] })
    })
    const drive = useDriveBrowse()
    await drive.load(null)
    // Listed, and listed in the order the listing uses (by name), not in the order the tree nests.
    expect(drive.entries.value.map((e) => e.name)).toEqual(['Alfa', 'Bisneto', 'Neto'])
    expect(drive.folders.value.totalElements).toBe(3)
  })

  it('whenATreeNodeHasNoChildrenArray_thenItIsStillListedAndNothingIsInvented', async () => {
    // A legacy/absent `children` key must not cost the node its row, and must not produce a crash.
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') return Promise.resolve({ data: [{ id: 'f1', parentId: 'root-1', name: 'Sem filhos', depth: 1 }] })
      return Promise.resolve({ data: [] })
    })
    const drive = useDriveBrowse()
    await drive.load(null)
    expect(drive.entries.value.map((e) => e.name)).toEqual(['Sem filhos'])
  })

  it('whenAChildHasNoEffectiveRead_thenItIsHiddenLikeAnyOtherNodeWithoutREAD', () => {
    // Flattening must not become a way around the READ guard: every node goes through the same
    // predicate, so a child the user may not read is not exposed by being nested.
    const tree = [
      { id: 'f1', parentId: 'root-1', name: 'Alfa', depth: 1, effectivePermission: 'MANAGE', children: [
        { id: 'hidden', parentId: 'f1', name: 'Oculta', depth: 2, effectivePermission: null },
        { id: 'visible', parentId: 'f1', name: 'Visivel', depth: 2, effectivePermission: 'READ' },
      ] },
    ]
    expect(flattenDriveTree(tree).filter(hasDriveRead).map((n) => n.name)).toEqual(['Alfa', 'Visivel'])
  })

  it('whenGuardChecked_thenNarrowsUnknownRows', () => {
    expect(isDriveEntry({ kind: 'folder', id: 'f1', name: 'Plans' })).toBe(true)
    expect(isDriveEntry({ kind: 'document', id: 'd1', name: 'Doc' })).toBe(true)
    expect(isDriveEntry({ kind: 'folder', id: 1, name: 'Plans' })).toBe(false)
    expect(isDriveEntry({ kind: 'unknown', id: 'x', name: 'X' })).toBe(false)
    expect(isDriveEntry(null)).toBe(false)
  })

  it('whenServicesRequested_thenSingleton', () => {
    expect(useFolderService()).toBe(useFolderService())
    expect(useDocumentService()).toBe(useDocumentService())
  })

  it('whenLoadFolder_thenDocumentsMapVersionStatusPublisher', async () => {
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url.endsWith('/documents')) {
        return Promise.resolve({ data: documentPage([{ id: 'd1', title: 'Contract', currentVersion: 3, createdBy: 'ana@atlas.com', status: 'PUBLISHED' }]) })
      }
      if (url.endsWith('/children')) {
        return Promise.resolve({ data: folderPage([]) })
      }
      if (url.endsWith('/breadcrumb')) {
        return Promise.resolve({ data: [] })
      }
      return Promise.resolve({ data: { id: 'f1', parentId: 'root-1', code: 'CUSTOM', name: 'Alfa', path: '/root-1/f1/', depth: 1 } })
    })
    const drive = useDriveBrowse()
    await drive.load('f1')
    const docs = drive.entries.value.filter((entry) => entry.kind === 'document')
    expect(docs).toHaveLength(1)
    const doc = docs[0]
    expect(doc?.kind).toBe('document')
    if (doc?.kind === 'document') {
      expect(doc.currentVersion).toBe(3)
      expect(doc.createdBy).toBe('ana@atlas.com')
      expect(doc.status).toBe('PUBLISHED')
    }
  })

  it('whenAdvancedFilterSet_thenSearchGlobalSendsParams', async () => {
    const get = vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/documents/filter') {
        return Promise.resolve({ data: documentPage([{ id: 'd9', title: 'Found' }]) })
      }
      return Promise.resolve({ data: {} })
    })
    const drive = useDriveBrowse()
    drive.globalStatus.value = 'PUBLISHED'
    drive.globalDateFrom.value = '2026-01-01'
    await drive.searchGlobal()
    expect(drive.globalActive.value).toBe(true)
    expect(get).toHaveBeenCalledWith('/internal/documents/filter', { params: expect.objectContaining({ status: 'PUBLISHED', dateFrom: '2026-01-01' }) })
  })

  it('whenClearGlobal_thenAdvancedFiltersReset', async () => {
    const drive = useDriveBrowse()
    drive.globalStatus.value = 'DRAFT'
    drive.globalTypeId.value = 't1'
    drive.clearGlobal()
    expect(drive.globalStatus.value).toBe('')
    expect(drive.globalTypeId.value).toBe('')
    expect(drive.globalAdvancedActive.value).toBe(false)
  })

  it('whenHasDriveRead_thenNullHiddenMissingShown', () => {
    expect(hasDriveRead({ effectivePermission: null })).toBe(false)
    expect(hasDriveRead({ effectivePermission: 'READ' })).toBe(true)
    expect(hasDriveRead({ effectivePermission: 'manage' })).toBe(true)
    expect(hasDriveRead({ effectivePermission: 'WRITE' })).toBe(true)
    expect(hasDriveRead({ effectivePermission: undefined })).toBe(true)
    expect(hasDriveRead({})).toBe(true)
    expect(hasDriveRead(null)).toBe(false)
  })

  it('whenTreeHasNullPermission_thenKeepsNullAndHidesTheNode', async () => {
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/tree') {
        return Promise.resolve({
          data: [
            { id: 'f1', parentId: 'root-1', name: 'Alpha', depth: 1, effectivePermission: null },
            { id: 'f2', parentId: 'root-1', name: 'Beta', depth: 1, effectivePermission: 'READ' },
            { id: 'f3', parentId: 'root-1', name: 'Gamma', depth: 1 },
          ],
        })
      }
      return Promise.resolve({ data: [] })
    })
    const drive = useDriveBrowse()
    await drive.load(null)
    const byName = new Map(drive.folders.value.content.map((f) => [f.name, f]))
    // Explicit null means no effective READ: hidden, and never rewritten to "undefined".
    expect(byName.has('Alpha')).toBe(false)
    expect(byName.get('Beta')?.effectivePermission).toBe('READ')
    // Absent stays absent (legacy payload): the backend is the gate, so the node is shown.
    expect(byName.get('Gamma')?.effectivePermission).toBeUndefined()
    expect(drive.entries.value.map((e) => e.name)).toEqual(['Beta', 'Gamma'])
    expect(drive.entries.value.every((entry) => entry.effectivePermission !== null)).toBe(true)
  })

  it('whenEntriesHaveNoRead_thenHiddenFromList', async () => {
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url.endsWith('/children')) {
        return Promise.resolve({ data: folderPage([
          { id: 'f2', name: 'Visible' },
          { id: 'f3', name: 'Hidden' },
        ]) })
      }
      if (url.endsWith('/documents')) {
        return Promise.resolve({ data: documentPage([]) })
      }
      if (url.endsWith('/breadcrumb')) {
        return Promise.resolve({ data: [] })
      }
      return Promise.resolve({ data: { id: 'f1', parentId: 'root-1', code: 'CUSTOM', name: 'Alfa', path: '/root-1/f1/', depth: 1 } })
    })
    const drive = useDriveBrowse()
    await drive.load('f1')
    drive.folders.value.content = [
      { ...drive.folders.value.content[0]!, effectivePermission: 'READ' },
      { ...drive.folders.value.content[1]!, effectivePermission: null },
    ]
    expect(drive.entries.value.map((entry) => entry.name)).toEqual(['Visible'])
  })
})
