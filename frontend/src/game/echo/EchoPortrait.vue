<script setup>
import {computed} from 'vue'
const props=defineProps({person:{type:String,default:'echo'},size:{type:Number,default:100}})
const people=['lika','naya','ivar','mart','tessa','ruta','bran','renar','vel','mira','oren','sava','echo','collector','courier','gardener']
const index=computed(()=>{
  const key=props.person.replace('echo-npc-','')
  if(key==='echo_free')return 12
  return people.includes(key)?people.indexOf(key):-1
})
const pos=computed(()=>`${index.value%4*100/3}% ${Math.floor(index.value/4)*100/3}%`)
</script>
<template><span v-if="index>=0" class="echo-portrait-art" :style="{width:size+'px',height:size+'px',backgroundPosition:pos}" aria-hidden="true"/></template>
<style scoped>.echo-portrait-art{display:block;flex-shrink:0;background-image:url('/images/world/game/cast-edition.png');background-repeat:no-repeat;background-size:400% 400%;image-rendering:pixelated;pointer-events:none}</style>
