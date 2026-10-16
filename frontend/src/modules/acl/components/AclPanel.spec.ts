import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import AclPanel from '@/modules/acl/components/AclPanel.vue'
import { useToast } from '@/composables/useToast'
import { http } from '@/lib/axios'
import { recoveryForErrorKey } from '@/lib/errorRecovery'
import { mapAclErrorCode, toAclError } from '@/modules/acl/service/aclService'

const grantsPayload = {
  resourceType: 'FOLDER',
  resourceId: 'f1',
  inheritPermissions: true,
  grants: [
    { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'READ' },
    { id: 'g2', subjectType: 'GROUP', subjectUserId: null, subjectGroupId: 'gr1', subjectLabel: 'Financeiro', level: 'MANAGE' },
  ],
  warnings: [],
}

const everyonePayload = {
  resourceType: 'FOLDER',
  resourceId: 'f1',
  inheritPermissions: true,
  grants: [
    { id: 'g9', subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, subjectLabel: null, level: 'READ' },
  ],
  warnings: [{ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' }],
}

function mountPanel(props: Record<string, unknown> = {}) {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  return mount(AclPanel, {
    props: { open: true, resourceType: 'folder', resourceId: 'f1', resourceName: 'Contratos', resourcePath: '/ Raiz / Contratos', ...props },
    global: {
      plugins: [createPinia(), i18n],
      // No `stubs: { Teleport: true }` here on purpose. It used to inline the grant modal inside the
      // panel's own dialog, forging a DOM the browser never shows (`Modal.vue` teleports to `body`),
      // and that forgery is what made a reviewer report a nested-dialog bug that does not exist.
      // The 13 lookups that needed it now go through the `q()` helpers below, which query the real
      // document. The layering contract itself is proven with the real portal, without any stub, in
      // `AclPanelLayering.spec.ts` — read that file before adding a layering assertion here.
    },
    attachTo: document.body,
  })
}

async function flush(wrapper: ReturnType<typeof mount>) {
  await new Promise((r) => setTimeout(r, 0))
  await wrapper.vm.$nextTick()
}

/**
 * P1-08: the raw identifier is behind a closed disclosure, so a test that drives the grant form by
 * identifier has to open it first. Kept here so the panel spec does not silently depend on the
 * field being always visible.
 */
async function openGrantAdvanced(wrapper: ReturnType<typeof mountPanel>): Promise<void> {
  await click('grant-advanced-toggle')
  await flush(wrapper)
}

/**
 * B7.3-UX-A (2nd round, A-3) — the grant form and the confirm dialog are **teleported to `body`**,
 * so they live outside the panel component's own element tree and `wrapper.find` cannot reach them.
 * These helpers query the real document instead. The file used to declare
 * `stubs: { Teleport: true }`, which inlined the modal inside the panel's dialog and forged a
 * hierarchy the browser never shows — the forgery is what made a reviewer report a nested-dialog
 * bug that does not exist. The stub is gone; the layering contract is proven against the real
 * portal in `AclPanelLayering.spec.ts`.
 */
function q(testid: string): HTMLElement | null {
  return document.body.querySelector<HTMLElement>(`[data-testid="${testid}"]`)
}

function required(testid: string): HTMLElement {
  const el = q(testid)
  if (!el) throw new Error(`missing ${testid}`)
  return el
}

function isPresent(testid: string): boolean {
  return q(testid) !== null
}

function textOf(testid: string): string {
  return q(testid)?.textContent?.trim() ?? ''
}

function attrOf(testid: string, name: string): string | undefined {
  return q(testid)?.getAttribute(name) ?? undefined
}

async function click(testid: string): Promise<void> {
  required(testid).click()
  await new Promise((r) => setTimeout(r, 0))
}

async function setChecked(testid: string, value = true): Promise<void> {
  const el = required(testid) as HTMLInputElement
  el.checked = value
  el.dispatchEvent(new Event('change', { bubbles: true }))
  await new Promise((r) => setTimeout(r, 0))
}

async function setInput(testid: string, value: string): Promise<void> {
  const el = required(testid) as HTMLInputElement
  el.value = value
  el.dispatchEvent(new Event('input', { bubbles: true }))
  await new Promise((r) => setTimeout(r, 0))
}

function rejection(status: number, code?: string) {
  return { response: { status, data: { message: 'Resource not found', code } } }
}

interface FakeGrant {
  id: string
  subjectType: string
  subjectUserId: string | null
  subjectGroupId: string | null
  subjectLabel: string | null
  level: string
}

/**
 * A backend that answers from server state: the DELETE removes the grant, and the exposure warning
 * is re-derived from the EVERYONE grants that are left, like the real endpoint. A panel that
 * recomputed the warning from its own list would fail against it.
 */
function fakeAclBackend(initialGrants: FakeGrant[]) {
  const state = { grants: [...initialGrants] }
  const payload = () => ({
    resourceType: 'FOLDER',
    resourceId: 'f1',
    inheritPermissions: true,
    grants: state.grants.map((grant) => ({ ...grant })),
    warnings: state.grants.some((grant) => grant.subjectType === 'EVERYONE')
      ? [{ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' }]
      : [],
  })
  vi.mocked(http.get).mockImplementation(async () => ({ data: payload() }) as never)
  vi.mocked(http.delete).mockImplementation(async (url: string) => {
    const grantId = String(url).split('/').pop()
    state.grants = state.grants.filter((grant) => grant.id !== grantId)
    return {} as never
  })
  return { state, payload }
}

function everyoneGrant(id: string, subjectLabel: string | null = null): FakeGrant {
  return { id, subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, subjectLabel, level: 'READ' }
}

describe('AclPanel', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    useToast().clear()
    document.body.innerHTML = ''
    vi.spyOn(http, 'get').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
  })

  it('renders drawer with title and path subtitle', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-panel"]').exists()).toBe(true)
    expect(wrapper.find('#acl-panel-title').text()).toContain('Permissões')
    expect(wrapper.text()).toContain('/ Raiz / Contratos')
  })

  it('mirrors the toasts in a polite live region and never a new global toast host', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    const region = wrapper.find('[data-testid="acl-toast-region"]')
    expect(region.exists()).toBe(true)
    expect(region.attributes('aria-live')).toBe('polite')
    expect(region.classes()).toContain('sr-only')
    expect(region.find('[data-testid="acl-announcement"]').exists()).toBe(false)
    await wrapper.find('[data-testid="acl-inheritance-toggle"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('input[name="acknowledge"]').setValue(true)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    const node = region.find('[data-testid="acl-announcement"]')
    expect(node.text()).toBe(ptBR.acl.toasts.inheritanceChanged)
  })

  it('keeps a single announcement and never replays the toast history', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    // A message from another module must stay out of this panel's live region.
    useToast().push('mensagem de outro módulo', 'info')
    await flush(wrapper)
    expect(wrapper.findAll('[data-testid="acl-announcement"]')).toHaveLength(0)
    await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    const nodes = wrapper.findAll('[data-testid="acl-announcement"]')
    expect(nodes).toHaveLength(1)
    expect(nodes[0]?.text()).toBe(ptBR.acl.toasts.removed)
    expect(wrapper.find('[data-testid="acl-toast-region"]').text()).not.toContain('mensagem de outro módulo')
  })

  it('clears the announcement when the panel closes and starts empty on reopen', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-announcement"]').exists()).toBe(true)
    await wrapper.setProps({ open: false })
    await flush(wrapper)
    await wrapper.setProps({ open: true })
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-announcement"]').exists()).toBe(false)
  })

  it('announces the removal outcome in the live region', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-announcement"]').text()).toBe(ptBR.acl.toasts.removed)
  })

  it('announces a save and the EVERYONE exposure in the live region', async () => {
    vi.mocked(http.put).mockResolvedValue({ data: everyonePayload } as never)
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-add"]').trigger('click')
    await flush(wrapper)
    await click('grant-subject-EVERYONE')
    await flush(wrapper)
    await setChecked('grant-everyone-confirm')
    await click('grant-save')
    await flush(wrapper)
    const node = wrapper.find('[data-testid="acl-announcement"]')
    // Only the last outcome stays in the buffer; both were announced, the history is not replayed.
    expect(node.text()).toBe(ptBR.acl.toasts.saved)
    expect(node.attributes('data-kind')).toBe('success')
    expect(wrapper.find('[data-testid="acl-warning-everyone"]').text()).not.toContain('EVERYONE_PUBLIC_EXPOSURE')
  })

  it('announces the load failure in the live region', async () => {
    vi.mocked(http.get).mockRejectedValue(rejection(403))
    const wrapper = mountPanel()
    await flush(wrapper)
    // UX-B83-P1-10: a 403 on the read speaks the anti-oracle message, exactly like a 404.
    expect(wrapper.find('[data-testid="acl-announcement"]').text()).toBe(ptBR.acl.errors.noAccess)
  })

  it('issues a single GET when mounted already open, and one more on every reopen', async () => {
    const wrapper = mountPanel({ open: false })
    await flush(wrapper)
    expect(http.get).not.toHaveBeenCalled()
    await wrapper.setProps({ open: true, resourceId: 'f1' })
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledTimes(1)
    await wrapper.setProps({ open: false })
    await flush(wrapper)
    await wrapper.setProps({ open: true })
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledTimes(2)
  })

  it('issues a single GET when open and resourceId land in the same tick', async () => {
    const wrapper = mountPanel({ open: false, resourceId: null })
    await flush(wrapper)
    expect(http.get).not.toHaveBeenCalled()
    await wrapper.setProps({ open: true, resourceId: 'f1' })
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledTimes(1)
    expect(http.get).toHaveBeenCalledWith('/internal/folders/f1/permissions')
  })

  it('reloads once when the resource changes while open', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledTimes(1)
    await wrapper.setProps({ resourceId: 'f2' })
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledTimes(2)
    expect(http.get).toHaveBeenLastCalledWith('/internal/folders/f2/permissions')
  })

  it('shows inherited badge and grants table after GET', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledWith('/internal/folders/f1/permissions')
    expect(wrapper.find('[data-testid="acl-inherited-badge"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Ana')
    expect(wrapper.text()).toContain('Financeiro')
  })

  it('shows inherited empty state when no grants and inheriting', async () => {
    vi.mocked(http.get).mockResolvedValue({ data: { ...grantsPayload, grants: [] } } as never)
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-empty-inherited"]').exists()).toBe(true)
  })

  it('shows broken empty state when no grants and not inheriting', async () => {
    vi.mocked(http.get).mockResolvedValue({ data: { ...grantsPayload, inheritPermissions: false, grants: [] } } as never)
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-empty-broken"]').exists()).toBe(true)
  })

  it('never labels an undetermined inheritance as "Explícito"', async () => {
    vi.mocked(http.get).mockResolvedValue({ data: { ...grantsPayload, inheritPermissions: undefined } } as never)
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.text()).not.toContain('Explícito')
    expect(wrapper.find('[data-testid="acl-inheritance-unknown-badge"]').exists()).toBe(true)
  })

  it('break ON→OFF opens confirm dialog with checkbox; confirm calls PUT inheritance', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-inheritance-toggle"]').trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="confirm-dialog-panel"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('Interromper herança')
    const checkbox = wrapper.find('input[name="acknowledge"]')
    await checkbox.setValue(true)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    expect(http.put).toHaveBeenCalledWith('/internal/folders/f1/permissions/inheritance', { inherit: false })
  })

  it('OFF→ON toggles without confirmation', async () => {
    vi.mocked(http.get).mockResolvedValue({ data: { ...grantsPayload, inheritPermissions: false } } as never)
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-inheritance-toggle"]').trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="confirm-dialog-panel"]').exists()).toBe(false)
    expect(http.put).toHaveBeenCalledWith('/internal/folders/f1/permissions/inheritance', { inherit: true })
  })

  it('remove row opens danger confirm; confirm deletes grant with an idempotency key', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="confirm-dialog-panel"]').exists()).toBe(true)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    expect(http.delete).toHaveBeenCalledWith(
      '/internal/folders/f1/permissions/g1',
      expect.objectContaining({ headers: expect.objectContaining({ 'Idempotency-Key': expect.any(String) }) }),
    )
  })

  it('add button opens grant form modal', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-add"]').trigger('click')
    await flush(wrapper)
    expect(isPresent('grant-modal')).toBe(true)
  })

  it('shows the add CTA as primary when the item is manageable', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-add"]').classes().join(' ')).toContain('bg-pulse')
  })

  it('saves a new EVERYONE grant canonically after confirmation', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-add"]').trigger('click')
    await flush(wrapper)
    await click('grant-subject-EVERYONE')
    await flush(wrapper)
    await setChecked('grant-everyone-confirm')
    await click('grant-save')
    await flush(wrapper)
    const body = vi.mocked(http.put).mock.calls.at(-1)?.[1] as Record<string, unknown>
    expect(body).toMatchObject({ confirmPublicExposure: true })
    expect(body['idempotencyKey']).toEqual(expect.any(String))
    expect(JSON.stringify(body)).not.toContain('"level"')
  })

  it('shows the error alert with NO retry on a 403, and offers the way out instead', async () => {
    // UX-B83-🟡-2: a 403 on the load is `acl.errors.noAccess`, an anti-oracle denial classified
    // `orient` in the shared recovery table. This test used to assert the opposite — that a retry was
    // present — which is the defect: repeating a refused GET cannot succeed, so the button taught the
    // user that retrying was worth something. The reason it is updated rather than loosened: the
    // criterion was the *action the state deserves*, and the state did not change; the panel caught up.
    vi.mocked(http.get).mockRejectedValue(rejection(403))
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="acl-retry"]').exists()).toBe(false)
    // The orientation is the banner's own copy — it already names both ways out.
    const text = wrapper.find('[data-testid="acl-error"]').text()
    expect(text).toContain('Volte ao Drive')
    expect(text).toContain('administrador')
    // …and there is a control that actually leaves, since the item's existence is unknowable here.
    const back = wrapper.find('[data-testid="acl-back"]')
    expect(back.exists()).toBe(true)
    await back.trigger('click')
    expect(wrapper.emitted('close')).toBeTruthy()
  })

  it('still offers a retry on a 503, where repeating the GET genuinely can help', async () => {
    vi.mocked(http.get).mockRejectedValue(rejection(503))
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-retry"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="acl-back"]').exists()).toBe(false)
  })

  it('keeps the 404 message anti-oracle', async () => {
    vi.mocked(http.get).mockRejectedValue(rejection(404))
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-error"]').text()).toContain('Item indisponível')
    expect(wrapper.find('[data-testid="acl-error"]').text()).not.toContain('não encontrado')
  })

  /**
   * 🟡-3 — nobody was holding `acl.errors.forbidden`'s **copy**. The 403 test above asserts
   * `'administrador'`, but a 403 on the *load* is `acl.errors.noAccess`; `forbidden` is the **write**
   * refusal, and the only assertions it had anywhere were on its key. P3-05 was closed precisely by
   * rewriting this string from a declaration into an instruction — and the rewrite was as unprotected
   * as the thing it replaced: reverting it to "Você não tem gestão sobre este item." keeps the key, the
   * `orient` classification and the whole suite green, while the message goes back to stating a fact
   * the user cannot act on. An `orient` whose message does not orient is the defect.
   *
   * Parity of keys is not the test — both locales already have the key, and that was never the risk.
   * The risk is a locale that kept the sentence, or a sentence that lost the instruction.
   */
  it('🟡-3 — `acl.errors.forbidden` names the way out in BOTH locales, and they are not one sentence', () => {
    const messages = ptBR as unknown as { acl: { errors: Record<string, string> } }
    const en = enUS as unknown as { acl: { errors: Record<string, string> } }
    const pt = messages.acl.errors['forbidden'] as string
    const enText = en.acl.errors['forbidden'] as string

    // The class is `orient` — repeating the refused write cannot succeed — so the message carries the
    // recovery itself. This is the pairing the copy has to honour.
    expect(recoveryForErrorKey('acl.errors.forbidden')).toBe('orient')

    // The action, in each locale, in that locale's own words.
    expect(pt).toContain('Peça gestão a um administrador')
    expect(enText).toContain('Ask an administrator')

    // Two locales, two sentences. A translation that is still the pt-BR string is a missing
    // translation wearing a key.
    expect(enText).not.toBe(pt)
    expect(enText).not.toContain('administrador')

    // …and the regression this locks: back to declaring the fact and stopping there.
    expect(pt).not.toBe('Você não tem gestão sobre este item.')
  })

  it('retries once on demand for a 503 without an auto-loop', async () => {
    vi.mocked(http.get).mockRejectedValue(rejection(503))
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledTimes(1)
    vi.mocked(http.get).mockResolvedValue({ data: grantsPayload } as never)
    await wrapper.find('[data-testid="acl-retry"]').trigger('click')
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(false)
  })

  it('reloads on every open of the same resource, clearing the stale read-only verdict', async () => {
    vi.mocked(http.get).mockRejectedValueOnce(rejection(403))
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledTimes(1)
    expect(wrapper.find('[data-testid="acl-readonly"]').exists()).toBe(true)
    vi.mocked(http.get).mockResolvedValue({ data: grantsPayload } as never)
    await wrapper.setProps({ open: false })
    await flush(wrapper)
    await wrapper.setProps({ open: true })
    await flush(wrapper)
    expect(http.get).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="acl-readonly"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('Ana')
    expect(wrapper.find('[data-testid="acl-add"]').attributes('disabled')).toBeUndefined()
  })

  it('drops the stale list as soon as the panel is reopened', async () => {
    let resolveGet: ((value: unknown) => void) | null = null
    vi.mocked(http.get).mockImplementationOnce(
      () => new Promise((resolve) => { resolveGet = resolve }) as never,
    )
    const wrapper = mountPanel()
    await wrapper.setProps({ open: false })
    await flush(wrapper)
    expect(wrapper.text()).not.toContain('Ana')
    expect(resolveGet).not.toBeNull()
  })

  it('shows a duplicate-subject refusal inline in the open form, without a request', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-add"]').trigger('click')
    await flush(wrapper)
    await openGrantAdvanced(wrapper)
    await setInput('grant-subject-id', 'u1')
    await click('grant-save')
    await flush(wrapper)
    expect(http.put).not.toHaveBeenCalled()
    const inline = q('grant-form-error')
    expect(inline).not.toBeNull()
    expect(inline?.textContent).toContain(ptBR.acl.errors.duplicateSubject)
    // P1-05: the open form owns this refusal. The panel must not repeat the same string behind
    // the form's scrim, where the user cannot read it.
    expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(false)
  })

  it('drops the inline duplicate refusal when the form is corrected', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-add"]').trigger('click')
    await flush(wrapper)
    await openGrantAdvanced(wrapper)
    await setInput('grant-subject-id', 'u1')
    await click('grant-save')
    await flush(wrapper)
    expect(isPresent('grant-form-error')).toBe(true)
    await setInput('grant-subject-id', 'u9')
    await click('grant-save')
    await flush(wrapper)
    expect(isPresent('grant-form-error')).toBe(false)
    expect(http.put).toHaveBeenCalledTimes(1)
  })

  it('marks the panel busy while loading', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-body"]').attributes('aria-busy')).toBe('false')
    vi.mocked(http.get).mockImplementation(() => new Promise(() => {}))
    await wrapper.setProps({ resourceId: 'f2' })
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-body"]').attributes('aria-busy')).toBe('true')
  })

  describe('writes fail closed until a load succeeded (C1)', () => {
    it('disables every write while the initial GET is pending', async () => {
      vi.mocked(http.get).mockImplementation(() => new Promise(() => {}))
      const wrapper = mountPanel()
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-add"]').attributes('disabled')).toBeDefined()
      expect(wrapper.find('[data-testid="acl-inheritance-toggle"]').attributes('disabled')).toBeDefined()
    })

    it('disables add, edit, remove and inheritance when the GET failed', async () => {
      vi.mocked(http.get).mockRejectedValue(rejection(503))
      const wrapper = mountPanel()
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-add"]').attributes('disabled')).toBeDefined()
      expect(wrapper.find('[data-testid="acl-inheritance-toggle"]').attributes('disabled')).toBeDefined()
      expect(wrapper.find('[data-testid="acl-edit-g1"]').exists()).toBe(false)
      expect(wrapper.find('[data-testid="acl-remove-g1"]').exists()).toBe(false)
      expect(wrapper.find('[data-testid="acl-retry"]').exists()).toBe(true)
    })

    it('sends no empty replace when the form is force-opened while the GET is pending', async () => {
      vi.mocked(http.get).mockImplementation(() => new Promise(() => {}))
      const wrapper = mountPanel()
      await flush(wrapper)
      // The CTA is disabled, so the click cannot even open the form.
      await wrapper.find('[data-testid="acl-add"]').trigger('click')
      await flush(wrapper)
      expect(isPresent('grant-modal')).toBe(false)
      expect(http.put).not.toHaveBeenCalled()
      expect(http.delete).not.toHaveBeenCalled()
    })

    it('enables the writes again after a retry succeeds', async () => {
      vi.mocked(http.get).mockRejectedValue(rejection(503))
      const wrapper = mountPanel()
      await flush(wrapper)
      vi.mocked(http.get).mockResolvedValue({ data: grantsPayload } as never)
      await wrapper.find('[data-testid="acl-retry"]').trigger('click')
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-add"]').attributes('disabled')).toBeUndefined()
      expect(wrapper.find('[data-testid="acl-edit-g1"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="acl-remove-g1"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(false)
    })

    it('blocks the write again while reloading another resource', async () => {
      const wrapper = mountPanel()
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-add"]').attributes('disabled')).toBeUndefined()
      vi.mocked(http.get).mockImplementation(() => new Promise(() => {}))
      await wrapper.setProps({ resourceId: 'f2' })
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-add"]').attributes('disabled')).toBeDefined()
    })
  })

  describe('unrepresentable state keeps the form open with the reason (Y5)', () => {
    const unknownSubjectPayload = {
      resourceType: 'FOLDER',
      resourceId: 'f1',
      inheritPermissions: false,
      grants: [
        { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'READ' },
        { id: 'gX', subjectType: 'SERVICE_ACCOUNT', subjectUserId: 'sa1', subjectGroupId: null, subjectLabel: null, level: 'READ' },
      ],
      warnings: [],
    }

    const nullLevelPayload = {
      ...unknownSubjectPayload,
      grants: [
        { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'READ' },
        { id: 'g2', subjectType: 'USER', subjectUserId: 'u2', subjectGroupId: null, subjectLabel: 'Bia', level: null },
      ],
    }

    it('refuses inline with unrecognizedSubject, keeps the form open and sends no request', async () => {
      vi.mocked(http.get).mockResolvedValue({ data: unknownSubjectPayload } as never)
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-add"]').trigger('click')
      await flush(wrapper)
      await openGrantAdvanced(wrapper)
    await setInput('grant-subject-id', 'u5')
      await click('grant-save')
      await flush(wrapper)
      expect(http.put).not.toHaveBeenCalled()
      expect(isPresent('grant-modal')).toBe(true)
      expect(textOf('grant-form-error')).toContain(ptBR.acl.errors.unrecognizedSubject)
      // P1-05: rendered once, in the layer that owns it.
      expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(false)
      // The form is the top layer, so it owns the single sink while it is open.
      expect(textOf('grant-modal-live')).toBe(ptBR.acl.errors.unrecognizedSubject)
    })

    it('refuses inline with indeterminateLevel when a level is missing', async () => {
      vi.mocked(http.get).mockResolvedValue({ data: nullLevelPayload } as never)
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-add"]').trigger('click')
      await flush(wrapper)
      await openGrantAdvanced(wrapper)
    await setInput('grant-subject-id', 'u5')
      await click('grant-save')
      await flush(wrapper)
      expect(http.put).not.toHaveBeenCalled()
      expect(isPresent('grant-modal')).toBe(true)
      expect(textOf('grant-form-error')).toContain(ptBR.acl.errors.indeterminateLevel)
    })
  })

  describe('backend error codes surfaced in the panel', () => {
    it('shows breakRequiresOwnGrant when inheritance is broken without an own grant', async () => {
      vi.mocked(http.put).mockRejectedValue({ response: { status: 422, data: { message: 'INHERITANCE_REQUIRES_OWN_GRANT', status: 422 } } })
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-inheritance-toggle"]').trigger('click')
      await flush(wrapper)
      await wrapper.find('input[name="acknowledge"]').setValue(true)
      await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-error"]').text()).toContain(ptBR.acl.errors.breakRequiresOwnGrant)
    })

    it('shows grantConflict and refetches on a real 409 without a code', async () => {
      vi.mocked(http.put).mockRejectedValue({ response: { status: 409, data: { message: 'Grant update conflict, retry the request', status: 409 } } })
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
      await flush(wrapper)
      vi.mocked(http.delete).mockRejectedValue({ response: { status: 409, data: { message: 'Grant update conflict, retry the request', status: 409 } } })
      await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-error"]').text()).toContain(ptBR.acl.errors.grantConflict)
    })

    it('never claims tooMany for a 422 without a code', async () => {
      vi.mocked(http.put).mockRejectedValue({ response: { status: 422, data: { message: 'rejeitado', status: 422 } } })
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-add"]').trigger('click')
      await flush(wrapper)
      await openGrantAdvanced(wrapper)
    await setInput('grant-subject-id', 'u5')
      await click('grant-save')
      await flush(wrapper)
      // P1-05: the refusal lives in the form, once.
      expect(textOf('grant-form-error')).toContain(ptBR.acl.errors.payloadRejected)
      expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(false)
    })
  })

  it('renders nothing when closed', () => {
    const wrapper = mountPanel({ open: false })
    expect(wrapper.find('[data-testid="acl-panel"]').exists()).toBe(false)
  })

  it('footer close emits close', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-close"]').trigger('click')
    expect(wrapper.emitted('close')).toBeTruthy()
  })

  it('closes on Escape and returns the focus to the trigger', async () => {
    const trigger = document.createElement('button')
    document.body.appendChild(trigger)
    trigger.focus()
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-body"]').trigger('keydown', { key: 'Escape' })
    await flush(wrapper)
    expect(wrapper.emitted('close')).toBeTruthy()
    await wrapper.setProps({ open: false })
    await flush(wrapper)
    expect(document.activeElement).toBe(trigger)
  })

  describe('EVERYONE warnings', () => {
    it('marks the EVERYONE row with a globe marker and an accessible label', async () => {
      vi.mocked(http.get).mockResolvedValue({ data: everyonePayload } as never)
      const wrapper = mountPanel()
      await flush(wrapper)
      const marker = wrapper.find('[data-testid="acl-everyone-marker-g9"]')
      expect(marker.exists()).toBe(true)
      expect(marker.attributes('aria-label')).toBe(ptBR.acl.warnings.everyoneMarkerLabel)
    })

    it('announces the translated warning, never the raw code', async () => {
      vi.mocked(http.get).mockResolvedValue({ data: everyonePayload } as never)
      const wrapper = mountPanel()
      await flush(wrapper)
      const banner = wrapper.find('[data-testid="acl-warning-everyone"]')
      expect(banner.exists()).toBe(true)
      expect(banner.text()).toContain('toda a empresa')
      expect(banner.text()).not.toContain('EVERYONE_PUBLIC_EXPOSURE')
      // Static banner: the live region speaks it, so the banner must not be a second live region.
      expect(banner.attributes('aria-live')).toBeUndefined()
    })

    it('uses the semantic amber token for the warning, not the accent', async () => {
      vi.mocked(http.get).mockResolvedValue({ data: everyonePayload } as never)
      const wrapper = mountPanel()
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-warning-everyone"]').attributes('data-severity')).toBe('warning')
    })

    it('warns through the local live region after a save that exposes the item to the whole company', async () => {
      vi.mocked(http.put).mockResolvedValue({ data: everyonePayload } as never)
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-add"]').trigger('click')
      await flush(wrapper)
      await click('grant-subject-EVERYONE')
      await flush(wrapper)
      await setChecked('grant-everyone-confirm')
      await click('grant-save')
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-warning-everyone"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="acl-announcement"]').text()).toBe(ptBR.acl.toasts.saved)
    })
  })

  describe('read-only mode', () => {
    it('shows read-only notice and keeps add plus inheritance toggle disabled on 403', async () => {
      vi.mocked(http.get).mockRejectedValue(rejection(403))
      const wrapper = mountPanel()
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-readonly"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="acl-add"]').attributes('disabled')).toBeDefined()
      expect(wrapper.find('[data-testid="acl-inheritance-toggle"]').attributes('disabled')).toBeDefined()
    })

    it('hides edit and remove when the item is not manageable', async () => {
    const wrapper = mountPanel({ canManage: false })
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-readonly"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="acl-add"]').attributes('disabled')).toBeDefined()
    expect(wrapper.find('[data-testid="acl-inheritance-toggle"]').attributes('disabled')).toBeDefined()
    expect(wrapper.find('[data-testid="acl-edit-g1"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="acl-remove-g1"]').exists()).toBe(false)
  })

    it('keeps the grants visible while read-only', async () => {
      const wrapper = mountPanel({ canManage: false })
      await flush(wrapper)
      expect(wrapper.text()).toContain('Ana')
      expect(wrapper.text()).toContain('Financeiro')
    })

    it('closes the grant modal and the confirm dialog when management is lost mid-save', async () => {
      let resolvePut: (() => void) | null = null
      vi.mocked(http.put).mockImplementation(
        () =>
          new Promise((resolve) => {
            resolvePut = () => resolve({ data: grantsPayload })
          }) as never,
      )
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-add"]').trigger('click')
      await flush(wrapper)
      expect(isPresent('grant-modal')).toBe(true)
      await wrapper.setProps({ canManage: false })
      await flush(wrapper)
      expect(isPresent('grant-modal')).toBe(false)
      expect(resolvePut).toBeNull()
    })
  })

  describe('a write failure never hides the loaded table (Y-A)', () => {
    it('keeps rows, edit and remove after a 422 save rejection', async () => {
      vi.mocked(http.put).mockRejectedValue({ response: { status: 422, data: { message: 'ACL_NON_CANONICAL_PAYLOAD', code: 'ACL_NON_CANONICAL_PAYLOAD', status: 422 } } })
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-add"]').trigger('click')
      await flush(wrapper)
      await openGrantAdvanced(wrapper)
    await setInput('grant-subject-id', 'u5')
      await click('grant-save')
      await flush(wrapper)
      expect(textOf('grant-form-error')).toContain(ptBR.acl.errors.nonCanonical)
      expect(wrapper.text()).toContain('Ana')
      expect(wrapper.text()).toContain('Financeiro')
      expect(wrapper.find('[data-testid="acl-edit-g1"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="acl-remove-g1"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="acl-add"]').attributes('disabled')).toBeUndefined()
    })

    it('keeps the edit path usable after a write rejection', async () => {
      vi.mocked(http.put).mockRejectedValueOnce({ response: { status: 422, data: { message: 'ACL_NON_CANONICAL_PAYLOAD', code: 'ACL_NON_CANONICAL_PAYLOAD', status: 422 } } })
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-edit-g1"]').trigger('click')
      await flush(wrapper)
      expect(isPresent('grant-modal')).toBe(true)
      await click('grant-save')
      await flush(wrapper)
      // The rejected write keeps the form open with the reason; the table behind it stays whole.
      expect(isPresent('grant-modal')).toBe(true)
      expect(textOf('grant-form-error')).toContain(ptBR.acl.errors.nonCanonical)
      expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(false)
      expect(wrapper.find('[data-testid="acl-edit-g1"]').exists()).toBe(true)
      await click('grant-save')
      await flush(wrapper)
      expect(http.put).toHaveBeenCalledTimes(2)
      expect(isPresent('grant-modal')).toBe(false)
      expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(false)
    })

    it('keeps the remove path usable after a write rejection', async () => {
      const backend = fakeAclBackend([
        { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'READ' },
        { id: 'g2', subjectType: 'GROUP', subjectUserId: null, subjectGroupId: 'gr1', subjectLabel: 'Financeiro', level: 'MANAGE' },
      ])
      vi.mocked(http.delete).mockRejectedValueOnce({ response: { status: 409, data: { message: 'Grant update conflict, retry the request', status: 409 } } })
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
      await flush(wrapper)
      expect(wrapper.find('[data-testid="confirm-dialog-panel"]').exists()).toBe(true)
      await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
      await flush(wrapper)
      // The conflict refetched, so the row list is still there and the second attempt works.
      expect(wrapper.text()).toContain('Ana')
      await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
      await flush(wrapper)
      await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
      await flush(wrapper)
      expect(http.delete).toHaveBeenCalledTimes(2)
      // The row is gone because the refetch after the accepted delete says so, not because the
      // panel filtered its own list.
      expect(backend.state.grants.map((grant) => grant.id)).toEqual(['g2'])
      expect(wrapper.text()).not.toContain('Ana')
    })

    it('hides the table when the read itself failed', async () => {
      vi.mocked(http.get).mockRejectedValue(rejection(503))
      const wrapper = mountPanel()
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(true)
      expect(wrapper.find('[data-testid="acl-edit-g1"]').exists()).toBe(false)
      expect(wrapper.find('[data-testid="acl-remove-g1"]').exists()).toBe(false)
      expect(wrapper.find('[data-testid="acl-empty-inherited"]').exists()).toBe(false)
    })
  })

  describe('every outcome is announced exactly once (Y-B)', () => {
    it('keeps the error banner neutral, announcing the same text only through the live region', async () => {
      vi.mocked(http.get).mockRejectedValue(rejection(403))
      const wrapper = mountPanel()
      await flush(wrapper)
      const banner = wrapper.find('[data-testid="acl-error"]')
      expect(banner.exists()).toBe(true)
      // A `role="alert"` banner carrying the same string the live region already speaks announces twice.
      expect(banner.attributes('role')).toBe('note')
      expect(banner.attributes('aria-live')).toBeUndefined()
      const nodes = wrapper.findAll('[data-testid="acl-announcement"]')
      expect(nodes).toHaveLength(1)
      expect(nodes[0]?.text()).toBe(ptBR.acl.errors.noAccess)
      expect(banner.text()).toContain(ptBR.acl.errors.noAccess)
    })

    it('speaks a save failure once, from the live region only', async () => {
      vi.mocked(http.put).mockRejectedValue({ response: { status: 422, data: { message: 'rejeitado', status: 422 } } })
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-add"]').trigger('click')
      await flush(wrapper)
      await openGrantAdvanced(wrapper)
      await setInput('grant-subject-id', 'u5')
      await click('grant-save')
      await flush(wrapper)
      // P1-05 + P1-07: the dialog is the top layer, so it holds the one sink, and the panel's own
      // region has stepped aside instead of carrying the same string a second time.
      const sink = q('grant-modal-live')
      expect(sink?.textContent).toBe(ptBR.acl.errors.payloadRejected)
      expect(wrapper.find('[data-testid="acl-toast-region"]').exists()).toBe(false)
      // The refusal is visible as a neutral note, and the panel does not repeat it.
      expect(attrOf('grant-form-error', 'role')).toBe('note')
      expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(false)
      // One destination for this message, one copy of the string.
      expect(wrapper.findAll('[data-testid="acl-announcement"]')).toHaveLength(0)
      expect((sink?.textContent ?? '').split(ptBR.acl.errors.payloadRejected).length - 1).toBe(1)
    })

    it('keeps the EVERYONE banner static and announces the exposure once', async () => {
      vi.mocked(http.get).mockResolvedValue({ data: everyonePayload } as never)
      const wrapper = mountPanel()
      await flush(wrapper)
      const banner = wrapper.find('[data-testid="acl-warning-everyone"]')
      expect(banner.exists()).toBe(true)
      expect(banner.attributes('aria-live')).toBeUndefined()
      const nodes = wrapper.findAll('[data-testid="acl-announcement"]')
      expect(nodes).toHaveLength(1)
      expect(nodes[0]?.text()).toBe(ptBR.acl.toasts.everyoneExposure)
      expect(nodes[0]?.attributes('data-kind')).toBe('warning')
    })

    it('announces a successful write once, without a warning left over', async () => {
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
      await flush(wrapper)
      await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
      await flush(wrapper)
      const nodes = wrapper.findAll('[data-testid="acl-announcement"]')
      expect(nodes).toHaveLength(1)
      expect(nodes[0]?.text()).toBe(ptBR.acl.toasts.removed)
      expect(nodes[0]?.attributes('data-kind')).toBe('success')
    })
  })

  describe('the loaded state is a type:id identity (Y-C)', () => {
    it('reloads for the new type and re-points the endpoint when only the type changes', async () => {
      const wrapper = mountPanel()
      await flush(wrapper)
      expect(http.get).toHaveBeenCalledTimes(1)
      await wrapper.setProps({ resourceType: 'document' })
      await flush(wrapper)
      expect(http.get).toHaveBeenCalledTimes(2)
      expect(http.get).toHaveBeenLastCalledWith('/internal/documents/f1/permissions')
    })

    it('issues a single GET when the type and the id change in the same tick', async () => {
      const wrapper = mountPanel()
      await flush(wrapper)
      expect(http.get).toHaveBeenCalledTimes(1)
      await wrapper.setProps({ resourceType: 'document', resourceId: 'f2' })
      await flush(wrapper)
      expect(http.get).toHaveBeenCalledTimes(2)
      expect(http.get).toHaveBeenLastCalledWith('/internal/documents/f2/permissions')
    })

    it('never carries the folder grants over to a document with the same id', async () => {
      vi.mocked(http.get).mockImplementation(((url: string) =>
        Promise.resolve({
          data: url.includes('/documents/')
            ? { ...everyonePayload, resourceId: 'f1', inheritPermissions: false, grants: [], warnings: [] }
            : grantsPayload,
        })) as never)
      const wrapper = mountPanel()
      await flush(wrapper)
      expect(wrapper.text()).toContain('Ana')
      await wrapper.setProps({ resourceType: 'document' })
      await flush(wrapper)
      expect(wrapper.text()).not.toContain('Ana')
      expect(wrapper.find('[data-testid="acl-empty-broken"]').exists()).toBe(true)
    })
  })

  describe('the announcement buffer is panel-local and reset on every open (Y-D)', () => {
    it('never renders a global toast host and never leaks another module message', async () => {
      const wrapper = mountPanel()
      await flush(wrapper)
      useToast().push('mensagem de outro módulo', 'info')
      await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
      await flush(wrapper)
      await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-toast-region"]').text()).not.toContain('mensagem de outro módulo')
      expect(wrapper.findAll('[data-testid="acl-announcement"]')).toHaveLength(1)
    })

    it('leaves the global toast buffer untouched by every panel outcome', async () => {
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
      await flush(wrapper)
      await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-inheritance-toggle"]').trigger('click')
      await flush(wrapper)
      await wrapper.find('input[name="acknowledge"]').setValue(true)
      await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
      await flush(wrapper)
      expect(useToast().items.value).toEqual([])
    })

    it('empties the buffer when the resource changes, so the old message is never replayed', async () => {
      vi.mocked(http.get).mockResolvedValue({ data: { ...grantsPayload, resourceId: 'f2' } } as never)
      const wrapper = mountPanel()
      await flush(wrapper)
      await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
      await flush(wrapper)
      await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-announcement"]').exists()).toBe(true)
      await wrapper.setProps({ resourceId: 'f2' })
      await flush(wrapper)
      expect(wrapper.find('[data-testid="acl-announcement"]').exists()).toBe(false)
    })
  })
})

