import { describe, expect, it, beforeEach, afterEach } from 'vitest'
import { nextTick, ref } from 'vue'
import { useFocusTrap } from '@/composables/useFocusTrap'

function renderTrap(): { container: HTMLElement; cleanup: () => void } {
  const container = document.createElement('div')
  container.innerHTML = `
    <button data-testid="outside">outside</button>
    <div data-testid="trap">
      <button data-testid="first">first</button>
      <input data-testid="middle" />
      <button data-testid="last">last</button>
    </div>
  `
  document.body.appendChild(container)
  return { container, cleanup: () => container.remove() }
}

describe('useFocusTrap', () => {
  let cleanup = () => {}

  beforeEach(() => {
    document.body.innerHTML = ''
  })

  afterEach(() => {
    cleanup()
    document.body.innerHTML = ''
  })

  it('focuses the first focusable element inside the container on activate', async () => {
    const rendered = renderTrap()
    cleanup = rendered.cleanup
    const trap = rendered.container.querySelector<HTMLElement>('[data-testid="trap"]')!
    const first = rendered.container.querySelector<HTMLElement>('[data-testid="first"]')!
    const active = ref(false)
    useFocusTrap(trap, active)
    active.value = true
    await nextTick()
    await nextTick()
    expect(document.activeElement).toBe(first)
  })

  it('wraps Tab from last to first and Shift+Tab from first to last', async () => {
    const rendered = renderTrap()
    cleanup = rendered.cleanup
    const trap = rendered.container.querySelector<HTMLElement>('[data-testid="trap"]')!
    const first = rendered.container.querySelector<HTMLElement>('[data-testid="first"]')!
    const last = rendered.container.querySelector<HTMLElement>('[data-testid="last"]')!
    const active = ref(false)
    const { onKeydown } = useFocusTrap(trap, active)
    active.value = true
    await nextTick()

    last.focus()
    onKeydown(new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true }))
    expect(document.activeElement).toBe(first)

    first.focus()
    onKeydown(new KeyboardEvent('keydown', { key: 'Tab', shiftKey: true, bubbles: true, cancelable: true }))
    expect(document.activeElement).toBe(last)
  })

  it('returns focus to the trigger element on deactivate', async () => {
    const rendered = renderTrap()
    cleanup = rendered.cleanup
    const trap = rendered.container.querySelector<HTMLElement>('[data-testid="trap"]')!
    const outside = rendered.container.querySelector<HTMLElement>('[data-testid="outside"]')!
    outside.focus()
    const active = ref(false)
    useFocusTrap(trap, active)
    active.value = true
    await nextTick()
    active.value = false
    await nextTick()
    expect(document.activeElement).toBe(outside)
  })

  it('calls onEscape on Escape key', () => {
    const rendered = renderTrap()
    cleanup = rendered.cleanup
    const trap = rendered.container.querySelector<HTMLElement>('[data-testid="trap"]')!
    const active = ref(true)
    let escaped = 0
    const { onKeydown } = useFocusTrap(trap, active, { onEscape: () => (escaped += 1) })
    onKeydown(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    expect(escaped).toBe(1)
  })
})

/**
 * B7.3-UX-A — sweep over the composable's contract, because five components depend on it
 * (`Modal.vue`, `ConfirmDialog.vue`, `AclPanel.vue`, `VersionsDrawer.vue`,
 * `GroupMembersDrawer.vue`). Two of those are layered on top of another trap, which is what
 * P1-09 was about.
 */
describe('useFocusTrap — B7.3-UX-A contract sweep', () => {
  beforeEach(() => {
    document.body.innerHTML = ''
  })

  it('honours initialSelector instead of the first focusable (P2-06 depends on this)', async () => {
    const container = document.createElement('div')
    container.innerHTML = `
      <h2 id="panel-title" tabindex="-1">Permissões</h2>
      <button data-testid="switch">switch</button>
    `
    document.body.appendChild(container)
    const trap = container.querySelector<HTMLElement>('div') ?? container
    const title = container.querySelector<HTMLElement>('#panel-title')!
    const active = ref(false)
    useFocusTrap(trap, active, { initialSelector: '#panel-title' })
    active.value = true
    await nextTick()
    await nextTick()
    // A `tabindex="-1"` title is not focusable, so without initialSelector the switch would win
    // and the screen reader would never hear "Permissões" on open.
    expect(document.activeElement).toBe(title)
    expect(document.activeElement?.id).toBe('panel-title')
  })

  it('does not stop the Escape event, so layering is decided by DOM position and not by the composable', () => {
    const container = document.createElement('div')
    container.innerHTML = `
      <div data-testid="outer"><div data-testid="inner"><button data-testid="btn">x</button></div></div>
    `
    document.body.appendChild(container)
    const outer = container.querySelector<HTMLElement>('[data-testid="outer"]')!
    const inner = container.querySelector<HTMLElement>('[data-testid="inner"]')!
    const btn = container.querySelector<HTMLElement>('[data-testid="btn"]')!
    const active = ref(true)
    let innerEscapes = 0
    let outerEscapes = 0
    // Both traps wired the way the components wire them: the handler sits on the trap container.
    inner.addEventListener('keydown', useFocusTrap(inner, active, { onEscape: () => (innerEscapes += 1) }).onKeydown)
    outer.addEventListener('keydown', useFocusTrap(outer, active, { onEscape: () => (outerEscapes += 1) }).onKeydown)

    btn.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }))

    // The composable does not swallow Escape. That is deliberate: `Modal.vue` already teleports to
    // `body`, so the DOM — not a `stopPropagation` inside the composable — is what keeps a nested
    // layer from being closed twice. This test fails if someone "hardens" the composable with
    // `stopPropagation` and thereby couples the four single-layer consumers to a DOM shape they do
    // not control. The layered behaviour itself is proven in AclPanelLayering.spec.ts.
    expect(innerEscapes).toBe(1)
    expect(outerEscapes).toBe(1)
  })
})
