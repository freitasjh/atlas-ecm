import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import { defineComponent, h, ref, type Ref } from 'vue'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import { useAclPanel } from '@/modules/acl/composables/useAclPanel'
import { useToast, type ToastKind } from '@/composables/useToast'
import { http } from '@/lib/axios'
import type { AclGrantInput, AclResourceType } from '@/modules/acl/model/acl'

interface Announcement {
  message: string
  kind: ToastKind
}

/** Captures the panel-local live-region buffer, the only sink the panel announces into (Y-D). */
function recorder() {
  const items: Announcement[] = []
  return { items, onAnnounce: (message: string, kind: ToastKind) => void items.push({ message, kind }) }
}

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
}

function mountPanel(
  id: string | null = 'f1',
  onAnnounce?: (message: string, kind: ToastKind) => void,
  typeRef?: Ref<AclResourceType>,
) {
  const i18n = buildI18n()
  let captured: ReturnType<typeof useAclPanel> | null = null
  const Host = defineComponent({
    setup() {
      captured = useAclPanel(typeRef ?? ref('folder'), ref(id), onAnnounce ? { onAnnounce } : {})
      return () => h('div')
    },
  })
  const wrapper = mount(Host, { global: { plugins: [createPinia(), i18n] } })
  return { wrapper, panel: captured as unknown as ReturnType<typeof useAclPanel> }
}

const grantsPayload = {
  resourceType: 'FOLDER',
  resourceId: 'f1',
  inheritPermissions: false,
  grants: [
    { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'MANAGE' },
  ],
  warnings: [],
}

