const PALETTES = {
  fire: ['#ff4a24', '#ffad42', '#fff1aa'],
  water: ['#187bd8', '#41dfef', '#e3ffff'],
  nature: ['#319743', '#a8e354', '#f4ffc5'],
  shadow: ['#52299f', '#b86cff', '#f3d9ff'],
  beast: ['#e84435', '#ffb05e', '#fff0bd'],
  light: ['#dba93c', '#ffe385', '#fffbea'],
  wind: ['#269e90', '#79fbd2', '#effff7'],
  earth: ['#996142', '#d2a069', '#fff1bd'],
}

const clamp = (n, low = 0, high = 1) => Math.min(high, Math.max(low, n))
const mix = (a, b, t) => a + (b - a) * t
const smooth = t => t * t * (3 - 2 * t)
const tau = Math.PI * 2

function glow(ctx, x, y, radius, color, alpha) {
  const gradient = ctx.createRadialGradient(x, y, 0, x, y, radius)
  gradient.addColorStop(0, color)
  gradient.addColorStop(1, color + '00')
  ctx.globalAlpha = alpha
  ctx.fillStyle = gradient
  ctx.fillRect(x - radius, y - radius, radius * 2, radius * 2)
}

function layers(ctx, path, palette, width, opacity = 1) {
  for (const [index, color] of palette.entries()) {
    ctx.globalAlpha = opacity * [0.35, 0.76, 0.95][index]
    ctx.strokeStyle = color
    ctx.lineWidth = Math.max(1, width * [1, .47, .12][index])
    ctx.beginPath()
    path()
    ctx.stroke()
  }
}

function polygon(ctx, points, color, alpha) {
  ctx.globalAlpha = alpha
  ctx.fillStyle = color
  ctx.beginPath()
  points.forEach(([x, y], i) => i ? ctx.lineTo(x, y) : ctx.moveTo(x, y))
  ctx.closePath()
  ctx.fill()
}

function projectile(ctx, element, from, to, radius, time, palette, ultimate) {
  if (time <= 0 || time >= .45) return
  const q = smooth(clamp(time / .45))
  const direction = Math.sign(to.x - from.x) || 1
  const x = mix(from.x, to.x, q)
  const ground = ['nature', 'earth', 'water'].includes(element)
  const falling = ultimate && ['fire', 'light', 'shadow'].includes(element)
  const y = mix(from.y, to.y, q) + (ground ? 22 : -Math.sin(q * Math.PI) * radius * (falling ? 1.8 : .52))
  const trail = Math.min(Math.abs(x - from.x), radius * (ultimate ? 1.5 : .85))
  glow(ctx, from.x, from.y, radius * .55, palette[1], .45 * (1 - q))

  if (element === 'water' || element === 'wind') {
    for (let i = 0; i < (ultimate ? 5 : 3); i++) {
      const head = x - direction * i * radius * .15
      layers(ctx, () => {
        ctx.moveTo(head - direction * radius * .64, y + radius * .35)
        ctx.bezierCurveTo(head - direction * radius * .32, y + radius * .42, head - direction * radius * .28,
          y - radius * .88, head + direction * radius * .28, y - radius * (.26 + i * .04))
        ctx.quadraticCurveTo(head + direction * radius * .08, y - radius * .52, head, y - radius * .11)
      }, palette, radius * .14, .7 + q * .3)
    }
    return
  }

  if (ground) {
    for (let i = 0; i < 7; i++) {
      const offset = i * trail / 7
      const root = x - direction * offset
      const peak = radius * (.1 + .21 * (1 - i / 7)) * Math.sin(clamp(q * 3 - i / 9) * Math.PI / 2)
      polygon(ctx, [[root - 9, y], [root + direction * 7, y - peak], [root + 10, y]], palette[i % 3], 1 - i * .09)
    }
    return
  }

  glow(ctx, x, y, radius * .62, palette[0], .82)
  layers(ctx, () => {
    ctx.moveTo(x - direction * trail, y + radius * (falling ? -.35 : .08))
    ctx.quadraticCurveTo(x - direction * trail * .45, y + radius * .15, x, y)
  }, palette, radius * (ultimate ? .54 : .31))
  glow(ctx, x, y, radius * .22, palette[2], .95)
}

