export function routeTo(map, state, target) {
  const start = state.player, queue = [[start, []]], seen = new Set([start.join(',')])
  for (let i = 0; i < queue.length; i++) {
    const [p, route] = queue[i]
    if (p[0] === target[0] && p[1] === target[1]) return route
    if (route.length >= 24) continue
    for (const [name, dx, dy] of [['up',0,-1],['right',1,0],['down',0,1],['left',-1,0]]) {
      const x = p[0]+dx, y = p[1]+dy, k = `${x},${y}`, t = map[y]?.[x]
      if (state.blocked?.some(p=>p[0]===x&&p[1]===y) || t==='%'&&state.phase!=='present' || !t || seen.has(k) || !state.seen.includes(k) || t === '#' || t === '~' && state.phase !== 'memory' || t === 'G' && !state.gate || t === 'D' && !state.door || state.crate?.[0] === x && state.crate?.[1] === y) continue
      seen.add(k); queue.push([[x,y],[...route,name]])
    }
  }
  return []
}
export const sameTile = (a, b) => !!a && !!b && a[0] === b[0] && a[1] === b[1]
