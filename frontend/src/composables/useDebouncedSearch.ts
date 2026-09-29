import { ref, watch } from 'vue'

export function useDebouncedSearch(delay = 300) {
  const raw = ref('')
  const debounced = ref('')
  let timer: ReturnType<typeof setTimeout> | undefined

  watch(raw, (value) => {
    if (timer !== undefined) clearTimeout(timer)
    timer = setTimeout(() => {
      debounced.value = value
    }, delay)
  })

  function cancel(): void {
    if (timer !== undefined) {
      clearTimeout(timer)
      timer = undefined
    }
  }

  return { raw, debounced, cancel }
}
