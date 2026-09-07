<script setup lang="ts">
import { useI18n } from 'vue-i18n'

const { t } = useI18n()
</script>

<template>
  <section :aria-label="t('dashboard.empty.title')" class="flex flex-col gap-4">
    <div class="rounded-2xl border border-dashed border-zinc-300 p-8 text-center dark:border-zinc-700">
      <h1 class="font-display text-xl font-bold">{{ t('dashboard.empty.title') }}</h1>
      <p class="mt-1 text-sm text-zinc-500">{{ t('dashboard.empty.body') }}</p>
      <RouterView />
    </div>
  </section>
</template>
