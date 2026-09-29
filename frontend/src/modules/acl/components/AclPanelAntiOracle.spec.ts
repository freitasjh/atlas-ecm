import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import ptBR from '@/i18n/messages/pt-BR'
import enUS from '@/i18n/messages/en-US'
import AclPanel from '@/modules/acl/components/AclPanel.vue'
import { http } from '@/lib/axios'

/**
 * UX-B83-P1-10 — the anti-oracle message was right and unproven.
 *
 * The backend collapses 403 and 404 into one answer for a resource without READ, another tenant, or
 * a missing node, so a UI that tells them apart **rebuilds the oracle the backend stopped exposing**.
 * The parecer demanded evidence in the UI, not only in the API contract: the same status must produce
 * the same string in the same node. And a message that only says "unavailable" gives the user
 * nothing to do, so it now ends with the one action that always applies.
 */
function rejection(status: number, code?: string) {
  return { response: { status, data: code ? { code, message: code } : { message: 'Item indisponível' } } }
}

function mountPanel() {
  const i18n = createI18n({ legacy: false, locale: 'pt-BR', fallbackLocale: 'pt-BR', messages: { 'pt-BR': ptBR, 'en-US': enUS } })
  return mount(AclPanel, {
    props: { open: true, resourceType: 'folder', resourceId: 'f1', resourceName: 'Contratos' },
    global: { plugins: [createPinia(), i18n] },
    attachTo: document.body,
  })
}

async function readError(status: number) {
  vi.mocked(http.get).mockRejectedValue(rejection(status))
  const wrapper = mountPanel()
  await new Promise((r) => setTimeout(r, 0))
  await wrapper.vm.$nextTick()
  const node = wrapper.find('[data-testid="acl-error"]')
  const snapshot = {
    exists: node.exists(),
    testid: node.attributes('data-testid'),
    role: node.attributes('role'),
    text: node.text(),
    html: node.html(),
  }
  wrapper.unmount()
  return snapshot
}

describe('ACL anti-oracle (UX-B83-P1-10)', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
    document.body.innerHTML = ''
    vi.spyOn(http, 'get').mockResolvedValue({ data: { resourceType: 'FOLDER', resourceId: 'f1', inheritPermissions: true, grants: [], warnings: [] } } as never)
    vi.spyOn(http, 'put').mockResolvedValue({} as never)
    vi.spyOn(http, 'delete').mockResolvedValue({} as never)
  })

  it('renders 403 and 404 as the same node, with the same string', async () => {
    const forbidden = await readError(403)
    const notFound = await readError(404)
    expect(forbidden.exists).toBe(true)
    expect(notFound.exists).toBe(true)
    expect(notFound.testid).toBe(forbidden.testid)
    expect(notFound.role).toBe(forbidden.role)
    expect(notFound.text).toBe(forbidden.text)
    expect(notFound.html).toBe(forbidden.html)
  })

  it('never leaks the status, a "not found" reading, or the resource id into the banner', async () => {
    for (const status of [403, 404]) {
      const node = await readError(status)
      expect(node.text).not.toContain(String(status))
      expect(node.text).not.toMatch(/não encontrad|not found/i)
      expect(node.text).not.toContain('f1')
    }
  })

  it('keeps the neutral fact and adds the action the user can actually take', async () => {
    const node = await readError(404)
    expect(node.text).toContain('Item indisponível')
    // One sentence, still covering both statuses indistinguishably, and now saying what to do.
    expect(node.text).toContain('Volte ao Drive')
    expect(node.text).toContain('administrador')
  })

  it('says the same thing in en-US, still one sentence covering both statuses', () => {
    const en = enUS.acl.errors.noAccess as string
    expect(en).toContain('Item unavailable')
    expect(en).toContain('administrator')
    expect(en).not.toMatch(/403|404|not found/i)
  })
})
