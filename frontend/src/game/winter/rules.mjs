export const VERSION = 2
export const FPS = 60
export const WIDTH = 960
export const SCALE = 0.25
export const BLOCK_SIZE = 32
export const FALL_DISTANCE = BLOCK_SIZE * 5
export const BUFFS = {
  doubleFlakes:{name:'×2 снежинок',duration:18000},
  doubleJump:{name:'Двойной прыжок',duration:3600},
  shield:{name:'Щит от обстрела',duration:7200},
  magnet:{name:'Магнит',duration:5400},
  boots:{name:'Ледоступы',duration:5400},
}
export const hasBuff = (s,key) => (s.buffs?.[key] ?? 0)>s.tick
export function grantBuff(s,key){
  s.buffs[key]=Math.max(s.buffs[key] ?? 0,s.tick+BUFFS[key].duration)
  if(key==='shield')s.shields=3
  s.lastBuff=key;s.buffTick=s.tick
}
export const LEFT = 1, RIGHT = 2, JUMP = 4, RETURN = 8, RESERVE = 16
const EFFECTS={air_jump:[0,3,6,10],reserve_life:[0,1,2],shield:[0,1,2,3],magnet:[0,64,96,128],boots:[0,.3,.6,1],gift_bonus:[0,.1,.2,.3]}
export const upgradeEffect=(s,key)=>EFFECTS[key][Math.min(EFFECTS[key].length-1,Math.max(0,Number(s.upgrades?.[key])||0))]
export const SANTA_FIRST = 900, SANTA_EVERY = 2700
const DT = 1 / FPS
const hash = (n) => { let x = Math.imul(n + 317, 0x45d9f3b); x = Math.imul(x ^ x >>> 16, 0x45d9f3b); return (x ^ x >>> 16) >>> 0 }
export function platform(index, tick = 0) {
  if (index <= 0) return { index: 0, x: 0, y: 0, width: WIDTH, camp: true, ice: false }
  const camp = index % 10 === 0
  const sector = Math.floor(index / 5), fraction = index % 5 / 5
  const start = 110 + hash(sector * 37) % 570, end = 110 + hash((sector + 1) * 37) % 570
  const moving = !camp && index > 5 && index % 13 === 6
  const fragile = !camp && !moving && index % 11 === 4
  const spring = !camp && !moving && !fragile && index % 17 === 9
  return { index, x: start + (end-start)*fraction + hash(index)%25 - 12 + (moving ? Math.sin(tick/100+index)*36 : 0),
    y: index * 72 + hash(index + 11) % 13, width: camp ? 200 : Math.max(108, 170 - Math.floor(index / 25) * 5),
    camp, moving, fragile, spring, ice: !camp && !fragile && !spring && index > 15 && hash(index) % 4 === 0 }
}
export function terrain(bottom, top, tick = 0) {
  const result = []
  for (let i = Math.max(0, Math.floor(bottom / 72) - 2); i <= Math.ceil(top / 72) + 1; i++) result.push(platform(i,tick))
  return result
}
export function storm(s) {
  const phase=s.tick%1200
  return { warning:s.y>1200 && phase>=870 && phase<960, active:s.y>1200 && phase>=960, direction:Math.floor(s.tick/1200)%2 ? -1 : 1 }
}
export function snowball(index,tick) {
  if(index<7 || index%7!==0 || index%10===0)return null
  const period=330+hash(index)%90, phase=(tick+hash(index+4)%period)%period, direction=index%2?1:-1
  return { index, warning:phase<60, active:phase>=60 && phase<180, x:direction===1 ? -35+(phase-60)/120*1030 : 995-(phase-60)/120*1030, y:platform(index).y+30, direction }
}
export function crystal(index,tick=0) {
  const p=platform(index,tick)
  return index>0 && index%3===2 && !p.camp ? {index,x:p.x+p.width-20,y:p.y+49} : null
}
export function fresh(upgrades={}) {
  return { version:VERSION, tick:0, x:190, y:0, vx:0, vy:0, ground:0, takeoff:0, fallOrigin:0, airJumps:0, coyote:6, keys:0,
    checkpoint:0, best:0, peak:0, gifts:[], collected:0, flakes:0, falls:0, lastSanta:-1,
    lives:5, immune:0, fragile:{}, crystals:[], crystalCount:0, trails:0, trailTick:-1000, deathReason:null, upgrades:{...upgrades}, extraJumps:EFFECTS.air_jump[upgrades.air_jump||0]||0, reserves:upgrades.reserve_life||0, permanentShields:upgrades.shield||0, buffs:{}, shields:0, blocked:0, lastBuff:null, buffTick:-1000 }
}
export function normalize(state) {
  const s={...fresh(),...structuredClone(state),version:VERSION}
  s.upgrades={...(s.upgrades??{})}
  s.buffs=Object.fromEntries(Object.entries(s.buffs ?? {}).filter(([,until])=>Number.isFinite(until)))
  s.fragile=Object.fromEntries(Object.entries(s.fragile ?? {}).filter(([,entry])=>entry && Number.isFinite(entry.since) && Number.isFinite(entry.until)))
  if(state.version!==VERSION){s.lives=5;restoreCamp(s);s.keys=0}
  return s
}
export function restoreCamp(state) {
  const p = platform(state.checkpoint,state.tick)
  state.x = state.checkpoint ? p.x + p.width / 2 : 190
  state.peak = p.y; state.fallOrigin=p.y;state.airJumps=0;state.y = p.y; state.vx = 0; state.vy = 0; state.ground = p.index; state.takeoff = p.index; state.coyote = 6
}
export function loseLife(s,reason) {
  if(s.lives<=0)return
  s.lives--;s.falls++;s.deathReason=reason;s.immune=120
  restoreCamp(s)
}
export function collapsed(s,index) {return s.fragile[index] && s.tick>=s.fragile[index].since+36 && s.tick<s.fragile[index].until}
export function nextSanta(tick) {
  return tick < SANTA_FIRST ? SANTA_FIRST : SANTA_FIRST + (Math.floor((tick - SANTA_FIRST) / SANTA_EVERY) + 1) * SANTA_EVERY
}
export function step(s, keys) {
  const reserveEdge=(keys&RESERVE) && !(s.keys&RESERVE)
  if(reserveEdge && s.reserves>0 && s.lives<5){s.lives++;s.reserves--;s.immune=120;s.reserveTick=s.tick+1}
  if(s.lives<=0)return s
  s.tick++;s.immune=Math.max(0,s.immune-1)
  const edge = keys & ~s.keys
  if (edge & RETURN) { loseLife(s,'return');s.keys=keys;return s }
  const under=s.ground>=0?platform(s.ground,s.tick):null
  if(under){s.takeoff=under.index;s.fallOrigin=under.y;s.airJumps=0}
  if(under?.moving)s.x+=under.x-platform(under.index,s.tick-1).x
  if(edge & JUMP){
    if(s.coyote>0){s.vy=under?.spring?850:710;s.ground=-1;s.coyote=0}
    else if((hasBuff(s,'doubleJump') || s.extraJumps>0) && s.airJumps<1){s.vy=710;s.airJumps++;s.ground=-1;if(!hasBuff(s,'doubleJump'))s.extraJumps--}
  }
  const direction = ((keys & RIGHT) ? 1 : 0) - ((keys & LEFT) ? 1 : 0)
  const target = direction * 285, acceleration = under?.ice && !hasBuff(s,'boots') ? 370+(s.upgrades.boots||0)*400 : s.ground >= 0 ? 2400 : 1400
  s.vx += Math.max(-acceleration * DT, Math.min(acceleration * DT, target - s.vx))
  const weather=storm(s), wind=hasBuff(s,'boots')?0:weather.active?weather.direction*95:s.y>5800?Math.sin(s.tick/140)*35:0
  s.x = Math.max(14, Math.min(WIDTH - 14, s.x + (s.vx + wind*(1-upgradeEffect(s,'boots'))) * DT))
  const oldY = s.y
  s.vy -= 1600 * DT;s.y += s.vy * DT;s.ground = -1
  for(const [index,entry] of Object.entries(s.fragile))if(!entry || s.tick>=entry.until)delete s.fragile[index]
  if (s.vy <= 0) {
    const candidates = terrain(s.y, oldY,s.tick).filter(p => !collapsed(s,p.index) && oldY >= p.y - 0.001 && s.y <= p.y && s.x + 12 > p.x && s.x - 12 < p.x + p.width).sort((a,b) => b.y-a.y)
    if (candidates.length) {
      const p = candidates[0]
      if(s.fallOrigin-p.y>=FALL_DISTANCE){loseLife(s,'fall');s.keys=keys;return s}
      s.takeoff=p.index;s.fallOrigin=p.y;s.airJumps=0
      s.y = p.y; s.vy = 0; s.ground = p.index; s.coyote = 7
      if(p.fragile && !s.fragile[p.index])s.fragile[p.index]={since:s.tick,until:s.tick+396}
      if (p.camp && p.index > s.checkpoint) {
        const found=s.crystals.filter(i=>i>p.index-10 && i<p.index).length
        if(found>=3){s.flakes+=25;s.trails++;s.trailTick=s.tick}
        s.checkpoint=p.index;s.crystals=s.crystals.filter(i=>i>=p.index-12)
      }
    }
  }
  if (s.ground < 0) s.coyote = Math.max(0, s.coyote - 1)
  s.best = Math.max(s.best, s.y);s.peak = Math.max(s.peak, s.y)
  if (s.y<=s.fallOrigin-FALL_DISTANCE) { loseLife(s,'fall');s.keys=keys;return s }
  for(const p of terrain(s.y-70,s.y+90,s.tick)) {
    const ball=snowball(p.index,s.tick)
    if(s.immune===0 && ball?.active && Math.abs(s.x-ball.x)<28 && Math.abs(s.y+25-ball.y)<28){
      if(hasBuff(s,'shield') && s.shields>0){s.shields--;s.blocked++;s.immune=30}
      else if(s.permanentShields>0){s.permanentShields--;s.blocked++;s.immune=30}
      else{loseLife(s,'snowball');s.keys=keys;return s}
    }
    const shard=crystal(p.index,s.tick)
    if(shard && !s.crystals.includes(shard.index) && Math.abs(s.x-shard.x)<(Math.max(hasBuff(s,'magnet')?110:26,upgradeEffect(s,'magnet'))) && Math.abs(s.y+25-shard.y)<(Math.max(hasBuff(s,'magnet')?110:32,upgradeEffect(s,'magnet')))){s.crystals.push(shard.index);s.crystalCount++;s.flakes+=3}
  }
  if (s.tick >= SANTA_FIRST && (s.tick - SANTA_FIRST) % SANTA_EVERY === 0) {
    s.lastSanta = s.tick
    const near = Math.max(1, Math.round(s.y / 72))
    for (let j = 0; j < 3; j++) {
      const p = platform(Math.max(1, near + j),s.tick), rarity = hash(s.tick + j) % 10
      s.gifts.push({ id:s.tick+':'+j, platform:p.index, offset:0.25+0.25*j, x:p.x+p.width*(0.25+0.25*j), y:p.y, born:s.tick+j*30, value:rarity===0?25:rarity<4?10:5, buff:hash(s.tick+j+701)%12<5?Object.keys(BUFFS)[hash(s.tick+j+701)%12]:null })
    }
  }
  s.gifts = s.gifts.filter(g => {
    if(g.platform){const p=platform(g.platform,s.tick);g.x=p.x+p.width*g.offset}
    if (s.tick - g.born > 1800) return false
    if (s.tick - g.born >= 90 && Math.abs(s.x - g.x) < (Math.max(hasBuff(s,'magnet')?110:33,upgradeEffect(s,'magnet'))) && Math.abs(s.y - g.y) < (Math.max(hasBuff(s,'magnet')?110:32,upgradeEffect(s,'magnet')))) {
      s.collected++;s.flakes+=Math.ceil(g.value*(1+upgradeEffect(s,'gift_bonus'))*(hasBuff(s,'doubleFlakes')?2:1))
      if(g.buff && BUFFS[g.buff])grantBuff(s,g.buff)
      return false
    }
    return true
  })
  s.keys = keys
  return s
}
export function replay(state, inputs) {
  const next = normalize(state)
  for (const [keys, frames] of inputs) for (let i = 0; i < frames; i++) step(next, keys)
  return next
}
export function pack(inputs) {
  const packed = []
  for (const keys of inputs) {
    if (packed.length && packed[packed.length-1][0] === keys) packed[packed.length-1][1]++
    else packed.push([keys,1])
  }
  return packed
}
export const metres = value => Math.floor(Math.max(0,value) * SCALE)
