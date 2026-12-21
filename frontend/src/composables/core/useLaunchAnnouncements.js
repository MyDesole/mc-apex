import { nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/core/auth.js'
import { api, getCsrfCookie } from '@/services/core/api.js'
import { dialogState } from '@/utils/dialog.js'

export function useLaunchAnnouncements(dialog) {
  const auth = useAuthStore(), router = useRouter(), announcement = ref(null), busy = ref(false), error = ref('')
  let mounted = false, checking = false, revision = 0, observer, timer
  function tryShow() {
    if (!mounted || !auth.initialized || !auth.user || !announcement.value || !dialog.value || dialog.value.open
      || document.visibilityState === 'hidden' || dialogState.current
      || document.querySelector('dialog[open], [role="dialog"][aria-modal="true"], .modal-bg, .bridge-modal-bg, .winter__in-game')) return
    dialog.value.showModal()
  }
  async function refresh() {
    if (!mounted || checking || busy.value || !auth.initialized || !auth.user || document.visibilityState === 'hidden') return
    const ticket = revision, account = auth.user.id
    checking = true
    try {
      const result = await api.get('/launch-announcements')
      if (!mounted || ticket !== revision || account !== auth.user?.id) return
      announcement.value = result.announcement
      if (!announcement.value) dialog.value?.close()
      else { await nextTick(); tryShow() }
    } catch { /* Retry on focus without interrupting the rest of the site. */ }
    finally { if (ticket === revision) checking = false }
  }
  async function acknowledge(destination = null) {
    if (busy.value || !auth.user || !announcement.value) return
    const account = auth.user.id, kind = announcement.value.kind, ticket = revision
    busy.value = true; error.value = ''
    try {
      const target = kind === 'feed' ? '/feed' : destination
      if (target) await router.push(target)
      try { await api.post('/launch-announcements/acknowledge', { kind }) }
      catch (e) { if (e.status !== 419) throw e; await getCsrfCookie(); await api.post('/launch-announcements/acknowledge', { kind }) }
      if (ticket !== revision || auth.user?.id !== account) return
      announcement.value = null; dialog.value?.close()
    } catch (e) { if (ticket === revision) error.value = e.message || 'Не удалось сохранить. Попробуй ещё раз.' }
    finally { if (ticket === revision) busy.value = false }
  }
  watch(() => [auth.initialized, auth.user?.id], () => {
    revision++; checking = false; busy.value = false; announcement.value = null; error.value = ''; dialog.value?.close(); void refresh()
  })
  watch(() => dialogState.current, tryShow)
  onMounted(() => {
    mounted = true
    window.addEventListener('focus', refresh); document.addEventListener('visibilitychange', refresh)
    observer = new MutationObserver(tryShow); observer.observe(document.body, {subtree:true, childList:true, attributes:true, attributeFilter:['open','aria-modal']})
    timer = setInterval(refresh, 60000); void refresh()
  })
  onUnmounted(() => { mounted = false; revision++; observer?.disconnect(); clearInterval(timer); window.removeEventListener('focus', refresh); document.removeEventListener('visibilitychange', refresh); dialog.value?.close() })
  return { announcement, busy, error, acknowledge }
}
