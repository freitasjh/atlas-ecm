/**
 * B7.3-UX-A (2nd round, G-4) — the announcement region on its own.
 *
 * The panel's own spec already proves that a message reaches this region. What it cannot prove is
 * what happens when the SAME message is announced twice in a row, which is a real case: a refused
 * removal is retried, two consecutive saves, a toggled inheritance put back. A live region that is
 * only ever written with identical text performs no mutation, so nothing is announced the second
 * time unless something forces a change — and the guarantee has to live in the region, not in the
 * browser happening to treat a node replacement as an insertion.
 */
import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import AclLiveRegion from '@/modules/acl/components/AclLiveRegion.vue'

interface Announcement {
  seq: number
  message: string
  kind: 'info' | 'success' | 'warning' | 'error'
}

function publish(wrapper: ReturnType<typeof mount>, announcement: Announcement | null): Promise<void> {
  return wrapper.setProps({ announcement })
}

describe('AclLiveRegion', () => {
  it('is polite, atomic and silent, so the reader gets whole sentences once', async () => {
    const wrapper = mount(AclLiveRegion, { props: { announcement: null } })
    const region = wrapper.get('[data-testid="acl-toast-region"]')
    expect(region.attributes('aria-live')).toBe('polite')
    // The region holds exactly one message, so atomic costs nothing and guarantees the sentence.
    expect(region.attributes('aria-atomic')).toBe('true')
    expect(region.classes()).toContain('sr-only')
    expect(wrapper.find('[data-testid="acl-announcement"]').exists()).toBe(false)
  })

  it('speaks a message published after mount, not one it was created with', async () => {
    const wrapper = mount(AclLiveRegion, { props: { announcement: null } })
    await publish(wrapper, { seq: 1, message: 'Permissões salvas com sucesso.', kind: 'success' })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    const node = wrapper.get('[data-testid="acl-announcement"]')
    expect(node.text()).toBe('Permissões salvas com sucesso.')
    expect(node.attributes('data-kind')).toBe('success')
  })

  it('re-announces the same message when it happens twice, by replacing the node', async () => {
    const wrapper = mount(AclLiveRegion, { props: { announcement: null } })
    await publish(wrapper, { seq: 1, message: 'Permissão removida.', kind: 'success' })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    const first = wrapper.get('[data-testid="acl-announcement"]').element

    // The identical text, a new sequence: the retry of a refused removal. A region that only
    // mutated its text would stay silent here, so the node is swapped by `:key` — the contract is
    // the swap, and `aria-atomic` makes the whole sentence the unit that is announced.
    await publish(wrapper, { seq: 2, message: 'Permissão removida.', kind: 'success' })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()

    const second = wrapper.get('[data-testid="acl-announcement"]').element
    expect(second).not.toBe(first)
    expect(wrapper.get('[data-testid="acl-announcement"]').text()).toBe('Permissão removida.')
    expect(wrapper.findAll('[data-testid="acl-announcement"]')).toHaveLength(1)
  })

  it('holds one message at a time and never accumulates a history', async () => {
    const wrapper = mount(AclLiveRegion, { props: { announcement: null } })
    const history: Array<readonly [number, string]> = [[1, 'A'], [2, 'B'], [3, 'C']]
    for (const [seq, message] of history) {
      await publish(wrapper, { seq, message, kind: 'info' })
      await new Promise((r) => setTimeout(r, 0))
      await wrapper.vm.$nextTick()
    }
    expect(wrapper.findAll('[data-testid="acl-announcement"]')).toHaveLength(1)
    expect(wrapper.get('[data-testid="acl-announcement"]').text()).toBe('C')
  })

  it('goes silent when the announcement is cleared', async () => {
    const wrapper = mount(AclLiveRegion, { props: { announcement: null } })
    await publish(wrapper, { seq: 1, message: 'Recarregue o painel.', kind: 'error' })
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="acl-announcement"]').exists()).toBe(true)
    await publish(wrapper, null)
    await new Promise((r) => setTimeout(r, 0))
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="acl-announcement"]').exists()).toBe(false)
  })
})
