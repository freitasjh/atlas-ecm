import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import { createRouter, createMemoryHistory } from 'vue-router'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import BrowseView from '@/modules/drive/pages/BrowseView.vue'
import { http } from '@/lib/axios'
import { stubViewport, type ViewportStub } from '@/test/viewport'

/**
 * The Drive listing state, which UX-B83-P1-02..04 said was telling the user two contradictory
 * things at once: with `GET /folders/tree` answering 503, the screen showed "Não foi possível
 * carregar o Drive" **and** "Nenhum item por aqui ainda · Crie uma pasta ou envie um arquivo". The
 * empty state is an invitation whose success depends on the resource that just failed, so it is not
 * a softer version of the error — it is a second, wrong claim.
 *
 * The five states are mutually exclusive: `carregando` · `sem-acesso` · `vazio` · `erro` · `pronto`.
 */

const ROOT = '/internal/folders/tree'

function buildI18n() {
  return createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
}

function buildRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/drive', name: 'drive', component: { template: '<div />' } },
      { path: '/drive/:id', name: 'drive-detail', component: { template: '<div />' } },
      { path: '/documents/:id', name: 'document-detail', component: { template: '<div />' } },
    ],
  })
}

/** A folder listing that answers, so only the *named* call can be the failure under test. */
// RF-01 / L1: the listing starts on the first level; the root row is not in the payload any more.
function mockListingWith(failure: unknown, listing: unknown[] = [{ id: 'f1', parentId: 'root-1', name: 'Documentos', depth: 1 }]) {
  vi.spyOn(http, 'get').mockImplementation((url: string) => {
    if (url === ROOT) return failure === null ? Promise.resolve({ data: listing }) : Promise.reject(failure)
    if (url.endsWith('/breadcrumb')) return Promise.resolve({ data: [] })
    if (url.endsWith('/children')) {
      return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
    }
    if (url.endsWith('/documents')) {
      return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
    }
    return Promise.resolve({ data: {} })
  })
}

function httpFailure(status: number, message: string) {
  return { response: { status, data: { message } } }
}

/** Only the listing request: the mount also fetches the document-type list, which is not the call under test. */
function treeCalls(): number {
  return vi.mocked(http.get).mock.calls.filter((call) => call[0] === ROOT).length
}

async function flush(wrapper: { vm: { $nextTick: () => Promise<void> } }) {
  await new Promise((resolve) => setTimeout(resolve, 0))
  await wrapper.vm.$nextTick()
  await new Promise((resolve) => setTimeout(resolve, 0))
  await wrapper.vm.$nextTick()
}

let viewport: ViewportStub | null = null

function mountDrive(compact = false) {
  viewport = stubViewport(compact)
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(BrowseView, {
    attachTo: el,
    global: { plugins: [createPinia(), buildI18n(), buildRouter()] },
  })
}

/** The Drive opened *on a folder* — the case where `currentId` is already set when the load fails. */
function mountDriveIn(id: string) {
  viewport = stubViewport(false)
  const el = document.createElement('div')
  document.body.appendChild(el)
  return mount(BrowseView, {
    props: { id },
    attachTo: el,
    global: { plugins: [createPinia(), buildI18n(), buildRouter()] },
  })
}

