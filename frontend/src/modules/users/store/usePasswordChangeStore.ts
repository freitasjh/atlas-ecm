import { ref } from 'vue'
import { defineStore } from 'pinia'
import { UserService, UserApiError } from '@/modules/users/service/userService'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import type { ChangePasswordInput, MeResponse } from '@/modules/users/model/user'

const MCP_KEY = 'atlas:mcp'

export const usePasswordChangeStore = defineStore('passwordChange', () => {
  const isRequired = ref(false)
  const meData = ref<MeResponse | null>(null)
  const isLoading = ref(false)
  const error = ref<string | null>(null)
  const service = new UserService()

  function require(): void {
    isRequired.value = true
    localStorage.setItem(MCP_KEY, '1')
  }

  function clear(): void {
    isRequired.value = false
    error.value = null
    localStorage.removeItem(MCP_KEY)
  }

  function hydrateMcp(): void {
    isRequired.value = localStorage.getItem(MCP_KEY) === '1'
  }

  async function refreshFromMe(): Promise<void> {
    const auth = useAuthStore()
    if (!auth.isAuthenticated) return
    try {
      meData.value = await service.me()
      if (meData.value.mustChangePassword) require()
      else clear()
    } catch {
      hydrateMcp()
    }
  }

  async function submitChange(input: ChangePasswordInput): Promise<void> {
    isLoading.value = true
    error.value = null
    try {
      const token = await service.changePassword(input)
      const auth = useAuthStore()
      auth.applyToken(token.accessToken, auth.user?.email ?? null, token.roles)
      meData.value = null
      clear()
    } catch (err: unknown) {
      if (err instanceof UserApiError && err.status === 401) error.value = 'auth.passwordChange.incorrect'
      else if (err instanceof UserApiError && err.status === 429) error.value = 'common.errors.rateLimited'
      else error.value = 'auth.passwordChange.error'
      throw err
    } finally {
      isLoading.value = false
    }
  }

  return { isRequired, meData, isLoading, error, require, clear, hydrateMcp, refreshFromMe, submitChange }
})
