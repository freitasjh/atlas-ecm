import { computed, ref, watch, type ComputedRef, type Ref } from 'vue'

export function scorePassword(password: string): number {
  if (!password || password.length < 10) return 0
  let score = 1
  if (/[A-Z]/.test(password)) score += 1
  if (/\d/.test(password)) score += 1
  if (/[^A-Za-z0-9]/.test(password)) score += 1
  return Math.min(score, 4)
}

export function usePasswordStrength(source: Ref<string>, debounceMs = 300): { score: ComputedRef<number> } {
  const debounced = ref(source.value)
  let timer: ReturnType<typeof setTimeout> | null = null
  watch(source, (next) => {
    if (timer) clearTimeout(timer)
    timer = setTimeout(() => {
      debounced.value = next
      timer = null
    }, debounceMs)
  })
  const score = computed(() => scorePassword(debounced.value))
  return { score }
}
