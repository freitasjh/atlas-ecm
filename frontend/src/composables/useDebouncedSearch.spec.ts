import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { nextTick } from 'vue'
import { useDebouncedSearch } from '@/composables/useDebouncedSearch'

describe('useDebouncedSearch', () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('does not update debounced value before delay', () => {
    const { raw, debounced } = useDebouncedSearch(300)
    raw.value = 'acme'
    vi.advanceTimersByTime(299)
    expect(debounced.value).toBe('')
  })

  it('updates debounced value after 300ms', async () => {
    const { raw, debounced } = useDebouncedSearch(300)
    raw.value = 'acme'
    await nextTick()
    vi.advanceTimersByTime(300)
    expect(debounced.value).toBe('acme')
  })

  it('resets timer on rapid typing and keeps last value', async () => {
    const { raw, debounced } = useDebouncedSearch(300)
    raw.value = 'a'
    await nextTick()
    vi.advanceTimersByTime(200)
    raw.value = 'acme'
    await nextTick()
    vi.advanceTimersByTime(200)
    expect(debounced.value).toBe('')
    vi.advanceTimersByTime(100)
    expect(debounced.value).toBe('acme')
  })

  it('cancel stops pending update', () => {
    const { raw, debounced, cancel } = useDebouncedSearch(300)
    raw.value = 'acme'
    cancel()
    vi.advanceTimersByTime(500)
    expect(debounced.value).toBe('')
  })
})