const userInput: AclGrantInput = { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ'] }

function rejection(status: number, code?: string) {
  return { response: { status, data: { message: 'Resource not found', code } } }
}

/** Shape of `GlobalExceptionHandler.handleBase`: the machine code is the message, no `code` field. */
function baseRejection(status: number, message: string) {
  return { response: { status, data: { message, status } } }
}

function mockList(data: unknown = grantsPayload) {
  return vi.spyOn(http, 'get').mockResolvedValue({ data } as never)
}

/**
 * Every write is fail-closed without a successful load, so a write test starts from a loaded panel.
 * The GET spy is returned: re-spying `http.get` after this would swap the spy under the reference.
 */
async function mountLoadedPanel(
  data: unknown = grantsPayload,
  onAnnounce?: (message: string, kind: ToastKind) => void,
  typeRef?: Ref<AclResourceType>,
) {
  const get = vi.spyOn(http, 'get').mockResolvedValue({ data } as never)
  const mounted = mountPanel('f1', onAnnounce, typeRef)
  await mounted.panel.load()
  return { ...mounted, get }
}

describe('useAclPanel', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    useToast().clear()
  })

  it('loads grants, inheritance and warnings on load()', async () => {
    mockList()
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.grants.value).toHaveLength(1)
    expect(panel.inheritPermissions.value).toBe(false)
    expect(panel.hasExplicit.value).toBe(true)
    expect(panel.warnings.value).toEqual([])
  })

  // UX-B83-P1-10: a 403 on a READ renders the anti-oracle message, identical to the 404's. The
  // capability is still readable — `canManage` below, and the read-only note in the panel.
  it('maps a 403 on a read to the same anti-oracle key a 404 uses', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(rejection(403))
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.error.value).toBe('acl.errors.noAccess')
    expect(panel.isLoading.value).toBe(false)
  })

  it('keeps the write refusal message, which answers a different question', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: grantsPayload } as never)
    const { panel } = mountPanel()
    await panel.load()
    vi.spyOn(http, 'put').mockRejectedValue(rejection(403))
    const ok = await panel.saveGrants([])
    expect(ok).toBe(false)
    expect(panel.error.value).toBe('acl.errors.forbidden')
  })

  it('maps 404 to the anti-oracle message, never notFound', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(rejection(404))
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.error.value).toBe('acl.errors.noAccess')
    expect(panel.error.value).not.toBe('acl.errors.notFound')
  })

  it('maps 503 to unavailable and does not auto-retry in a loop', async () => {
    const get = vi.spyOn(http, 'get').mockRejectedValue(rejection(503))
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.error.value).toBe('acl.errors.unavailable')
    expect(get).toHaveBeenCalledTimes(1)
  })

  it('surfaces an undetermined inheritance as null instead of false', async () => {
    mockList({ ...grantsPayload, inheritPermissions: undefined })
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.inheritPermissions.value).toBeNull()
  })

  it('sends the canonical envelope with an idempotency key and cumulative permissions', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { panel } = await mountLoadedPanel()
    const ok = await panel.saveGrants([
      { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ', 'WRITE', 'DELETE'] },
    ])
    expect(ok).toBe(true)
    const [url, body] = put.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/internal/folders/f1/permissions')
    expect(typeof body['idempotencyKey']).toBe('string')
    expect(body['grants']).toEqual([
      { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ', 'WRITE', 'DELETE'] },
    ])
    expect(JSON.stringify(body)).not.toContain('"level"')
  })

  it('confirms public exposure when the payload contains an EVERYONE grant', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { panel } = await mountLoadedPanel()
    await panel.saveGrants([
      { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ'], confirmPublicExposure: true },
    ])
    expect(put.mock.calls[0]?.[1]).toMatchObject({ confirmPublicExposure: true })
  })

  it('maps EVERYONE_CONFIRMATION_REQUIRED on save', async () => {
    vi.spyOn(http, 'put').mockRejectedValue(rejection(422, 'EVERYONE_CONFIRMATION_REQUIRED'))
    const { panel } = await mountLoadedPanel()
    const ok = await panel.saveGrants([userInput])
    expect(ok).toBe(false)
    expect(panel.error.value).toBe('acl.errors.everyoneConfirmRequired')
  })

  it('maps ACL_NON_CANONICAL_PAYLOAD and ACL_LEVEL_NOT_CUMULATIVE on save', async () => {
    const put = vi.spyOn(http, 'put')
    const { panel } = await mountLoadedPanel()
    put.mockRejectedValueOnce(rejection(422, 'ACL_NON_CANONICAL_PAYLOAD'))
    await panel.saveGrants([userInput])
    expect(panel.error.value).toBe('acl.errors.nonCanonical')
    put.mockRejectedValueOnce(rejection(422, 'ACL_LEVEL_NOT_CUMULATIVE'))
    await panel.saveGrants([userInput])
    expect(panel.error.value).toBe('acl.errors.levelNotCumulative')
  })

  it('maps idempotency reuse without retrying the write', async () => {
    const put = vi.spyOn(http, 'put').mockRejectedValue(rejection(409, 'IDEMPOTENCY_KEY_REUSED'))
    const { panel, get } = await mountLoadedPanel()
    get.mockClear()
    const ok = await panel.saveGrants([userInput])
    expect(ok).toBe(false)
    expect(panel.error.value).toBe('acl.errors.idempotencyConflict')
    expect(put).toHaveBeenCalledTimes(1)
    expect(get).not.toHaveBeenCalled()
  })

  it('maps the real ACL_SNAPSHOT_CHANGED 503 and refetches, never by 409 status', async () => {
    vi.spyOn(http, 'put').mockRejectedValue(rejection(503, 'ACL_SNAPSHOT_CHANGED'))
    const { panel, get } = await mountLoadedPanel()
    get.mockClear()
    const ok = await panel.saveGrants([userInput])
    expect(ok).toBe(false)
    expect(panel.error.value).toBe('acl.errors.snapshotConflict')
    expect(get).toHaveBeenCalledTimes(1)
    expect(panel.grants.value).toHaveLength(1)
    expect(panel.isSaving.value).toBe(false)
  })

  it('keeps the refetch failure when the ACL is still unavailable after a snapshot change', async () => {
    const { items, onAnnounce } = recorder()
    const { panel, get } = await mountLoadedPanel(grantsPayload, onAnnounce)
    vi.spyOn(http, 'put').mockRejectedValue(rejection(503, 'ACL_SNAPSHOT_CHANGED'))
    get.mockClear()
    get.mockRejectedValueOnce(rejection(503))
    await panel.saveGrants([userInput])
    expect(get).toHaveBeenCalledTimes(1)
    expect(panel.error.value).toBe('acl.errors.unavailable')
    expect(items.some((item) => item.message === ptBR.acl.errors.unavailable)).toBe(true)
  })

  it('maps last-MANAGE 409 to lastManage key on save', async () => {
    vi.spyOn(http, 'put').mockRejectedValue(rejection(409, 'LAST_MANAGE_REQUIRED'))
    const { panel } = await mountLoadedPanel()
    const ok = await panel.saveGrants([userInput])
    expect(ok).toBe(false)
    expect(panel.error.value).toBe('acl.errors.lastManage')
  })

  it('auto-refetches on a real 409 grant conflict and reports grantConflict', async () => {
    const put = vi.spyOn(http, 'put').mockRejectedValue(baseRejection(409, 'Grant update conflict, retry the request'))
    const { panel, get } = await mountLoadedPanel()
    get.mockClear()
    const ok = await panel.saveGrants([userInput])
    expect(ok).toBe(false)
    expect(put).toHaveBeenCalledTimes(1)
    expect(get).toHaveBeenCalledTimes(1)
    expect(panel.error.value).toBe('acl.errors.grantConflict')
    expect(panel.grants.value).toHaveLength(1)
  })

  it('never reports tooMany for a 422 without a known code', async () => {
    vi.spyOn(http, 'put').mockRejectedValue(baseRejection(422, 'sem código conhecido'))
    const { panel } = await mountLoadedPanel()
    await panel.saveGrants([userInput])
    expect(panel.error.value).toBe('acl.errors.payloadRejected')
    expect(panel.error.value).not.toBe('acl.errors.tooMany')
  })

  it('warns about EVERYONE exposure with the translated copy, never the raw code', async () => {
    const { items, onAnnounce } = recorder()
    const { panel } = await mountLoadedPanel(grantsPayload, onAnnounce)
    vi.spyOn(http, 'put').mockResolvedValue({
      data: {
        ...grantsPayload,
        grants: [
          { id: 'g9', subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, subjectLabel: null, level: 'READ' },
        ],
        warnings: [{ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' }],
      },
    } as never)
    const ok = await panel.saveGrants([
      { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ'], confirmPublicExposure: true },
    ])
    expect(ok).toBe(true)
    expect(panel.everyoneWarning.value).toBe(true)
    expect(items).toHaveLength(2)
    expect(items.some((item) => item.message === ptBR.acl.toasts.everyoneExposure)).toBe(true)
    expect(items.some((item) => item.message.includes('EVERYONE_PUBLIC_EXPOSURE'))).toBe(false)
  })

  it('sets canManage false on 403 load and restores on success', async () => {
    const get = vi.spyOn(http, 'get')
    get.mockRejectedValueOnce(rejection(403))
    get.mockResolvedValueOnce({ data: grantsPayload } as never)
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.error.value).toBe('acl.errors.noAccess')
    expect(panel.canManage.value).toBe(false)
    await panel.load()
    expect(panel.canManage.value).toBe(true)
    expect(panel.grants.value).toHaveLength(1)
  })

  it('removes a grant with the mandatory Idempotency-Key header', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    const { panel, get } = await mountLoadedPanel()
    // The DELETE answers with no body: the row disappears only because the refetch says so.
    get.mockResolvedValueOnce({ data: { ...grantsPayload, grants: [], warnings: [] } } as never)
    const ok = await panel.removeGrant('g1')
    expect(ok).toBe(true)
    expect(panel.grants.value).toHaveLength(0)
    const [url, config] = del.mock.calls[0] as [string, { headers: Record<string, string> }]
    expect(url).toBe('/internal/folders/f1/permissions/g1')
    expect(config.headers['Idempotency-Key']).toBeTruthy()
  })

  it('maps a delete 404 to the anti-oracle message', async () => {
    vi.spyOn(http, 'delete').mockRejectedValue(rejection(404))
    const { panel } = await mountLoadedPanel()
    const ok = await panel.removeGrant('g1')
    expect(ok).toBe(false)
    expect(panel.error.value).toBe('acl.errors.noAccess')
  })

  it('hides grants without a determinate level and refuses to save a lossy replace', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { panel } = await mountLoadedPanel({
      ...grantsPayload,
      grants: [
        { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'WRITE' },
        { id: 'g2', subjectType: 'USER', subjectUserId: 'u2', subjectGroupId: null, subjectLabel: 'Bia', level: null },
      ],
    })
    expect(panel.rows.value).toHaveLength(1)
    expect(panel.hasIndeterminate.value).toBe(true)
    expect(panel.toInputs()).toBeNull()
    const ok = await panel.saveGrants([userInput])
    expect(ok).toBe(false)
    expect(put).not.toHaveBeenCalled()
    expect(panel.error.value).toBe('acl.errors.indeterminateLevel')
  })

  it('shows an absent level as the neutral unknown badge and keeps the row', async () => {
    const { panel } = await mountLoadedPanel({
      ...grantsPayload,
      grants: [{ id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana' }],
    })
    expect(panel.rows.value).toHaveLength(1)
    expect(panel.rows.value[0]?.level).toBe('unknown')
  })

  it('turns each MANAGE grant into a cumulative payload, confirming EVERYONE', async () => {
    const { panel } = await mountLoadedPanel({
      ...grantsPayload,
      grants: [
        { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'DELETE' },
        { id: 'g2', subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, subjectLabel: null, level: 'READ' },
      ],
    })
    expect(panel.toInputs()).toEqual([
      { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ', 'WRITE', 'DELETE'] },
      { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ'], confirmPublicExposure: true },
    ])
  })
})

describe('useAclPanel - fail-closed writes without a loaded state (C1)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it('refuses a replace while the initial GET is still pending, sending no empty replace', async () => {
    vi.spyOn(http, 'get').mockImplementation(() => new Promise(() => {}))
    const put = vi.spyOn(http, 'put')
    const { panel } = mountPanel()
    const pending = panel.load()
    expect(panel.isLoading.value).toBe(true)
    expect(panel.canWrite.value).toBe(false)
    const ok = await panel.saveGrants([])
    expect(ok).toBe(false)
    expect(put).not.toHaveBeenCalled()
    expect(panel.error.value).toBe('acl.errors.stateNotLoaded')
    void pending
  })

  it('refuses every write after a failed GET, even an empty replace', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(rejection(503))
    const put = vi.spyOn(http, 'put')
    const del = vi.spyOn(http, 'delete')
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.loadedOnce.value).toBe(false)
    expect(panel.canWrite.value).toBe(false)
    expect(await panel.saveGrants([])).toBe(false)
    expect(await panel.toggleInheritance(false)).toBe(false)
    expect(await panel.removeGrant('g1')).toBe(false)
    expect(put).not.toHaveBeenCalled()
    expect(del).not.toHaveBeenCalled()
    expect(panel.error.value).toBe('acl.errors.stateNotLoaded')
  })

  it('refuses a write when the loaded state belongs to another resource', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { panel } = await mountLoadedPanel()
    expect(panel.canWrite.value).toBe(true)
    panel.reset()
    expect(panel.canWrite.value).toBe(false)
    expect(await panel.saveGrants([userInput])).toBe(false)
    expect(put).not.toHaveBeenCalled()
  })

  it('enables writes only after a successful load and keeps them after a save failure', async () => {
    vi.spyOn(http, 'put').mockRejectedValue(rejection(422, 'ACL_NON_CANONICAL_PAYLOAD'))
    const { panel } = await mountLoadedPanel()
    expect(panel.loadedOnce.value).toBe(true)
    expect(panel.loadedId.value).toBe('f1')
    expect(panel.canWrite.value).toBe(true)
    await panel.saveGrants([userInput])
    expect(panel.error.value).toBe('acl.errors.nonCanonical')
    expect(panel.canWrite.value).toBe(true)
  })

  it('refuses a replace without a resource id', async () => {
    const put = vi.spyOn(http, 'put')
    const { panel } = mountPanel(null)
    expect(await panel.saveGrants([userInput])).toBe(false)
    expect(put).not.toHaveBeenCalled()
  })
})