describe('Drive listing states (UX-B83-P1-02, P1-03, P1-04)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
  })

  afterEach(() => {
    viewport?.restore()
    viewport = null
    document.body.innerHTML = ''
  })

  it('P1-02 — a failed load renders no empty text and no empty icon (states are exclusive)', async () => {
    mockListingWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const wrapper = mountDrive()
    await flush(wrapper)
    const t = buildI18n().global.t as (key: string) => string
    expect(wrapper.text()).not.toContain(t('browse.empty'))
    expect(wrapper.text()).not.toContain(t('browse.emptyHint'))
    expect(wrapper.find('[data-testid="table-empty-icon"]').exists()).toBe(false)
    // And the error it DID have to show is still there.
    expect(wrapper.find('[data-testid="drive-error"]').exists()).toBe(true)
  })

  it('P1-02 — a transient failure also suppresses the empty state', async () => {
    mockListingWith(httpFailure(503, 'service unavailable'))
    const wrapper = mountDrive()
    await flush(wrapper)
    const t = buildI18n().global.t as (key: string) => string
    expect(wrapper.text()).not.toContain(t('browse.empty'))
  })

  it('P1-02 — a load that succeeded with zero rows still invites the first item', async () => {
    mockListingWith(null, [])
    const wrapper = mountDrive()
    await flush(wrapper)
    const t = buildI18n().global.t as (key: string) => string
    expect(wrapper.text()).toContain(t('browse.empty'))
    expect(wrapper.find('[data-testid="drive-error"]').exists()).toBe(false)
  })

  it('P1-03 — the create CTA is disabled while the parent listing failed, and says why', async () => {
    mockListingWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const wrapper = mountDrive()
    await flush(wrapper)
    const cta = wrapper.find('[data-testid="drive-new-folder"]')
    expect(cta.attributes('disabled')).toBeDefined()
    const describedBy = cta.attributes('aria-describedby')
    expect(describedBy).toBeTruthy()
    const reason = document.getElementById(String(describedBy))
    expect(reason).not.toBeNull()
    const t = buildI18n().global.t as (key: string) => string
    expect(reason?.textContent).toContain(t('browse.errors.createBlocked'))
  })

  it('P1-03 — clicking the disabled CTA emits no request at all', async () => {
    mockListingWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const post = vi.spyOn(http, 'post')
    const wrapper = mountDrive()
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-new-folder"]').trigger('click')
    await flush(wrapper)
    expect(post).not.toHaveBeenCalled()
    expect(document.body.querySelector('[role="dialog"]')).toBeNull()
  })

  it('P1-03 — the CTA works again once the load succeeds', async () => {
    mockListingWith(null)
    const wrapper = mountDrive()
    await flush(wrapper)
    const cta = wrapper.find('[data-testid="drive-new-folder"]')
    expect(cta.attributes('disabled')).toBeUndefined()
    expect(cta.attributes('aria-describedby')).toBeUndefined()
  })

  it('P1-04 — a provisioning failure offers escalation and never a retry', async () => {
    mockListingWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const wrapper = mountDrive()
    await flush(wrapper)
    const t = buildI18n().global.t as (key: string) => string
    expect(wrapper.find('[data-testid="drive-error"]').text()).toContain(t('browse.errors.rootRepair'))
    expect(wrapper.find('[data-testid="drive-retry"]').exists()).toBe(false)
    const escalate = wrapper.find('[data-testid="drive-escalate"]')
    expect(escalate.exists()).toBe(true)
    // The escalation says who to talk to; it is not a button that repeats the same GET.
    expect(escalate.text()).toBe(t('browse.recovery.escalate'))
    await escalate.trigger('click')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="drive-escalate-hint"]').text()).toContain(t('browse.recovery.escalateHint'))
    // Escalating must not repeat the request: the whole point of this recovery is that retrying
    // cannot create the missing root. Counted per URL, because the mount also fetches the type list.
    expect(treeCalls()).toBe(1)
  })

  it('P1-04 — a transient failure offers a retry and no escalation', async () => {
    mockListingWith(httpFailure(503, 'service unavailable'))
    const wrapper = mountDrive()
    await flush(wrapper)
    expect(wrapper.find('[data-testid="drive-retry"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="drive-escalate"]').exists()).toBe(false)
    expect(treeCalls()).toBe(1)
    // The retry repeats exactly the request that failed, and no other: that is what makes this
    // recovery "retry" rather than "escalate".
    await wrapper.find('[data-testid="drive-retry"]').trigger('click')
    await flush(wrapper)
    expect(treeCalls()).toBe(2)
    // Same failure injected, so the message comes back; a retry that hid the error would be a lie.
    expect(wrapper.find('[data-testid="drive-error"]').exists()).toBe(true)
    // …and the empty state is still not invited back in.
    const t = buildI18n().global.t as (key: string) => string
    expect(wrapper.text()).not.toContain(t('browse.empty'))
  })

  it.each([403, 404])('P1-04 — a %i on the listing is a no-access answer: neither retry nor escalation', async (status) => {
    mockListingWith(httpFailure(status, 'not found'))
    const wrapper = mountDrive()
    await flush(wrapper)
    const t = buildI18n().global.t as (key: string) => string
    expect(wrapper.find('[data-testid="drive-error"]').text()).toContain(t('browse.errors.noAccess'))
    expect(wrapper.find('[data-testid="drive-retry"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="drive-escalate"]').exists()).toBe(false)
  })

  it('P1-10 — 403 and 404 on the listing render the same string and the same node', async () => {
    const read = async (status: number) => {
      mockListingWith(httpFailure(status, 'not found'))
      const wrapper = mountDrive()
      await flush(wrapper)
      const node = wrapper.find('[data-testid="drive-error"]')
      const out = { text: node.text(), testid: node.attributes('data-testid') }
      wrapper.unmount()
      return out
    }
    const forbidden = await read(403)
    const notFound = await read(404)
    expect(forbidden.testid).toBe(notFound.testid)
    expect(forbidden.text).toBe(notFound.text)
  })

  it('P1-01 — below 768 the Drive row is a card whose menu trigger is revealed without hover', async () => {
    mockListingWith(null)
    const wrapper = mountDrive(true)
    await flush(wrapper)
    expect(wrapper.find('table').exists()).toBe(false)
    expect(wrapper.find('[data-testid="row-card-list"]').exists()).toBe(true)
    const trigger = wrapper.find('[data-testid="drive-menu-f1"]')
    expect(trigger.exists()).toBe(true)
    // The trigger lives inside the card: it is on screen, not in a column pushed to the right.
    expect(wrapper.find('[data-testid="row-card"] [data-testid="drive-menu-f1"]').exists()).toBe(true)
    // `opacity-0` still hit-tests, so a hidden trigger would look fixed and stay unreachable.
    const holder = trigger.element.closest('span') as HTMLElement
    expect(holder.className).toContain('opacity-100')
    expect(holder.className).not.toContain('opacity-0')
  })

  it('P1-01 — the wide layout keeps the hover reveal, so nothing regressed there', async () => {
    mockListingWith(null)
    const wrapper = mountDrive(false)
    await flush(wrapper)
    expect(wrapper.find('table').exists()).toBe(true)
    const holder = wrapper.find('[data-testid="drive-menu-f1"]').element.closest('span') as HTMLElement
    expect(holder.className).toContain('opacity-0')
    expect(holder.className).toContain('group-hover:opacity-100')
  })
})