function hitShape(ctx, element, x, y, r, life, fade, colors) {
  if (element === 'water' || element === 'wind' || element === 'shadow') {
    const turns = element === 'water' ? 3 : 4
    for (let i = 0; i < turns; i++) {
      const angle = life * (element === 'wind' ? 3 : 1.4) + i * tau / turns
      layers(ctx, () => ctx.ellipse(x, y, r * (.63 + i * .09), r * (.26 + i * .075),
        element === 'shadow' ? angle : -.28 + i * .16, angle, angle + Math.PI * 1.27),
      colors, r * .12, fade)
    }
  } else if (element === 'nature' || element === 'earth') {
    for (let i = -3; i <= 3; i++) {
      const base = x + i * r * .24
      const top = y + r * (.44 - (1 - Math.abs(i) / 6) * (1.3 - life * .22))
      if (element === 'earth') {
        polygon(ctx, [[base-r*.12,y+r*.48],[base-r*.08, top+r*.1],[base+r*.04,top],
          [base+r*.17,top+r*.28],[base+r*.18,y+r*.48]], colors[Math.abs(i)%3], fade)
      } else {
        layers(ctx, () => {
          ctx.moveTo(base, y + r * .48)
          ctx.quadraticCurveTo(base - i * r * .14, top + r * .1, base + i * r * .15, top)
        }, colors, r * .14, fade)
      }
    }
  } else if (element === 'beast') {
    for (let i = -1; i <= 1; i++) {
      layers(ctx, () => {
        ctx.moveTo(x - r * .7 + i * r * .29, y + r * .56)
        ctx.quadraticCurveTo(x - r * .14 + i * r * .29, y + r * .05, x + r * .48 + i * r * .26, y - r * .7)
      }, colors, r * .17, fade)
    }
  } else {
    const rays = element === 'light' ? 12 : 9
    for (let i = 0; i < rays; i++) {
      const a = i * tau / rays - life * .35
      const spread = element === 'light' ? .06 : .23
      const tip = r * (.74 + Math.sin(i * 12.22) * .28)
      polygon(ctx, [[x+Math.cos(a-spread)*r*.19,y+Math.sin(a-spread)*r*.19],
        [x+Math.cos(a)*tip,y+Math.sin(a)*tip],
        [x+Math.cos(a+spread)*r*.29,y+Math.sin(a+spread)*r*.29]], colors[i % 3], fade)
    }
  }
}

function ultimateAccent(ctx, element, to, radius, time, colors) {
  const phase = clamp((time - .16) / .64)
  if (phase <= 0 || phase >= 1) return
  const strength = Math.sin(phase * Math.PI)
  const { x, y } = to

  if (element === 'fire' || element === 'light') {
    const fall = smooth(clamp(phase * 2.45))
    const offset = (1 - fall) * radius
    for (let i = -1; i <= 1; i++) {
      const px = x + i * radius * .55
      const py = y - offset
      layers(ctx, () => {
        ctx.moveTo(px - radius * .37, py - radius * (i === 0 ? 1.18 : .82))
        ctx.lineTo(px, py)
      }, colors, radius * (i === 0 ? .31 : .12), strength * (1 - fall * .67))
    }
  } else if (element === 'water' || element === 'wind') {
    for (let i = 0; i < 3; i++) {
      const lift = strength * radius * (1.1 + i * .12)
      layers(ctx, () => {
        ctx.moveTo(x - radius * (1.2 - i * .18), y + radius * .42)
        ctx.bezierCurveTo(x + radius * .2, y + radius * .4, x - radius * .73, y - lift, x + radius * .55, y - lift * .79)
        ctx.quadraticCurveTo(x + radius * .95, y - lift * .45, x + radius * .63, y - lift * .23)
      }, colors, radius * .115, strength * (.9 - i * .18))
    }
  } else if (element === 'shadow') {
    glow(ctx, x, y, radius * .88, '#17112c', strength * .95)
    layers(ctx, () => ctx.arc(x, y, radius * (.74 - phase * .43), phase * 7, phase * 7 + Math.PI * 1.7),
      colors, radius * .12, strength)
  }
}

