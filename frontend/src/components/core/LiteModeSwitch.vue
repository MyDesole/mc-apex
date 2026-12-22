<script setup>
import { liteMode, toggleLiteMode } from '@/composables/core/useLiteMode.js'
</script>

<template>
  <button
      type="button"
      role="switch"
      class="lite-mode-switch"
      :aria-checked="liteMode"
      @click="toggleLiteMode"
  >
    <span>Лёгкий режим</span>
    <span class="lite-mode-switch__track" aria-hidden="true"><span /></span>
  </button>
</template>

<style scoped>
.lite-mode-switch {
  appearance: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 44px;
  width: 100%;
  padding: 8px 10px;
  color: var(--text, #e8e4ef);
  background: var(--bg-card, #181622);
  border: 1px solid var(--border, #363241);
  border-radius: 8px;
  font: inherit;
  font-size: 13px;
  cursor: pointer;
}

.lite-mode-switch:hover {
  border-color: var(--accent, #8b5cf6);
}

.lite-mode-switch__track {
  display: flex;
  align-items: center;
  flex: 0 0 32px;
  height: 18px;
  padding: 2px;
  border-radius: 9px;
  background: var(--border, #363241);
}

.lite-mode-switch__track span {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #e8e4ef;
}

.lite-mode-switch[aria-checked='true'] .lite-mode-switch__track {
  justify-content: flex-end;
  background: var(--accent, #8b5cf6);
}
</style>