describe('useAclPanel - out-of-order loads (resource switch)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it('ignores a slow response for a resource the panel already left', async () => {
    let resolveA: ((value: unknown) => void) | null = null
    const idRef = ref<string | null>('f1')
    const i18n = buildI18n()
    let captured: ReturnType<typeof useAclPanel> | null = null
    const Host = defineComponent({
      setup() {
        captured = useAclPanel(ref('folder'), idRef)
        return () => h('div')
      },
    })
    mount(Host, { global: { plugins: [createPinia(), i18n] } })
    const panel = captured as unknown as ReturnType<typeof useAclPanel>

    vi.spyOn(http, 'get').mockImplementation(
      (url: string) =>
        new Promise((resolve) => {
          if (url.includes('f1')) {
            resolveA = resolve
          } else {
            resolve({
              data: {
                ...grantsPayload,
                resourceId: 'f2',
                grants: [{ id: 'h1', subjectType: 'USER', subjectUserId: 'u9', subjectLabel: 'Bia', level: 'READ' }],
              },
            })
          }
        }) as never,
    )

    const first = panel.load()
    idRef.value = 'f2'
    await panel.load()
    expect(panel.grants.value.map((g) => g.id)).toEqual(['h1'])
    expect(panel.loadedId.value).toBe('f2')

    // The stale f1 response lands last and must not overwrite the f2 state.
    ;(resolveA as unknown as (value: unknown) => void)({ data: grantsPayload })
    await first
    expect(panel.grants.value.map((g) => g.id)).toEqual(['h1'])
    expect(panel.loadedId.value).toBe('f2')
    expect(panel.isLoading.value).toBe(false)
  })

  it('never lets a reset invalidate a state that was already applied', async () => {
    const { panel } = await mountLoadedPanel()
    expect(panel.canWrite.value).toBe(true)
    panel.reset()
    expect(panel.loadedOnce.value).toBe(false)
    expect(panel.loadedId.value).toBeNull()
    expect(panel.grants.value).toEqual([])
  })
})

