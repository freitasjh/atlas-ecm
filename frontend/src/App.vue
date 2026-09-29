<script setup lang="ts">
import { onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import MustChangePasswordModal from '@/modules/users/components/MustChangePasswordModal.vue'
import { usePasswordChangeStore } from '@/modules/users/store/usePasswordChangeStore'
import { useToast } from '@/composables/useToast'

const { t } = useI18n()
const router = useRouter()
const mcp = usePasswordChangeStore()
const toast = useToast()

onMounted(() => {
  mcp.hydrateMcp()
  void mcp.refreshFromMe()
})

function onPasswordChanged(): void {
  toast.push(t('auth.passwordChange.success'), 'success')
}

function onLoggedOut(): void {
  void router.push({ name: 'login' })
}
</script>

<template>
  <a href="#main-content" class="skip-link">{{ t('common.a11y.skipToContent') }}</a>
  <RouterView :aria-label="t('common.app.shell')" />
  <MustChangePasswordModal @changed="onPasswordChanged" @logged-out="onLoggedOut" />
</template>
