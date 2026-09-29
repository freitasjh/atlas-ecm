import { describe, expect, it } from 'vitest'
import { defineComponent, nextTick } from 'vue'
import { mount } from '@vue/test-utils'
import { useMediaQuery } from '@/composables/useMediaQuery'
import { stubViewport } from '@/test/viewport'

/** Reads a composable that owns its own lifecycle, so `onBeforeUnmount` has an instance to bind to. */
function withSetup<T>(composable: () => T): [T, ReturnType<typeof mount>] {
  let result!: T
  const wrapper = mount(
    defineComponent({
      setup() {
        result = composable()
        return () => null
      },
    }),
  )
  return [result, wrapper]
}

describe('useMediaQuery', () => {
  it('answers the current match on setup', () => {
    const viewport = stubViewport(true)
    const [desktop, wrapper] = withSetup(() => useMediaQuery('(min-width: 768px)'))
    expect(desktop.value).toBe(false)
    wrapper.unmount()
    viewport.restore()
  })

  it('follows the viewport when the query starts and stops matching', async () => {
    const viewport = stubViewport(true)
    const [desktop, wrapper] = withSetup(() => useMediaQuery('(min-width: 768px)'))
    expect(desktop.value).toBe(false)
    viewport.resize(false)
    await nextTick()
    expect(desktop.value).toBe(true)
    viewport.resize(true)
    await nextTick()
    expect(desktop.value).toBe(false)
    wrapper.unmount()
    viewport.restore()
  })

  it('stops listening on unmount, so a dead component never writes to a ref', async () => {
    const viewport = stubViewport(true)
    const [desktop, wrapper] = withSetup(() => useMediaQuery('(min-width: 768px)'))
    wrapper.unmount()
    // The component is gone; a later viewport change must not reach its ref (Vue would warn on a
    // write to an unmounted scope, and the leak is what this assertion is about).
    viewport.resize(false)
    await nextTick()
    expect(desktop.value).toBe(false)
    viewport.restore()
  })

  it('falls back to the default when the environment has no matchMedia', () => {
    const original = window.matchMedia
    Object.defineProperty(window, 'matchMedia', { configurable: true, writable: true, value: undefined })
    const [desktop, wrapper] = withSetup(() => useMediaQuery('(min-width: 768px)', true))
    expect(desktop.value).toBe(true)
    const [mobile, wrapper2] = withSetup(() => useMediaQuery('(min-width: 768px)'))
    expect(mobile.value).toBe(false)
    wrapper.unmount()
    wrapper2.unmount()
    Object.defineProperty(window, 'matchMedia', { configurable: true, writable: true, value: original })
  })

  it('supports the legacy addListener contract', () => {
    const original = window.matchMedia
    const seen: Array<(event: MediaQueryListEvent) => void> = []
    Object.defineProperty(window, 'matchMedia', {
      configurable: true,
      writable: true,
      value: () =>
        ({
          media: '(min-width: 768px)',
          matches: true,
          addListener: (cb: (event: MediaQueryListEvent) => void) => seen.push(cb),
          removeListener: () => undefined,
        }) as unknown as MediaQueryList,
    })
    const [desktop, wrapper] = withSetup(() => useMediaQuery('(min-width: 768px)'))
    expect(desktop.value).toBe(true)
    expect(seen).toHaveLength(1)
    wrapper.unmount()
    Object.defineProperty(window, 'matchMedia', { configurable: true, writable: true, value: original })
  })
})
