import { describe, it, expect } from 'vitest'
import { fresh, step, replay, pack, platform, terrain, RIGHT, LEFT, JUMP, RETURN, RESERVE, metres, normalize, crystal, snowball, collapsed, FALL_DISTANCE, BUFFS, grantBuff, hasBuff } from './rules.mjs'

describe('winter climbing rules', () => {
  it('replays the same inputs identically in browser and server chunks', () => {
    const inputs=Array.from({length:600},(_,i)=>(i%130<65?RIGHT:LEFT)|(i%50===0?JUMP:0))
    const direct=fresh();for(const keys of inputs)step(direct,keys)
    let chunks=fresh();for(let i=0;i<inputs.length;i+=120)chunks=replay(chunks,pack(inputs.slice(i,i+120)))
    expect(chunks).toEqual(direct)
  })
  it('spends exactly five lives and cannot move after game over or refill by reloading', () => {
    const s=fresh();s.best=1500
    for(let i=0;i<5;i++){step(s,RETURN);step(s,0)}
    expect(s.lives).toBe(0);expect(s.falls).toBe(5);expect(s.best).toBe(1500)
    const end=structuredClone(s);for(let i=0;i<300;i++)step(s,RIGHT|JUMP)
    expect(s).toEqual(end);expect(normalize(s).lives).toBe(0)
  })
  it('keeps the record and loses a life on falling, with a safe camp return', () => {
    const s=fresh();s.checkpoint=10;s.y=platform(10).y-250;s.best=1500;s.peak=1500;s.ground=-1;s.fallOrigin=platform(10).y
    step(s,0);expect(s.y).toBe(platform(10).y);expect(s.best).toBe(1500);expect(s.lives).toBe(4)
    step(s,JUMP);expect(s.y).toBeGreaterThan(platform(10).y)
  })
  it('repairs sparse saved ledge arrays produced by PHP without freezing the first frame', () => {
    const s=fresh();s.fragile=[];s.fragile[345]={since:100,until:496};s.tick=120;s.best=25135
    const saved=JSON.parse(JSON.stringify(s)),fixed=normalize(saved)
    expect(Array.isArray(fixed.fragile)).toBe(false);expect(Object.keys(fixed.fragile)).toEqual(['345'])
    expect(()=>step(fixed,RIGHT)).not.toThrow();expect(fixed.tick).toBe(121);expect(fixed.best).toBe(25135)
    expect(()=>replay(saved,[[RIGHT,60]])).not.toThrow()
  })
  it('loads permanent upgrades per run, spends jump charges and caps reserved lives at five', () => {
    const s=fresh({air_jump:1,reserve_life:2,shield:2,magnet:1,gift_bonus:1})
    expect(s.extraJumps).toBe(3);expect(s.reserves).toBe(2);expect(s.permanentShields).toBe(2)
    step(s,RESERVE);expect(s.lives).toBe(5);expect(s.reserves).toBe(2)
    step(s,0);s.lives=0;step(s,RESERVE);expect(s.lives).toBe(1);expect(s.reserves).toBe(1)
    s.ground=-1;s.coyote=0;s.y=100;s.fallOrigin=0;step(s,0);step(s,JUMP)
    expect(s.extraJumps).toBe(2);expect(s.vy).toBeGreaterThan(650)
    const gift=fresh({gift_bonus:1});gift.gifts=[{id:'bonus',x:190,y:0,born:-100,value:10}];step(gift,0);expect(gift.flakes).toBe(11)
    expect(fresh(s.upgrades).extraJumps).toBe(3)
  })
  it('keeps gift buffs through JSON saves and doubles gift flakes for exactly five minutes', () => {
    const s=fresh();grantBuff(s,'doubleFlakes')
    s.gifts=[{id:'one',x:190,y:0,born:-100,value:10}];step(s,0);expect(s.flakes).toBe(20)
    const saved=normalize(JSON.parse(JSON.stringify(s)));expect(hasBuff(saved,'doubleFlakes')).toBe(true)
    saved.tick=BUFFS.doubleFlakes.duration;saved.gifts=[{id:'two',x:190,y:0,born:saved.tick-100,value:10}]
    step(saved,0);expect(saved.flakes).toBe(30);expect(hasBuff(saved,'doubleFlakes')).toBe(false)
    expect(Array.isArray(normalize({...fresh(),buffs:[]}).buffs)).toBe(false)
  })
  it('allows one extra jump per flight while the one-minute buff is active', () => {
    const s=fresh();s.ground=-1;s.coyote=0;s.y=100;grantBuff(s,'doubleJump')
    step(s,JUMP);expect(s.vy).toBeGreaterThan(650);expect(s.airJumps).toBe(1)
    step(s,0);const vy=s.vy;step(s,JUMP);expect(s.vy).toBeLessThan(vy)
  })
  it('blocks a projectile with a shield charge and attracts distant presents', () => {
    const s=fresh(),index=7;let tick=1
    while(tick<1000){const ball=snowball(index,tick);if(ball.active && ball.x>150 && ball.x<800)break;tick++}
    const ball=snowball(index,tick);s.tick=tick-1;s.x=ball.x;s.y=ball.y-25;s.peak=s.y;s.ground=-1;s.fallOrigin=s.y;grantBuff(s,'shield')
    step(s,0);expect(s.lives).toBe(5);expect(s.shields).toBe(2);expect(s.blocked).toBe(1)
    const magnet=fresh();grantBuff(magnet,'magnet');magnet.gifts=[{id:'far',x:270,y:0,born:-100,value:5}]
    step(magnet,0);expect(magnet.collected).toBe(1)
  })
  it('allows short drops and charges only after falling five blocks below the last support', () => {
    const s=fresh(),p=platform(1)
    s.x=p.x+p.width/2;s.y=p.y+1;s.vy=-120;s.ground=-1;s.takeoff=2;s.peak=platform(2).y
    step(s,0)
    expect(s.lives).toBe(5);expect(s.ground).toBe(1)
    s.ground=-1;s.fallOrigin=1000;s.y=1000-FALL_DISTANCE;s.vy=-120
    step(s,0);expect(s.lives).toBe(4);expect(s.deathReason).toBe('fall')
  })
  it('warns about snowballs and damages once with respawn immunity', () => {
    const s=fresh(),index=7
    let tick=1
    while(tick<1000){const ball=snowball(index,tick);if(ball.active && ball.x>150 && ball.x<800)break;tick++}
    const ball=snowball(index,tick);s.tick=tick-1;s.x=ball.x;s.y=ball.y-25;s.peak=s.y
    step(s,0);expect(s.lives).toBe(4);expect(s.deathReason).toBe('snowball')
    const next=snowball(index,s.tick+1);s.x=next.x;s.y=next.y-25;s.peak=s.y
    step(s,0);expect(s.lives).toBe(4)
  })
  it('collapses fragile ledges, moves lifts, and gives spring-assisted jumps', () => {
    const s=fresh(),p=platform(4);s.x=p.x+p.width/2;s.y=p.y;s.peak=p.y;s.ground=4
    step(s,0);for(let i=0;i<40;i++)step(s,0)
    expect(collapsed(s,4)).toBe(true);expect(s.y).toBeLessThan(p.y)
    expect(platform(6,0).x).not.toBe(platform(6,100).x)
    const jump=fresh(),spring=platform(9);jump.x=spring.x+spring.width/2;jump.y=spring.y;jump.ground=9
    step(jump,JUMP);expect(jump.vy).toBeGreaterThan(800)
  })
  it('awards crystals once and a bonus only on reaching a new camp', () => {
    const s=fresh()
    for(const i of [2,5,8]){const gem=crystal(i,s.tick+1);s.x=gem.x;s.y=gem.y-25;s.vy=0;s.peak=s.y;step(s,0)}
    expect(s.crystalCount).toBe(3);expect(s.flakes).toBe(9)
    const p=platform(10);s.x=p.x+100;s.y=p.y;s.vy=0;s.peak=p.y;step(s,0)
    expect(s.trails).toBe(1);expect(s.flakes).toBe(34);step(s,0);expect(s.flakes).toBe(34)
  })
  it('keeps legacy records while introducing five initial lives', () => {
    const old=fresh();delete old.lives;old.version=1;old.best=1234
    const restored=normalize(old);expect(restored.lives).toBe(5);expect(restored.best).toBe(1234);expect(restored.version).toBe(2)
  })
  it('spawns gifts on flyovers and credits each only once', () => {
    const s=fresh();s.tick=899;step(s,0);expect(s.gifts).toHaveLength(3)
    const gift=s.gifts[0];s.tick=gift.born+90;s.x=gift.x;s.y=gift.y;s.vy=0;s.peak=s.y
    step(s,0);const flakes=s.flakes;expect(flakes).toBeGreaterThan(0);expect(s.collected).toBe(1)
    step(s,0);expect(s.flakes).toBe(flakes);expect(s.collected).toBe(1)
  })
  it('bounds platform gaps and generation cost at arbitrary altitude', () => {
    expect(terrain(100000,100800).length).toBeLessThan(20)
    for(let i=2;i<2000;i++)expect(Math.abs(platform(i).x-platform(i-1).x)).toBeLessThan(185)
    const s=fresh();for(let i=0;i<180;i++)step(s,JUMP)
    expect(metres(s.best)).toBeLessThan(50)
  })
})
