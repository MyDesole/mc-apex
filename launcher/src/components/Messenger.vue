<script setup>
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { t } from '../i18n.js'

const props = defineProps({ destination: Object, covered: Boolean, failed: Number })
const emit = defineEmits(['retry', 'error'])
const area = ref(null)
let frame, observer

function updateView() {
  cancelAnimationFrame(frame)
  frame = requestAnimationFrame(() => {
    const rect = area.value?.getBoundingClientRect()
    const bounds = !props.covered && rect
      ? { x: rect.x, y: rect.y, width: rect.width, height: rect.height }
      : null
    const destination = { id: props.destination?.id, key: props.destination?.key }
    window.apex.messenger(bounds, destination).catch(() => emit('error'))
  })
}
watch(() => [props.destination, props.covered], updateView, { flush: 'post' })
onMounted(() => {
  observer = new ResizeObserver(updateView)
  observer.observe(area.value)
  window.addEventListener('resize', updateView)
  updateView()
})
onUnmounted(() => {
  cancelAnimationFrame(frame)
  observer?.disconnect()
  window.removeEventListener('resize', updateView)
  window.apex.messenger(null).catch(() => {})
})
</script>

<template>
  <section ref="area" class="messenger-host" :aria-label="t('Сообщения')">
    <div v-if="failed" class="messenger-host__fallback" role="status">
      <strong>{{ t('Не удалось открыть сообщения') }}</strong>
      <button class="secondary" @click="emit('retry')">{{ t('Повторить') }}</button>
    </div>
    <div v-else class="messenger-host__fallback" role="status">{{ t('Загрузка…') }}</div>
  </section>
</template>

<style scoped>
.messenger-host {
  flex: 1;
  min-height: 0;
  display: grid;
  place-items: center;
  background: #100f16;
  border-radius: 12px;
}
.messenger-host__fallback {
  display: grid;
  gap: 14px;
  justify-items: center;
  color: var(--muted);
}
</style>
