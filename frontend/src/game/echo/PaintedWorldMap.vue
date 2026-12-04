<script setup>
import {computed,ref} from 'vue'
import { RouterLink } from 'vue-router'
import EchoVillage from './EchoVillage.vue'
const props=defineProps({loc:String,places:Array,world:Object,story:Object,target:String,entering:String,error:String,journalReady:Boolean})
const menu=ref(false)
const menuButton=ref(null)
const hasStoryPlaces=computed(()=>props.loc==='village' && (
  props.story.quests?.includes('mill') || props.story.village?.length || props.story.secret_location?.unlocked
))
function closeMenu(event) {
  if (!menu.value || event.defaultPrevented) return
  menu.value=false
  menuButton.value?.focus()
}
const emit=defineEmits(['enter','clear','journal','mill','quarter','open-journal'])
const fmt=n=>Number(n||0).toLocaleString('ru-RU')
const goal=computed(()=>props.places?.find(p=>p.id===props.target))
const route = computed(() => {
  const place = goal.value
  if (!place) return ''
  if (props.loc === 'citadel') return `M 84 96 L 84 49 L ${place.x} 49 L ${place.x} ${place.y}`
  if (place.id === 'to-citadel') return 'M 42 61 L 40 61 L 40 33 L 50 33 L 50 25'
  if (place.y > 80) return `M 50 97 L ${place.x} 97 L ${place.x} ${place.y}`
  const road = place.y < 40 ? 33 : 62
  return `M 42 62 L 40 62 L 40 ${road} L ${place.x} ${road} L ${place.x} ${place.y}`
})
const badge=p=>p.badge?props.world?.badges?.[p.badge]||0:0
</script>
<template>
 <section class="painted-world" :class="{'is-interior':entering,'is-village':loc==='village'}" @keydown.esc="closeMenu" :aria-label="loc==='citadel'?'Карта Цитадели':'Карта Деревни'">
  <header class="painted-world__bar"><span class="painted-world__brand"><img src="/favicon-round.svg" alt="" width="27" height="27"/>APEX <small>МИР</small></span><h1>{{loc==='citadel'?'Цитадель':'Деревня'}}</h1><button ref="menuButton" class="painted-world__menu-button" type="button" :aria-expanded="menu" @click="menu=!menu">Места</button><button class="painted-world__journal" type="button" :disabled="!journalReady" @click="emit('open-journal')">Журнал</button><slot name="settings" /><div class="painted-world__wallet"><span title="ApexCoin">₳ {{fmt(world?.coins)}}</span><span title="Рубли">₽ {{fmt(world?.rubles)}}</span><RouterLink class="painted-world__luck" :to="{ name: 'world', query: { at: 'quests', activity: 'luck' } }" title="Открыть колесо удачи">Жетоны {{fmt(world?.tokens)}}</RouterLink></div></header>
  <nav v-if="menu" class="painted-world__menu" aria-label="Места на карте">
    <div class="painted-world__menu-grid">
      <button v-for="place in places" :key="place.id" type="button" @click="menu=false;emit('enter',place)">{{place.name}}</button>
    </div>
    <div v-if="hasStoryPlaces" class="painted-world__menu-story">
      <h2>Особые места</h2>
      <button v-if="story.quests?.includes('mill')" type="button" @click="menu=false;emit('mill')">Мельница</button>
      <EchoVillage painted :places="story.village||[]" @journal="emit('journal',$event)"/>
      <button v-if="story.secret_location?.unlocked" type="button" @click="menu=false;emit('quarter')">Затопленный квартал ↗</button>
    </div>
  </nav>
  <div class="painted-world__viewport" @click="menu=false">
   <div class="painted-world__map">
    <img class="painted-world__art" :src="`/images/world/game/${loc==='citadel'?'citadel-edition':'village-citadel-road'}.webp`" alt="" fetchpriority="high" draggable="false"/>
    <div class="painted-world__air" aria-hidden="true"><i v-for="n in 8" :key="n" :style="{'--x':n*37%97+'%','--y':n*23%89+'%','--delay':-n*1.7+'s'}"/></div>
    <svg v-if="goal" class="painted-world__route" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true"><path :d="route"/></svg>
    <button v-for="place in places" :key="place.id" type="button" :data-world-place="place.id" class="painted-world__place" :class="{'is-target':target===place.id,'is-entering':entering===place.id,'is-locked':place.id==='personal'&&world&&!world.personal_unlocked}" :style="{left:place.x+'%',top:place.y+'%'}" :title="place.hint" :aria-label="place.name" @click="emit('enter',place)"><i v-if="target===place.id" class="painted-world__pin" aria-label="Цель сюжетной задачи"/><span>{{place.name}}<b v-if="badge(place)">{{badge(place)}}</b></span></button>
   </div>
  </div>
  <div v-if="goal" class="painted-world__guide" role="status"><span>Путь: <b>{{goal.name}}</b></span><button type="button" aria-label="Убрать маршрут" @click="emit('clear')">×</button></div>
  <p v-if="error" class="painted-world__error" role="alert">{{error}}</p>
 </section>
</template>
<style scoped>@import "./gameMap.css";.painted-world__luck { color: #f4d184; text-decoration: underline; text-underline-offset: 3px; }
</style>
