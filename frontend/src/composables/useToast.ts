import { ref } from 'vue'

export type ToastKind = 'success' | 'error' | 'info' | 'warning'

export interface ToastItem {
  id: number
  message: string
  kind: ToastKind
}

let sequence = 0
const items = ref<ToastItem[]>([])

export function useToast() {
  function push(message: string, kind: ToastKind = 'info'): number {
    sequence += 1
    const id = sequence
    items.value = [...items.value, { id, message, kind }]
    return id
  }

  function dismiss(id: number): void {
    items.value = items.value.filter((item) => item.id !== id)
  }

  function clear(): void {
    items.value = []
  }

  return { items, push, dismiss, clear }
}
