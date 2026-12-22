import { fresh, step, terrain, platform, WIDTH, LEFT, RIGHT, JUMP, RETURN, RESERVE, replay, nextSanta, metres, normalize, crystal, snowball, collapsed, storm, BUFFS, hasBuff } from './rules.mjs'

const COLORS = { sky: '#101b2c', far: '#23354a', mid: '#35495a', rock: '#475763', shadow: '#33414d', snow: '#e5eee9', ice: '#9abdc5', pine: '#243c3b', pineLight: '#35534a', gold: '#edc07c', red: '#b64a4b' }
export function mountClimb(canvas, { onUpdate, onStep, onPause, onGameOver, onError, onNotice }) {
  const ctx = canvas.getContext('2d')
  let height = 750
  let state = fresh(), playing = false, disposed = false, frame, lastTime, accumulator = 0, camera = 0
  let keys = 0, queued = 0, reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  let reportedTick = -1
  let flash = '', flashUntil = 0, previousCamp = 0, previousGift = 0, previousFalls = 0
  const controls = new Map([['ArrowLeft', LEFT], ['KeyA', LEFT], ['ArrowRight', RIGHT], ['KeyD', RIGHT], ['Space', JUMP], ['ArrowUp', JUMP], ['KeyW', JUMP], ['KeyR', RETURN], ['KeyE', RESERVE]])
  const rect = (x,y,w,h,color) => { ctx.fillStyle=color;ctx.fillRect(Math.round(x),Math.round(y),w,h) }
  const path = (points,color) => { ctx.beginPath();points.forEach(([x,y],i)=>i?ctx.lineTo(x,y):ctx.moveTo(x,y));ctx.closePath();ctx.fillStyle=color;ctx.fill() }
  const world = y => height - 108 - (y-camera)
  const text = (value,x,y,size=14,color=COLORS.snow,align='left') => { ctx.font=`500 ${size}px "Golos Text", system-ui`;ctx.fillStyle=color;ctx.textAlign=align;ctx.fillText(value,x,y) }
  function pine(x,y,size=1,snow=true) {
    rect(x-3*size,y-8*size,6*size,15*size,'#5b5148')
    for (let i=0;i<3;i++) {
      const a=i*19*size,w=(24+i*10)*size
      path([[x,y-93*size+a],[x-w,y-40*size+a],[x+w,y-40*size+a]],COLORS.pine)
      if(snow)path([[x,y-93*size+a],[x-w*.65,y-58*size+a],[x+w*.65,y-58*size+a]],'#bacdc7')
    }
  }
  function cabin(x,y) {
    rect(x-38,y-51,76,51,'#675047');rect(x-34,y-47,68,4,'#7c6251')
    path([[x-50,y-49],[x,y-91],[x+50,y-49]],'#dce8e2')
    path([[x-43,y-49],[x,y-82],[x+43,y-49]],'#475462')
    rect(x-8,y-31,17,31,'#302b2c');rect(x+19,y-32,16,15,COLORS.gold);rect(x+26,y-32,2,15,'#79614d');rect(x+19,y-25,16,2,'#79614d')
    rect(x+22,y-84,10,26,'#615052')
  }
  function fire(x,y) {
    rect(x-15,y,30,4,'#5a4438')
    path([[x-11,y],[x-3,y-20],[x+2,y-10],[x+8,y-29],[x+13,y]],'#d77d4e')
    path([[x-5,y],[x+3,y-16],[x+7,y]],'#f1c778')
  }
  function backdrop() {
    rect(0,0,WIDTH,height,COLORS.sky)
    for(let i=0;i<75;i++) {
      const x=(i*167+41)%WIDTH,y=(i*73+17)%385
      rect(x,y,i%4===0?2:1,i%4===0?2:1,i%3?'#7c909c':'#d7e3da')
    }
    ctx.fillStyle='#efe7cb';ctx.beginPath();ctx.arc(783,92,28,0,Math.PI*2);ctx.fill()
    ctx.fillStyle=COLORS.sky;ctx.beginPath();ctx.arc(792,84,26,0,Math.PI*2);ctx.fill()
    const parallax=camera*.045%100
    path([[0,height],[0,370+parallax],[140,171+parallax],[270,342+parallax],[460,124+parallax],[690,365+parallax],[830,205+parallax],[960,340+parallax],[960,height]],COLORS.far)
    path([[374,247+parallax],[460,124+parallax],[551,249+parallax],[492,221+parallax],[461,236+parallax],[428,214+parallax]],'#748990')
    path([[68,271+parallax],[140,171+parallax],[216,270+parallax],[162,246+parallax],[135,256+parallax],[112,239+parallax]],'#697f88')
    path([[0,height],[0,530],[145,370],[315,553],[535,325],[719,536],[902,377],[960,461],[960,height]],COLORS.mid)
    // Visible ribbons at higher altitudes are part of the landscape.
    if(state.y>2700) {
      ctx.save();ctx.globalAlpha=.18;ctx.strokeStyle='#a8c8a9';ctx.lineWidth=28
      ctx.beginPath();ctx.moveTo(-20,155);ctx.bezierCurveTo(200,40,360,260,650,95);ctx.bezierCurveTo(780,25,850,110,990,40);ctx.stroke();ctx.restore()
    }
    if(camera<420) {
      for(let i=0;i<13;i++)pine(i*86-30,world(-15),.75+i%3*.15)
      cabin(98,world(0));fire(262,world(0)-1)
    }
  }
  function ledges() {
    for(const p of terrain(camera-140,camera+height,state.tick)) {
      const y=world(p.y)
      if(collapsed(state,p.index)){for(let i=0;i<5;i++)rect(p.x+i*p.width/5,y,p.width/8,2,'#647888');continue}
      rect(p.x+8,y+7,p.width-16,16,COLORS.shadow)
      path([[p.x,y],[p.x+p.width,y],[p.x+p.width-13,y+20],[p.x+17,y+27]],COLORS.rock)
      rect(p.x,y-3,p.width,8,p.ice?COLORS.ice:COLORS.snow)
      rect(p.x+8,y+5,p.width-16,2,p.ice?'#6f99a9':'#a6bab9')
      if(p.moving){rect(p.x+8,y+13,20,3,COLORS.gold);rect(p.x+p.width-28,y+13,20,3,COLORS.gold)}
      if(p.fragile){
        ctx.strokeStyle=state.fragile[p.index]?'#d8a675':'#92a2a3';ctx.lineWidth=2;ctx.beginPath();ctx.moveTo(p.x+p.width*.3,y-2);ctx.lineTo(p.x+p.width*.42,y+10);ctx.lineTo(p.x+p.width*.35,y+21);ctx.moveTo(p.x+p.width*.7,y-2);ctx.lineTo(p.x+p.width*.6,y+14);ctx.stroke()
      }
      if(p.spring){rect(p.x+p.width/2-22,y-12,44,10,'#8ca88b');path([[p.x+p.width/2-10,y-13],[p.x+p.width/2,y-22],[p.x+p.width/2+10,y-13]],COLORS.gold)}
      if(p.index===0){rect(0,y+8,WIDTH,height,COLORS.shadow);continue}
      if(p.camp) {
        cabin(p.x+45,y-3);fire(p.x+p.width-32,y-3)
        rect(p.x+p.width-9,y-57,3,55,'#acb8b2')
        path([[p.x+p.width-6,y-57],[p.x+p.width+24,y-49],[p.x+p.width-6,y-40]],p.index<=state.checkpoint?COLORS.gold:'#b34b52')
        text(`ЛАГЕРЬ · ${metres(p.y)} м`,p.x,y+46,13,'#c9d6d3')
      } else if(p.index%6===2)pine(p.x+p.width-15,y-4,.37)
    }
    const start=Math.max(100,Math.ceil(camera*.25/100)*100)
    for(let m=start;m<(camera+height)*.25;m+=100) {
      const y=world(m*4)
      rect(916,y,34,1,'#78929b');text(m+' м',905,y+5,12,'#b3c5cc','right')
    }
  }
  function activities() {
    for(const p of terrain(camera-100,camera+height,state.tick)){
      const gem=crystal(p.index,state.tick)
      if(gem && !state.crystals.includes(p.index)){
        const x=gem.x,y=world(gem.y)
        path([[x,y-13],[x+10,y],[x,y+13],[x-10,y]],'#a1c9d1');path([[x,y-13],[x,y+13],[x-10,y]],'#6e9eaf')
        rect(x-1,y-7,2,7,'#e5f1ee')
      }
      const ball=snowball(p.index,state.tick)
      if(ball?.warning){text('! Снежный обстрел',ball.direction===1?20:WIDTH-20,world(ball.y),14,'#e4b47e',ball.direction===1?'left':'right')}
      if(ball?.active){
        const x=ball.x,y=world(ball.y)
        rect(x-ball.direction*27,y-2,18,3,'#9bafb9')
        ctx.fillStyle='#dce8e7';ctx.beginPath();ctx.arc(x,y,14,0,Math.PI*2);ctx.fill();rect(x-6,y-7,7,4,'#f8f6e8')
      }
    }
    const weather=storm(state)

    if(weather.active){
      for(let i=0;i<24;i++){const y=(i*41+state.tick*3)%height,x=(i*97+state.tick*weather.direction*7+20000)%WIDTH;rect(x,y,30,1,'#93a9b5')}

    }
  }
  function presents() {
    for(const g of state.gifts) {
      const age=state.tick-g.born;if(age<0)continue
      const y=world(g.y)-15-Math.max(0,1-age/90)*210,x=g.x
      const color=g.value===25?'#d9b469':g.value===10?'#789b8a':'#ae5256'
      rect(x-12,y-11,24,24,color);rect(x-15,y-14,30,6,color);rect(x-2,y-14,4,27,'#f1dfb3');rect(x-12,y-1,24,4,'#f1dfb3')
      path([[x,y-15],[x-11,y-26],[x-13,y-17]],'#e4cb98');path([[x,y-15],[x+10,y-26],[x+13,y-17]],'#e4cb98')
      if(age>=90 && !reduced){rect(x-24,y-7,3,3,'#e6d69d');rect(x+24,y+5,3,3,'#e6d69d')}
    }
  }
  function santa() {
    const age=state.tick-state.lastSanta
    if(state.lastSanta<0 || age<0 || age>660)return
    const x=-150+age/660*(WIDTH+350),y=125+Math.sin(age/50)*6
    ctx.save();ctx.translate(x,y)
    for(let i=0;i<2;i++) {
      const dx=85+i*60
      rect(dx,0,32,12,'#9b795a');rect(dx+25,-14,11,20,'#9b795a')
      ctx.strokeStyle='#ba9b73';ctx.lineWidth=3;ctx.beginPath();ctx.moveTo(dx+29,-12);ctx.lineTo(dx+24,-27);ctx.lineTo(dx+17,-29);ctx.moveTo(dx+25,-23);ctx.lineTo(dx+31,-30);ctx.stroke()
      rect(dx+3,10,4,18,'#9b795a');rect(dx+24,10,4,16,'#9b795a')
      ctx.strokeStyle='#c9ac75';ctx.lineWidth=1;ctx.beginPath();ctx.moveTo(40,8);ctx.lineTo(dx+32,5);ctx.stroke()
    }
    rect(-37,-6,77,27,COLORS.red);rect(29,-17,14,24,COLORS.red);rect(-42,23,95,4,COLORS.gold)
    rect(-23,-34,22,32,COLORS.red);rect(-24,-32,23,5,'#ece8d6');rect(-19,-49,17,18,'#d7b49b')
    path([[-22,-47],[-5,-64],[7,-45]],COLORS.red);rect(-18,-35,16,10,'#eee8d7');rect(-18,-24,20,4,'#efe8d8')
    rect(10,-22,22,16,'#867b58');rect(18,-22,4,16,COLORS.gold)
    ctx.restore()

  }
  function climber() {
    if(hasBuff(state,'shield') && state.shields>0){ctx.strokeStyle='#9abdc5';ctx.lineWidth=2;ctx.beginPath();ctx.ellipse(state.x,world(state.y)-30,25,40,0,0,Math.PI*2);ctx.stroke()}
    if(state.immune>0 && Math.floor(state.tick/6)%2===0)return
    const x=state.x,y=world(state.y),facing=state.vx<0?-1:1,walk=playing&&Math.abs(state.vx)>30&&state.ground>=0?Math.sin(state.tick*.3)*4:0
    ctx.save();ctx.translate(Math.round(x),Math.round(y));ctx.scale(facing,1)
    rect(-10,-19,8,18+walk,'#3b3d48');rect(3,-19,8,18-walk,'#3b3d48')
    rect(-13,-3+walk,13,5,'#292d38');rect(3,-3-walk,14,5,'#292d38')
    rect(-13,-38,26,24,'#c17b58');rect(-17,-34,6,16,'#9b5b43');rect(12,-34,6,16,'#c17b58')
    rect(-17,-32,8,21,'#596c63');rect(-10,-52,20,16,'#deb797')
    rect(-12,-54,23,7,'#6d8d85');rect(-8,-60,16,8,'#6d8d85');rect(-3,-65,6,6,'#e6e5d3')
    rect(-13,-39,28,6,COLORS.gold);rect(-13,-36,6,14,COLORS.gold);rect(7,-48,3,3,'#333943')
    ctx.restore()
  }
  function snowfall() {
    if(reduced)return
    const t=playing?state.tick:0
    const count=state.y>5800?80:45
    for(let i=0;i<count;i++) {
      const x=(i*137+t*(.15+i%3*.08))%WIDTH,y=(i*83+t*(.35+i%4*.11))%height
      rect(x,y,i%3?2:3,i%3?2:3,'#b0c1c6')
    }
  }
  function draw() {
    backdrop();ledges();activities();presents();climber();santa();snowfall()
    const weather=storm(state),age=state.tick-state.lastSanta
    const notice=flash && performance.now()<flashUntil ? flash : weather.warning ? 'Надвигается метель — держись середины уступа' : weather.active ? 'Метель · ветер '+(weather.direction===1?'→':'←') : state.lastSanta>=0 && age>=0 && age<=660 ? 'Санта рядом — подарки на уступах!' : ''
    onNotice?.(notice)
  }
  function update(ms) {
    if(disposed)return
    if(lastTime===undefined)lastTime=ms
    const delta=Math.min((ms-lastTime)/1000,.1);lastTime=ms
    if(playing) {
      accumulator+=delta
      while(accumulator>=1/60) {
        const usedKeys=keys|queued;queued=0
        step(state,usedKeys);onStep?.(usedKeys);accumulator-=1/60
        if(state.checkpoint>previousCamp){flash=`Лагерь сохранён · ${metres(platform(state.checkpoint).y)} м`;flashUntil=performance.now()+2400}
        if(state.collected>previousGift){flash='Подарок найден! + снежинки';flashUntil=performance.now()+2000}
        if(state.falls>previousFalls){flash=state.deathReason==='snowball'?'Снежок! −1 жизнь.':'Падение! −1 жизнь.';flashUntil=performance.now()+2200}
        if(state.reserveTick===state.tick){flash='Запасная жизнь использована';flashUntil=performance.now()+2400}
        if(state.buffTick===state.tick){flash=BUFFS[state.lastBuff].name+' — баф получен!';flashUntil=performance.now()+2600}
        if(state.trailTick===state.tick){flash='Тропа собрана! +25 снежинок';flashUntil=performance.now()+2400}
        previousCamp=state.checkpoint;previousGift=state.collected;previousFalls=state.falls
        if(state.lives===0){pause();onGameOver?.(structuredClone(state));break}
      }
    }
    const desired=Math.max(0,state.y-260)
    camera+= (desired-camera)*Math.min(1,delta*8)
    draw()
    if(state.tick!==reportedTick && (state.tick%6===0 || !playing)){reportedTick=state.tick;onUpdate?.({...state, santaIn:Math.ceil((nextSanta(state.tick)-state.tick)/60)})}
    frame=requestAnimationFrame(safeUpdate)
  }
  function safeUpdate(ms) {
    try{update(ms)}catch(error){pause();onPause?.();onError?.(error);state=fresh();camera=0;reportedTick=-1;frame=requestAnimationFrame(safeUpdate)}
  }
  function keyboard(event,down) {
    if(!canvas.parentElement.contains(document.activeElement)){if(!down){const bit=controls.get(event.code);if(bit)keys&=~bit}return}
    if(event.code==='Escape' && down){pause();onPause?.();return}
    const bit=controls.get(event.code);if(!bit)return
    event.preventDefault()
    if(down){keys|=bit;if(bit===JUMP || bit===RETURN || bit===RESERVE)queued|=bit}else keys&=~bit
  }
  const keydown=e=>keyboard(e,true),keyup=e=>keyboard(e,false)
  const blur=()=>{ keys=0;if(playing){pause();onPause?.()} }
  const visibility=()=>{if(document.hidden)blur()}
  const focus=()=>{if(playing && !canvas.parentElement.contains(document.activeElement))blur()}
  function pause(){playing=false;keys=0;queued=0;accumulator=0}
  window.addEventListener('keydown',keydown);window.addEventListener('keyup',keyup);window.addEventListener('blur',blur);document.addEventListener('visibilitychange',visibility);document.addEventListener('focusin',focus)
  const resize=()=>{const next=canvas.clientWidth<560?1050:750;if(next!==height){height=next;canvas.height=height}}
  canvas.width=WIDTH;canvas.height=height;resize()
  window.addEventListener('resize',resize)
  frame=requestAnimationFrame(safeUpdate)
  return {
    start(value){if(value){state=normalize(value);camera=Math.max(0,state.y-260);previousCamp=state.checkpoint;previousGift=state.collected;previousFalls=state.falls}playing=true;lastTime=undefined;canvas.focus({preventScroll:true})},
    pause,
    press(bit,down){if(down){keys|=bit;if(bit===JUMP || bit===RETURN || bit===RESERVE)queued|=bit}else keys&=~bit},
    reconcile(value,inputs){state=replay(value,inputs);reportedTick=-1},
    setWallet(flakes){state.flakes=flakes;reportedTick=-1},
    getState(){return structuredClone(state)},
    destroy(){window.removeEventListener('resize',resize);disposed=true;cancelAnimationFrame(frame);window.removeEventListener('keydown',keydown);window.removeEventListener('keyup',keyup);window.removeEventListener('blur',blur);document.removeEventListener('visibilitychange',visibility);document.removeEventListener('focusin',focus)},
  }
}
