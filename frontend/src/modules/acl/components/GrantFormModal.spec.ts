import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import GrantFormModal from '@/modules/acl/components/GrantFormModal.vue'
import type { AclSubjectCandidate } from '@/modules/acl/model/acl'
import { http } from '@/lib/axios'
import { GRANT_CANDIDATES_DEBOUNCE_MS } from '@/modules/acl/composables/useGrantCandidates'

const candidates: AclSubjectCandidate[] = [
  { id: 'u1', label: 'Ana Souza' },
  { id: 'u2', label: 'Bruno Lima' },
]

function mountModal(props: Record<string, unknown> = {}): VueWrapper {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(GrantFormModal, {
    props: { open: true, candidates, ...props },
    attachTo: el,
    global: { plugins: [createPinia(), i18n] },
  }) as unknown as VueWrapper
}

function q<T extends HTMLElement = HTMLElement>(testid: string): T | null {
  return document.body.querySelector<T>(`[data-testid="${testid}"]`)
}

function input(testid: string): HTMLInputElement {
  const el = q(testid)
  if (!el) throw new Error(`missing ${testid}`)
  return el as HTMLInputElement
}

async function click(testid: string): Promise<void> {
  q(testid)?.click()
  await new Promise((r) => setTimeout(r, 0))
}

/** P1-08: the raw identifier lives behind a closed disclosure, so tests must open it. */
async function openAdvanced(): Promise<void> {
  await click('grant-advanced-toggle')
}

/** P1-07: the message is spoken by the one sink, and shown by a decorative note. */
function expectRefusalShownAsNote(testid = 'grant-form-error'): void {
  const note = q(testid)
  expect(note).not.toBeNull()
  expect(note?.getAttribute('role')).toBe('note')
  expect(note?.hasAttribute('aria-live')).toBe(false)
  expect(q('grant-modal-live')?.textContent).toBe(note?.textContent?.trim())
}

