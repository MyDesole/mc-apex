<script setup>
import {t as __t,locale as __locale} from '../i18n.js'

import { ref, watch, onMounted, onUnmounted } from 'vue'
import { placeholderSkin, renderSkin } from '../skinRenderer.js'
const props=defineProps({account:Object,interactive:Boolean})
const canvas=ref(null)
let generation=0,texture=null,observer,frame=0,yaw=-.38,drag=null
function render(){cancelAnimationFrame(frame);frame=requestAnimationFrame(()=>{if(!canvas.value||!texture)return;const rect=canvas.value.getBoundingClientRect(),ratio=Math.min(window.devicePixelRatio||1,2);const w=Math.round(rect.width*ratio),h=Math.round(rect.height*ratio);if(w<1||h<1)return;if(canvas.value.width!==w||canvas.value.height!==h){canvas.value.width=w;canvas.value.height=h}renderSkin(canvas.value,texture,{yaw,pitch:.10,slim:props.account?.skinModel==='slim'})})}
async function load(){if(!canvas.value||!props.account)return;const epoch=++generation;yaw=-.38;texture=placeholderSkin();render();let data;try{data=await window.apex.gameAccounts('skin',{id:props.account.id})}catch{return}if(!data||epoch!==generation)return;const image=new Image();image.onload=()=>{if(epoch!==generation)return;texture=image;render()};image.src=data}
function down(e){if(!props.interactive)return;drag={x:e.clientX,yaw};canvas.value.setPointerCapture(e.pointerId)}
function move(e){if(drag){yaw=drag.yaw+(e.clientX-drag.x)*.012;render()}}
function up(){drag=null}
watch(()=>props.account?.id,load,{flush:'post'})
onMounted(()=>{observer=new ResizeObserver(render);observer.observe(canvas.value);load()})
onUnmounted(()=>{generation++;observer?.disconnect();cancelAnimationFrame(frame)})
</script>
<template><canvas ref="canvas" class="skin-figure" :class="{'skin-figure--interactive':interactive}" :aria-label="__t(&quot;Скин {0}&quot;,[account?.name||__t(&quot;игрока&quot;)])" role="img" @pointerdown="down" @pointermove="move" @pointerup="up" @pointercancel="up" /></template>
<style scoped>.skin-figure{display:block;width:100%;height:100%;image-rendering:pixelated;object-fit:contain}.skin-figure--interactive{cursor:grab;touch-action:none}.skin-figure--interactive:active{cursor:grabbing}</style>