/**
 * C1 — one `error` for two failures.
 *
 * `useDriveBrowse.searchGlobal` wrote the same ref that `load` wrote, so a global search that came
 * back 5xx disarmed "Nova pasta" on a Drive that had loaded perfectly, under the reason "A criação
 * fica disponível quando o Drive carregar. Resolva o erro acima" — a claim the screen had just
 * contradicted — and the empty state disappeared because a *search* had failed. And the error stuck:
 * a later search that worked left the screen in the failed state until the user navigated away.
 */
describe('Drive: the global search error is not the listing error (C1)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
  })

  afterEach(() => {
    viewport?.restore()
    viewport = null
    document.body.innerHTML = ''
  })

  const FILTER = '/internal/documents/filter'

  /** The listing answers; only the cross-tenant search fails. */
  function mockSearchWith(failure: unknown, hits: unknown[] = [{ id: 'd9', title: 'Contrato', status: 'DRAFT', currentVersion: 1 }]) {
    mockListingWith(null, [])
    vi.mocked(http.get).mockImplementation((url: string) => {
      if (url === FILTER) {
        return failure === null ? Promise.resolve({ data: { content: hits, totalElements: hits.length, totalPages: 1, number: 0, size: 20 } }) : Promise.reject(failure)
      }
      return Promise.resolve({ data: [] })
    })
  }

  async function runSearch(wrapper: ReturnType<typeof mountDrive>, query: string): Promise<void> {
    await wrapper.find('[data-testid="drive-filters-btn"]').trigger('click')
    await flush(wrapper)
    // The popover is teleported to the body, so it is not inside the wrapper's own tree.
    const input = document.querySelector('input[name="global"]') as HTMLInputElement
    input.value = query
    input.dispatchEvent(new Event('input'))
    await flush(wrapper)
    const submit = document.querySelector('[data-testid="drive-search-global-submit"]') as HTMLButtonElement
    submit.click()
    await flush(wrapper)
  }

  it('C1 — a failed global search keeps the empty state inviting and "Nova pasta" enabled', async () => {
    mockSearchWith(httpFailure(503, 'search backend unavailable'))
    const wrapper = mountDrive()
    await flush(wrapper)
    const t = buildI18n().global.t as (key: string) => string

    // The Drive loaded fine, so its own empty state is a real, truthful invitation.
    expect(wrapper.text()).toContain(t('browse.empty'))

    await runSearch(wrapper, 'contrato')
    await flush(wrapper)

    // The search failure is reported — as its own banner, in its own node.
    const searchError = wrapper.find('[data-testid="drive-search-error"]')
    expect(searchError.exists()).toBe(true)
    // And it does not claim the Drive failed: that string is the listing's, and the folder below is
    // still loaded. A search that can be repeated offers the retry.
    expect(searchError.text()).toContain(t('drive.searchError'))
    expect(searchError.text()).not.toContain(t('drive.loadError'))
    expect(wrapper.find('[data-testid="drive-search-retry"]').exists()).toBe(true)
    // …and it is NOT the listing error.
    expect(wrapper.find('[data-testid="drive-error"]').exists()).toBe(false)

    // The listing is untouched: the invitation is still there…
    expect(wrapper.text()).toContain(t('browse.empty'))
    // …and the create CTA is still usable, with no reason attached to it.
    const cta = wrapper.find('[data-testid="drive-new-folder"]')
    expect(cta.attributes('disabled')).toBeUndefined()
    expect(cta.attributes('aria-describedby')).toBeUndefined()
    expect(wrapper.find('[data-testid="drive-new-folder-reason"]').exists()).toBe(false)
  })

  /**
   * 🟡-1 — a deterministic refusal must not be relabelled as a transient one.
   *
   * `searchGlobal` read `driveFailure(err).key`, decided it was "not null, so there is an error",
   * and then wrote the *listing's* search message for every failure. So a 403/404 (anti-oracle, and
   * the search repeats the same refusal) and a `ROOT_REPAIR_REQUIRED` (nobody in this session can
   * create the root folder) both rendered "Não foi possível concluir a busca no Drive" **with a
   * "Tentar novamente"** that repeats the identical refusal — the exact thing P1-04 and
   * `RECOVERY_BY_ERROR_KEY` exist to prevent, reintroduced one level down. The comment above
   * `drive-search-error` claimed the opposite of what the code did, which is how the two halves
   * disagreed for a round: the code was lying, not the comment.
   */
  it.each([
    ['403', 403, 'no sem acesso a este recurso', 'browse.errors.noAccess'],
    ['404', 404, 'pasta inexistente', 'browse.errors.noAccess'],
    ['ROOT_REPAIR_REQUIRED', 503, 'ROOT_REPAIR_REQUIRED: root is missing', 'browse.errors.rootRepair'],
  ])(
    '🟡-1 — a search refused with %s reports its own key and offers NO retry',
    async (_label, status, message, expectedKey) => {
      mockSearchWith(httpFailure(status as number, message as string))
      const wrapper = mountDrive()
      await flush(wrapper)
      const t = buildI18n().global.t as (key: string) => string

      await runSearch(wrapper, 'contrato')
      await flush(wrapper)

      // The failure is still reported, in its own banner…
      const searchError = wrapper.find('[data-testid="drive-search-error"]')
      expect(searchError.exists()).toBe(true)
      // …with the key the shared table classifies, not the transient one.
      expect(searchError.text()).toContain(t(expectedKey as string))
      expect(searchError.text()).not.toContain(t('drive.searchError'))
      // Repeating cannot help, so the button that says it can is gone.
      expect(wrapper.find('[data-testid="drive-search-retry"]').exists()).toBe(false)
      // And the listing underneath is untouched: a refused *search* is not a failed Drive.
      expect(wrapper.find('[data-testid="drive-error"]').exists()).toBe(false)
      expect(wrapper.text()).toContain(t('browse.empty'))
    },
  )

  it('🟡-1 — a transient search failure still gets the search message and the retry', async () => {
    mockSearchWith(httpFailure(503, 'search backend unavailable'))
    const wrapper = mountDrive()
    await flush(wrapper)
    await runSearch(wrapper, 'contrato')
    await flush(wrapper)
    const t = buildI18n().global.t as (key: string) => string
    const searchError = wrapper.find('[data-testid="drive-search-error"]')
    expect(searchError.text()).toContain(t('drive.searchError'))
    expect(wrapper.find('[data-testid="drive-search-retry"]').exists()).toBe(true)
  })

  /**
   * 🟡-4 — the search banner had a **third** state, and nobody could reach it.
   *
   * `RECOVERY_BY_ERROR_KEY` has three answers: `retry`, `orient`, `escalate`. The listing banner
   * rendered all three; the search banner knew `retry` only. That gap was invisible while
   * `searchGlobal` relabelled everything as `drive.searchError` (which is `retry`) — and 🟡-1, one
   * round earlier, took that relabelling away. The result was a hole, not an oversight: an
   * infrastructure failure on the search path (`ROOT_REPAIR_REQUIRED`, a 5xx carrying the provisioning
   * code) rendered the escalation copy with **no retry and no way to escalate** — a dead end where
   * the same failure on the listing offers the human. UX-R06: infraestrutura ⇒ sem retry, escalonar.
   *
   * The fix is the table that already existed, so the tests pin the three states rather than the
   * specific key: whatever the code is, an `escalate` offers the disclosure and no retry.
   */
  it('🟡-4 — a provisioning failure on the SEARCH path escalates, and never offers a retry', async () => {
    mockSearchWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing; authorized human repair required'))
    const wrapper = mountDrive()
    await flush(wrapper)
    const t = buildI18n().global.t as (key: string) => string

    await runSearch(wrapper, 'contrato')
    await flush(wrapper)

    const banner = wrapper.find('[data-testid="drive-search-error"]')
    expect(banner.exists()).toBe(true)
    expect(banner.text()).toContain(t('browse.errors.rootRepair'))
    // No retry: repeating the same GET cannot create a missing root folder.
    expect(wrapper.find('[data-testid="drive-search-retry"]').exists()).toBe(false)
    // …and the human is the recovery, exactly as on the listing.
    const escalate = wrapper.find('[data-testid="drive-search-escalate"]')
    expect(escalate.exists()).toBe(true)
    expect(escalate.attributes('aria-expanded')).toBe('false')
    expect(escalate.attributes('aria-controls')).toBe('drive-search-escalate-hint')
    // The guidance is disclosed on demand, not dumped.
    expect(wrapper.find('[data-testid="drive-search-escalate-hint"]').exists()).toBe(false)
    await escalate.trigger('click')
    await flush(wrapper)
    const hint = wrapper.find('[data-testid="drive-search-escalate-hint"]')
    expect(hint.exists()).toBe(true)
    expect(hint.text()).toBe(t('browse.recovery.escalateHint'))
  })

  it('🟡-4 — a transient SEARCH failure still offers the retry and NOT the escalation', async () => {
    mockSearchWith(httpFailure(503, 'search backend unavailable'))
    const wrapper = mountDrive()
    await flush(wrapper)
    await runSearch(wrapper, 'contrato')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="drive-search-retry"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="drive-search-escalate"]').exists()).toBe(false)
  })

  it('🟡-4 — a deterministic SEARCH refusal offers neither retry nor escalation, in the search banner only', async () => {
    // `orient`: the message already carries the guidance, so a button would be decoration. And the
    // listing banner must be untouched — a refused search is not a failed Drive.
    mockSearchWith(httpFailure(403, 'no sem acesso a este recurso'))
    const wrapper = mountDrive()
    await flush(wrapper)
    await runSearch(wrapper, 'contrato')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="drive-search-retry"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="drive-search-escalate"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="drive-escalate"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="drive-search-error"]').text()).toContain(buildI18n().global.t('browse.errors.noAccess'))
  })

  it('🟡-4 — escalating a failed search does NOT repeat the search, and a new attempt closes the disclosure', async () => {
    mockSearchWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'), [])
    const wrapper = mountDrive()
    await flush(wrapper)
    const filterCalls = (): number => vi.mocked(http.get).mock.calls.filter((call) => call[0] === FILTER).length

    await runSearch(wrapper, 'contrato')
    await flush(wrapper)
    const before = filterCalls()
    await wrapper.find('[data-testid="drive-search-escalate"]').trigger('click')
    await flush(wrapper)
    // Disclosing guidance is not a retry: the same failing GET was not issued again.
    expect(filterCalls(), 'escalonar disparou outro GET de busca').toBe(before)

    // A subsequent attempt that now succeeds leaves no error and no stale open disclosure.
    mockSearchWith(null, [{ id: 'd9', title: 'Contrato', status: 'DRAFT', currentVersion: 1 }])
    await runSearch(wrapper, 'contrato')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="drive-search-error"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="drive-search-escalate"]').exists()).toBe(false)
  })

  it('C1 — a global search that fails and then works leaves no error behind', async () => {
    mockSearchWith(httpFailure(503, 'search backend unavailable'))
    const wrapper = mountDrive()
    await flush(wrapper)
    await runSearch(wrapper, 'contrato')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="drive-search-error"]').exists()).toBe(true)

    mockSearchWith(null)
    await runSearch(wrapper, 'contrato')
    await flush(wrapper)

    expect(wrapper.find('[data-testid="drive-search-error"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('Contrato')
  })

  it('C1 — a failed listing error still suppresses everything it used to', async () => {
    // The other direction: separating the two refs must not have made the listing error inert.
    mockListingWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const wrapper = mountDrive()
    await flush(wrapper)
    const t = buildI18n().global.t as (key: string) => string
    expect(wrapper.find('[data-testid="drive-error"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="drive-search-error"]').exists()).toBe(false)
    expect(wrapper.text()).not.toContain(t('browse.empty'))
    expect(wrapper.find('[data-testid="drive-new-folder"]').attributes('disabled')).toBeDefined()
  })
})

