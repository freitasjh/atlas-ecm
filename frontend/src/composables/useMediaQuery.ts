import { getCurrentInstance, onBeforeUnmount, ref, type Ref } from 'vue'

/**
 * Reactive `window.matchMedia`, with the listener removed on unmount.
 *
 * The default is `false` (narrow / not matching) only when there is no `matchMedia` at all, which is
 * the SSR and the old-test-environment case: a component that cannot know the viewport must not
 * assume the wide one, because every consumer of this composable uses the *narrow* answer to move
 * content that is otherwise unreachable. Callers pass the fallback they want for that case.
 *
 * Both listener contracts are supported: `addEventListener` (standard) and `addListener` (Safari <
 * 14), because an unsupported browser must degrade to "the value is read once", never to a throw
 * during setup.
 */
export function useMediaQuery(query: string, defaultMatch = false): Ref<boolean> {
  const matches = ref(defaultMatch)
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return matches

  const list = window.matchMedia(query)
  matches.value = list.matches
  const onChange = (event: MediaQueryListEvent): void => {
    matches.value = event.matches
  }

  if (typeof list.addEventListener === 'function') {
    list.addEventListener('change', onChange)
  } else if (typeof list.addListener === 'function') {
    list.addListener(onChange)
  }

  if (getCurrentInstance()) {
    onBeforeUnmount(() => {
      if (typeof list.removeEventListener === 'function') list.removeEventListener('change', onChange)
      else if (typeof list.removeListener === 'function') list.removeListener(onChange)
    })
  }

  return matches
}
