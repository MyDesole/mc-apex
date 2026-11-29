<script setup>
import {computed,nextTick,ref,watch} from 'vue'
import PetFigure from '@/components/pets/PetFigure.vue'
import CountdownText from '@/components/core/CountdownText.vue'
const props=defineProps({pets:{type:Array,default:()=>[]},selected:[Number,String],loading:Boolean,now:Number})
const emit=defineEmits(['select','close'])
const page=ref(0),field=ref(null),detail=ref(null)
const count=computed(()=>Math.max(1,Math.ceil(props.pets.length/12)))
const visible=computed(()=>props.pets.slice(page.value*12,page.value*12+12))
const current=computed(()=>props.pets.find(p=>p.id===props.selected))
const ready=p=>new Date(p.ready_at).getTime()<=(props.now||Date.now())
const position=i=>({left:[15.5,38.5,61.5,84.5][i%4]+'%',top:[35,56,77][Math.floor(i/4)]+'%'})
const short=name=>String(name||'Питомец').replace('Питомец ','').replace(/[«»]/g,'')
const side=computed(()=>visible.value.findIndex(p=>p.id===props.selected)%4>=2?'is-left':'is-right')
function choose(p){props.selected===p.id?emit('close'):emit('select',p.id)}
function turn(step){page.value=Math.max(0,Math.min(count.value-1,page.value+step));emit('close')}
watch(count,n=>{page.value=Math.min(page.value,n-1)})
watch(()=>props.selected,async id=>{if(id!=null){await nextTick();detail.value?.querySelector('button')?.focus({preventScroll:true})}})
function close(){const id=props.selected;emit('close');nextTick(()=>field.value?.querySelector('[data-farm-pet="'+id+'"]')?.focus({preventScroll:true}))}
function onKey(e){if(e.key==='Escape'&&current.value){e.stopPropagation();e.preventDefault();close()}}
</script>
<template><div class="farm-world" ref="field" @keydown="onKey">
 <div class="farm-world__viewport"><div class="farm-world__canvas">
  <img src="/images/world/game/farm-yard-v2.webp" class="farm-world__art" alt="Двор фермы с деревянными загонами" fetchpriority="high" draggable="false"/>
  <button v-for="(pet,i) in visible" :key="pet.id" type="button" class="farm-animal" :class="{'is-selected':pet.id===selected,'is-taken':pet.reserved&&!pet.mine,'is-mine':pet.mine}" :data-farm-pet="pet.id" :style="position(i)" :aria-pressed="pet.id===selected" :aria-label="short(pet.name)" @click="choose(pet)">
   <i class="farm-animal__shadow" aria-hidden="true"/><span class="farm-animal__sprite"><PetFigure :species="pet.species" :traits="pet.traits" :size="66" :backdrop="false"/></span>
   <span class="farm-animal__label"><b>{{short(pet.name)}}</b><small v-if="pet.reserved">{{pet.mine?'Твоя бронь':'Занят'}}</small><small v-else-if="!ready(pet)"><CountdownText :to="pet.ready_at"/></small><small v-else>{{Number(pet.price).toLocaleString('ru-RU')}} ₳</small></span>
  </button>
  <p v-if="loading" class="farm-world__loading" role="status">Проверяем загоны…</p><p v-else-if="!pets.length" class="farm-world__loading">Скоро здесь появятся новые питомцы</p>
 </div></div>
 <Transition name="farm-detail"><aside v-if="current" ref="detail" class="farm-world__detail" :class="side" role="dialog" aria-label="Выбранный питомец"><slot name="detail"/></aside></Transition>
 <footer class="farm-world__footer"><span>{{pets.length}} питомцев <small>· нажми на питомца в загоне</small></span><nav v-if="count>1" aria-label="Участки фермы"><button type="button" :disabled="page===0" aria-label="Предыдущий участок" @click="turn(-1)">←</button><b>Участок {{page+1}} / {{count}}</b><button type="button" :disabled="page>=count-1" aria-label="Следующий участок" @click="turn(1)">→</button></nav><details><summary>Как это работает</summary><slot name="help"/></details></footer>
</div></template>
<style scoped>@import './FarmWorld.css';</style>
