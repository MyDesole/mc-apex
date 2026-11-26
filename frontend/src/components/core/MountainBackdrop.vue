<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
const emit=defineEmits(['flight'])
const route=useRoute(),router=useRouter(),camera=ref(null),detail=ref(null),wind=ref(null)
const visible=computed(()=>['home','players','clans'].includes(route.name))
const atRank=computed(()=>route.name==='players')
const atClans=computed(()=>route.name==='clans')
let animations=[],frame=0,removeHook,removeBefore,sequence=0,departurePose=null
const full='/images/ranking/mountains-detailed.webp',close='/images/ranking/summit-close.webp'
let scrollFrame=0, near=1, targetNear=1, flying=false, lastScrollTime=0
const reducedMotion=window.matchMedia('(prefers-reduced-motion: reduce)')
function paintDistance(){
  if(!camera.value || !detail.value)return
  if(route.name!=='players'){
    camera.value.style.transform=pose(route.name);detail.value.style.opacity='0';return
  }
  const mobile=window.matchMedia('(max-width:760px)').matches
  const scale=1.02+((mobile?3.4:3.8)-1.02)*near
  camera.value.style.transform=`translate(${mobile?0:-22*near}%,${(mobile?25:42)*near}%) scale(${scale})`
  const blend=Math.max(0,Math.min(1,(near-.12)/.58))
  detail.value.style.opacity=String(blend*blend*(3-2*blend))
}
function updateDistance(){
  if(route.name!=='players'){
    cancelAnimationFrame(scrollFrame);scrollFrame=0;near=targetNear=1;paintDistance();return
  }
  if(reducedMotion.matches){cancelAnimationFrame(scrollFrame);scrollFrame=0;near=targetNear=1;paintDistance();return}
  targetNear=Math.exp(-Math.max(0,window.scrollY)/(Math.max(1,window.innerHeight)*1.8))
  if(flying || scrollFrame)return
  lastScrollTime=0
  scrollFrame=requestAnimationFrame(followDistance)
}
function followDistance(now){
  scrollFrame=0
  if(flying || route.name!=='players')return
  const dt=lastScrollTime?Math.min(64,now-lastScrollTime):16
  lastScrollTime=now
  near+=(targetNear-near)*(1-Math.exp(-dt/100))
  if(Math.abs(targetNear-near)<.0001){near=targetNear;paintDistance();return}
  paintDistance();scrollFrame=requestAnimationFrame(followDistance)
}