export function paintCast(ctx, { element, ultimate }, { from, to, width }, time) {
  if (time >= 1) return
  const palette = PALETTES[element]
  if (!palette) return
  const radius = Math.min(width * (ultimate ? .31 : .19), ultimate ? 152 : 78)
  ctx.save()
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'
  projectile(ctx, element, from, to, radius, time, palette, ultimate)

  if (ultimate) ultimateAccent(ctx, element, to, radius, time, palette)

  if (time >= .36) {
    const phase = clamp((time - .36) / .64)
    const fade = (1 - phase) ** .68
    const r = radius * (.44 + .65 * smooth(phase))
    glow(ctx, to.x, to.y, r * 1.18, palette[0], fade * .56)
    glow(ctx, to.x, to.y, r * .5, palette[2], Math.max(0, .62 - phase * 1.9))

    if (ultimate) {
      layers(ctx, () => ctx.ellipse(to.x, to.y + radius * .31, r * 1.27, r * .30, 0, 0, tau),
        palette, 8, fade)
    }
    hitShape(ctx, element, to.x, to.y, r, phase, fade, palette)
    for (let i = 0; i < (ultimate ? 46 : 23); i++) {
      const a = i * 2.39996
      const distance = radius * (.26 + phase * (1.12 + .44 * Math.sin(i * 7.3)))
      const x = to.x + Math.cos(a) * distance
      const y = to.y + Math.sin(a) * distance * .69 + radius * phase ** 2 * .18
      ctx.globalAlpha = fade * (.5 + (i % 5) * .1)
      ctx.fillStyle = palette[i % 3]
      const pixel = (ultimate ? 3 : 2) + i % 4
      ctx.fillRect(Math.round(x), Math.round(y), pixel, element === 'wind' ? 2 : pixel)
    }
  }

  ctx.restore()
}

// The same species can have any element. These moves follow the creature, not its element.
const ATTACKS = {
  cat: ['claw', 3, '#ffb8a2', 16], dog: ['bite', 2, '#ffc986', 26],
  fox: ['sweep', 2, '#ff8e47', 25], axolotl: ['jet', 3, '#fa90ca', 15],
  slime: ['bounce', 4, '#aaff79', 23], ghost: ['phase', 3, '#c9afff', 30],
  dragon: ['breath', 7, '#ff8644', 15], robot: ['beam', 2, '#7bdefa', 8],
  penguin: ['slide', 3, '#8cd7ff', 30], bee: ['sting', 1, '#ffd654', 33],
  crow: ['dive', 4, '#a78cf4', 27], owl: ['dive', 7, '#fae2a8', 23],
  frog: ['tongue', 1, '#f9849c', 14], bunny: ['bounce', 2, '#ffd8ed', 32],
  panda: ['slam', 4, '#e1d5bc', 15], shroom: ['spores', 7, '#f4a8d7', 8],
  octopus: ['tentacle', 4, '#e488e2', 16], capybara: ['slam', 2, '#e7aa65', 24],
  jelly: ['pulse', 3, '#b39bff', 10], phoenix: ['dive', 8, '#ff813b', 34],
  unicorn: ['sting', 3, '#f3d9ff', 29], hawk: ['dive', 5, '#d6a86a', 36],
  cloud: ['pulse', 2, '#b7eaff', 12], turtle: ['slide', 4, '#a2d886', 20],
  mole: ['burrow', 4, '#c1966c', 22], bat: ['pulse', 4, '#ce91ff', 28],
  golem: ['slam', 7, '#e3b284', 12], fairy: ['spores', 5, '#d3f69e', 14],
  griffin: ['claw', 4, '#ffd792', 34], desole_fox: ['phase', 6, '#91cbff', 35],
  kllivv_koala: ['sweep', 3, '#b9dc9d', 19],
}