/**
 * C3 — "Enviar arquivo" and the drop zone were still live after the listing failed.
 *
 * `load()` sets `currentId` before the request and does not clear it in the catch, so the upload CTA
 * kept its `:disabled="!currentId"` false, and `onDrop` had no guard at all. In the
 * `ROOT_REPAIR_REQUIRED` scenario the user could drag a file, open the upload modal, and have its POST
 * fail with the same 503 — UX-R05 forbids a CTA whose success depends on the resource that failed to
 * load.
 */
describe('Drive: the upload is closed with the listing that failed to load (C3)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
  })

  afterEach(() => {
    viewport?.restore()
    viewport = null
    document.body.innerHTML = ''
  })

  function dropFileOn(wrapper: ReturnType<typeof mountDrive>): void {
    // happy-dom's `DragEvent` constructor discards `dataTransfer`, so the payload is attached to a
    // plain event instead of being silently lost — otherwise "the modal did not open" would pass for
    // the wrong reason in both directions.
    const data = new DataTransfer()
    data.items.add(new File(['conteudo'], 'contrato.pdf', { type: 'application/pdf' }))
    const event = new Event('drop', { bubbles: true, cancelable: true }) as Event & { dataTransfer?: DataTransfer }
    Object.defineProperty(event, 'dataTransfer', { value: data })
    wrapper.find('section[aria-label]').element.dispatchEvent(event)
  }

  it('C3 — a drop on a failed listing opens no upload modal and sends no POST', async () => {
    mockListingWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const post = vi.spyOn(http, 'post')
    const wrapper = mountDrive()
    await flush(wrapper)
    // The failed load is the premise: without it this test would prove nothing.
    expect(wrapper.find('[data-testid="drive-error"]').exists()).toBe(true)

    dropFileOn(wrapper)
    await flush(wrapper)

    expect(post).not.toHaveBeenCalled()
    expect(document.body.querySelector('[role="dialog"]')).toBeNull()
  })

  it('C3 — the upload CTA is disabled, with the same reason, while the listing is failed', async () => {
    mockListingWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const wrapper = mountDrive()
    await flush(wrapper)
    const upload = wrapper.find('[data-testid="drive-upload"]')
    expect(upload.attributes('disabled')).toBeDefined()
    const describedBy = upload.attributes('aria-describedby')
    expect(describedBy).toBeTruthy()
    const reason = document.getElementById(String(describedBy))
    expect(reason).not.toBeNull()
    const t = buildI18n().global.t as (key: string) => string
    expect(reason?.textContent).toContain(t('browse.errors.createBlocked'))
  })

  it('C3 — clicking the upload CTA while failed emits no POST and no modal', async () => {
    mockListingWith(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const post = vi.spyOn(http, 'post')
    const wrapper = mountDrive()
    await flush(wrapper)
    await wrapper.find('[data-testid="drive-upload"]').trigger('click')
    await flush(wrapper)
    expect(post).not.toHaveBeenCalled()
    expect(document.body.querySelector('[role="dialog"]')).toBeNull()
  })

  it('C3 — a drop on a healthy listing still opens the upload modal', async () => {
    mockListingWith(null)
    const wrapper = mountDrive()
    await flush(wrapper)
    dropFileOn(wrapper)
    await flush(wrapper)
    // The guard must not have cost the working case: this is the whole path the drop zone exists for.
    expect(document.body.querySelector('[role="dialog"]')).not.toBeNull()
  })

  /**
   * The harder half of C3. Navigating *into* a folder sets `currentId` before the request, and `load`
   * does not clear it in the catch — so `:disabled="!currentId"` was false on a folder that had just
   * failed to load. The root-level 503 hides this (there `currentId` is null anyway), so the case is
   * mounted on a folder id, where the old guard had nothing to hold.
   */
  function mockFolderThatFailsOnOpen(failure: unknown) {
    vi.spyOn(http, 'get').mockImplementation((url: string) => {
      if (url === '/internal/folders/f1') return Promise.reject(failure)
      if (url.endsWith('/breadcrumb')) return Promise.resolve({ data: [] })
      if (url.endsWith('/children')) return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
      if (url.endsWith('/documents')) return Promise.resolve({ data: { content: [], totalElements: 0, totalPages: 0, number: 0, size: 100 } })
      return Promise.resolve({ data: [] })
    })
  }

  it('C3 — a folder that fails to open keeps the upload closed, even though the id is known', async () => {
    mockFolderThatFailsOnOpen(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const wrapper = mountDriveIn('f1')
    await flush(wrapper)
    expect(wrapper.find('[data-testid="drive-error"]').exists()).toBe(true)

    const upload = wrapper.find('[data-testid="drive-upload"]')
    expect(upload.attributes('disabled')).toBeDefined()
    expect(upload.attributes('aria-describedby')).toBeTruthy()
    const t = buildI18n().global.t as (key: string) => string
    expect(document.getElementById(String(upload.attributes('aria-describedby')))?.textContent).toContain(t('browse.errors.createBlocked'))
  })

  it('C3 — a drop inside a folder that failed to open opens no modal and sends no POST', async () => {
    mockFolderThatFailsOnOpen(httpFailure(503, 'ROOT_REPAIR_REQUIRED: root is missing'))
    const post = vi.spyOn(http, 'post')
    const wrapper = mountDriveIn('f1')
    await flush(wrapper)
    dropFileOn(wrapper)
    await flush(wrapper)
    expect(post).not.toHaveBeenCalled()
    expect(document.body.querySelector('[role="dialog"]')).toBeNull()
  })
})