describe('AclPanel - a refused removal never leaves a dead dialog (TD-B73-04)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    useToast().clear()
    document.body.innerHTML = ''
    vi.spyOn(http, 'get').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
  })

  const refusals: ReadonlyArray<readonly [number, string | undefined]> = [
    [403, 'ACL_MANAGE_REQUIRED'],
    [409, 'ACL_GRANT_CONFLICT'],
    [422, 'ACL_NON_CANONICAL_PAYLOAD'],
    [503, 'ACL_SNAPSHOT_CHANGED'],
  ]

  it.each(refusals)('closes the dialog on a %i, shows the banner and the recovery that state deserves', async (status, code) => {
    // UX-B83-🟡-2: which action the banner offers is read from the shared recovery table by the error's
    // key, not assumed from the status. Before this batch every row asserted "retry present", which is
    // why a deterministic refusal (`lastManage`) and an anti-oracle denial both shipped with a retry.
    // The expectation is derived from the same table the panel reads, so the two cannot disagree.
    vi.mocked(http.delete).mockRejectedValueOnce(rejection(status, code))
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="confirm-dialog-panel"]').exists()).toBe(true)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)

    // No dead overlay: the table is back, with the reason and its recovery reachable.
    expect(wrapper.find('[data-testid="confirm-dialog-panel"]').exists()).toBe(false)
    const banner = wrapper.find('[data-testid="acl-error"]')
    expect(banner.exists()).toBe(true)
    // The key is resolved by the real mapper rather than restated here, and the expected control is
    // read off the real recovery table — so this asserts the composition, and cannot drift into
    // agreeing with a bug that both halves share.
    const key = mapAclErrorCode(toAclError(rejection(status, code)), 'save')
    expect(key).not.toBeNull()
    const recovery = recoveryForErrorKey(key)
    if (recovery === 'retry') {
      expect(wrapper.find('[data-testid="acl-retry"]').exists()).toBe(true)
    } else {
      expect(wrapper.find('[data-testid="acl-retry"]').exists()).toBe(false)
    }
    if (status !== 403) {
      expect(wrapper.find('[data-testid="acl-remove-g1"]').exists()).toBe(true)
    }
  })

  it('keeps the dialog open only while the request is in flight', async () => {
    let settle: () => void = () => undefined
    vi.mocked(http.delete).mockImplementationOnce(
      () => new Promise<never>((_resolve, reject) => {
        settle = () => reject(rejection(409, 'ACL_GRANT_CONFLICT'))
      }) as never,
    )
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="confirm-dialog-panel"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="confirm-dialog-button"]').attributes('disabled')).toBeDefined()
    settle()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="confirm-dialog-panel"]').exists()).toBe(false)
  })

  it('retries a refused removal straight from the table, with no extra gesture', async () => {
    vi.mocked(http.delete).mockRejectedValueOnce(rejection(409, 'ACL_GRANT_CONFLICT'))
    const backend = fakeAclBackend([
      { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'READ' },
    ])
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(true)
    await wrapper.find('[data-testid="acl-remove-g1"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    expect(http.delete).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="confirm-dialog-panel"]').exists()).toBe(false)
    expect(backend.state.grants).toHaveLength(0)
    expect(wrapper.find('[data-testid="acl-empty-inherited"]').exists()).toBe(true)
  })
})

