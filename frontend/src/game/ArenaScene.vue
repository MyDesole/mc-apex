<script setup>
import { computed, inject, nextTick, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { api } from '@/services/core/api.js'
import AppIcon from '@/components/core/AppIcon.vue'
import PetFigure from '@/components/pets/PetFigure.vue'
import PetBattle from '@/components/pets/PetBattle.vue'
import { ELEMENTS } from '@/data/players/petArena.js'
import { usePets } from '@/game/usePets.js'

const classicWorld = inject('classicWorld', false)
const { auth, hub, freePets, error, notice, busy, shortage, say, fail, load, run } = usePets()

const petId = ref(null)
const opponents = ref(null)
const battle = ref(null)
const opponentId = ref(null)
const difficultyLabels = { easier: 'Легче', even: 'Сопоставим', harder: 'Сильнее' }
const picker = ref(null)
const query = ref('')
const petSearch = ref(null)
const fighterButton = ref(null)
const opponentButton = ref(null)
const opponentList = ref(null)
let opponentRequest = 0

const opponent = computed(() => opponents.value?.find(foe => foe.inventory_id === opponentId.value) ?? null)
const filteredPets = computed(() => {
  const search = query.value.trim().toLocaleLowerCase('ru')
  if (!search) return freePets.value
  return freePets.value.filter(pet => [pet.name, ELEMENTS[pet.element]?.name].some(
    value => value?.toLocaleLowerCase('ru').includes(search),
  ))
})

async function closePicker() {
  const trigger = picker.value === 'fighter' ? fighterButton : opponentButton
  picker.value = null
  await nextTick()
  trigger.value?.focus({ preventScroll: true })
}

async function togglePicker(side) {
  if (picker.value === side) return closePicker()
  picker.value = side
  query.value = ''
  await nextTick()
  const target = side === 'fighter' ? petSearch.value : opponentList.value?.querySelector('button')
  target?.focus({ preventScroll: true })
}

function chooseFighter(id) {
  petId.value = id
  closePicker()
}

function chooseOpponent(id) {
  opponentId.value = id
  closePicker()
}

const fighter = computed(() => freePets.value.find((p) => p.inventory_id === petId.value) ?? null)
const arena = computed(() => hub.value?.arena ?? null)

// Кто кого бьёт сильнее — как на сервере
const STRONG = {
  fire: ['nature', 'wind'], nature: ['water', 'earth'], water: ['fire'], shadow: ['beast'],
  beast: ['light'], light: ['shadow'], wind: ['earth'], earth: ['fire'],
}
const beats = (a, b) => (STRONG[a] ?? []).includes(b)

function matchup(foe) {
  const me = fighter.value
  if (!me) return null
  if (beats(me.element, foe.element)) return { text: 'Твоя стихия сильнее', cls: 'is-good' }
  if (beats(foe.element, me.element)) return { text: 'Его стихия сильнее', cls: 'is-bad' }
  return null
}

async function loadOpponents() {
  const request = ++opponentRequest
  const id = petId.value
  opponentId.value = null
  opponents.value = id ? null : []
  if (!id) return

  try {
    const response = await api.get(`/pets/${id}/opponents`)
    if (request === opponentRequest && id === petId.value) opponents.value = response.opponents
  } catch (e) {
    if (request !== opponentRequest || id !== petId.value) return
    opponents.value = []
    fail(e, 'Не удалось найти соперников.')
  }
}

function challenge() {
  const foe = opponent.value
  if (!fighter.value || !foe || !arena.value?.fights_left || busy.value) return

  return run(`fight-${foe.inventory_id}`, async () => {
    battle.value = await api.post(`/pets/${petId.value}/battle`, { opponent: foe.inventory_id })
    picker.value = null
    error.value = ''
  }, 'Не удалось начать бой.')
}

function buyFight() {
  return run('buy-fight', async () => {
    const result = await api.post('/pets/arena/buy-fight')
    hub.value.arena.fights_left = result.fights_left
    hub.value.arena.extra_price = result.next_price
    say('Ещё один бой куплен — выбирай соперника.')
    auth.fetchMe()
  }, 'Не удалось купить бой.')
}

async function closeBattle() {
  battle.value = null
  const previousFighter = petId.value
  await load()
  if (petId.value === previousFighter) await loadOpponents()
}

watch(freePets, list => {
  if (!list.some(pet => pet.inventory_id === petId.value)) petId.value = list[0]?.inventory_id ?? null
}, { immediate: true })
watch(petId, loadOpponents)

onMounted(async () => {
  await load()
  battle.value = hub.value?.arena?.active ?? null
})
</script>

<template>
  <div class="g-scene ar" :class="{ 'ar--classic': classicWorld }">
    <p v-if="error" class="g-msg g-msg--err">{{ error }}</p>
    <p v-if="shortage" class="g-msg g-msg--err">Не хватает {{ shortage }} ApexCoin. <RouterLink to="/world?at=miner">Накопай в шахте</RouterLink></p>
    <p v-if="notice" class="g-msg">{{ notice }}</p>

    <!-- Идёт бой -->
    <div v-if="battle" class="ar-ring">
      <PetBattle :battle="battle" @update="battle = $event" @close="closeBattle" />
    </div>

    <template v-else-if="arena">
      <header class="arena-board__bar">
        <span>Боёв сегодня <b>{{ arena.fights_left }}</b></span>
        <button type="button" :disabled="!!busy" @click="buyFight">Ещё бой · {{ arena.extra_price }} ₳</button>
      </header>
      <p v-if="!freePets.length" class="arena-board__empty">Свободных питомцев нет: все в походе или на торгах.</p>
      <template v-else-if="fighter">
        <div class="arena-board">
          <section class="arena-board__corner" aria-label="Твой боец">
            <h2>Твой боец</h2>
            <div class="arena-board__stage">
              <PetFigure :species="fighter.species" :traits="fighter.traits" :size="72" :backdrop="false"/>
            </div>
            <div class="arena-board__identity">
              <strong>{{ fighter.name }}</strong>
              <small>{{ fighter.level }} ур. · {{ ELEMENTS[fighter.element]?.name }} · {{ fighter.rating }} рейтинга</small>
            </div>
            <button type="button" ref="fighterButton" :aria-expanded="picker === 'fighter'" :disabled="!!busy"
              @click="togglePicker('fighter')">Сменить бойца</button>
            <div v-if="picker === 'fighter'" class="arena-board__picker" @keydown.esc.stop="closePicker">
              <label>Имя или стихия <input v-model="query" ref="petSearch" type="search" /></label>
              <ul>
                <li v-for="pet in filteredPets" :key="pet.inventory_id">
                  <button type="button" :aria-pressed="pet.inventory_id === petId" @click="chooseFighter(pet.inventory_id)">
                    <PetFigure :species="pet.species" :traits="pet.traits" :size="27" :backdrop="false"/>
                    <span><b>{{ pet.name }}</b><small>{{ pet.level }} ур. · {{ ELEMENTS[pet.element]?.name }}</small></span>
                  </button>
                </li>
              </ul>
              <p v-if="!filteredPets.length">Питомцы не найдены.</p>
            </div>
          </section>
          <section class="arena-board__corner arena-board__corner--foe" aria-label="Соперник">
            <h2>Соперник</h2>
            <div class="arena-board__stage">
              <PetFigure v-if="opponent" :species="opponent.species" :traits="opponent.traits" :size="72" :backdrop="false" flip />
              <AppIcon v-else icon="sword" :size="34" aria-hidden="true" />
            </div>
            <div class="arena-board__identity" aria-live="polite">
              <template v-if="opponent">
                <strong>{{ opponent.name }}</strong>
                <small>{{ opponent.owner?.username }} · {{ opponent.level }} ур. · {{ ELEMENTS[opponent.element]?.name }}</small>
                <small v-if="opponent.difficulty">{{ difficultyLabels[opponent.difficulty] }}</small>
                <small v-if="matchup(opponent)" :class="matchup(opponent).cls">{{ matchup(opponent).text }}</small>
              </template>
              <small v-else>{{ opponents === null ? 'Ищем соперников…' : opponents.length ? 'Выбери соперника' : 'Соперников пока нет' }}</small>
            </div>
            <button v-if="opponents?.length" ref="opponentButton" type="button" :aria-expanded="picker === 'opponent'"
              :disabled="!!busy" @click="togglePicker('opponent')">{{ opponent ? 'Сменить соперника' : 'Выбрать соперника' }}</button>
            <button v-else type="button" :disabled="opponents === null || !!busy" @click="loadOpponents">Обновить</button>
            <div v-if="picker === 'opponent' && opponents?.length" ref="opponentList" class="arena-board__picker" @keydown.esc.stop="closePicker">
              <ul>
                <li v-for="foe in opponents" :key="foe.inventory_id">
                  <button type="button" :aria-pressed="foe.inventory_id === opponentId" @click="chooseOpponent(foe.inventory_id)">
                    <PetFigure :species="foe.species" :traits="foe.traits" :size="27" :backdrop="false" flip />
                    <span><b>{{ foe.name }}</b><small>{{ foe.owner?.username }} · {{ foe.level }} ур.<template v-if="foe.difficulty"> · {{ difficultyLabels[foe.difficulty] }}</template></small></span>
                  </button>
                </li>
              </ul>
            </div>
          </section>
        </div>
        <div class="arena-board__actions">
          <button type="button" class="arena-board__start" :disabled="!opponent || !arena.fights_left || !!busy" @click="challenge">В бой →</button>
        </div>
        <details class="arena-board__rules">
          <summary>Награды и правила</summary>
          <p>Победа приносит монеты с множителем ×{{ arena.win_multiplier }}. Награды за первые три места в понедельник: 20 000, 10 000 и 5 000 ₳.</p>
        </details>
      </template>
    </template>
  </div>
</template>

<style scoped>
.ar-ring { position: relative; }
.ar--classic {
  --work-surface:#332717;
  --work-inset:#211910;
  --work-line:#654927;
  --work-text:#f9edcf;
  --work-muted:#dac7a4;
  --work-gold:#e6c17d;
  color:var(--work-text);
}
.ar--classic .arena-board__stage { background:#644928; border-color:var(--work-line); }
.ar--classic :is(.arena-board button,.arena-board__actions button,.arena-board__bar button) {
  border:1px solid var(--work-line); border-radius:4px; background:#47341e;
  color:var(--work-text); padding:8px 10px; font:inherit; font-size:12px; cursor:pointer;
}
.ar--classic .arena-board__start:not(:disabled) { background:var(--work-gold); color:#251b12; }
.ar--classic button[aria-pressed=true] { border-color:var(--work-gold); }
.ar--classic button:disabled { opacity:.5; cursor:default; }
</style>
