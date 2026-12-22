import { nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { defaultPosition, locate, POSITION_KEY, readPosition, snap } from './quickActionsPosition.js'

export function useQuickActionsPosition(element) {
  const position = ref(defaultPosition())
  const point = reactive({ x: 12, y: 120 })
  const dragging = ref(false)
  let drag = null, observer
  const viewport = () => ({ width: window.innerWidth, height: window.innerHeight })
  const box = () => ({ width: element.value?.offsetWidth || 224, height: element.value?.offsetHeight || 48 })
  function save() { try { localStorage.setItem(POSITION_KEY, JSON.stringify(position.value)) } catch { /* Optional preference. */ } }
  function layout() { if (!dragging.value) Object.assign(point, locate(position.value, viewport(), box())) }
  function start(event) {
    if (event.button !== 0 || !event.isPrimary) return
    drag = { id: event.pointerId, x: event.clientX, y: event.clientY, originX: point.x, originY: point.y }
    event.currentTarget.setPointerCapture(event.pointerId)
  }
  function move(event) {
    if (!drag || event.pointerId !== drag.id) return
    if (Math.hypot(event.clientX - drag.x, event.clientY - drag.y) < 4 && !dragging.value) return
    dragging.value = true
    const bounds = viewport(), size = box()
    point.x = Math.max(12, Math.min(bounds.width - size.width - 12, drag.originX + event.clientX - drag.x))
    point.y = Math.max(12, Math.min(bounds.height - size.height - 12, drag.originY + event.clientY - drag.y))
  }
  function finish(event) {
    if (!drag || event.pointerId !== drag.id) return
    if (dragging.value) { position.value = snap(point, viewport(), box(), position.value.collapsed); save() }
    drag = null
    dragging.value = false
    layout()
  }
  function setEdge(edge) { position.value = { ...position.value, edge }; save(); layout() }
  function keydown(event) {
    const edge = { ArrowLeft: 'left', ArrowRight: 'right', ArrowUp: 'top', ArrowDown: 'bottom' }[event.key]
    if (edge) { event.preventDefault(); setEdge(edge) }
  }
  async function toggle() { position.value.collapsed = !position.value.collapsed; save(); await nextTick(); layout() }
  watch(element, node => { if (observer) { observer.disconnect(); if (node) observer.observe(node) } nextTick(layout) }, { flush: 'post' })
  onMounted(() => {
    try {
      const stored = localStorage.getItem(POSITION_KEY)
      position.value = stored ? readPosition(stored) : { ...defaultPosition(), collapsed: window.innerWidth < 640 }
    } catch { position.value = { ...defaultPosition(), collapsed: window.innerWidth < 640 } }
    observer = new ResizeObserver(layout)
    if (element.value) observer.observe(element.value)
    nextTick(layout)
    window.addEventListener('resize', layout)
  })
  onUnmounted(() => { observer?.disconnect(); window.removeEventListener('resize', layout) })
  return { position, point, dragging, start, move, finish, keydown, setEdge, toggle, layout }
}
