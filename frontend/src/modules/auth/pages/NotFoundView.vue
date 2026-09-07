<script setup lang="ts">
import { useI18n } from 'vue-i18n'

const { t } = useI18n()
</script>

<template>
  <section :aria-label="t('notFound.title')">
    <p>{{ t('notFound.title') }}</p>
  </section>
</template>
