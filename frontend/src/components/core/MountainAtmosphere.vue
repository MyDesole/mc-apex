<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
defineProps({ active:{type:Boolean,default:true} })
const hidden=ref(document.hidden)
const syncVisibility=()=>{hidden.value=document.hidden}
onMounted(()=>document.addEventListener('visibilitychange',syncVisibility))
onUnmounted(()=>document.removeEventListener('visibilitychange',syncVisibility))
</script>
<template>
  <div class="mountain-atmosphere" :class="{ 'is-paused':hidden || !active }" aria-hidden="true">
    <div class="mountain-atmosphere__cloud mountain-atmosphere__cloud--far" />
    <div class="mountain-atmosphere__cloud mountain-atmosphere__cloud--near" />
    <div class="mountain-atmosphere__breeze"><i v-for="n in 6" :key="n" :style="{'--height':`${12+(n*13)%76}%`,'--delay':`${-n*3.7}s`,'--length':`${85+n*19}px`}" /></div>
  </div>
</template>
<style scoped>
.mountain-atmosphere{position:absolute;inset:0;overflow:hidden;pointer-events:none;contain:strict}
.mountain-atmosphere__cloud{position:absolute;inset:-12%;pointer-events:none;background-repeat:no-repeat;animation:mountain-cloud-drift 80s ease-in-out infinite alternate}
.mountain-atmosphere__cloud--far{background-image:radial-gradient(ellipse 31% 6% at 20% 32%,#b7cbea17,transparent 76%),radial-gradient(ellipse 40% 8% at 73% 43%,#a7c1e51c,transparent 77%),radial-gradient(ellipse 26% 5% at 47% 57%,#c4c1e611,transparent 80%);animation-duration:110s;animation-delay:-46s}
.mountain-atmosphere__cloud--near{background-image:radial-gradient(ellipse 36% 8% at 8% 70%,#b2c9ea1f,transparent 76%),radial-gradient(ellipse 39% 7% at 65% 61%,#b8c9e91a,transparent 80%),radial-gradient(ellipse 24% 5% at 90% 27%,#c8c2e51a,transparent 78%);animation-duration:65s;animation-delay:-18s;animation-direction:alternate-reverse}
.mountain-atmosphere__breeze{position:absolute;inset:0;mask-image:linear-gradient(90deg,#000,transparent 34%,transparent 68%,#000)}
.mountain-atmosphere__breeze i{position:absolute;left:-210px;top:var(--height);width:var(--length);height:1px;background:linear-gradient(90deg,transparent,#c7d8ef,transparent);opacity:0;animation:mountain-idle-wind 24s linear infinite;animation-delay:var(--delay);transform:rotate(-7deg)}
.is-paused .mountain-atmosphere__cloud,.is-paused .mountain-atmosphere__breeze i{animation-play-state:paused}
@keyframes mountain-cloud-drift{from{transform:translate3d(-6%,2%,0)}to{transform:translate3d(7%,-2%,0)}}
@keyframes mountain-idle-wind{0%{transform:translate3d(0,35px,0) rotate(-7deg);opacity:0}12%{opacity:.13}65%{opacity:.13}82%,100%{transform:translate3d(calc(100vw + 420px),-65px,0) rotate(-7deg);opacity:0}}
@media(max-width:760px){.mountain-atmosphere__cloud--far{opacity:.65}.mountain-atmosphere__breeze i:nth-child(n+4){display:none}}
@media(prefers-reduced-motion:reduce){.mountain-atmosphere__cloud{animation:none}.mountain-atmosphere__breeze{display:none}}
</style>
