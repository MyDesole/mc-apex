<script setup>
import {t as __t,locale as __locale} from '../i18n.js'

import{ref,onMounted,onUnmounted,watch}from'vue'
const props=defineProps({name:String,kind:String}),element=ref(null),url=ref(null);let observer,epoch=0
async function load(){const current=++epoch;try{const value=await window.apex.clientTool('thumbnail',{kind:props.kind,name:props.name});if(current===epoch)url.value=value}catch{}}
onMounted(()=>{observer=new IntersectionObserver(entries=>{if(entries.some(e=>e.isIntersecting)){load();observer.disconnect()}},{rootMargin:'150px'});observer.observe(element.value)})
watch(()=>props.name,load);onUnmounted(()=>{epoch++;observer?.disconnect()})
</script>
<template><span ref="element" class="library-preview"><img v-if="url" :src="url" alt="" loading="lazy"><span v-else>{{kind==='packs'?__t("Ресурспак"):__t("Скриншот")}}</span></span></template>
<style scoped>.library-preview{height:130px;display:flex;align-items:center;justify-content:center;background:#17131e;overflow:hidden}.library-preview img{width:100%;height:100%;object-fit:contain}</style>