describe('AclPanel - the EVERYONE banner follows the backend verdict (TD-B73-03)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    useToast().clear()
    document.body.innerHTML = ''
    vi.spyOn(http, 'get').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
  })

  it('keeps the warning while another EVERYONE grant is left, and clears it after the last one', async () => {
    fakeAclBackend([everyoneGrant('g9'), everyoneGrant('g10')])
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-warning-everyone"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="acl-remove-g9"]').exists()).toBe(true)

    await wrapper.find('[data-testid="acl-remove-g9"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-warning-everyone"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="acl-remove-g10"]').exists()).toBe(true)

    await wrapper.find('[data-testid="acl-remove-g10"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-warning-everyone"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="acl-everyone-marker"]').exists()).toBe(false)
  })

  it('never clears the banner from the local list when the backend still reports the exposure', async () => {
    vi.mocked(http.get).mockResolvedValue({ data: everyonePayload } as never)
    vi.mocked(http.delete).mockResolvedValue({} as never)
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-remove-g9"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await flush(wrapper)
    // The server verdict is authoritative: the exposure is still reported, so the banner stays.
    expect(wrapper.find('[data-testid="acl-warning-everyone"]').exists()).toBe(true)
  })

  it('does not blink the table away while the refetch runs', async () => {
    fakeAclBackend([everyoneGrant('g9')])
    const wrapper = mountPanel()
    await flush(wrapper)
    await wrapper.find('[data-testid="acl-remove-g9"]').trigger('click')
    await flush(wrapper)
    await wrapper.find('[data-testid="confirm-dialog-button"]').trigger('click')
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="acl-skeleton"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="acl-remove-g9"]').exists()).toBe(true)
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-skeleton"]').exists()).toBe(false)
  })
})

