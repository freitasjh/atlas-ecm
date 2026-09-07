import { describe, expect, it } from 'vitest'
import { useToast } from '@/composables/useToast'

describe('useToast', () => {
  it('pushes and dismisses toasts', () => {
    const toast = useToast()
    const id = toast.push('hello', 'success')
    expect(toast.items.value).toHaveLength(1)
    expect(toast.items.value[0]?.message).toBe('hello')
    toast.dismiss(id)
    expect(toast.items.value).toHaveLength(0)
  })

  it('clears all toasts', () => {
    const toast = useToast()
    toast.push('a', 'error')
    toast.push('b', 'info')
    toast.clear()
    expect(toast.items.value).toHaveLength(0)
  })
})
