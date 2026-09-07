<script setup lang="ts">
import { useI18n } from 'vue-i18n'

const { t } = useI18n()
</script>

<template>
  <RouterView :aria-label="t('common.app.shell')" />
</template>