describe('useAclPanel - duplicate subjects (Y2)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it('refuses a duplicate subject before the request and reports it inline', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { items, onAnnounce } = recorder()
    const { panel } = await mountLoadedPanel(grantsPayload, onAnnounce)
    const ok = await panel.saveGrants([
      { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ'] },
      { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ', 'WRITE'] },
    ])
    expect(ok).toBe(false)
    expect(put).not.toHaveBeenCalled()
    expect(panel.formError.value).toBe('acl.errors.duplicateSubject')
    expect(panel.error.value).toBe('acl.errors.duplicateSubject')
    expect(items.some((item) => item.message === ptBR.acl.errors.duplicateSubject)).toBe(true)
  })

  it('treats the same id under USER and GROUP as distinct subjects', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { panel } = await mountLoadedPanel()
    const ok = await panel.saveGrants([
      { subjectType: 'USER', subjectUserId: 'same', subjectGroupId: null, permissions: ['READ'] },
      { subjectType: 'GROUP', subjectUserId: null, subjectGroupId: 'same', permissions: ['READ'] },
    ])
    expect(ok).toBe(true)
    expect(put).toHaveBeenCalledTimes(1)
  })

  it('rejects two EVERYONE grants as duplicates', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { panel } = await mountLoadedPanel()
    const ok = await panel.saveGrants([
      { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ'], confirmPublicExposure: true },
      { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ', 'WRITE'], confirmPublicExposure: true },
    ])
    expect(ok).toBe(false)
    expect(put).not.toHaveBeenCalled()
    expect(panel.formError.value).toBe('acl.errors.duplicateSubject')
  })

  it('maps a server-side ACL_DUPLICATE_SUBJECT to the same key, never to tooMany', async () => {
    vi.spyOn(http, 'put').mockRejectedValue(rejection(422, 'ACL_DUPLICATE_SUBJECT'))
    const { panel } = await mountLoadedPanel()
    const ok = await panel.saveGrants([userInput])
    expect(ok).toBe(false)
    expect(panel.error.value).toBe('acl.errors.duplicateSubject')
    expect(panel.error.value).not.toBe('acl.errors.tooMany')
    expect(panel.formError.value).toBe('acl.errors.duplicateSubject')
  })

  it('clears the inline refusal once the panel accepts a distinct payload', async () => {
    vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { panel } = await mountLoadedPanel()
    await panel.saveGrants([userInput, { ...userInput, permissions: ['READ', 'WRITE'] }])
    expect(panel.formError.value).toBe('acl.errors.duplicateSubject')
    expect(await panel.saveGrants([userInput])).toBe(true)
    expect(panel.formError.value).toBeNull()
  })
})

describe('useAclPanel - unrepresentable state refuses the replace inline (Y5)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it('announces the indeterminate refusal in the banner and in the live region', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { items, onAnnounce } = recorder()
    const { panel } = await mountLoadedPanel(
      {
        ...grantsPayload,
        grants: [
          { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'WRITE' },
          { id: 'g2', subjectType: 'USER', subjectUserId: 'u2', subjectGroupId: null, subjectLabel: 'Bia', level: null },
        ],
      },
      onAnnounce,
    )
    const ok = await panel.saveGrants([userInput])
    expect(ok).toBe(false)
    expect(put).not.toHaveBeenCalled()
    expect(panel.error.value).toBe('acl.errors.indeterminateLevel')
    expect(items.some((item) => item.message === ptBR.acl.errors.indeterminateLevel && item.kind === 'error')).toBe(true)
  })

  it('hides an unrecognized subject row and refuses the lossy replace', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const { items, onAnnounce } = recorder()
    const { panel } = await mountLoadedPanel(
      {
        ...grantsPayload,
        grants: [
          { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'READ' },
          { id: 'gX', subjectType: 'SERVICE_ACCOUNT', subjectUserId: 'sa1', subjectGroupId: null, subjectLabel: null, level: 'READ' },
        ],
      },
      onAnnounce,
    )
    expect(panel.rows.value).toHaveLength(1)
    expect(panel.hasUnrecognizedSubject.value).toBe(true)
    expect(panel.toInputs()).toBeNull()
    expect(await panel.saveGrants([userInput])).toBe(false)
    expect(put).not.toHaveBeenCalled()
    expect(panel.error.value).toBe('acl.errors.unrecognizedSubject')
    expect(items.some((item) => item.message === ptBR.acl.errors.unrecognizedSubject)).toBe(true)
  })

  it('refuses in the form itself, inline, so the form stays open with the reason', async () => {
    const { panel } = await mountLoadedPanel({
      ...grantsPayload,
      grants: [
        { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'READ' },
        { id: 'gX', subjectType: 'SERVICE_ACCOUNT', subjectUserId: 'sa1', subjectGroupId: null, subjectLabel: null, level: 'READ' },
      ],
    })
    const refused = panel.refuseUnrepresentableReplace()
    expect(refused).toBe(true)
    expect(panel.formError.value).toBe('acl.errors.unrecognizedSubject')
    expect(panel.error.value).toBe('acl.errors.unrecognizedSubject')
  })

  it('refuseUnrepresentableReplace is a no-op on a fully representable state', async () => {
    const { panel } = await mountLoadedPanel()
    expect(panel.refuseUnrepresentableReplace()).toBe(false)
    expect(panel.formError.value).toBeNull()
    expect(panel.error.value).toBeNull()
  })
})

