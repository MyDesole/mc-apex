<script setup>
import { computed, onBeforeUnmount, provide, readonly, ref, watch } from 'vue'
import EchoPortrait from './EchoPortrait.vue'
import EchoGameStage from './EchoGameStage.vue'
import { gameRoomArt } from './gameSceneArt.js'
import { INTERIOR_PROFILES } from './interiorProfiles.js'
import { residents } from './roomResidents.js'

const props = defineProps({ place: Object, encounters: Array, talk: Object })
const emit = defineEmits(['meet', 'workspace-change', 'journal'])
const profile = computed(() => INTERIOR_PROFILES[props.place.id])
const resident = computed(() => residents[props.place.id])
const station = ref(null)
const chatting = ref(false)
const farm = computed(() => props.place.id === 'farm')
provide('roomStation', readonly(station))
provide('openRoomStation', key => { station.value = key })

watch(() => props.place.id, () => {
  station.value = null
  chatting.value = false
})
watch([farm, station, chatting], ([isFarm, current, localTalk]) => {
  emit('workspace-change', isFarm || !!current || localTalk)
}, { immediate: true })
watch(() => props.talk.active, active => {
  if (active) chatting.value = false
})
onBeforeUnmount(() => emit('workspace-change', false))

function closeLayer(event) {
  if (event.defaultPrevented || props.talk.active || (!station.value && !chatting.value)) return
  event.stopPropagation()
  if (chatting.value) chatting.value = false
  else station.value = null
}
</script>

<template>
  <section class="world-interior room-edition" :class="['interior-'+place.id, station?'station-'+station:'']"
    :style="{ '--interior-art': 'url('+gameRoomArt(place.id)+')' }" @keydown.esc="closeLayer">
    <div v-if="talk.active" class="room-edition__story">
      <EchoGameStage :place="place.id" :actor="talk.actor" :echo="talk.echo" :echo-visible="talk.echoVisible"/>
    </div>
    <div v-show="!talk.active" class="room-edition__layout" :class="{ 'is-farm':farm }">
      <div v-if="!farm" class="room-edition__scene">
        <img :src="gameRoomArt(place.id)" alt="" decoding="async" draggable="false">
        <button v-if="resident" type="button" class="room-edition__character" :aria-label="'Поговорить: '+resident[0]" @click="chatting=true">
          <EchoPortrait :person="resident[1]" :size="144"/>
          <span>{{ resident[0] }}</span>
        </button>
      </div>
      <div v-else class="farm-live"><slot/></div>
      <aside class="room-edition__guide" aria-label="Действия в помещении">
        <template v-if="resident">
          <button type="button" class="room-edition__resident" @click="chatting=!chatting">
            <EchoPortrait :person="resident[1]" :size="42"/>
            <span><b>{{ resident[0] }}</b><small>{{ profile.role }}</small></span><span aria-hidden="true">→</span>
          </button>
        </template>
        <nav v-if="!farm">
          <button v-for="spot in profile.spots" :key="spot.key" type="button" :aria-pressed="station===spot.key" @click="station=spot.key">
            {{ spot.title }} <span aria-hidden="true">→</span>
          </button>
        </nav>
        <details v-if="encounters?.length" class="room-edition__contacts">
          <summary>Разговоры</summary>
          <button v-for="person in encounters" :key="person.kind+'-'+person.key" type="button"
            class="room-edition__quest" @click="emit('meet',person)">
            <b>{{ person.npc }}</b><small>{{ person.title }}</small>
          </button>
        </details>
        <button type="button" class="room-edition__journal" @click="emit('journal')">Журнал</button>
      </aside>
      <section v-if="!farm" v-show="station" class="room-edition__workspace">
        <header><h2>{{ profile.spots.find(spot=>spot.key===station)?.title }}</h2><button type="button" @click="station=null">К комнате</button></header>
        <div class="room-workspace__content"><slot/></div>
      </section>
      <section v-if="chatting && resident" class="room-edition__dialogue" :aria-label="'Разговор: '+resident[0]">
        <EchoPortrait :person="resident[1]" :size="72"/>
        <div><h2>{{ resident[0] }}</h2><p>{{ resident[2] }}</p></div>
        <button type="button" @click="chatting=false">Закрыть</button>
      </section>
    </div>
  </section>
</template>
<style scoped src="./RoomEdition.css"></style>
