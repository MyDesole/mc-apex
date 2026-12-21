import { nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { tierTestsApi } from '@/services/tiers/tierTests.js'
import { dialogState } from '@/utils/dialog.js'

export function useTierTestFeedback(dialog) {
  const auth = useAuthStore()
  const test = ref(null)
  const canRequestTierTest = ref(true)
  const saved = ref(false)
  const busy = ref(false)
  const error = ref('')
  let mounted = false
  let checking = false
  let generation = 0
  let timer, observer

  function show() {
    if (!mounted || !auth.user || !test.value || !dialog.value || dialog.value.open
      || document.hidden || dialogState.current
      || document.querySelector('dialog[open], [role="dialog"][aria-modal="true"], .modal-bg, .bridge-modal-bg, .winter__in-game')) return
    dialog.value.showModal()
  }

  async function poll() {
    if (!mounted || !auth.initialized || !auth.user || document.hidden) return
    if (test.value) { show(); return }
    if (checking) return
    const account = auth.user.id, revision = generation
    checking = true
    try {
      const data = await tierTestsApi.pendingFeedback()
      if (!mounted || auth.user?.id !== account || generation !== revision) return
      test.value = data.tier_test
      canRequestTierTest.value = data.can_request_tier_test !== false
      await nextTick()
      show()
    } catch { /* Retry on focus or the next poll. */ }
    finally { if (generation === revision) checking = false }
  }

  async function submit(rating, comment) {
    if (busy.value || !test.value) return false
    const revision = generation
    busy.value = true
    error.value = ''
    try {
      await tierTestsApi.feedback(test.value.id, { rating, comment: comment.trim() || null })
      if (generation !== revision) return false
      saved.value = true
      return true
    } catch (e) {
      if (generation === revision) error.value = e.message || 'Не удалось отправить отзыв. Попробуй ещё раз.'
      return false
    } finally { if (generation === revision) busy.value = false }
  }

  async function dismiss() {
    if (busy.value || !test.value || !saved.value) return false
    const revision = generation
    busy.value = true
    error.value = ''
    try {
      await tierTestsApi.dismissFeedback(test.value.id)
      if (generation !== revision) return false
      dialog.value?.close()
      test.value = null
      saved.value = false
      return true
    } catch (e) {
      if (generation === revision) error.value = e.message || 'Не удалось закрыть окно. Попробуй ещё раз.'
      return false
    } finally { if (generation === revision) busy.value = false }
  }

  watch(() => auth.user?.id, () => {
    generation++
    checking = false
    busy.value = false
    test.value = null
    saved.value = false
    error.value = ''
    dialog.value?.close()
    void poll()
  })
  watch(() => auth.initialized, poll)
  onMounted(() => {
    mounted = true
    void poll()
    timer = setInterval(poll, 15000)
    window.addEventListener('focus', poll)
    document.addEventListener('visibilitychange', poll)
    observer = new MutationObserver(show)
    observer.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['open', 'aria-modal', 'class'] })
  })
  onUnmounted(() => {
    mounted = false
    generation++
    clearInterval(timer)
    observer?.disconnect()
    window.removeEventListener('focus', poll)
    document.removeEventListener('visibilitychange', poll)
    dialog.value?.close()
  })
  return { test, saved, busy, error, canRequestTierTest, submit, dismiss }
}