function clear(){++sequence;cancelAnimationFrame(frame);animations.splice(0).forEach(a=>a.cancel());if(wind.value){wind.value.style.opacity='0';wind.value.getContext('2d')?.clearRect(0,0,wind.value.width,wind.value.height)}emit('flight',false);flying=false;updateDistance()}
function startWind(){
  const canvas=wind.value,ctx=canvas?.getContext('2d');if(!ctx)return
  const w=innerWidth,h=innerHeight,dpr=Math.min(devicePixelRatio||1,2)
  canvas.width=w*dpr;canvas.height=h*dpr;ctx.setTransform(dpr,0,0,dpr,0,0);canvas.style.opacity='1'
  const start=performance.now(),rays=Array.from({length:w<600?36:60},(_,i)=>({side:i%2===0?-1:1,y:((i*.61803398875)%1)*1.7-.35,phase:(i*.381966)%1,speed:1.1+(i%5)*.17,width:i%6===0?2.6:1.2}))
  function draw(now){
    const t=Math.max(0,(now-start)/2200);ctx.clearRect(0,0,w,h);if(t>=1){canvas.style.opacity='0';return}
    const envelope=Math.pow(Math.sin(Math.PI*t),1.2),cx=w*.72,cy=h*.2
    for(const ray of rays){const p=(ray.phase+t*ray.speed*2)%1,r=.35+p*1.1,len=.05+p*.22,dx=(ray.side<0?-w*.7:w*1.7)-cx,dy=h*ray.y-cy,x=cx+dx*r,y=cy+dy*r,tx=cx+dx*(r-len),ty=cy+dy*(r-len);if(x>w*.28&&x<w*.84)continue;const g=ctx.createLinearGradient(tx,ty,x,y);g.addColorStop(0,'rgba(165,188,255,0)');g.addColorStop(.85,`rgba(${ray.side<0?'200,180,255':'171,224,255'},${envelope*(.35+p*.55)})`);g.addColorStop(1,`rgba(231,239,255,${envelope*.6})`);ctx.strokeStyle=g;ctx.lineWidth=ray.width;ctx.beginPath();ctx.moveTo(tx,ty);ctx.lineTo(x,y);ctx.stroke()}
    frame=requestAnimationFrame(draw)
  }frame=requestAnimationFrame(draw)
}
function pose(name){
  const mobile=matchMedia('(max-width:760px)').matches
  if(name==='players')return mobile?'translate(0%,25%) scale(3.4)':'translate(-22%,42%) scale(3.8)'
  if(name==='clans')return mobile?'translate(0%,0%) scale(1.02)':'translate(0%,0%) scale(1.02)'
  return 'translate(0%,0%) scale(1.45)'
}
async function fly(to,from){
  const startPose=departurePose || pose(from);departurePose=null
  clear()
  if(!camera.value || reducedMotion.matches || !camera.value.animate){paintDistance();return}
  const token=sequence;flying=true;cancelAnimationFrame(scrollFrame);scrollFrame=0;near=1;emit('flight',true)
  const flight=camera.value.animate([{transform:startPose},{transform:pose(to)}],{duration:2200,easing:'cubic-bezier(.45,0,.18,1)',fill:'forwards'})
  animations.push(flight,detail.value.animate([{opacity:from==='players'?1:0},{opacity:to==='players'?1:0}],{duration:2200,easing:'ease-in-out',fill:'forwards'}));startWind()
  try{await flight.finished;if(token===sequence)clear()}catch{}
}
watch(()=>route.name,name=>{if(!['home','players','clans'].includes(name))clear();else if(!flying)updateDistance()})
onMounted(()=>{
  window.addEventListener('scroll',updateDistance,{passive:true});window.addEventListener('resize',updateDistance);reducedMotion.addEventListener('change',updateDistance);updateDistance()
  for(const src of [full,close,'/images/clans/camp-background.webp']){const image=new Image();image.src=src;image.decode?.().catch(()=>{})}
  removeBefore=router.beforeEach((to,from)=>{departurePose=camera.value?getComputedStyle(camera.value).transform:pose(from.name)})
  removeHook=router.afterEach((to,from,failure)=>{if(!failure && to.name!==from.name && ['home','players','clans'].includes(to.name) && ['home','players','clans'].includes(from.name))fly(to.name,from.name)})
})
onUnmounted(()=>{removeHook?.();removeBefore?.();clear();cancelAnimationFrame(scrollFrame);window.removeEventListener('scroll',updateDistance);window.removeEventListener('resize',updateDistance);reducedMotion.removeEventListener('change',updateDistance)})
</script>
<template>
  <div v-show="visible" class="mountain-backdrop" :class="{ 'mountain-backdrop--rank':atRank, 'mountain-backdrop--clans':atClans }" aria-hidden="true">
    <div class="mountain-backdrop__fit"><div ref="camera" class="mountain-backdrop__camera"><img class="mountain-backdrop__wide" :src="full" alt="" width="1672" height="941" fetchpriority="high" /><img class="mountain-backdrop__camp" src="/images/clans/camp-background.webp" alt="" width="1672" height="941" /><img ref="detail" class="mountain-backdrop__detail" :src="close" alt="" width="1310" height="1200" /></div></div>
    <div class="mountain-backdrop__shade" />
    <canvas ref="wind" class="mountain-backdrop__wind" />
  </div>
</template>
<style scoped>
.mountain-backdrop{position:fixed;inset:0;z-index:-2;pointer-events:none;overflow:hidden;background:#0c0d18}.mountain-backdrop__fit{position:absolute;top:0;left:50%;width:max(100vw,177.69vh);height:max(100vh,56.28vw);transform:translateX(-50%)}.mountain-backdrop__camera{position:absolute;inset:0;transform-origin:86% 20%;transform:scale(1.02)}.mountain-backdrop__wide{position:absolute;width:100%;height:100%;inset:0;object-fit:fill}.mountain-backdrop__detail{position:absolute;left:57.6%;top:1.2%;width:40%;height:65%;object-fit:fill;opacity:0;mask-image:radial-gradient(ellipse 72% 72% at 50% 42%,#000 50%,transparent 90%)}.mountain-backdrop--rank .mountain-backdrop__camera{transform:translate(-22%,42%) scale(3.8)}.mountain-backdrop--rank .mountain-backdrop__detail{opacity:1}.mountain-backdrop__shade{position:absolute;inset:0;background:linear-gradient(90deg,#0b0c1755,#0b0c1710),linear-gradient(180deg,#0b0c174d,#0b0c1690 55%,#0b0c17df 95%)}.mountain-backdrop__wind{position:absolute;inset:0;width:100%;height:100%;opacity:0;mask-image:linear-gradient(90deg,#000,transparent 30%,transparent 80%,#000)}
@media(max-width:760px){.mountain-backdrop__fit{left:auto;right:-15%;transform:none}.mountain-backdrop__camera{transform-origin:54% 15%}.mountain-backdrop--rank .mountain-backdrop__camera{transform:translate(0%,25%) scale(3.4)}.mountain-backdrop__shade{background:linear-gradient(180deg,#0b0c1680,#0b0c16e0)}}
.mountain-backdrop__camp{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;opacity:0;transition:opacity 2200ms cubic-bezier(.45,0,.18,1)}.mountain-backdrop--clans .mountain-backdrop__camp{opacity:1}.mountain-backdrop--clans .mountain-backdrop__shade{background:linear-gradient(180deg,#0b0c1733,#0b0c1666 48%,#0b0c17b3 100%)}
@media(prefers-reduced-motion:reduce){.mountain-backdrop__camp{transition:none}}
</style>
