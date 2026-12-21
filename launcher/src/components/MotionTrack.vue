<script setup>
import {computed,ref} from 'vue'
import {t} from '../i18n.js'
import {frame,pose} from '../../shared/motion.mjs'
const props=defineProps({part:Object,parts:Array,time:Number,playing:Boolean})
const emit=defineEmits(['seek','snapshot','change'])
const a=computed(()=>props.part.animation)
const keys=computed(()=>a.value.keys||[])
const cursor=computed(()=>Math.floor((props.time/a.value.period%1)*1000+.00001)%1000/1000)
const current=computed(()=>!props.playing&&keys.value.find(k=>Math.abs(k.t-cursor.value)<.00001))
const copy=ref()
function seek(n){emit('seek',n*a.value.period)}
function record(source){
  emit('snapshot')
  const n=cursor.value
  for(const p of source?[props.part]:props.parts){
    const list=p.animation.keys||[]
    if(list.length>=64&&!list.some(k=>k.t===n))continue
    const sample=source||pose(p,n*p.animation.period)
    p.animation.period=a.value.period
    p.animation.keys=[...list.filter(k=>k.t!==n),frame(sample,n,source?.ease)].sort((x,y)=>x.t-y.t)
  }
  seek(n);emit('change')
}
function remove(){
  emit('snapshot')
  a.value.keys=keys.value.filter(k=>k!==current.value)
  if(!keys.value.length)delete a.value.keys
  emit('change')
}
defineExpose({record})
let drag
function start(e,k){
  emit('snapshot');seek(k.t);drag=k;e.currentTarget.parentElement.setPointerCapture(e.pointerId)
}
function move(e){
  if(!drag)return
  const r=e.currentTarget.getBoundingClientRect()
  const n=Math.max(0,Math.min(.999,Math.round((e.clientX-r.left)/r.width*1000)/1000))
  if(keys.value.some(k=>k!==drag&&k.t===n))return
  drag.t=n;keys.value.sort((x,y)=>x.t-y.t);seek(n);emit('change')
}
</script>
<template>
<section class="track">
<div class="commands">
<button title="I" @click="record()" :disabled="keys.length>=64||!!current">＋ {{t('Кадр')}} · {{parts.length}}</button>
<button v-if="current" @click="copy=frame(current,current.t,current.ease)">{{t('Копировать')}}</button>
<button v-if="copy" @click="record(copy)">{{t('Вставить')}}</button>
<button v-if="current" @click="remove">{{t('Удалить')}}</button>
<select v-if="current" v-model="current.ease" @focus="emit('snapshot')" @change="emit('change')"><option value="smooth">{{t('Плавно')}}</option><option value="linear">{{t('Линейно')}}</option><option value="hold">{{t('Ступени')}}</option></select>
<output>{{(cursor*a.period).toFixed(2)}} / {{a.period}} {{t('с')}}</output>
</div>
<div class="rail" @pointerdown.self="seek(Math.min(.999,Math.round($event.offsetX/$event.target.clientWidth*1000)/1000))" @pointermove="move" @pointercancel="drag=null" @pointerup="drag=null">
<i :style="{left:cursor*100+'%'}"></i>
<button v-for="k in keys" :key="keys.indexOf(k)" :title="(k.t*a.period).toFixed(2)" :class="{active:k===current}" :style="{left:k.t*100+'%'}" @pointerdown.stop="start($event,k)"></button>
</div>
<div v-if="current" class="vectors">
<label v-for="[field,label,min,max] in [['position','Позиция',-64,64],['rotation','Поворот',-360,360],['size','Размер',.1,48]]" :key="field">{{t(label)}}
<span><input v-for="(n,j) in current[field]" :key="j" :title="'XYZ'[j]" type="number" step="0.1" :min="min" :max="max" :value="+n.toFixed(3)" @focus="emit('snapshot')" @input="if($event.target.value){current[field][j]=Math.max(min,Math.min(max,+$event.target.value));emit('change')}"></span></label>
</div>
</section>
</template>
<style scoped>
.track{background:#15121e;padding:6px 12px;border-top:1px solid #ffffff12;font-size:11px}
.commands,.vectors,.vectors span{display:flex;align-items:center;gap:4px;flex-wrap:wrap}
.commands button,.commands select{min-height:24px;padding:2px 6px;font-size:11px}
output{margin-left:auto;color:#c7b1ee;font-variant-numeric:tabular-nums}
.rail{margin:8px 6px;height:20px;position:relative;background:repeating-linear-gradient(90deg,#ffffff22 0 1px,transparent 1px 5%),#262032;cursor:crosshair}
.rail i{position:absolute;background:white;width:1px;inset-block:-3px;pointer-events:none}
.rail button{position:absolute;top:50%;transform:translate(-50%,-50%) rotate(45deg);cursor:ew-resize;background:#ac8ce7;border-radius:2px;min-height:11px;height:11px;width:11px;padding:0;touch-action:none}
.rail button.active{background:white;box-shadow:0 0 8px #ad83ff}
.vectors label,.vectors input{flex:1;min-width:0;color:#c8b7df}
.vectors input{width:0;padding:2px;font-size:11px;height:24px}
</style>
