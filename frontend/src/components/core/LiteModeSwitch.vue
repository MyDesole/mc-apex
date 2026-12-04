<script setup>
import { liteMode, toggleLiteMode } from '@/composables/core/useLiteMode.js'
</script>

<template>
  <button
      type="button"
      role="switch"
      class="dropdown-item lite-mode-switch"
      :aria-checked="liteMode"
      @click="toggleLiteMode"
  >
    <span>Лёгкий режим</span>
    <span class="lite-mode-switch__status" aria-hidden="true">{{ liteMode ? 'Вкл.' : 'Выкл.' }}</span>
  </button>
</template>

<style scoped>
.lite-mode-switch {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.lite-mode-switch__status {
  color: var(--text-muted);
  font-size: 12px;
}
</style>
