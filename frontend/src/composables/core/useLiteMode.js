import { readonly, ref, watch } from 'vue'

const key = 'apex:lite-mode'
const reducedMotion = typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)')

function initialValue() {
  try {
    const saved = window.localStorage.getItem(key)
    if (saved !== null) return saved === '1'
  } catch {
    // The preference still works for the current page if storage is unavailable.
  }
  return Boolean(reducedMotion?.matches)
}

const enabled = ref(initialValue())
export const liteMode = readonly(enabled)

watch(enabled, (value) => {
  if (typeof document !== 'undefined') {
    document.documentElement.toggleAttribute('data-lite-mode', value)
  }
}, { immediate: true, flush: 'sync' })

export function toggleLiteMode() {
  enabled.value = !enabled.value
  try {
    window.localStorage.setItem(key, enabled.value ? '1' : '0')
  } catch {
    // The current selection is already applied.
  }
}
