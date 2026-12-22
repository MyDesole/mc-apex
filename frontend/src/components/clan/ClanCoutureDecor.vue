<script setup>
defineProps({cosmetics:{type:Object,default:()=>({})},compact:Boolean})
</script>
<template><div v-if="cosmetics.banner || cosmetics.finish" class="clan-couture-decor" :class="[`clan-couture--${cosmetics.finish || 'plain'}`,{'clan-couture--compact':compact}]" aria-hidden="true"><img v-if="['observatory','citadel','veilwood'].includes(cosmetics.banner)" :src="`/images/clans/couture/${cosmetics.banner}.webp`" alt="" decoding="async" /><span class="clan-couture-shade"/><span class="clan-couture-finish"/></div></template>
<style scoped>
.clan-couture-decor{position:absolute;inset:0;z-index:-1;overflow:hidden;pointer-events:none;border-radius:inherit}
.clan-couture-decor img{width:100%;height:100%;object-fit:cover;object-position:center 45%;display:block}
.clan-couture-shade{position:absolute;inset:0;background:linear-gradient(90deg,#10101bc9,#10101b26 75%),linear-gradient(0deg,#10101be6,transparent 85%)}
.clan-couture-finish{position:absolute;inset:0}
.clan-couture--etched .clan-couture-finish{background-image:linear-gradient(120deg,transparent 49.6%,#b7b1d418 50%,transparent 50.4%),linear-gradient(60deg,transparent 49.6%,#b7b1d412 50%,transparent 50.4%);background-size:88px 152px;mask-image:linear-gradient(90deg,transparent,#000)}
.clan-couture--silk .clan-couture-finish{inset:-70%;background:linear-gradient(115deg,transparent 40%,#dbb6fc15 49%,#bce5fa10 53%,transparent 60%);animation:couture-silk 14s ease-in-out infinite}
.clan-couture--starlight .clan-couture-finish{background-image:radial-gradient(circle,#c7d7ffad 0 1px,transparent 1.8px),radial-gradient(circle,#ba9eea77 0 1px,transparent 1.5px);background-size:97px 83px,137px 127px;background-position:17px 12px,67px 39px;animation:couture-stars 7s ease-in-out infinite alternate;mask-image:linear-gradient(90deg,transparent,#000)}
.clan-couture--compact img{opacity:.45}.clan-couture--compact .clan-couture-shade{background:linear-gradient(90deg,#11101be6,#11101b88)}
@keyframes couture-silk{0%,100%{transform:translateX(-18%)}50%{transform:translateX(18%)}}
@keyframes couture-stars{from{opacity:.25}to{opacity:.85}}
@media(prefers-reduced-motion:reduce){.clan-couture-finish{animation:none!important}}
</style>
