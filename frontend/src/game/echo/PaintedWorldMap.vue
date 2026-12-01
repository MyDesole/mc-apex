<script setup>
import {computed,ref} from 'vue'
import PetFigure from '@/components/pets/PetFigure.vue'
import EchoVillage from './EchoVillage.vue'
import EchoPortrait from './EchoPortrait.vue'
const props=defineProps({loc:String,places:Array,world:Object,story:Object,target:String,entering:String,error:String})
const menu=ref(false)
const emit=defineEmits(['enter','clear','journal','mill','quarter','open-journal'])
const fmt=n=>Number(n||0).toLocaleString('ru-RU')
const goal=computed(()=>props.places?.find(p=>p.id===props.target))
const route=computed(()=>goal.value?`M 50 96 L 50 ${props.loc==='citadel'?49:63} L ${goal.value.x} ${props.loc==='citadel'?49:63} L ${goal.value.x} ${goal.value.y}`:'')
const badge=p=>p.badge?props.world?.badges?.[p.badge]||0:0
</script>
<template>
 <section class="painted-world" :class="{'is-interior':entering,'is-village':loc==='village'}" :aria-label="loc==='citadel'?'Карта Цитадели':'Карта Деревни'">
  <header class="painted-world__bar"><span class="painted-world__brand"><img src="/favicon-round.svg" alt="" width="27" height="27"/>APEX <small>МИР</small></span><h1>{{loc==='citadel'?'Цитадель':'Деревня'}}</h1><button class="painted-world__menu-button" type="button" :aria-expanded="menu" @click="menu=!menu">Места</button><div class="painted-world__wallet"><span title="ApexCoin">₳ {{fmt(world?.coins)}}</span><span title="Рубли">₽ {{fmt(world?.rubles)}}</span><span title="Жетоны удачи">Жетоны {{fmt(world?.tokens)}}</span></div></header>
  <nav v-if="menu" class="painted-world__menu" aria-label="Места на карте"><button v-for="place in places" :key="place.id" type="button" @click="menu=false;emit('enter',place)">{{place.name}}</button></nav>
  <div class="painted-world__viewport">
   <div class="painted-world__map">
    <img class="painted-world__art" :src="`/images/world/game/${loc==='citadel'?'citadel-edition':'village-edition'}.webp`" alt="" fetchpriority="high" draggable="false"/>
    <div class="painted-world__air" aria-hidden="true"><i v-for="n in 8" :key="n" :style="{'--x':n*37%97+'%','--y':n*23%89+'%','--delay':-n*1.7+'s'}"/></div>
    <svg v-if="goal" class="painted-world__route" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true"><path :d="route"/></svg>
    <button v-for="place in places" :key="place.id" type="button" :data-world-place="place.id" class="painted-world__place" :class="{'is-target':target===place.id,'is-entering':entering===place.id,'is-locked':place.id==='personal'&&world&&!world.personal_unlocked}" :style="{left:place.x+'%',top:place.y+'%'}" :title="place.hint" :aria-label="place.name" @click="emit('enter',place)"><i v-if="target===place.id" class="painted-world__pin" aria-label="Цель сюжетной задачи"/><span>{{place.name}}<b v-if="badge(place)">{{badge(place)}}</b></span></button>
    <EchoPortrait v-if="story.chapter>1&&!story.ending" person="echo" :size="64" class="painted-world__echo"/>
    <div class="painted-world__pets" aria-hidden="true"><span v-for="(pet,i) in (world?.pets||[]).slice(0,5)" :key="pet.inventory_id" :style="{'--i':i}"><PetFigure :species="pet.species" :traits="pet.traits" :size="28"/></span></div>
   </div>
  </div>
  <div class="painted-world__utilities" v-if="loc==='village'"><button v-if="story.quests?.includes('mill')" type="button" @click="emit('mill')">Мельница</button><EchoVillage painted :places="story.village||[]" @journal="emit('journal',$event)"/><button v-if="story.secret_location?.unlocked" type="button" @click="emit('quarter')">Затопленный квартал <span>↗</span></button></div>
  <button class="painted-world__journal" type="button" @click="emit('open-journal')">Журнал</button>
  <div v-if="goal" class="painted-world__guide" role="status"><span>Путь: <b>{{goal.name}}</b></span><button type="button" aria-label="Убрать маршрут" @click="emit('clear')">×</button></div>
  <p v-if="error" class="painted-world__error" role="alert">{{error}}</p>
 </section>
</template>
<style scoped>@import "./gameMap.css";</style>

<style scoped>
.painted-world__journal{position:absolute;right:12px;bottom:10px;z-index:6;border:1px solid #636459;border-radius:4px;padding:8px 14px;background:#232826;color:#e3ddcf;font:inherit;font-size:12px;cursor:pointer}
</style>
