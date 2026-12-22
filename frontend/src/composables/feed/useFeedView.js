import { onMounted, onBeforeUnmount } from 'vue'
import { feedApi } from '@/services/feed/feed.js'

// Register only a post actually seen for one second, not every item returned by the API.
export function useFeedView(target, postId, onCount) {
  let observer, timer, visible = false, counted = false, sending = false
  function stop() { clearTimeout(timer); timer = null }
  function schedule() {
    stop()
    if (!visible || counted || sending || document.visibilityState === 'hidden') return
    timer = setTimeout(async () => {
      sending = true
      try {
        const result = await feedApi.view(postId())
        counted = true; onCount(result.views_count); observer?.disconnect()
      } catch { /* Viewing must never interrupt reading. A later visibility change can retry. */ }
      finally { sending = false }
    }, 1000)
  }
  function visibility() { if (document.visibilityState === 'hidden') stop(); else schedule() }
  onMounted(() => {
    if (typeof IntersectionObserver !== 'undefined') {
      observer = new IntersectionObserver(entries => { visible = entries[0]?.isIntersecting && entries[0].intersectionRatio >= 0.5; schedule() }, { threshold: [0, 0.5] })
      if (target.value) observer.observe(target.value)
    }
    document.addEventListener('visibilitychange', visibility)
  })
  onBeforeUnmount(() => { stop(); observer?.disconnect(); document.removeEventListener('visibilitychange', visibility) })
}
