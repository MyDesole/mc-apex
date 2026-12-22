import { reactive } from 'vue'
export const feedComposer = reactive({ open: false, source: null, clanId: null, session: 0 })
export function openFeedComposer({ source = null, clanId = null } = {}) {
  feedComposer.source = source
  feedComposer.clanId = clanId
  feedComposer.session++
  feedComposer.open = true
}
