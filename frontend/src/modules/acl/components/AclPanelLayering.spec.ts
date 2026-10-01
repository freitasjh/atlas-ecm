/**
 * B7.3-UX-A — layering contract of the ACL panel: which layer owns Escape, how many modal
 * layers exist, and where a write refusal is rendered.
 *
 * This spec does NOT stub `Teleport`, and as of the 2nd round neither does `AclPanel.spec.ts`: that
 * file used to declare `stubs: { Teleport: true }`, which inlines the grant modal inside the panel's
 * own dialog and would manufacture a nested-dialog bug that the browser never shows (`Modal.vue`
 * teleports to `body`). That forgery already cost one full review round, because a reviewer read the
 * forged DOM and reported a bug that does not exist. A layering spec that stubs Teleport is not a
 * layering spec, so this one mounts the real tree and queries `document.body`.
 */
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import AclPanel from '@/modules/acl/components/AclPanel.vue'
import { http } from '@/lib/axios'

const payload = {
  resourceType: 'FOLDER',
  resourceId: 'f1',
  inheritPermissions: true,
  grants: [
    { id: 'g1', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'READ' },
    { id: 'g2', subjectType: 'GROUP', subjectUserId: null, subjectGroupId: 'gr1', subjectLabel: 'Financeiro', level: 'MANAGE' },
  ],
  warnings: [],
}

const candidates = [
  { id: 'u1', label: 'Ana Souza' },
  { id: 'u2', label: 'Bruno Lima' },
]

function mountPanel(props: Record<string, unknown> = {}): VueWrapper {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  const host = document.createElement('div')
  document.body.appendChild(host)
  return mount(AclPanel, {
    props: { open: true, resourceType: 'folder', resourceId: 'f1', resourceName: 'Contratos', candidates, ...props },
    global: { plugins: [createPinia(), i18n] },
    attachTo: host,
  }) as unknown as VueWrapper
}

async function tick(wrapper: VueWrapper): Promise<void> {
  await new Promise((r) => setTimeout(r, 0))
  await wrapper.vm.$nextTick()
}

function q<T extends HTMLElement = HTMLElement>(testid: string): T | null {
  return document.body.querySelector<T>(`[data-testid="${testid}"]`)
}

function pressEscapeFromInside(testid: string): void {
  const el = q(testid)
  if (!el) throw new Error(`missing ${testid}`)
  el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }))
}