/**
 * C2 — the Drive's primary CTA was clipped, and not reachable, at 375.
 *
 * The Drive toolbar carries six controls; the other five listings carry fewer, which is why
 * `RESULTS.json` showed `spilling` only here (`drive-new-folder…:right=444`). The toolbar was a
 * `h-[52px]` non-wrapping flex row inside an `overflow-hidden` section, so the last control was cut
 * off with no scrollbar to reach it — `documentScrollsSideways: false` was true precisely *because*
 * the overflow was clipped rather than scrollable. The visual fix is the parecer's own P2-07
 * (`flex-wrap` + `h-11 md:h-7` + `text-base md:text-[13px]`).
 *
 * happy-dom computes no layout, so this asserts the class contract that produces the measurement;
 * the real geometry is measured by the harness check that now fails on `spilling !== []`.
 */
describe('Drive: the toolbar fits a 375 viewport (C2)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    localStorage.clear()
  })

  afterEach(() => {
    viewport?.restore()
    viewport = null
    document.body.innerHTML = ''
  })

  it('C2 — the toolbar wraps below md instead of pushing the last control out of the clip', async () => {
    mockListingWith(null)
    const wrapper = mountDrive(true)
    await flush(wrapper)
    const toolbar = wrapper.find('[data-testid="drive-toolbar"]')
    const className = String(toolbar.attributes('class'))
    expect(className).toContain('flex-wrap')
    // A fixed 52px height and a nowrap row are the two halves of the clip: one refused to grow, the
    // other refused to wrap.
    expect(className).not.toMatch(/(^|\s)h-\[52px\](\s|$)/)
    expect(className).toContain('md:flex-nowrap')
  })

  it('C2 — every control in the toolbar declares a 44px target below md', async () => {
    mockListingWith(null)
    const wrapper = mountDrive(true)
    await flush(wrapper)
    const toolbar = wrapper.find('[data-testid="drive-toolbar"]')
    const controls = [toolbar.element, ...toolbar.findAll('button, input').map((c) => c.element)]
    for (const el of controls) {
      const cls = String(el.className)
      // `min-h-11`/`h-11` is Tailwind's 44px. Asserted on the element itself, not on a wrapper: a
      // 44px wrapper around a 28px button is the "measures right, is not there" shape.
      expect(/\b(min-h-11|h-11)\b/.test(cls), `sem alvo de 44px: ${cls}`).toBe(true)
    }
  })
})