export function attackProfile(species) {
  const [style, count, color, step] = ATTACKS[species] ?? ['claw', 2, '#f2ce9b', 18]
  return { style, count, color, step }
}

export function paintAttack(ctx, species, { from, to, width }, time) {
  const { style, count, color } = attackProfile(species)
  const colors = [color, color, '#fff0d2']
  const r = Math.min(59, width * .13)
  const direction = Math.sign(to.x - from.x) || 1
  const q = smooth(clamp(time / .42))
  const life = clamp((time - .36) / .64)
  const fade = 1 - life
  const x = mix(from.x, to.x, q)
  const y = mix(from.y, to.y, q)
  ctx.save()
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'

  if (time < .43) {
    for (let i = 0; i < count; i++) {
      const row = i - (count - 1) / 2
      const lift = ['dive','bounce'].includes(style) ? -Math.sin(q * Math.PI) * r : 0
      const offset = ['slide','burrow','slam'].includes(style) ? r * .42 : 0
      const headY = y + lift + offset + row * 4
      const connected = ['beam','jet','tongue','tentacle','breath'].includes(style)
      const tailX = connected ? from.x : mix(from.x, to.x, clamp(q - .27))
      const trail = Math.sin(q * Math.PI * .83)
      const arc = style === 'tentacle' ? row * r * .29 : row * 6
      layers(ctx, () => {
        ctx.moveTo(tailX, headY + arc)
        ctx.quadraticCurveTo(mix(tailX, x, .69), headY - arc * 1.8, x, headY)
      }, colors, style === 'beam' ? 8 : 4 + trail * 5, .82)
      if (['sting','dive','phase','bounce','spores'].includes(style)) {
        glow(ctx, x - direction * row * 4, headY, r * .25, color, .7)
      }
    }
  }

  if (time >= .36) {
    const spread = r * (.58 + life * .66)
    glow(ctx, to.x, to.y, spread, color, fade * .56)
    if (['claw','sweep','dive','bite','sting'].includes(style)) {
      for (let i = 0; i < count; i++) {
        const shift = (i - (count - 1) / 2) * 8
        layers(ctx, () => {
          ctx.moveTo(to.x - direction * spread * .67 + shift, to.y + spread * .51)
          ctx.quadraticCurveTo(to.x + direction * spread * .31 + shift, to.y + spread * .12,
            to.x + direction * spread * .62 + shift, to.y - spread * (style === 'sweep' ? .19 : .73))
        }, colors, style === 'sweep' ? 17 : 10, fade)
      }
    } else if (['pulse','bounce','slam','burrow','slide'].includes(style)) {
      for (let i = 0; i < count; i++) {
        const size = spread * (.65 + i * .12)
        layers(ctx, () => ctx.ellipse(to.x, to.y + (style === 'pulse' ? 0 : r * .45),
          size, size * (style === 'pulse' ? .68 : .26), 0, 0, tau), colors, 5, fade * .8)
      }
    }

    for (let i = 0; i < 10 + count * 2; i++) {
      const a = i * 2.39996
      const length = spread * (.4 + (i % 5) * .16)
      const px = to.x + Math.cos(a) * length
      const py = to.y + Math.sin(a) * length * .82 + life * life * r * .35
      ctx.globalAlpha = fade * .9
      ctx.fillStyle = i % 3 ? color : colors[2]
      ctx.fillRect(Math.round(px), Math.round(py), 2 + i % 4, 2 + (i + count) % 4)
    }
  }
  ctx.restore()
}