describe('GrantFormModal', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    vi.spyOn(http, 'get').mockResolvedValue({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20 } } as never)
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('renders subject radio cards with USER selected by default', () => {
    mountModal()
    expect(q('grant-modal')).not.toBeNull()
    expect(q('grant-subject-USER')?.getAttribute('aria-checked')).toBe('true')
    expect(q('grant-subject-GROUP')).not.toBeNull()
    expect(q('grant-subject-EVERYONE')).not.toBeNull()
  })

  it('disables search when EVERYONE is selected', async () => {
    const wrapper = mountModal()
    await click('grant-subject-EVERYONE')
    await wrapper.vm.$nextTick()
    expect(input('grant-search').disabled).toBe(true)
    await openAdvanced()
    expect(input('grant-subject-id').disabled).toBe(true)
    expect(q('grant-subject-search-hint')).not.toBeNull()
  })

  it('shows chip after choosing a candidate', async () => {
    const wrapper = mountModal()
    await click('grant-candidate-u1')
    await wrapper.vm.$nextTick()
    expect(q('grant-chip')).not.toBeNull()
    expect(q('grant-chip')?.textContent).toContain('Ana Souza')
  })

  it('offers every level as a native checkbox inside the same 2x2 grid', () => {
    mountModal()
    for (const level of ['READ', 'WRITE', 'DELETE', 'MANAGE']) {
      const el = q(`grant-level-${level}`)
      expect(el?.tagName).toBe('INPUT')
      expect(el?.getAttribute('type')).toBe('checkbox')
    }
    expect(q('grant-level-grid')?.className).toContain('grid-cols-2')
    expect(document.body.textContent).toContain('cumulativos')
  })

  it('keeps READ as the base capability and starts with it checked', () => {
    mountModal()
    expect(input('grant-level-READ').checked).toBe(true)
    expect(input('grant-level-WRITE').checked).toBe(false)
  })

  it('checking WRITE includes READ and the payload is cumulative and ordered', async () => {
    const wrapper = mountModal()
    await click('grant-candidate-u2')
    await click('grant-level-WRITE')
    await wrapper.vm.$nextTick()
    expect(input('grant-level-READ').checked).toBe(true)
    expect(input('grant-level-READ').getAttribute('aria-checked')).toBe('true')
    await click('grant-save')
    expect(wrapper.emitted('save')?.[0]?.[0]).toMatchObject({
      subjectType: 'USER',
      subjectUserId: 'u2',
      permissions: ['READ', 'WRITE'],
    })
  })

  it('checking DELETE includes every previous level', async () => {
    const wrapper = mountModal()
    await click('grant-candidate-u1')
    await click('grant-level-DELETE')
    await wrapper.vm.$nextTick()
    expect(input('grant-level-MANAGE').checked).toBe(false)
    await click('grant-save')
    expect(wrapper.emitted('save')?.[0]?.[0]).toMatchObject({ permissions: ['READ', 'WRITE', 'DELETE'] })
  })

  it('unchecking READ clears the levels that depend on it', async () => {
    const wrapper = mountModal()
    await click('grant-level-MANAGE')
    await click('grant-level-READ')
    await wrapper.vm.$nextTick()
    for (const level of ['READ', 'WRITE', 'DELETE', 'MANAGE']) {
      expect(input(`grant-level-${level}`).checked).toBe(false)
    }
    await click('grant-save')
    expect(wrapper.emitted('save')).toBeFalsy()
    expectRefusalShownAsNote()
  })

  it('never emits the legacy level field', async () => {
    const wrapper = mountModal()
    await click('grant-candidate-u1')
    await click('grant-save')
    const input = wrapper.emitted('save')?.[0]?.[0] as Record<string, unknown>
    expect(input).not.toHaveProperty('level')
    expect(input['permissions']).toEqual(['READ'])
  })

  it('moves focus with the arrow keys inside the level group', async () => {
    const wrapper = mountModal()
    await wrapper.vm.$nextTick()
    input('grant-level-READ').focus()
    input('grant-level-READ').dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }))
    await new Promise((r) => setTimeout(r, 0))
    expect(document.activeElement?.getAttribute('data-testid')).toBe('grant-level-WRITE')
    input('grant-level-WRITE').dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }))
    await new Promise((r) => setTimeout(r, 0))
    expect(document.activeElement?.getAttribute('data-testid')).toBe('grant-level-MANAGE')
    input('grant-level-MANAGE').dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowUp', bubbles: true }))
    await new Promise((r) => setTimeout(r, 0))
    expect(document.activeElement?.getAttribute('data-testid')).toBe('grant-level-WRITE')
  })

  it('blocks save without subject and announces the refusal once', async () => {
    const wrapper = mountModal({ candidates: [] })
    await click('grant-save')
    expect(wrapper.emitted('save')).toBeFalsy()
    expectRefusalShownAsNote()
  })

  it('prefills editing grant with the cumulative level and keeps EVERYONE confirmed', async () => {
    const wrapper = mountModal({
      editing: { id: 'g1', subjectType: 'GROUP', subjectUserId: null, subjectGroupId: 'gr1', subjectLabel: 'Financeiro', level: 'MANAGE', visible: true },
      candidates: [],
    })
    await wrapper.vm.$nextTick()
    expect(q('grant-subject-GROUP')?.getAttribute('aria-checked')).toBe('true')
    expect(input('grant-level-MANAGE').checked).toBe(true)
    expect(q('grant-everyone-confirm')).toBeNull()
  })

  describe('EVERYONE exposure', () => {
    it('shows the inline warning and the "Toda a empresa" copy', async () => {
      mountModal()
      await click('grant-subject-EVERYONE')
      expect(q('grant-everyone-warning')).not.toBeNull()
      expect(document.body.textContent).toContain('Toda a empresa')
    })

    it('clears a previous subject selection when switching to EVERYONE', async () => {
      mountModal()
      await click('grant-candidate-u1')
      expect(q('grant-chip')).not.toBeNull()
      await click('grant-subject-EVERYONE')
      expect(q('grant-chip')).toBeNull()
      await openAdvanced()
      expect(input('grant-subject-id').value).toBe('')
    })

    it('keeps save disabled until the explicit confirmation is checked', async () => {
      const wrapper = mountModal()
      await click('grant-subject-EVERYONE')
      expect((q('grant-save') as HTMLButtonElement).disabled).toBe(true)
      await click('grant-save')
      expect(wrapper.emitted('save')).toBeFalsy()
      expect(q('grant-everyone-confirm-required')).not.toBeNull()
      await click('grant-everyone-confirm')
      await wrapper.vm.$nextTick()
      expect((q('grant-save') as HTMLButtonElement).disabled).toBe(false)
    })

    it('escalates to a danger warning when MANAGE is included', async () => {
      mountModal()
      await click('grant-subject-EVERYONE')
      expect(q('grant-everyone-warning')?.className).not.toContain('red')
      await click('grant-level-MANAGE')
      expect(q('grant-everyone-warning')?.className).toContain('red')
      expect(q('grant-everyone-danger')).not.toBeNull()
    })

    it('emits a cumulative payload with confirmPublicExposure once confirmed', async () => {
      const wrapper = mountModal()
      await click('grant-subject-EVERYONE')
      await click('grant-level-WRITE')
      await click('grant-everyone-confirm')
      await click('grant-save')
      expect(wrapper.emitted('save')?.[0]?.[0]).toEqual({
        subjectType: 'EVERYONE',
        subjectUserId: null,
        subjectGroupId: null,
        permissions: ['READ', 'WRITE'],
        confirmPublicExposure: true,
      })
    })

    it('marks the EVERYONE row label in the panel copy, not the raw code', () => {
      mountModal()
      expect(q('grant-subject-EVERYONE')?.textContent).toContain('Toda a empresa')
    })

    it('starts unconfirmed when editing an EVERYONE grant, so an escalation needs a fresh check', async () => {
      const wrapper = mountModal({
        editing: { id: 'g9', subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, subjectLabel: null, level: 'READ', visible: true },
        candidates: [],
      })
      await wrapper.vm.$nextTick()
      expect(q('grant-subject-EVERYONE')?.getAttribute('aria-checked')).toBe('true')
      expect(input('grant-everyone-confirm').checked).toBe(false)
      expect(q('grant-everyone-confirm-required')).not.toBeNull()
      expect((q('grant-save') as HTMLButtonElement).disabled).toBe(true)
      await click('grant-save')
      expect(wrapper.emitted('save')).toBeFalsy()
      // Save is blocked by the unconfirmed public exposure, and that demand is the one announcement.
      expect(q('grant-everyone-confirm-required')).not.toBeNull()
      expect(q('grant-modal-live')?.textContent).toContain(ptBR.acl.form.everyoneConfirmRequired)
      expect(document.body.querySelectorAll('[aria-live], [role="alert"]')).toHaveLength(1)
    })

    it('keeps save disabled when escalating an edited EVERYONE grant to MANAGE until re-checked', async () => {
      const wrapper = mountModal({
        editing: { id: 'g9', subjectType: 'EVERYONE', subjectUserId: null, subjectGroupId: null, subjectLabel: null, level: 'READ', visible: true },
        candidates: [],
      })
      await wrapper.vm.$nextTick()
      expect((q('grant-save') as HTMLButtonElement).disabled).toBe(true)
      await click('grant-level-MANAGE')
      expect(input('grant-level-MANAGE').checked).toBe(true)
      expect(q('grant-everyone-danger')).not.toBeNull()
      expect((q('grant-save') as HTMLButtonElement).disabled).toBe(true)
      await click('grant-everyone-confirm')
      await wrapper.vm.$nextTick()
      expect((q('grant-save') as HTMLButtonElement).disabled).toBe(false)
      await click('grant-save')
      expect(wrapper.emitted('save')?.[0]?.[0]).toEqual({
        subjectType: 'EVERYONE',
        subjectUserId: null,
        subjectGroupId: null,
        permissions: ['READ', 'WRITE', 'DELETE', 'MANAGE'],
        confirmPublicExposure: true,
      })
    })
  })

  describe('panel refusal', () => {
    it('renders the external refusal inline with the translated copy', async () => {
      const wrapper = mountModal({ externalError: 'acl.errors.duplicateSubject' })
      await wrapper.vm.$nextTick()
      // P1-05 / P1-07: visible as a neutral note, spoken once by the dialog's single sink.
      expectRefusalShownAsNote()
      expect(q('grant-form-error')?.textContent).toContain(ptBR.acl.errors.duplicateSubject)
    })

    it('asks the panel to clear the refusal once the subject changes', async () => {
      const wrapper = mountModal({ externalError: 'acl.errors.duplicateSubject' })
      await wrapper.vm.$nextTick()
      await openAdvanced()
      input('grant-subject-id').value = 'u9'
      input('grant-subject-id').dispatchEvent(new Event('input', { bubbles: true }))
      await wrapper.vm.$nextTick()
      expect(wrapper.emitted('clear-error')).toBeTruthy()
    })

    it('prefers the local validation error over a stale panel refusal', async () => {
      const wrapper = mountModal({ externalError: 'acl.errors.duplicateSubject' })
      await wrapper.vm.$nextTick()
      await click('grant-save')
      await wrapper.vm.$nextTick()
      expect(q('grant-form-error')?.textContent).toContain(ptBR.acl.form.required)
    })
  })

  describe('layout and accessibility', () => {
    it('scrolls a bounded body at 375px and keeps the footer reachable', () => {
      mountModal()
      const body = q('grant-modal-body')
      expect(body?.className).toContain('overflow-y-auto')
      expect(body?.className).toContain('max-h-')
    })

    it('associates every control with a label via for/id', async () => {
      const wrapper = mountModal()
      await openAdvanced()
      for (const id of ['grant-search', 'grant-subject-id', 'grant-level-READ', 'grant-level-MANAGE']) {
        expect(q(id)).not.toBeNull()
        expect(document.body.querySelector(`label[for="${id}"]`)).not.toBeNull()
      }
      await click('grant-subject-EVERYONE')
      expect(q('grant-everyone-confirm')?.id).toBe('grant-everyone-confirm')
      expect(document.body.querySelector('label[for="grant-everyone-confirm"]')).not.toBeNull()
      await wrapper.vm.$nextTick()
    })

    it('keeps interactive targets at 44px or more (B7.3-UX-A P1-06)', () => {
      mountModal()
      // `min-h-11` is Tailwind's 2.75rem = 44px. The project already uses it in the BaseDataTable
      // pagination; the grant form was the outlier.
      expect(q('grant-level-READ')?.closest('label')?.className).toContain('min-h-11')
      expect(q('grant-candidate-u1')?.className).toContain('min-h-11')
    })

    it('gives the EVERYONE confirmation a 44px target instead of a 16px checkbox', async () => {
      const wrapper = mountModal()
      await click('grant-subject-EVERYONE')
      await wrapper.vm.$nextTick()
      // The checkbox is the 16px glyph; the target is the label that wraps it.
      const target = q('grant-everyone-confirm')?.closest('label')
      expect(target?.className).toContain('min-h-11')
      expect(target?.className).toContain('cursor-pointer')
    })

    it('exposes the level group with a translated accessible name', () => {
      mountModal()
      const group = q('grant-level-READ')?.closest('[role="group"]')
      expect(group?.getAttribute('aria-label')).toBe(ptBR.acl.form.levelGroupLabel)
    })

    it('describes which levels are included', async () => {
      mountModal()
      await click('grant-level-MANAGE')
      expect(document.body.textContent).toContain('Inclui')
    })
  })

  /**
   * B7.3-UX-A — P1-07: one announcement destination per message (UX-R01 / DEC-A11Y-05), and a
   * label that names one control instead of three.
   */
  describe('B7.3-UX-A P1-07 — single announcement destination', () => {
    it('exposes exactly one announcement sink, in every state of the form', async () => {
      // No candidate override: the real search runs, so the "searching" state is reachable.
      const inFlight: { fail?: () => void } = {}
      vi.spyOn(http, 'get').mockImplementation(
        () =>
          new Promise((_resolve, reject) => {
            inFlight.fail = () => reject({ response: { status: 500, data: {} } })
          }),
      )
      const wrapper = mountModal({ candidates: [] })
      await wrapper.vm.$nextTick()
      const sinks = (): Element[] => Array.from(document.body.querySelectorAll('[aria-live], [role="alert"]'))

      // Initial state.
      expect(sinks()).toHaveLength(1)
      expect(sinks()[0]?.getAttribute('data-testid')).toBe('grant-modal-live')

      // A search in flight: still one sink.
      input('grant-search').value = 'An'
      input('grant-search').dispatchEvent(new Event('input', { bubbles: true }))
      await new Promise((r) => setTimeout(r, GRANT_CANDIDATES_DEBOUNCE_MS + 20))
      await wrapper.vm.$nextTick()
      expect(q('grant-searching')).not.toBeNull()
      expect(sinks()).toHaveLength(1)
      expect(q('grant-modal-live')?.textContent).toContain(ptBR.acl.form.searching)

      // A search that failed: still one sink, and it carries the message.
      inFlight.fail?.()
      await new Promise((r) => setTimeout(r, 0))
      await new Promise((r) => setTimeout(r, 0))
      await wrapper.vm.$nextTick()
      expect(q('grant-search-error')).not.toBeNull()
      expect(sinks()).toHaveLength(1)
      expect(q('grant-modal-live')?.textContent).toContain(ptBR.acl.form.searchError)
    })

    it('keeps the EVERYONE warning a decorative note that never re-announces on mount', async () => {
      const wrapper = mountModal()
      await click('grant-subject-EVERYONE')
      await wrapper.vm.$nextTick()

      const warning = q('grant-everyone-warning')
      expect(warning).not.toBeNull()
      // `role="alert"` re-announced on every mount: touching "Toda a empresa" re-spoke the notice.
      expect(warning?.getAttribute('role')).toBe('note')
      expect(warning?.hasAttribute('aria-live')).toBe(false)

      // And the confirm-required line does not become a second sink next to it.
      const required = q('grant-everyone-confirm-required')
      expect(required?.getAttribute('role')).toBe('note')
      expect(required?.hasAttribute('aria-live')).toBe(false)
      expect(document.body.querySelectorAll('[aria-live], [role="alert"]')).toHaveLength(1)
    })

    it('routes the EVERYONE confirmation demand into the single live region', async () => {
      const wrapper = mountModal()
      await click('grant-subject-EVERYONE')
      await wrapper.vm.$nextTick()
      const live = q('grant-modal-live')
      expect(live?.getAttribute('aria-live')).toBe('polite')
      expect(live?.textContent).toContain(ptBR.acl.form.everyoneConfirmRequired)
    })

    it('lets a single label name at most one control, and names the kind separately', () => {
      mountModal()
      // "Sujeito" used to be the accessible name of three different things: the subject-kind
      // radiogroup, the search field and the results listbox. At most one control may carry it.
      const controlsNamedBySubject = Array.from(document.body.querySelectorAll<HTMLElement>('[aria-label]')).filter(
        (el) => el.getAttribute('aria-label') === ptBR.acl.form.subjectLabel,
      )
      expect(controlsNamedBySubject).toHaveLength(0)

      // Exactly one control is associated with a <label> whose text is "Sujeito": the search field.
      const labels = Array.from(document.body.querySelectorAll('label'))
      const subjectLabels = labels.filter((label) => label.textContent?.trim() === ptBR.acl.form.subjectLabel)
      expect(subjectLabels).toHaveLength(1)
      const search = q('grant-search')
      expect(subjectLabels[0]?.getAttribute('for')).toBe(search?.id)

      // The subject *kind* is a different question and gets its own name.
      const radiogroup = document.body.querySelector('[role="radiogroup"]')
      const labelledBy = radiogroup?.getAttribute('aria-labelledby')
      expect(labelledBy).toBeTruthy()
      expect(document.body.querySelector(`#${labelledBy}`)?.textContent?.trim()).toBe(ptBR.acl.form.subjectKind)
    })

    it('does not duplicate "Subject" as the accessible name of the results listbox', () => {
      mountModal()
      const listbox = document.body.querySelector('[role="listbox"]')
      expect(listbox?.getAttribute('aria-label')).toBe(ptBR.acl.form.subjectResults)
      expect(listbox?.getAttribute('aria-label')).not.toBe(ptBR.acl.form.subjectLabel)
    })
  })

  /** B7.3-UX-A — P1-08: the raw identifier is a fallback, not a co-principal entry. */
  describe('B7.3-UX-A P1-08 — the raw identifier is behind a closed disclosure', () => {
    it('keeps the identifier field collapsed by default', async () => {
      const wrapper = mountModal()
      await wrapper.vm.$nextTick()
      const toggle = q('grant-advanced-toggle')
      expect(toggle?.getAttribute('aria-expanded')).toBe('false')
      expect(toggle?.getAttribute('aria-controls')).toBe('grant-advanced-region')
      expect(document.body.querySelector('#grant-advanced-region')).toBeNull()
      expect(q('grant-subject-id')).toBeNull()
    })

    it('reveals the identifier field on request, and the search stays the visible main path', async () => {
      const wrapper = mountModal()
      await click('grant-advanced-toggle')
      await wrapper.vm.$nextTick()
      expect(q('grant-advanced-toggle')?.getAttribute('aria-expanded')).toBe('true')
      expect(q('grant-subject-id')).not.toBeNull()
      // The search field is never behind the disclosure.
      expect(q('grant-search')).not.toBeNull()
    })

    it('makes the identifier read-only once the search defined the value', async () => {
      const wrapper = mountModal()
      await click('grant-candidate-u1')
      await click('grant-advanced-toggle')
      await wrapper.vm.$nextTick()
      const field = q<HTMLInputElement>('grant-subject-id')
      expect(field?.readOnly).toBe(true)
      expect(field?.value).toBe('u1')
      // A read-only field must say why it is read-only, and the reason is text, not a tooltip.
      const described = field?.getAttribute('aria-describedby')
      expect(described).toBeTruthy()
      expect(document.body.querySelector(`#${described}`)?.textContent).toBeTruthy()
    })

    it('leaves the identifier editable when nothing was chosen by the search', async () => {
      const wrapper = mountModal()
      await click('grant-advanced-toggle')
      await wrapper.vm.$nextTick()
      expect(q<HTMLInputElement>('grant-subject-id')?.readOnly).toBe(false)
    })
  })
})
