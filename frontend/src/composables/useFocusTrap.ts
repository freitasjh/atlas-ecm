import { nextTick, watch, type Ref } from 'vue'

const FOCUSABLE_SELECTOR =
  'button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

export interface FocusTrapOptions {
  onEscape?: () => void
  initialSelector?: string
}

function focusables(container: HTMLElement): HTMLElement[] {
  return Array.from(container.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR)).filter(
    (el) => !el.hasAttribute('hidden') && el.style.display !== 'none' && el.style.visibility !== 'hidden',
  )
}

export function useFocusTrap(
  container: HTMLElement | (() => HTMLElement | null),
  active: Ref<boolean>,
  options: FocusTrapOptions = {},
) {
  let trigger: HTMLElement | null = null

  function resolve(): HTMLElement | null {
    return typeof container === 'function' ? container() : container
  }

  function focusFirst(): void {
    const el = resolve()
    if (!el) return
    const target = options.initialSelector
      ? el.querySelector<HTMLElement>(options.initialSelector)
      : undefined
    const list = focusables(el)
    ;(target ?? list[0])?.focus()
  }

  function onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Escape') {
      options.onEscape?.()
      return
    }
    if (event.key !== 'Tab') return
    const el = resolve()
    if (!el) return
    const list = focusables(el)
    if (list.length === 0) return
    const first = list[0]
    const last = list[list.length - 1]
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault()
      last.focus()
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault()
      first.focus()
    }
  }

  watch(
    active,
    (isActive) => {
      if (isActive) {
        trigger = document.activeElement as HTMLElement | null
        void nextTick(focusFirst)
      } else {
        trigger?.focus?.()
        trigger = null
      }
    },
    { immediate: true },
  )

  return { onKeydown, focusFirst }
}