describe('useAclPanel - inheritance', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it('maps INHERITANCE_REQUIRES_OWN_GRANT from the message-only body to breakRequiresOwnGrant', async () => {
    vi.spyOn(http, 'put').mockRejectedValue(baseRejection(422, 'INHERITANCE_REQUIRES_OWN_GRANT'))
    const { panel } = await mountLoadedPanel()
    const ok = await panel.toggleInheritance(false)
    expect(ok).toBe(false)
    expect(panel.error.value).toBe('acl.errors.breakRequiresOwnGrant')
    expect(panel.error.value).not.toBe('acl.errors.payloadRejected')
  })

  it('maps INHERITANCE_REQUIRES_OWN_GRANT by code too', async () => {
    vi.spyOn(http, 'put').mockRejectedValue(rejection(422, 'INHERITANCE_REQUIRES_OWN_GRANT'))
    const { panel } = await mountLoadedPanel()
    await panel.toggleInheritance(false)
    expect(panel.error.value).toBe('acl.errors.breakRequiresOwnGrant')
  })
})

describe('useAclPanel - reset (Y4)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it('drops the stale list, the read-only verdict and the message', async () => {
    const get = vi.spyOn(http, 'get')
    get.mockRejectedValueOnce(rejection(403))
    get.mockResolvedValueOnce({ data: grantsPayload } as never)
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.canManage.value).toBe(false)
    expect(panel.error.value).toBe('acl.errors.noAccess')
    panel.reset()
    expect(panel.canManage.value).toBe(true)
    expect(panel.grants.value).toEqual([])
    expect(panel.warnings.value).toEqual([])
    expect(panel.inheritPermissions.value).toBeNull()
    expect(panel.error.value).toBeNull()
    expect(panel.formError.value).toBeNull()
    await panel.load()
    expect(panel.grants.value).toHaveLength(1)
  })
})

describe('useAclPanel - a write failure keeps the loaded state (Y-A)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it.each([
    ['422 rejection', rejection(422, 'ACL_NON_CANONICAL_PAYLOAD')],
    ['403 on save', rejection(403)],
  ])('keeps grants, canWrite and the retryable banner after a %s', async (_label, failure) => {
    const { panel } = await mountLoadedPanel()
    vi.spyOn(http, 'put').mockRejectedValue(failure)
    expect(await panel.saveGrants([userInput])).toBe(false)
    expect(panel.error.value).not.toBeNull()
    expect(panel.loadedOnce.value).toBe(true)
    expect(panel.grants.value).toHaveLength(1)
    expect(panel.rows.value).toHaveLength(1)
    // A 403 on a write only takes management away; the list stays readable.
    if (failure.response.status !== 403) expect(panel.canWrite.value).toBe(true)
  })

  it('keeps a written-from state usable after a save failure, so the next write still goes out', async () => {
    const put = vi.spyOn(http, 'put')
    const { panel } = await mountLoadedPanel()
    put.mockRejectedValueOnce(rejection(422, 'ACL_NON_CANONICAL_PAYLOAD'))
    expect(await panel.saveGrants([userInput])).toBe(false)
    expect(panel.canWrite.value).toBe(true)
    put.mockResolvedValueOnce({ data: grantsPayload } as never)
    expect(await panel.saveGrants([userInput])).toBe(true)
    expect(panel.error.value).toBeNull()
  })

  it('keeps the table state after a 409 grant conflict, because the refetch answered', async () => {
    const { panel, get } = await mountLoadedPanel()
    vi.spyOn(http, 'delete').mockRejectedValue(baseRejection(409, 'Grant update conflict, retry the request'))
    get.mockClear()
    expect(await panel.removeGrant('g1')).toBe(false)
    expect(get).toHaveBeenCalledTimes(1)
    expect(panel.loadedOnce.value).toBe(true)
    expect(panel.rows.value).toHaveLength(1)
  })

  it('hides the state when the refetch of a conflict also failed', async () => {
    const { panel, get } = await mountLoadedPanel()
    vi.spyOn(http, 'put').mockRejectedValue(rejection(503, 'ACL_SNAPSHOT_CHANGED'))
    get.mockClear()
    get.mockRejectedValueOnce(rejection(503))
    expect(await panel.saveGrants([userInput])).toBe(false)
    expect(panel.loadedOnce.value).toBe(false)
    expect(panel.canWrite.value).toBe(false)
  })
})

describe('useAclPanel - one announcement per outcome (Y-B)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it('announces a save outcome once', async () => {
    const { items, onAnnounce } = recorder()
    const { panel } = await mountLoadedPanel(grantsPayload, onAnnounce)
    vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    expect(await panel.saveGrants([userInput])).toBe(true)
    expect(items).toEqual([{ message: ptBR.acl.toasts.saved, kind: 'success' }])
  })

  it('announces a write failure once, with the error kind', async () => {
    const { items, onAnnounce } = recorder()
    const { panel } = await mountLoadedPanel(grantsPayload, onAnnounce)
    vi.spyOn(http, 'put').mockRejectedValue(rejection(422, 'ACL_NON_CANONICAL_PAYLOAD'))
    expect(await panel.saveGrants([userInput])).toBe(false)
    expect(items).toEqual([{ message: ptBR.acl.errors.nonCanonical, kind: 'error' }])
  })

  it('announces a load failure once', async () => {
    const { items, onAnnounce } = recorder()
    vi.spyOn(http, 'get').mockRejectedValue(rejection(403))
    const { panel } = mountPanel('f1', onAnnounce)
    await panel.load()
    expect(items).toEqual([{ message: ptBR.acl.errors.noAccess, kind: 'error' }])
  })

  it('announces the EVERYONE exposure once on load, so the static banner never double-speaks', async () => {
    const { items, onAnnounce } = recorder()
    const { panel } = await mountLoadedPanel(
      {
        ...grantsPayload,
        grants: [
          { id: 'g9', subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, subjectLabel: null, level: 'READ' },
        ],
        warnings: [{ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' }],
      },
      onAnnounce,
    )
    expect(panel.everyoneWarning.value).toBe(true)
    expect(items).toEqual([{ message: ptBR.acl.toasts.everyoneExposure, kind: 'warning' }])
  })

  it('stays silent on a clean load with no exposure warning', async () => {
    const { items, onAnnounce } = recorder()
    await mountLoadedPanel(grantsPayload, onAnnounce)
    expect(items).toEqual([])
  })

  it('announces the removal outcome once', async () => {
    const { items, onAnnounce } = recorder()
    const { panel } = await mountLoadedPanel(grantsPayload, onAnnounce)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    expect(await panel.removeGrant('g1')).toBe(true)
    expect(items).toEqual([{ message: ptBR.acl.toasts.removed, kind: 'success' }])
  })
})

