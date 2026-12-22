<script setup>
import {t as __t,locale as __locale} from '../i18n.js'

import {ref} from 'vue'
import {snapValue} from '../workshopTools.js'
const props=defineProps({modelValue:Array,label:String,min:Number,max:Number,step:{type:Number,default:.25}}),emit=defineEmits(['update:modelValue','start','change'])
const drag=ref(null)
function set(axis,value){if(!Number.isFinite(value))return;const vector=[...props.modelValue];vector[axis]=Math.round(Math.max(props.min,Math.min(props.max,value))*1000)/1000;emit('update:modelValue',vector);emit('change')}
function start(e,axis){emit('start');drag.value={axis,x:e.clientX,value:props.modelValue[axis]};e.target.setPointerCapture(e.pointerId)}
function move(e){if(!drag.value)return;const d=drag.value;set(d.axis,snapValue(d.value+(e.clientX-d.x)*props.step*(e.shiftKey?.1:1),e.shiftKey?props.step/10:props.step))}
</script>
<template><fieldset class="vector-control"><legend>{{label}}</legend><div class="vector-row" v-for="(axis,i) in ['X','Y','Z']" :key="axis"><span class="axis-label" :class="'axis-'+i" :title='__t("Тяни влево или вправо · Shift — точнее")' @pointerdown="start($event,i)" @pointermove="move" @pointerup="drag=null" @pointercancel="drag=null">{{axis}}</span><button type="button" :aria-label="__t(&quot;{0} {1}: уменьшить&quot;,[label,axis])" @click="emit('start');set(i,modelValue[i]-step)">−</button><input type="number" :aria-label="`${label} ${axis}`" :value="modelValue[i]" :min="min" :max="max" :step="step" @focus="emit('start')" @input="set(i,$event.target.valueAsNumber)"><button type="button" :aria-label="__t(&quot;{0} {1}: увеличить&quot;,[label,axis])" @click="emit('start');set(i,modelValue[i]+step)">+</button></div></fieldset></template>
<style scoped>
.vector-control{border:0;padding:0;margin:0 0 12px;min-width:0}.vector-control legend{font-size:11px;color:#aca0ba;margin-bottom:8px}.vector-row{display:flex;align-items:center;height:29px;margin:4px 0;background:#100d15;border:1px solid #ffffff0c;border-radius:5px;overflow:hidden}.axis-label{display:grid;place-items:center;width:30px;font-size:10px;font-weight:600;cursor:ew-resize;touch-action:none;user-select:none}.axis-0{color:#e59aa7}.axis-1{color:#9ed2b0}.axis-2{color:#96bce8}.vector-row input{min-width:0;width:100%;padding:4px 5px;text-align:center;border:0;border-radius:0;background:transparent;color:#ddd2e8;font-size:12px;appearance:textfield}.vector-row input::-webkit-inner-spin-button{appearance:none}.vector-row button{display:grid;place-items:center;min-height:26px;width:25px;padding:0;border:0;border-radius:0;background:transparent;color:#81728d;font-size:12px}.vector-row button:hover{background:#ffffff09;color:#e3d3ee}
</style>
