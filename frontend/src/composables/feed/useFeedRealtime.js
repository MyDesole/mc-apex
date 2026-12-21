import { onActivated, onDeactivated, onMounted, onUnmounted } from 'vue'
import { onEchoReset } from '@/echo.js'

// One public subscription and fallback timer per page, shared by every feed card.
const listeners = new Set()
let channel, timer, unsubscribeReset, listening = false
function emit(event) { if (document.visibilityState !== 'hidden') for (const listener of listeners) listener(event) }
function catchUp() { emit({ kind: 'catchup' }) }
function subscribe() {
  channel?.stopListening?.('.feed.changed')
  channel = window.Echo?.channel('feed')
  channel?.listen('.feed.changed', emit)
}
function start() {
  if (listening) return
  listening = true; subscribe()
  unsubscribeReset = onEchoReset(() => { subscribe(); catchUp() })
  let ticks = 0
  timer = setInterval(() => { ticks++; const connected = window.Echo?.connector?.pusher?.connection?.state === 'connected'; if (!connected || ticks % 3 === 0) catchUp() }, 20000)
  window.addEventListener('focus', catchUp); window.addEventListener('online', catchUp)
  document.addEventListener('visibilitychange', catchUp)
}
function stop() {
  if (listeners.size) return
  channel?.stopListening?.('.feed.changed'); window.Echo?.leaveChannel?.('feed'); channel = null
  unsubscribeReset?.(); clearInterval(timer); listening = false
  window.removeEventListener('focus', catchUp); window.removeEventListener('online', catchUp)
  document.removeEventListener('visibilitychange', catchUp)
}
export function useFeedRealtime(callback) {
  let debounce, paused = false
  const pending = new Map()
  function flush() { debounce = null; const events = [...pending.values()]; pending.clear(); callback(events) }
  function queue(event) {
    pending.set(`${event.kind}:${event.post_id ?? ''}:${event.parent_id ?? ''}`, event)
    if (!debounce) debounce = setTimeout(flush, 250)
  }
  function activate() { listeners.add(queue); start() }
  function deactivate() { clearTimeout(debounce); debounce = null; pending.clear(); listeners.delete(queue); stop() }
  onMounted(activate); onActivated(() => { activate(); if (paused) { paused = false; queue({kind:'catchup'}) } }); onDeactivated(() => { paused = true; deactivate() }); onUnmounted(deactivate)
}