describe('useAclPanel - the loaded state is a type:id identity (Y-C)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it('refuses a write when only the type changed under the same id', async () => {
    const typeRef = ref<AclResourceType>('folder')
    const { panel } = await mountLoadedPanel(grantsPayload, undefined, typeRef)
    expect(panel.loadedType.value).toBe('folder')
    expect(panel.canWrite.value).toBe(true)
    typeRef.value = 'document'
    // Same id, different resource: the folder grants are not the document's grants.
    expect(panel.canWrite.value).toBe(false)
    const put = vi.spyOn(http, 'put')
    expect(await panel.saveGrants([userInput])).toBe(false)
    expect(put).not.toHaveBeenCalled()
    expect(panel.error.value).toBe('acl.errors.stateNotLoaded')
  })

  it('re-enables the write after loading the same id for the new type', async () => {
    const typeRef = ref<AclResourceType>('folder')
    const { panel } = await mountLoadedPanel(grantsPayload, undefined, typeRef)
    typeRef.value = 'document'
    await panel.load()
    expect(panel.loadedType.value).toBe('document')
    expect(panel.canWrite.value).toBe(true)
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    expect(await panel.saveGrants([userInput])).toBe(true)
    expect(put).toHaveBeenCalledWith('/internal/documents/f1/permissions', expect.anything())
  })

  it('drops the type identity on reset', async () => {
    const typeRef = ref<AclResourceType>('folder')
    const { panel } = await mountLoadedPanel(grantsPayload, undefined, typeRef)
    panel.reset()
    expect(panel.loadedType.value).toBeNull()
    expect(panel.canWrite.value).toBe(false)
  })
})

describe('useAclPanel - no visual toast sink (Y-D)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    useToast().clear()
  })

  it('never writes into the global toast buffer, which has no host in the drive', async () => {
    const { items, onAnnounce } = recorder()
    const { panel } = await mountLoadedPanel(grantsPayload, onAnnounce)
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    const del = vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    const toast = useToast()

    await panel.saveGrants([userInput])
    await panel.removeGrant('g1')
    await panel.toggleInheritance(true)
    expect(put).toHaveBeenCalled()
    expect(del).toHaveBeenCalled()

    expect(toast.items.value).toEqual([])
    // The local buffer is the only sink, and it did receive every outcome.
    expect(items.map((item) => item.kind)).toEqual(['success', 'success', 'success'])
  })

  it('keeps working with no host attached, and only the local buffer carries the outcome', async () => {
    const { panel } = await mountLoadedPanel()
    vi.spyOn(http, 'put').mockRejectedValue(rejection(422, 'ACL_NON_CANONICAL_PAYLOAD'))
    expect(await panel.saveGrants([userInput])).toBe(false)
    expect(panel.error.value).toBe('acl.errors.nonCanonical')
    expect(useToast().items.value).toEqual([])
  })
})

interface FakeGrant {
  id: string
  subjectType: string
  subjectUserId: string | null
  subjectGroupId: string | null
  subjectLabel: string | null
  level: string
}

/**
 * A backend that answers from server state: the DELETE removes the grant and the exposure warning
 * is re-derived from whatever EVERYONE grants are left, exactly as the real endpoint does. The
 * panel must not be able to satisfy a warning without the server.
 */
/**
 * FE-02 (`acl-root-everyone-permissao-perdida`) — the panel's submit gate.
 *
 * The dangerous payload is the RESULT of the merge, not the row being edited: a root that already
 * carries `EVERYONE MANAGE` plus an admin `MANAGE`, where the user lowers the admin to READ, leaves
 * `EVERYONE` as the only carrier and the whole tenant stops reading. `GrantFormModal` cannot see
 * that, so `saveGrants` — the single path to the machine — is where the gate lives.
 */