/**
 * B7.3-UX-A — P1-06 / P2-05 / P2-06 on the panel itself. Touch targets are asserted on the Tailwind
 * class (`min-h-11` = 44px) because jsdom/happy-dom has no layout engine; the DOM measurement that
 * validates the inference is the harness step at 375x800 and 1280x800.
 */
describe('B7.3-UX-A — panel targets, header exit and initial focus', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
    useToast().clear()
    document.body.innerHTML = ''
    vi.spyOn(http, 'get').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
  })

  it('gives the row action buttons a 44x44 target with 8px of spacing (P1-06)', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    const edit = wrapper.find('[data-testid="acl-edit-g1"]')
    const remove = wrapper.find('[data-testid="acl-remove-g1"]')
    for (const node of [edit, remove]) {
      expect(node.classes()).toContain('min-h-11')
      expect(node.classes()).toContain('min-w-11')
    }
    // 4px apart was the old value; the rule is >= 8px so the two destructive/neutral targets are
    // not read as one control.
    expect(wrapper.find('[data-testid="acl-edit-g1"]').element.closest('span')?.className).toContain('gap-2')
  })

  it('puts a labelled close control in the header, above the fold (P2-05)', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    const close = wrapper.find('[data-testid="acl-close-header"]')
    expect(close.exists()).toBe(true)
    expect(close.attributes('aria-label')).toBe(ptBR.common.modal.close)
    // Same convention as the grant modal's X — one feature, one way out.
    expect(wrapper.find('[data-testid="modal-close"]').exists() || close.exists()).toBe(true)
    // It lives in the header block, not only ~700px below the title in the footer.
    const header = wrapper.find('[data-testid="acl-header"]')
    expect(header.find('[data-testid="acl-close-header"]').exists()).toBe(true)
  })

  it('still offers the footer close, so no exit was removed (P2-05)', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-close"]').exists()).toBe(true)
  })

  it('puts the initial focus on the panel title, not on the inheritance switch (P2-06)', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    await new Promise((r) => setTimeout(r, 0))
    expect(document.activeElement?.id).toBe('acl-panel-title')
  })

  it('keeps the title focusable programmatically without adding it to the tab order', async () => {
    const wrapper = mountPanel()
    await flush(wrapper)
    const title = wrapper.find('#acl-panel-title')
    expect(title.attributes('tabindex')).toBe('-1')
  })
})

