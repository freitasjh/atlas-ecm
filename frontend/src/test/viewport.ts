/**
 * Viewport stub for specs that need a **mobile** layout.
 *
 * `BaseDataTable` picks its layout from `(min-width: 768px)` (UX-B83-P1-01: below 768 the table's
 * `min-w-[720px]` pushed the "Ações" column out of a 375px screen, where a 44x44 target is
 * unreachable). happy-dom's own `matchMedia` answers `true` for every query, so a spec that wants
 * the narrow layout has to say so.
 *
 * `matches` is a function of the *viewport* this spec pretends to be in, not of the query string:
 * `matchesMedia('(max-width: 767px)')` and `matchesMedia('(min-width: 768px)')` are complementary
 * by definition, and stubbing them from one boolean keeps that invariant true.
 */
export interface ViewportStub {
  /** Re-emits `change` to every listener created while the stub was installed. */
  resize: (compact: boolean) => void
  /** Restores the original `window.matchMedia`. Always call it in `afterEach`. */
  restore: () => void
}

type ChangeListener = (event: MediaQueryListEvent) => void

export function stubViewport(compact: boolean): ViewportStub {
  const original = window.matchMedia
  const listeners = new Set<{ query: string; cb: ChangeListener }>()
  let isCompact = compact

  const matchesFor = (query: string): boolean => (query.includes('min-width') ? !isCompact : isCompact)

  const fake = (query: string): MediaQueryList => {
    return {
      media: query,
      get matches() {
        return matchesFor(query)
      },
      onchange: null,
      addEventListener: (_type: string, cb: ChangeListener) => {
        listeners.add({ query, cb })
      },
      removeEventListener: (_type: string, cb: ChangeListener) => {
        for (const entry of listeners) if (entry.cb === cb) listeners.delete(entry)
      },
      addListener: (cb: ChangeListener) => {
        listeners.add({ query, cb })
      },
      removeListener: (cb: ChangeListener) => {
        for (const entry of listeners) if (entry.cb === cb) listeners.delete(entry)
      },
      dispatchEvent: () => false,
    } as unknown as MediaQueryList
  }

  Object.defineProperty(window, 'matchMedia', { configurable: true, writable: true, value: fake })

  return {
    resize(next: boolean) {
      isCompact = next
      // Each listener is answered for ITS OWN query: `(min-width: 768px)` and `(max-width: 767px)`
      // are complementary, and a stub that answered `true` to both would prove nothing.
      for (const { query, cb } of [...listeners]) {
        cb({ matches: matchesFor(query), media: query } as MediaQueryListEvent)
      }
    },
    restore() {
      Object.defineProperty(window, 'matchMedia', { configurable: true, writable: true, value: original })
    },
  }
}
