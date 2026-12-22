<script setup>
import { computed, nextTick, onBeforeUnmount, provide, readonly, ref, watch } from 'vue'
import EchoPortrait from './EchoPortrait.vue'
import EchoGameStage from './EchoGameStage.vue'
import { gameRoomArt } from './gameSceneArt.js'
import { INTERIOR_PROFILES } from './interiorProfiles.js'
import { residents } from './roomResidents.js'

const props = defineProps({ place: Object, encounters: Array, talk: Object, requestedStation: String })
const emit = defineEmits(['meet', 'workspace-change', 'journal'])
const profile = computed(() => INTERIOR_PROFILES[props.place.id])
const resident = computed(() => residents[props.place.id])
const station = ref(null)
const chatting = ref(false)
const farm = computed(() => props.place.id === 'farm')
provide('roomStation', readonly(station))
const farmContent = ref(null)
const workspace = ref(null)
const workspaceTitle = ref(null)
const activeSpot = computed(() => profile.value.spots.find(spot => spot.key === station.value))
let sectionObserver

function stopWaitingForSection() {
  sectionObserver?.disconnect()
  sectionObserver = undefined
}

async function openActivity(key) {
  stopWaitingForSection()
  chatting.value = false
  if (farm.value) {
    await nextTick()
    const pen = farmContent.value?.querySelector('.farm-animal')
    const target = pen ?? farmContent.value
    target?.focus()
    return
  }
  station.value = key
  await nextTick()
  if (station.value !== key || !workspace.value) return

  function focusSection() {
    const target = workspace.value?.querySelector(`[data-room-section~="${key}"]`)
    if (!target) return false
    target.focus()
    stopWaitingForSection()
    return true
  }

  if (profile.value.spots.length > 1 && focusSection()) return
  workspaceTitle.value?.focus({ preventScroll: true })
  workspace.value.scrollTop = 0

  if (profile.value.spots.length > 1) {
    const initialScroll = workspace.value.scrollTop
    sectionObserver = new MutationObserver(() => {
      if (workspace.value?.scrollTop !== initialScroll || station.value !== key) stopWaitingForSection()
      else focusSection()
    })
    sectionObserver.observe(workspace.value, { childList: true, subtree: true })
  }
}

async function closeWorkspace(restoreFocus = false) {
  stopWaitingForSection()
  station.value = null
  if (restoreFocus) {
    await nextTick()
    guide.value?.querySelector('nav button')?.focus()
  }
}

async function closeDialogue() {
  chatting.value = false
  await nextTick()
  if (dialogueOpener?.isConnected) dialogueOpener.focus({ preventScroll: true })
}

async function talkInRoom(event) {
  dialogueOpener = event.currentTarget
  chatting.value = true
  await nextTick()
  dialogue.value?.querySelector('button')?.focus({ preventScroll: true })
}

const dialogue = ref(null)
const guide = ref(null)
let dialogueOpener

watch(() => props.place.id, () => {
  closeWorkspace()
  chatting.value = false
})
watch(() => props.requestedStation, (key) => {
  if (key && profile.value.spots.some(spot => spot.key === key)) openActivity(key)
}, { immediate: true, flush: 'post' })
watch([farm, station, chatting], ([isFarm, current, localTalk]) => {
  emit('workspace-change', isFarm || !!current || localTalk)
}, { immediate: true })
watch(() => props.talk.active, active => {
  if (active) chatting.value = false
})
onBeforeUnmount(() => {
  stopWaitingForSection()
  emit('workspace-change', false)
})

function closeLayer(event) {
  if (event.defaultPrevented || props.talk.active || (!station.value && !chatting.value)) return
  event.stopPropagation()
  if (chatting.value) closeDialogue()
  else closeWorkspace(true)
}
</script>

<template>
  <section class="world-interior room-edition" :class="['interior-'+place.id, station?'station-'+station:'']"
    :style="{ '--interior-art': 'url('+gameRoomArt(place.id)+')' }" @keydown.esc="closeLayer">
    <div v-if="talk.active" class="room-edition__story">
      <EchoGameStage :place="place.id" :actor="talk.actor" :echo="talk.echo" :echo-visible="talk.echoVisible"/>
    </div>
    <div v-show="!talk.active" class="room-edition__layout" :class="{ 'is-farm':farm, 'has-workspace':!!station }">
      <div v-if="!farm" v-show="!station" class="room-edition__scene">
        <img :src="gameRoomArt(place.id)" alt="" decoding="async" draggable="false">
        <button v-if="resident" type="button" class="room-edition__character" :aria-label="'Поговорить: '+resident[0]" @click="talkInRoom">
          <EchoPortrait :person="resident[1]" :size="144"/>
          <span>{{ resident[0] }}</span>
        </button>
      </div>
      <div v-else ref="farmContent" class="farm-live" tabindex="-1" aria-label="Загоны питомцев"><slot/></div>
      <aside v-show="!station" ref="guide" class="room-edition__guide" aria-label="Действия в помещении">
        <template v-if="resident">
          <button type="button" class="room-edition__resident" @click="talkInRoom">
            <EchoPortrait :person="resident[1]" :size="42"/>
            <span><b>{{ resident[0] }}</b><small>{{ profile.role }}</small></span><span aria-hidden="true">→</span>
          </button>
        </template>
        <nav v-if="!farm">
          <button v-for="spot in profile.spots" :key="spot.key" type="button" :aria-pressed="station===spot.key" @click="openActivity(spot.key)">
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
        <header class="room-workspace__header">
          <h2 ref="workspaceTitle" tabindex="-1">{{ activeSpot?.title }}</h2>
          <div class="room-workspace__controls">
            <button v-if="resident" type="button" :aria-label="'Поговорить: '+resident[0]" @click="talkInRoom">{{ resident[0] }}</button>
            <button type="button" @click="closeWorkspace(true)">К комнате</button>
          </div>
        </header>
        <nav v-if="profile.spots.length > 1" class="room-workspace__stations" aria-label="Разделы комнаты">
          <button v-for="spot in profile.spots" :key="spot.key" type="button" :aria-pressed="station===spot.key" @click="openActivity(spot.key)">{{ spot.title }}</button>
        </nav>
        <div ref="workspace" class="room-workspace__content"><slot/></div>
      </section>
      <section v-if="chatting && resident" ref="dialogue" class="room-edition__dialogue" :aria-label="'Разговор: '+resident[0]">
        <EchoPortrait :person="resident[1]" :size="72"/>
        <div><h2>{{ resident[0] }}</h2><p>{{ resident[2] }}</p></div>
        <div class="room-edition__dialogue-actions">
          <button v-for="spot in profile.spots" :key="spot.key" type="button" @click="openActivity(spot.key)">{{ spot.title }} →</button>
          <button type="button" aria-label="Закрыть разговор" @click="closeDialogue">Закрыть</button>
        </div>
      </section>
    </div>
  </section>
</template>
<style scoped src="./RoomEdition.css"></style>
