import { ref } from 'vue'

const STORAGE_KEY = 'atlas-theme'

function prefersDark(): boolean {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function'
    && window.matchMedia('(prefers-color-scheme: dark)').matches
}

function currentStored(): string | null {
  try {
    return localStorage.getItem(STORAGE_KEY)
  } catch {
    return null
  }
}

export function useTheme() {
  const stored = currentStored()
  const isDark = ref(stored ? stored === 'dark' : prefersDark())

  function apply(dark: boolean): void {
    isDark.value = dark
    if (typeof document !== 'undefined') {
      document.documentElement.classList.toggle('dark', dark)
    }
    try {
      localStorage.setItem(STORAGE_KEY, dark ? 'dark' : 'light')
    } catch {
      return
    }
  }

  function init(): void {
    apply(isDark.value)
  }

  function toggle(): void {
    apply(!isDark.value)
  }

  return { isDark, init, toggle }
}
