export const POSITION_KEY = 'apex.quick-actions.position.v1'
export const defaultPosition = () => ({ edge: 'right', offset: 0.6, collapsed: false })
const clamp = (n, min, max) => Math.max(min, Math.min(max, n))
export function readPosition(value) {
  try {
    const parsed = JSON.parse(value)
    if (!['left', 'right', 'top', 'bottom'].includes(parsed.edge) || !Number.isFinite(parsed.offset)) return defaultPosition()
    return { edge: parsed.edge, offset: clamp(parsed.offset, 0, 1), collapsed: parsed.collapsed === true }
  } catch { return defaultPosition() }
}
export function locate(position, viewport, box) {
  const margin = 12
  const maxX = Math.max(margin, viewport.width - box.width - margin)
  const maxY = Math.max(margin, viewport.height - box.height - margin)
  const horizontal = ['top', 'bottom'].includes(position.edge)
  return {
    x: horizontal ? margin + position.offset * (maxX - margin) : position.edge === 'left' ? margin : maxX,
    y: horizontal ? position.edge === 'top' ? margin : maxY : margin + position.offset * (maxY - margin),
  }
}
export function snap(point, viewport, box, collapsed = false) {
  const maxX = Math.max(12, viewport.width - box.width - 12)
  const maxY = Math.max(12, viewport.height - box.height - 12)
  const x = clamp(point.x, 12, maxX), y = clamp(point.y, 12, maxY)
  const distances = [['left', x - 12], ['right', maxX - x], ['top', y - 12], ['bottom', maxY - y]]
  const edge = distances.sort((a, b) => a[1] - b[1])[0][0]
  return { edge, collapsed, offset: ['top', 'bottom'].includes(edge) ? (x - 12) / Math.max(1, maxX - 12) : (y - 12) / Math.max(1, maxY - 12) }
}