/**
 * UX-B83-🟡-2 — `orient` was mapped and never implemented.
 *
 * `errorRecovery` classified `noAccess` as `orient` while the panel rendered `acl-retry`
 * unconditionally, and the harness check 15 measured the anti-oracle banner *including* "Tentar
 * novamente". A retry on a denial that is deterministic by construction is the shape the whole
 * recovery table exists to prevent, and it is worse than no button: it promises that repeating the
 * action is worth something.
 *
 * The test is written against the **class**, not one key: every `orient` key the ACL can produce is
 * injected, and the assertion is that none of them yields a retry.
 */
describe('AclPanel — orient never renders a retry (UX-B83-🟡-2)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
    useToast().clear()
    document.body.innerHTML = ''
    vi.spyOn(http, 'put').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
  })

  const orientStatuses: ReadonlyArray<readonly [number, string | undefined]> = [
    [403, 'ACL_MANAGE_REQUIRED'],
    [404, undefined],
    [422, 'ACL_NON_CANONICAL_PAYLOAD'],
  ]

  it.each(orientStatuses)('a %i on the load renders no retry', async (status, code) => {
    vi.spyOn(http, 'get').mockRejectedValue(rejection(status, code))
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-error"]').exists()).toBe(true)
    // The premise, asserted rather than assumed: this status really is an `orient` key.
    expect(recoveryForErrorKey(mapAclErrorCode(toAclError(rejection(status, code)), 'load'))).toBe('orient')
    expect(wrapper.find('[data-testid="acl-retry"]').exists()).toBe(false)
  })

  it('a 409 on the load — a conflict a refetch can settle — is the case that keeps the retry', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(rejection(409, undefined))
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(recoveryForErrorKey(mapAclErrorCode(toAclError(rejection(409, undefined)), 'load'))).toBe('retry')
    expect(wrapper.find('[data-testid="acl-retry"]').exists()).toBe(true)
  })

  it('the anti-oracle no-access state keeps both ways out named: the message and the control', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(rejection(404))
    const wrapper = mountPanel()
    await flush(wrapper)
    const banner = wrapper.find('[data-testid="acl-error"]')
    expect(banner.text()).toContain('Volte ao Drive')
    expect(banner.text()).toContain('administrador')
    // The control is labelled in the user's vocabulary and says what it does, and it closes.
    const back = wrapper.find('[data-testid="acl-back"]')
    expect(back.attributes('aria-label')).toBe('Voltar ao Drive')
    expect(back.attributes('title')).toContain('pode não existir')
    await back.trigger('click')
    expect(wrapper.emitted('close')).toBeTruthy()
  })

  it('a transient load failure keeps the retry, so the change did not remove the useful one', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(rejection(503))
    const wrapper = mountPanel()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="acl-retry"]').exists()).toBe(true)
  })

  // ------------------------------------------------------------------
  // FE-03 — AclPanel blocked on a personal node (ADR-025 / REQ-B-07/08)
  // ------------------------------------------------------------------

  it('whenPersonalNode_thenPanelIsBlockedWithNoWriteControls', async () => {
    const wrapper = mountPanel({ personal: true })
    await flush(wrapper)
    // REQ-B-07: header and banner name the personal area; the message is a note, never an alert.
    expect(wrapper.find('#acl-panel-title').text()).toContain('Meus Documentos')
    const blocked = wrapper.find('[data-testid="acl-personal-blocked"]')
    expect(blocked.exists()).toBe(true)
    expect(blocked.attributes('role')).toBe('note')
    expect(blocked.text()).toContain('área pessoal')
    // No write affordances at all.
    expect(isPresent('acl-add')).toBe(false)
    expect(isPresent('acl-inheritance-card')).toBe(false)
    expect(isPresent('acl-inheritance-toggle')).toBe(false)
    // The grant modal is never mounted on a personal node.
    expect(wrapper.findComponent({ name: 'GrantFormModal' }).exists()).toBe(false)
    // The owner's grant is still listed, read-only (no action buttons).
    expect(isPresent('acl-edit-g1')).toBe(false)
    expect(isPresent('acl-remove-g1')).toBe(false)
  })

  it('whenPersonalNode_thenTheGenericReadOnlyNoteIsNotShown', async () => {
    const wrapper = mountPanel({ personal: true })
    await flush(wrapper)
    expect(isPresent('acl-readonly')).toBe(false)
    expect(isPresent('acl-personal-blocked')).toBe(true)
  })

  it('whenServerRefusesPersonalSharing_thenOrientWithBackToDrive', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: grantsPayload } as never)
    vi.spyOn(http, 'put').mockRejectedValue(
      rejection(403, 'PERSONAL_FOLDER_NOT_SHAREABLE'),
    )
    const wrapper = mountPanel({ personal: true })
    await flush(wrapper)
    // A refused write cannot happen through the UI (no add button), but the backstop message and its
    // orient recovery must be reachable if the panel learns it another way: the key and the recovery
    // are the contract the backend publishes.
    expect(recoveryForErrorKey('acl.errors.personalNotShareable')).toBe('orient')
    expect(mapAclErrorCode(toAclError(rejection(403, 'PERSONAL_FOLDER_NOT_SHAREABLE')), 'save')).toBe(
      'acl.errors.personalNotShareable',
    )
    wrapper.unmount()
  })
})
