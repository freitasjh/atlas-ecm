<script setup lang="ts">
</script>

<template>
  <main id="main-content" tabindex="-1" class="flex min-h-screen items-center justify-center bg-[#fafafa] dark:bg-zinc-950">
    <div class="w-full max-w-md">
      <div class="pulse-accent-bar mb-4 rounded-full" aria-hidden="true" />
      <RouterView />
    </div>
  </main>
</template>
