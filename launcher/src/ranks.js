import {t} from './i18n.js'
const TIER_COLORS = { 'S+':'#fbbf24',S:'#facc15',A:'#f97316',B:'#8b5cf6',C:'#06b6d4',D:'#22c55e',E:'#6b7280' }
export function rankLabel(user) {
  const rank=user?.display_rank
  const value=rank&&typeof rank==='object'?rank.label:typeof rank==='string'?rank:user?.tier
  return typeof value==='string'?t(value):''
}
export function rankColor(user) {
  const color=user?.display_rank?.color
  return typeof color==='string'&&/^#[a-f0-9]{6}$/i.test(color)?color:TIER_COLORS[rankLabel(user)]||'#a78bfa'
}