describe('ACL panel layering (B7.3-UX-A · P1-09 / P1-05)', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(http, 'get').mockResolvedValue({ data: payload } as never)
    vi.spyOn(http, 'put').mockResolvedValue({ data: payload } as never)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  describe('P1-09 — Escape closes only the topmost layer', () => {
    it('keeps exactly one modal layer in the DOM while the grant form is open', async () => {
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-add')?.click()
      await tick(wrapper)

      expect(q('grant-modal')).not.toBeNull()
      // Two simultaneous `aria-modal="true"` is a contradiction for a screen reader: it is told
      // there are two modal layers when the user can only act on one.
      expect(document.body.querySelectorAll('[aria-modal="true"]')).toHaveLength(1)

      await tick(wrapper)
      expect(q('acl-panel')).not.toBeNull()
    })

    it('closes only the grant form on Escape, leaving the panel open and unreloaded', async () => {
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-add')?.click()
      await tick(wrapper)
      expect(q('grant-modal')).not.toBeNull()

      const getCallsBeforeEscape = vi.mocked(http.get).mock.calls.length
      pressEscapeFromInside('grant-search')
      await tick(wrapper)

      expect(q('grant-modal')).toBeNull()
      expect(q('acl-panel')).not.toBeNull()
      expect(wrapper.emitted('close')).toBeUndefined()
      // The panel was not reopened-and-reloaded behind the user's back: the draft loss of P1-09
      // came from the panel being torn down and re-read, not from the form being unmounted.
      expect(vi.mocked(http.get).mock.calls).toHaveLength(getCallsBeforeEscape)
      expect(q('acl-edit-g1')).not.toBeNull()
    })

    it('lets a second Escape, from the panel, close the panel', async () => {
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-add')?.click()
      await tick(wrapper)
      pressEscapeFromInside('grant-search')
      await tick(wrapper)
      expect(q('acl-panel')).not.toBeNull()

      // The panel keeps its own trap for the case in which no overlay is open.
      pressEscapeFromInside('acl-inheritance-toggle')
      await tick(wrapper)
      expect(wrapper.emitted('close')).toHaveLength(1)
    })

    it('does not emit close when Escape is pressed inside a confirmation overlay (A3)', async () => {
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-remove-g1')?.click()
      await tick(wrapper)
      expect(q('confirm-dialog-panel')).not.toBeNull()

      // The OTHER overlay path, and the one that is not a portal: `ConfirmDialog.vue` renders inline,
      // as a sibling of `acl-body` rather than inside it. So its keydown does not even reach the
      // panel's own trap — the panel is protected by DOM position here, not by any flag. Asserted so
      // that moving the dialog inside `acl-body` (a plausible "harmless" refactor) fails loudly
      // instead of silently making one Escape close two layers.
      pressEscapeFromInside('confirm-dialog-panel')
      await tick(wrapper)

      expect(q('confirm-dialog-panel')).toBeNull()
      expect(wrapper.emitted('close')).toBeUndefined()
      expect(q('acl-panel')).not.toBeNull()
    })

    it('drops the panel modal flag for a confirmation overlay too, not only for the grant form', async () => {
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-remove-g1')?.click()
      await tick(wrapper)
      expect(q('confirm-dialog-panel')).not.toBeNull()
      expect(document.body.querySelectorAll('[aria-modal="true"]')).toHaveLength(1)
      await tick(wrapper)
      expect(q('acl-panel')).not.toBeNull()
    })
  })

  describe('DEC-A11Y-05 — a write in flight is still exactly one destination (A5)', () => {
    // The `saving` note used to carry its own `aria-live="polite"`, so for the whole duration of a
    // write the panel held TWO live regions: the note and the buffer. The invariant test above
    // passed only because `isSaving` was false in every case it exercised, so the second destination
    // was one assertion away from being reported. These two cases exercise the saving state on both
    // overlay paths.
    const panelSinks = (): Element[] =>
      Array.from(q('acl-body')?.querySelectorAll('[aria-live]:not([aria-live="off"]), [role="alert"]') ?? [])

    it('keeps one destination while a removal is in flight behind the confirm overlay', async () => {
      // A DELETE that never settles, so `isSaving` stays true for the whole assertion window.
      vi.mocked(http.delete).mockImplementation(() => new Promise(() => {}) as never)
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-remove-g1')?.click()
      await tick(wrapper)
      q('confirm-dialog-button')?.click()
      await tick(wrapper)

      expect(q('confirm-dialog-panel')).not.toBeNull()
      expect(q('acl-saving')).not.toBeNull()
      // The note is legible text, not a destination: this is the assertion that failed before.
      expect(q('acl-saving')?.hasAttribute('aria-live')).toBe(false)
      expect(panelSinks()).toHaveLength(1)
      expect(panelSinks()[0]?.getAttribute('data-testid')).toBe('acl-toast-region')
      // And the single destination is what says it, so the wait is spoken rather than merely drawn.
      expect(q('acl-toast-region')?.textContent).toContain(ptBR.acl.form.saving)
      // Page-wide, for the same reason: the confirm dialog is not a portal, so it sits beside the
      // panel and a second destination anywhere would be audible twice.
      expect(document.body.querySelectorAll('[aria-live]:not([aria-live="off"]), [role="alert"]')).toHaveLength(1)
      await tick(wrapper)
    })

    it('keeps one destination while a save is in flight behind the grant form', async () => {
      vi.mocked(http.put).mockImplementation(() => new Promise(() => {}) as never)
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-add')?.click()
      await tick(wrapper)
      await q('grant-advanced-toggle')?.click()
      await tick(wrapper)
      q('grant-candidate-u2')?.click()
      await tick(wrapper)
      q('grant-save')?.click()
      await tick(wrapper)

      expect(q('grant-modal')).not.toBeNull()
      // The panel's own region steps aside for the dialog's, so the panel holds none...
      expect(panelSinks()).toHaveLength(0)
      // ...and the dialog holds exactly one, which speaks the wait.
      const dialogSinks = Array.from(
        q('grant-modal')?.querySelectorAll('[aria-live]:not([aria-live="off"]), [role="alert"]') ?? [],
      )
      expect(dialogSinks).toHaveLength(1)
      expect(dialogSinks[0]?.textContent).toContain(ptBR.acl.form.saving)
      expect(document.body.querySelectorAll('[aria-live]:not([aria-live="off"]), [role="alert"]')).toHaveLength(1)
      await tick(wrapper)
    })
  })

  describe('P1-05 — a write refusal is rendered once, in the layer that owns it', () => {
    it('renders the refusal inside the grant form and not again in the panel behind it', async () => {
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-add')?.click()
      await tick(wrapper)
      // Choosing an existing subject is the deterministic duplicate refusal, decided client-side
      // and surfaced by the panel as `formError`.
      q('grant-candidate-u1')?.click()
      await tick(wrapper)
      ;(q('grant-save') as HTMLButtonElement | null)?.click()
      await tick(wrapper)

      const insideModal = q('grant-modal')
      expect(insideModal).not.toBeNull()
      const refusalsInModal = insideModal?.querySelectorAll('[data-testid="grant-form-error"]') ?? []
      expect(refusalsInModal).toHaveLength(1)
      expect(refusalsInModal[0]?.textContent).toContain(ptBR.acl.errors.duplicateSubject)
      // Visible, but not itself an announcement sink: the live region below speaks it once.
      expect(refusalsInModal[0]?.getAttribute('role')).toBe('note')
      expect(refusalsInModal[0]?.hasAttribute('aria-live')).toBe(false)

      // The panel behind the scrim must not repeat the same string: the user cannot read it there.
      expect(q('acl-error')).toBeNull()
      // The modal stays open — the form kept what was typed (TD-B73-04 behaviour, preserved).
      expect(q('grant-modal')).not.toBeNull()
      await tick(wrapper)
      expect(q('acl-panel')).not.toBeNull()
    })

    it('has exactly one announcement sink, and it lives in the top layer (P1-05 + P1-07)', async () => {
      const wrapper = mountPanel()
      await tick(wrapper)
      // No overlay: the panel's own region is the single destination.
      expect(q('acl-toast-region')).not.toBeNull()
      expect(q('grant-modal')).toBeNull()
      // Scoped to the panel: the panel owns exactly one destination when it owns the screen.
      // `aria-live="off"` is an explicit "never announce" marker, not a destination, and
      // `[role="alert"]` is a destination whatever its `aria-live` says — same selector and same
      // scope the harness check and UX-PARECER-B8.3 use, so the three cannot drift apart.
      const panelSinks = (): Element[] =>
        Array.from(q('acl-body')?.querySelectorAll('[aria-live]:not([aria-live="off"]), [role="alert"]') ?? [])
      expect(panelSinks().length).toBe(1)
      expect(panelSinks()[0]?.getAttribute('data-testid')).toBe('acl-toast-region')

      q('acl-add')?.click()
      await tick(wrapper)

      // With the form up, the panel's region steps aside and the dialog's sink is the only one. A
      // second region here would speak the same refusal twice, and the panel's would speak it from
      // behind the form's scrim.
      expect(q('acl-toast-region')).toBeNull()
      expect(q('grant-modal-live')).not.toBeNull()
      expect(q('grant-modal')?.contains(q('grant-modal-live') ?? null)).toBe(true)
      // The dialog has exactly one destination, and it is inside the dialog.
      const dialogSinks = Array.from(
        q('grant-modal')?.querySelectorAll('[aria-live]:not([aria-live="off"]), [role="alert"]') ?? [],
      )
      expect(dialogSinks).toHaveLength(1)
      expect(dialogSinks[0]?.getAttribute('data-testid')).toBe('grant-modal-live')
      await tick(wrapper)
      expect(q('acl-panel')).not.toBeNull()
    })

    it('hands the panel outcome to the dialog sink, and does not re-announce stale news on open', async () => {
      const wrapper = mountPanel()
      await tick(wrapper)
      // An outcome from before the form opened must not be spoken when the form mounts.
      expect(q('acl-toast-region')?.textContent).toBe('')
      q('acl-add')?.click()
      await tick(wrapper)
      expect(q('grant-modal-live')?.textContent).toBe('')
      await tick(wrapper)
      expect(q('acl-panel')).not.toBeNull()
    })

    it('does not lose the save outcome when the dialog closes under it (regression)', async () => {
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-add')?.click()
      await tick(wrapper)
      await q('grant-advanced-toggle')?.click()
      await tick(wrapper)
      // A candidate the search offers is a valid, non-duplicate subject, so the write is accepted
      // and the dialog closes — which is the moment the panel's region is re-created. A live region
      // created already populated stays silent, so the outcome must be filled on the tick after
      // mount or the user hears nothing at all.
      q('grant-candidate-u2')?.click()
      await tick(wrapper)
      q('grant-save')?.click()
      await tick(wrapper)
      await tick(wrapper)
      expect(q('grant-modal')).toBeNull()
      const announcement = q('acl-announcement')
      expect(announcement).not.toBeNull()
      expect(announcement?.textContent).toBeTruthy()
      expect(announcement?.textContent).toContain(ptBR.acl.toasts.saved)
      await tick(wrapper)
      expect(q('acl-panel')).not.toBeNull()
    })

    it('keeps the refusal in the panel when no overlay owns it', async () => {
      vi.mocked(http.delete).mockRejectedValue({ response: { status: 422, data: { message: 'rejeitado', status: 422 } } })
      const wrapper = mountPanel()
      await tick(wrapper)
      q('acl-remove-g1')?.click()
      await tick(wrapper)
      q('confirm-dialog-button')?.click()
      await tick(wrapper)

      expect(q('acl-error')).not.toBeNull()
      expect(q('acl-error')?.textContent).toContain(ptBR.acl.errors.payloadRejected)
      await tick(wrapper)
      expect(q('acl-panel')).not.toBeNull()
    })
  })

  /**
   * FE-02 (`acl-root-everyone-permissao-perdida`) — the submit gate is a THIRD overlay.
   *
   * `hasOpenOverlay` is the flag that keeps the panel from claiming modality while a child owns the
   * screen. A new modal child that is not added to it is a SILENT a11y failure: two
   * `aria-modal="true"` in the DOM, no visual symptom, no test failing. This is the test the UX
   * parecer asked for by name, because the existing ones only covered the other two overlays.
   */
  describe('FE-02 — the sole-EVERYONE gate is a modal layer like the other two', () => {
    const everyoneManagePayload = {
      resourceType: 'FOLDER',
      resourceId: 'f1',
      inheritPermissions: false,
      grants: [
        { id: 'g1', subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, subjectLabel: null, level: 'MANAGE' },
        { id: 'g2', subjectType: 'USER', subjectUserId: 'u1', subjectGroupId: null, subjectLabel: 'Ana', level: 'MANAGE' },
      ],
      warnings: [{ code: 'EVERYONE_PUBLIC_EXPOSURE', subjectType: 'EVERYONE' }],
    }

    /**
     * `ConfirmDialog` is the shared component all three confirmations use, so its testids are the
     * same for each of them — which is why the gate is identified by its CONTENT and not by a
     * bespoke id. A wrapper-level testid would have meant editing a component three other specs
     * assert on, for no assertion the content check does not already make.
     */
    function gateDialog(): HTMLElement | null {
      const dialog = q('confirm-dialog-panel')
      return dialog?.textContent?.includes(ptBR.acl.guard.everyoneSoleManage.title) ? dialog : null
    }

    /** The fixture has to be in place BEFORE the mount: the panel reads once, on open. */
    function mountWithEveryoneManage(): VueWrapper {
      vi.mocked(http.get).mockResolvedValue({ data: everyoneManagePayload } as never)
      return mountPanel()
    }

    async function openGate(wrapper: VueWrapper): Promise<void> {
      await tick(wrapper)
      // Lower Ana from MANAGE to DELETE: EVERYONE becomes the only MANAGE, which is the payload the
      // gate is for. The case the modal cannot see on its own — it only knows the row being edited.
      q('acl-edit-g2')?.click()
      await tick(wrapper)
      await q('grant-level-MANAGE')?.click()
      await tick(wrapper)
      q('grant-save')?.click()
      await tick(wrapper)
      await tick(wrapper)
    }

    it('keeps the PANEL out of the modal layer while the gate is open, and exactly the two expected modals', async () => {
      const wrapper = mountWithEveryoneManage()
      await tick(wrapper)
      await openGate(wrapper)

      expect(gateDialog()).not.toBeNull()
      expect(gateDialog()?.textContent).toContain(ptBR.acl.guard.everyoneSoleManage.title)

      // What `hasOpenOverlay` actually protects: the PANEL must not be a modal layer while a child
      // owns the screen. Two `aria-modal="true"` elements here are the gate and the grant form
      // underneath it, which stays open on purpose (the draft is the user's) — a documented stack,
      // not a second claim by the panel. A regression that dropped the flag's new term would put
      // `acl-panel` in this list and fail the assertion right below.
      const modals = Array.from(document.body.querySelectorAll('[aria-modal="true"]'))
      expect(modals.map((el) => el.getAttribute('data-testid')).sort())
        .toEqual(['confirm-dialog-panel', 'modal-panel'])
      // The panel's own dialog element is the one `hasOpenOverlay` drives.
      expect(q('acl-body')?.getAttribute('aria-modal')).toBe('false')
      expect(modals.some((el) => el.getAttribute('data-testid') === 'acl-body')).toBe(false)
      await tick(wrapper)
      expect(q('acl-panel')).not.toBeNull()
    })

    it('describes the dialog and never announces through a second sink', async () => {
      const wrapper = mountWithEveryoneManage()
      await tick(wrapper)
      await openGate(wrapper)

      const dialog = gateDialog()
      expect(dialog?.getAttribute('role')).toBe('dialog')
      expect(dialog?.getAttribute('aria-modal')).toBe('true')
      expect(dialog?.getAttribute('aria-labelledby')).toBeTruthy()
      expect(dialog?.getAttribute('aria-describedby')).toBeTruthy()
      // DEC-A11Y-05: the dialog IS a destination, so it must not ADD one. The single sink on screen
      // is the grant form's, which the panel steps aside for — the same handover the form's own
      // layering test asserts, now with a second dialog on top of it.
      const sinks = Array.from(document.body.querySelectorAll('[aria-live]:not([aria-live="off"]), [role="alert"]'))
      expect(sinks).toHaveLength(1)
      expect(sinks[0]?.getAttribute('data-testid')).toBe('grant-modal-live')
      await tick(wrapper)
    })

    it('closes the gate on Escape without closing the panel and without sending the write', async () => {
      const wrapper = mountWithEveryoneManage()
      await tick(wrapper)
      await openGate(wrapper)
      expect(gateDialog()).not.toBeNull()

      pressEscapeFromInside('confirm-dialog-panel')
      await tick(wrapper)

      expect(gateDialog()).toBeNull()
      expect(q('acl-panel')).not.toBeNull()
      expect(wrapper.emitted('close')).toBeUndefined()
      expect(vi.mocked(http.put)).not.toHaveBeenCalled()
    })

    /**
     * The a11y tree is not the paint order. `GrantFormModal`'s `Modal` teleports to `body` and
     * `ConfirmDialog` renders inline inside the panel, so with the same `z-50` the still-open form
     * paints OVER the gate: the dialog is announced, its checkbox toggles, and its confirm button is
     * covered by the form's own "Salvar" — a gate the user cannot use, discovered only by hitting
     * the button and getting someone else's. H3 found this in a real browser at 375x800.
     */
    it('paints the gate ABOVE the still-open grant form, so its confirm is really clickable', async () => {
      const wrapper = mountWithEveryoneManage()
      await tick(wrapper)
      await openGate(wrapper)

      // The a11y tree is not the paint order, and `happy-dom` has no layout engine, so this asserts
      // the two things that actually decide it. `div.acl-panel` is a fixed `z-50` element and so owns
      // a stacking context: a z-index on any child of it is resolved INSIDE that context and can
      // never lift the child above a sibling of the panel. The grant form is such a sibling
      // (`Modal.vue` teleports to `body`), so the gate has to be in the same context as the form.
      // Raising the layer alone was tried first and did not work — measured in a browser at 375x800.
      const layerOf = (el: Element | null | undefined): number => {
        const cls = el?.getAttribute('class') ?? ''
        const match = cls.match(/z-\[(\d+)\]|z-(\d+)/)
        return match ? Number(match[1] ?? match[2]) : 0
      }
      const gate = gateDialog()
      const gateOverlay = gate?.closest('div.fixed')
      const formOverlay = q('modal-backdrop')

      expect(gate).not.toBeNull()
      expect(formOverlay).not.toBeNull()
      expect(gateOverlay?.parentElement, 'o portão precisa ser teleportado para body, como o formulário')
        .toBe(document.body)
      expect(formOverlay?.parentElement).toBe(document.body)
      expect(layerOf(gateOverlay), 'e precisa de uma camada acima da do formulário')
        .toBeGreaterThan(layerOf(formOverlay))
    })

    it('sends the write exactly once after an explicit confirmation', async () => {
      const wrapper = mountWithEveryoneManage()
      await tick(wrapper)
      await openGate(wrapper)

      const acknowledge = gateDialog()?.querySelector('input[name="acknowledge"]') as HTMLInputElement | null
      expect(acknowledge).not.toBeNull()
      // The checkbox is not a stamp: the confirm button stays disabled until it is ticked.
      expect((q('confirm-dialog-button') as HTMLButtonElement | null)?.disabled).toBe(true)
      acknowledge!.click()
      await tick(wrapper)
      q('confirm-dialog-button')?.click()
      await tick(wrapper)
      await tick(wrapper)

      expect(vi.mocked(http.put)).toHaveBeenCalledTimes(1)
      expect(gateDialog()).toBeNull()
    })
  })
})
