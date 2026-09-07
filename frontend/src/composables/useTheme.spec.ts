import { describe, expect, it, beforeEach } from 'vitest'
import { useTheme } from '@/composables/useTheme'

describe('useTheme', () => {
  beforeEach(() => {
    localStorage.clear()
    document.documentElement.classList.remove('dark')
  })

  it('toggles dark class and persists choice', () => {
    const theme = useTheme()
    theme.init()
    expect(document.documentElement.classList.contains('dark')).toBe(theme.isDark.value)
    theme.toggle()
    expect(document.documentElement.classList.contains('dark')).toBe(true)
    expect(localStorage.getItem('atlas-theme')).toBe('dark')
    theme.toggle()
    expect(document.documentElement.classList.contains('dark')).toBe(false)
    expect(localStorage.getItem('atlas-theme')).toBe('light')
  })

  it('restores stored preference on init', () => {
    localStorage.setItem('atlas-theme', 'dark')
    const theme = useTheme()
    expect(theme.isDark.value).toBe(true)
    theme.init()
    expect(document.documentElement.classList.contains('dark')).toBe(true)
  })
})
