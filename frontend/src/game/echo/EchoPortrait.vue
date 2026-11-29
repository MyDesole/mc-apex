<script setup>
import {computed} from 'vue'
const props=defineProps({person:{type:String,default:'echo'},size:{type:Number,default:100}})
const people=['naya','tessa','ivar','mart','lika','bran','renar','sava','ruta','vel','mira','oren','echo','collector','echo_free','narrator']
const index=computed(()=>people.includes(props.person.replace('echo-npc-',''))?people.indexOf(props.person.replace('echo-npc-','')):15)
const pos=computed(()=>`${index.value%4*100/3}% ${Math.floor(index.value/4)*100/3}%`)
</script>
<template><span class="echo-portrait-art" :style="{width:size+'px',height:size+'px',backgroundPosition:pos}" aria-hidden="true"/></template>
<style scoped>.echo-portrait-art{display:block;flex-shrink:0;background-image:url('/images/world/game/portraits-v1.webp');background-repeat:no-repeat;background-size:400% 400%;image-rendering:pixelated;pointer-events:none}</style>
