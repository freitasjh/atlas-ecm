import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from '@/App.vue'
import router from '@/router'
import { i18n } from '@/i18n'
import { registerAuthHandlers, AUTH_LOCK_RETRY_SECONDS, AUTH_RATE_RETRY_SECONDS } from '@/lib/axios'
import { useAuthStore } from '@/modules/auth/store/useAuthStore'
import { usePasswordChangeStore } from '@/modules/users/store/usePasswordChangeStore'
import { useToast } from '@/composables/useToast'
import '@/assets/styles/main.css'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)
app.use(router)
app.use(i18n)

const auth = useAuthStore()
auth.hydrate()

const toast = useToast()

registerAuthHandlers({
  onUnauthorized: () => {
    auth.logoutSilent()
    const redirect = router.currentRoute.value.path !== '/login' ? router.currentRoute.value.fullPath : undefined
    void router.push({ name: 'login', query: redirect ? { redirect } : {} })
  },
  onLocked: (seconds) => {
    toast.push(
      i18n.global.t('auth.errors.lockedCountdown', { seconds: seconds || AUTH_LOCK_RETRY_SECONDS }),
      'error',
    )
  },
  onRateLimited: (seconds) => {
    toast.push(
      i18n.global.t('auth.errors.rateLimitedCountdown', { seconds: seconds || AUTH_RATE_RETRY_SECONDS }),
      'error',
    )
  },
  onPasswordChangeRequired: () => {
    usePasswordChangeStore().require()
  },
})

app.mount('#app')
