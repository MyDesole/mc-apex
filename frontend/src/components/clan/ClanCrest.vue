<script setup>
import { computed } from 'vue'
import atlas from '@/data/clanCrests.json'
const props=defineProps({emblem:{type:String,default:null},size:{type:Number,default:48}})
const item=computed(()=>atlas.sprites.find(c=>c.key===props.emblem))
const sprite=computed(()=>{if(!item.value)return {};const [x,y,w,h]=item.value.frame;return {width:`${props.size}px`,height:`${props.size}px`,backgroundSize:`${atlas.width/w*100}% ${atlas.height/h*100}%`,backgroundPosition:`${x/(atlas.width-w)*100}% ${y/(atlas.height-h)*100}%`}})
</script>
<template><span v-if="item" class="clan-crest-art" :style="sprite" role="img" :aria-label="`Герб: ${item.title}`" :title="item.title" /><span v-else class="clan-crest-empty" title="Герб не выбран" aria-label="Герб не выбран">—</span></template>
<style scoped>.clan-crest-art{display:inline-block;flex-shrink:0;background-image:url('/images/clans/crests-atlas.webp');background-repeat:no-repeat;filter:drop-shadow(0 3px 4px #03030b88);vertical-align:middle}.clan-crest-empty{color:#a99bb8}</style>
