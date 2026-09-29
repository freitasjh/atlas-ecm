import { ref } from 'vue'

export function useDebouncedSearch(fn: () => void | Promise<void>, delayMs = 300): { trigger: () => void; cancel: () => void } {
  const timer = ref<ReturnType<typeof setTimeout> | null>(null)

  function cancel(): void {
    if (timer.value !== null) {
      clearTimeout(timer.value)
      timer.value = null
    }
  }

  function trigger(): void {
    cancel()
    timer.value = setTimeout(() => {
      timer.value = null
      void fn()
    }, delayMs)
  }

  return { trigger, cancel }
}