describe('useAclPanel - FE-02 gate on EVERYONE as the sole MANAGE', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    useToast().clear()
  })

  const everyoneManage: AclGrantInput = { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ', 'WRITE', 'DELETE', 'MANAGE'] }
  const adminManage: AclGrantInput = { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ', 'WRITE', 'DELETE', 'MANAGE'] }

  function loadedWith(grants: AclGrantInput[]) {
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: {
        resourceType: 'FOLDER',
        resourceId: 'f1',
        inheritPermissions: false,
        grants: grants.map((input, index) => ({
          id: `g${index}`,
          subjectType: input.subjectType,
          subjectUserId: input.subjectUserId ?? null,
          subjectGroupId: input.subjectGroupId ?? null,
          subjectLabel: null,
          level: input.permissions[input.permissions.length - 1],
        })),
        warnings: grants.some((input) => input.subjectType === 'EVERYONE')
          ? [{ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' }]
          : [],
      },
    } as never)
    const put = vi.spyOn(http, 'put').mockResolvedValue({
      data: { resourceType: 'FOLDER', resourceId: 'f1', inheritPermissions: false, grants: [], warnings: [] },
    } as never)
    return { get, put }
  }

  it('does not call service.replace when EVERYONE would be the only MANAGE', async () => {
    const { put } = loadedWith([everyoneManage])
    const { panel } = mountPanel()
    await panel.load()

    const ok = await panel.saveGrants([everyoneManage])

    expect(ok).toBe(false)
    expect(put).not.toHaveBeenCalled()
    expect(panel.pendingSoleEveryone.value).not.toBeNull()
  })

  it('confirms once, sends, and clears the pending gate', async () => {
    const { put } = loadedWith([everyoneManage])
    const { panel } = mountPanel()
    await panel.load()

    expect(await panel.saveGrants([everyoneManage])).toBe(false)
    const confirmed = await panel.confirmSoleEveryoneManage()

    expect(confirmed).toBe(true)
    expect(put).toHaveBeenCalledTimes(1)
    expect(panel.pendingSoleEveryone.value).toBeNull()
  })

  it('cancelling keeps the write from happening', async () => {
    const { put } = loadedWith([everyoneManage])
    const { panel } = mountPanel()
    await panel.load()

    expect(await panel.saveGrants([everyoneManage])).toBe(false)
    panel.cancelSoleEveryoneManage()

    expect(panel.pendingSoleEveryone.value).toBeNull()
    expect(put).not.toHaveBeenCalled()
  })

  /**
   * The security-relevant one. A confirmation that survived a change of payload would let a
   * DIFFERENT, more dangerous payload through on the strength of an answer about another one - a
   * silent security failure, and one `clearWriteRefusal` already exists to prevent.
   */
  it('changing the payload after confirming reopens the gate', async () => {
    const { put } = loadedWith([everyoneManage, adminManage])
    const { panel } = mountPanel()
    await panel.load()

    // Lower the admin to READ: EVERYONE becomes the only MANAGE.
    const adminRead: AclGrantInput = { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ'] }
    const dangerous = [everyoneManage, adminRead]

    expect(await panel.saveGrants(dangerous)).toBe(false)
    expect(panel.pendingSoleEveryone.value).not.toBeNull()
    expect(put).not.toHaveBeenCalled()

    // Asking a second time without answering does not send it either: the gate stays armed.
    expect(await panel.saveGrants(dangerous)).toBe(false)
    expect(panel.pendingSoleEveryone.value).not.toBeNull()
    expect(put).not.toHaveBeenCalled()

    // Answer once, and only that exact payload goes out.
    expect(await panel.confirmSoleEveryoneManage()).toBe(true)
    expect(put).toHaveBeenCalledTimes(1)
    expect(panel.pendingSoleEveryone.value).toBeNull()

    // A dangerous payload AFTER the confirmation reopens the gate. A confirmation that survived the
    // payload would let a worse one through on the strength of an answer about an earlier one - a
    // silent security failure, and exactly what `clearWriteRefusal` exists to prevent.
    expect(await panel.saveGrants(dangerous)).toBe(false)
    expect(panel.pendingSoleEveryone.value).not.toBeNull()
    expect(put).toHaveBeenCalledTimes(1)
  })

  /**
   * The other half of the security property, and the half nothing exercised.
   *
   * The test above re-opens the gate by asking for a dangerous payload AGAIN, which re-arms it as a
   * side effect of `saveGrants` — it passes even if `clearWriteRefusal` stopped withdrawing the
   * pending entirely. That is the direction that matters in production: `GrantFormModal` calls
   * `clearWriteRefusal` on every change of subject or level, so a confirmation that outlived a change
   * of the payload would authorise a DIFFERENT write than the one the user answered — silently, with
   * no refusal left on screen to notice.
   *
   * So this calls the method itself and asserts the withdrawal, and then asserts the gate is armed
   * again for a payload that is dangerous AFTER the change. Nothing here passes if the method stops
   * zeroing `pendingSoleEveryone`.
   */
  it('clearWriteRefusal really withdraws the pending, and the next dangerous payload is gated again', async () => {
    const { put } = loadedWith([everyoneManage, adminManage])
    const { panel } = mountPanel()
    await panel.load()

    const dangerous: AclGrantInput[] = [
      everyoneManage,
      { subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, permissions: ['READ'] },
    ]
    expect(await panel.saveGrants(dangerous)).toBe(false)
    expect(panel.pendingSoleEveryone.value).not.toBeNull()

    // What the form does the moment the user changes the subject or the level.
    panel.clearWriteRefusal()

    expect(panel.pendingSoleEveryone.value)
      .toBeNull() // the confirmation belonged to the payload the user just corrected
    expect(panel.error.value).toBeNull()
    expect(panel.formError.value).toBeNull()
    expect(put).not.toHaveBeenCalled()

    // And the gate is not disarmed: whatever the user does next, a dangerous payload is asked about
    // again instead of riding on the answer that was just withdrawn.
    expect(await panel.saveGrants(dangerous)).toBe(false)
    expect(panel.pendingSoleEveryone.value).not.toBeNull()
    expect(put).not.toHaveBeenCalled()
  })

  it('a dangerous payload replaces the pending one, so the answer always matches what is sent', async () => {
    const { put } = loadedWith([everyoneManage])
    const { panel } = mountPanel()
    await panel.load()

    const sole: AclGrantInput[] = [everyoneManage]
    const withReader: AclGrantInput[] = [
      everyoneManage,
      { subjectType: 'USER', subjectUserId: 'u2', subjectGroupId: null, permissions: ['READ'] },
    ]
    expect(await panel.saveGrants(sole)).toBe(false)
    expect(panel.pendingSoleEveryone.value).toEqual(sole)

    expect(await panel.saveGrants(withReader)).toBe(false)
    expect(panel.pendingSoleEveryone.value).toEqual(withReader)
    expect(put).not.toHaveBeenCalled()
  })

  it('a payload with an identifiable MANAGE is never gated', async () => {
    const { put } = loadedWith([everyoneManage, adminManage])
    const { panel } = mountPanel()
    await panel.load()

    const ok = await panel.saveGrants([everyoneManage, adminManage])

    expect(ok).toBe(true)
    expect(put).toHaveBeenCalledTimes(1)
    expect(panel.pendingSoleEveryone.value).toBeNull()
  })

  it('an EVERYONE grant without MANAGE is never gated', async () => {
    const everyoneRead: AclGrantInput = { subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, permissions: ['READ'] }
    const { put } = loadedWith([everyoneRead])
    const { panel } = mountPanel()
    await panel.load()

    expect(await panel.saveGrants([everyoneRead])).toBe(true)
    expect(put).toHaveBeenCalledTimes(1)
  })
})

function fakeAclBackend(initialGrants: FakeGrant[]) {
  const state = { grants: [...initialGrants] }
  const payload = () => ({
    resourceType: 'FOLDER',
    resourceId: 'f1',
    inheritPermissions: false,
    grants: state.grants.map((grant) => ({ ...grant })),
    warnings: state.grants.some((grant) => grant.subjectType === 'EVERYONE')
      ? [{ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' }]
      : [],
  })
  const get = vi.spyOn(http, 'get').mockImplementation(async () => ({ data: payload() }) as never)
  const del = vi.spyOn(http, 'delete').mockImplementation(async (url: string) => {
    const grantId = String(url).split('/').pop()
    state.grants = state.grants.filter((grant) => grant.id !== grantId)
    return {} as never
  })
  return { state, get, del }
}

function everyoneGrant(id: string): FakeGrant {
  return { id, subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, subjectLabel: null, level: 'READ' }
}

describe('useAclPanel - the exposure warning is rederived by the backend after a delete (TD-B73-03)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    useToast().clear()
  })

  it('keeps the warning while another EVERYONE grant survives the removal', async () => {
    fakeAclBackend([everyoneGrant('g9'), everyoneGrant('g10')])
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.everyoneWarning.value).toBe(true)
    expect(await panel.removeGrant('g9')).toBe(true)
    expect(panel.grants.value.map((grant) => grant.id)).toEqual(['g10'])
    expect(panel.everyoneWarning.value).toBe(true)
  })

  it('clears the warning when the last EVERYONE grant is removed', async () => {
    fakeAclBackend([everyoneGrant('g9')])
    const { panel } = mountPanel()
    await panel.load()
    expect(panel.everyoneWarning.value).toBe(true)
    expect(await panel.removeGrant('g9')).toBe(true)
    expect(panel.grants.value).toHaveLength(0)
    expect(panel.warnings.value).toEqual([])
    expect(panel.everyoneWarning.value).toBe(false)
  })

  it('never recomputes the warning from the local list: the server verdict wins', async () => {
    // The backend still reports a public exposure after the delete (an inherited default the panel
    // cannot see). Dropping the row locally would have cleared a security banner that is still true.
    vi.spyOn(http, 'get').mockResolvedValue({
      data: {
        resourceType: 'FOLDER',
        resourceId: 'f1',
        inheritPermissions: false,
        grants: [everyoneGrant('g9')],
        warnings: [{ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' }],
      },
    } as never)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
    const { panel } = mountPanel()
    await panel.load()
    expect(await panel.removeGrant('g9')).toBe(true)
    expect(panel.everyoneWarning.value).toBe(true)
  })

  it('replaces the state from the refetch, so a grant the panel never had is not hidden', async () => {
    const { get } = fakeAclBackend([everyoneGrant('g9')])
    get.mockImplementationOnce(async () => ({ data: { resourceType: 'FOLDER', resourceId: 'f1', inheritPermissions: false, grants: [everyoneGrant('g9')], warnings: [] } }) as never)
      .mockImplementationOnce(async () => ({
        data: {
          resourceType: 'FOLDER',
          resourceId: 'f1',
          inheritPermissions: false,
          grants: [{ id: 'g5', subjectType: 'USER', subjectUserId: 'u5', subjectGroupId: null, subjectLabel: 'Bruno', level: 'READ' }],
          warnings: [],
        },
      }) as never)
    const { panel } = mountPanel()
    await panel.load()
    expect(await panel.removeGrant('g9')).toBe(true)
    expect(panel.grants.value.map((grant) => grant.id)).toEqual(['g5'])
    expect(panel.everyoneWarning.value).toBe(false)
    expect(get).toHaveBeenCalledTimes(2)
  })

  it('keeps the table painted through the refetch and announces the removal only once', async () => {
    const { items, onAnnounce } = recorder()
    fakeAclBackend([everyoneGrant('g9'), everyoneGrant('g10')])
    const { panel, wrapper } = mountPanel('f1', onAnnounce)
    await panel.load()
    const spoken = items.length
    await panel.removeGrant('g9')
    expect(wrapper.find('[data-testid="acl-skeleton"]').exists()).toBe(false)
    // The read that follows the write already had the exposure announced, and the write announced
    // its own outcome: the buffer grew by exactly one message, not two.
    expect(items).toHaveLength(spoken + 1)
    expect(items[items.length - 1]).toEqual({ message: ptBR.acl.toasts.removed, kind: 'success' })
  })

  it('surfaces a failed refetch after an accepted delete instead of leaving a stale table', async () => {
    const backend = fakeAclBackend([everyoneGrant('g9')])
    const { panel, wrapper } = mountPanel()
    await panel.load()
    backend.get.mockRejectedValueOnce(rejection(503))
    expect(await panel.removeGrant('g9')).toBe(true)
    expect(panel.error.value).not.toBeNull()
    expect(panel.loadedOnce.value).toBe(false)
    expect(panel.canWrite.value).toBe(false)
    panel.retry()
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    expect(panel.loadedOnce.value).toBe(true)
    expect(panel.error.value).toBeNull()
  })
})
