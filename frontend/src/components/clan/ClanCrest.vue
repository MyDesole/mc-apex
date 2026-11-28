<script setup>
import { computed } from 'vue'
import atlas from '@/data/clanCrests.json'
const props=defineProps({emblem:{type:String,default:null},size:{type:Number,default:48},effect:{type:String,default:null}})
const item=computed(()=>atlas.sprites.find(c=>c.key===props.emblem))
const sprite=computed(()=>{if(!item.value)return {};const [x,y,w,h]=item.value.frame;return {width:`${props.size}px`,height:`${props.size}px`,backgroundSize:`${atlas.width/w*100}% ${atlas.height/h*100}%`,backgroundPosition:`${x/(atlas.width-w)*100}% ${y/(atlas.height-h)*100}%`}})
</script>
<template><span v-if="item" class="clan-crest-art" :class="effect ? `crest-fx--${effect}` : null" :style="sprite" role="img" :aria-label="`Герб: ${item.title}`" :title="item.title" /><span v-else class="clan-crest-empty" title="Герб не выбран" aria-label="Герб не выбран">—</span></template>
<style scoped>.clan-crest-art{display:inline-block;flex-shrink:0;background-image:url('/images/clans/crests-atlas.webp');background-repeat:no-repeat;filter:drop-shadow(0 3px 4px #03030b88);vertical-align:middle}.clan-crest-empty{color:#a99bb8}
.clan-crest-art{position:relative;isolation:isolate;overflow:visible}
.clan-crest-art[class*="crest-fx--"]::before,.clan-crest-art[class*="crest-fx--"]::after{content:'';position:absolute;inset:-12%;border:1px solid #cbb0ed80;border-radius:50%;pointer-events:none;z-index:-1}
.crest-fx--orbit::before{transform:rotate(-35deg) scaleY(.55);animation:crest-orbit 9s linear infinite}.crest-fx--orbit::after{transform:rotate(35deg) scaleY(.55);animation:crest-orbit 13s linear infinite reverse;border-color:#9ddcef80}
.crest-fx--prism::before{border-radius:20%;transform:rotate(45deg);border-color:var(--clan-color,#cbb0ed80);box-shadow:0 0 14px color-mix(in srgb,var(--clan-color,#c1a1f5) 20%,transparent);animation:crest-prism 5s ease-in-out infinite}.crest-fx--prism::after{inset:-5%;border-radius:20%;transform:rotate(15deg);border-color:#bbdbec55}
.crest-fx--eclipse::before{inset:-10%;border:2px solid transparent;border-top-color:#e5cbff;border-right-color:#aacbee55;animation:crest-eclipse 7s linear infinite;filter:drop-shadow(0 0 3px #af92d9)}.crest-fx--eclipse::after{inset:-10%;border-color:#b69fdb22}
@keyframes crest-orbit{to{rotate:360deg}}@keyframes crest-eclipse{to{transform:rotate(360deg)}}@keyframes crest-prism{50%{opacity:.35;scale:1.08}}
@media(prefers-reduced-motion:reduce){.clan-crest-art::before,.clan-crest-art::after{animation:none!important}}
</style>
