<script setup>
import {nextTick,onMounted,onUnmounted,ref,watch} from 'vue'
import {dialogState} from '@/utils/dialog.js'
const props=defineProps({title:String,subtitle:String,dialog:{type:Boolean,default:true},busy:Boolean})
const emit=defineEmits(['close']);const panel=ref(null);let previous,oldOverflow
let beforeConfirmation
watch(()=>dialogState.current,async current=>{if(!props.dialog)return;if(current){beforeConfirmation=document.activeElement;await nextTick();document.querySelector('.dlg-bg')?.focus()}else if(beforeConfirmation?.isConnected){beforeConfirmation.focus()}})
function close(){if(!props.busy)emit('close')}
function keydown(e){if(!props.dialog||dialogState.current)return;if(e.key==='Escape'){e.preventDefault();e.stopPropagation();close()}
 if(e.key==='Tab'){const nodes=[...panel.value.querySelectorAll('button:not(:disabled),input:not(:disabled),select:not(:disabled),textarea:not(:disabled),a[href],[tabindex="0"]')].filter(n=>n.getClientRects().length);if(!nodes.length){e.preventDefault();return}const first=nodes[0],last=nodes.at(-1);if(e.shiftKey&&(document.activeElement===first||!panel.value.contains(document.activeElement))){e.preventDefault();last.focus()}else if(!e.shiftKey&&document.activeElement===last){e.preventDefault();first.focus()}}}
onMounted(()=>{previous=document.activeElement;if(props.dialog){oldOverflow=document.body.style.overflow;document.body.style.overflow='hidden';document.addEventListener('keydown',keydown,true);panel.value?.focus()}})
onUnmounted(()=>{document.removeEventListener('keydown',keydown,true);if(props.dialog){document.body.style.overflow=oldOverflow??'';if(previous?.isConnected)previous.focus()}})
</script>
<template><Teleport to="body" :disabled="!dialog"><div class="clan-studio-overlay" :class="{'clan-studio-overlay--page':!dialog}" @click.self="close"><section ref="panel" class="clan-studio" :role="dialog?'dialog':undefined" :aria-modal="dialog?'true':undefined" :aria-label="title" tabindex="-1"><header class="clan-studio-head"><div><span>APEX / КЛАНЫ</span><h2>{{ title }}</h2><p v-if="subtitle">{{ subtitle }}</p></div><button v-if="dialog" type="button" class="studio-close" :disabled="busy" aria-label="Закрыть" @click="close"><svg width="18" height="18" viewBox="0 0 24 24" stroke="currentColor" fill="none" stroke-width="1.5"><path d="m6 6 12 12M6 18 18 6"/></svg></button></header><div class="clan-studio-content"><aside class="clan-studio-preview"><slot name="preview"/></aside><div class="clan-studio-fields"><slot/></div></div><footer class="clan-studio-foot"><slot name="footer"/></footer></section></div></Teleport></template>
<style src="./ClanStudio.css"></style>
