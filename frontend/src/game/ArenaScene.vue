<script setup>
/**
 * Арена: песчаное кольцо с трибунами. Слева твой боец, справа соперники
 * стоят в ряд, как гладиаторы перед боем. Бой идёт на той же сцене.
 */
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { api } from '@/services/core/api.js'
import GamePetRoster from './GamePetRoster.vue'
import PetFigure from '@/components/pets/PetFigure.vue'
import PetBattle from '@/components/pets/PetBattle.vue'
import { ELEMENTS } from '@/data/players/petArena.js'
import { PET_RARITY } from '@/data/players/petTraits.js'
import { usePets } from '@/game/usePets.js'

const { auth, hub, freePets, error, notice, busy, shortage, say, fail, load, run } = usePets()

const petId = ref(null)
const opponents = ref(null)
const battle = ref(null)

const fighter = computed(() => freePets.value.find((p) => p.inventory_id === petId.value) ?? null)
const arena = computed(() => hub.value?.arena ?? null)

// Кто кого бьёт сильнее — как на сервере
const STRONG = {
  fire: ['nature', 'wind'], nature: ['water', 'earth'], water: ['fire'], shadow: ['beast'],
  beast: ['light'], light: ['shadow'], wind: ['earth'], earth: ['fire'],
}
const beats = (a, b) => (STRONG[a] ?? []).includes(b)

/** Примерный шанс: Эло по рейтингу плюс поправка за уровни и стихии. */


function matchup(foe) {
  const me = fighter.value
  if (!me) return null
  if (beats(me.element, foe.element)) return { text: 'Твоя стихия сильнее', cls: 'is-good' }
  if (beats(foe.element, me.element)) return { text: 'Его стихия сильнее', cls: 'is-bad' }
  return null
}

async function loadOpponents() {
  if (!petId.value) return
  opponents.value = null
  try {
    opponents.value = (await api.get(`/pets/${petId.value}/opponents`)).opponents
  } catch (e) {
    opponents.value = []
    fail(e, 'Не удалось найти соперников.')
  }
}

function challenge(foe) {
  return run(`fight-${foe.inventory_id}`, async () => {
    battle.value = await api.post(`/pets/${petId.value}/battle`, { opponent: foe.inventory_id })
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
  await load()
  loadOpponents()
}

watch(freePets, (list) => { if (!petId.value && list.length) petId.value = list[0].inventory_id }, { immediate: true })
watch(petId, loadOpponents)

onMounted(async () => {
  await load()
  battle.value = hub.value?.arena?.active ?? null
  loadOpponents()
})
</script>

<template>
  <div class="g-scene ar">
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
      <template v-else>
        <GamePetRoster :pets="freePets" :selected="petId" :disabled="!!busy" title="Боец" @select="petId=$event"/>
        <div class="arena-board">
          <aside v-if="fighter" class="arena-board__fighter">
            <div class="arena-board__stage">
              <PetFigure :species="fighter.species" :traits="fighter.traits" :size="100" :backdrop="false"/>
            </div>
            <h2>{{ fighter.name }}</h2>
            <p>{{ ELEMENTS[fighter.element]?.name }} · {{ fighter.level }} ур.</p>
            <dl><div><dt>Рейтинг</dt><dd>{{ fighter.rating }}</dd></div><div><dt>Победы / поражения</dt><dd>{{ fighter.wins }} / {{ fighter.losses }}</dd></div></dl>
          </aside>
          <section class="arena-board__opponents" aria-label="Соперники">
            <header><h2>Соперники</h2><button type="button" :disabled="!opponents || !!busy" @click="loadOpponents">Обновить</button></header>
            <p v-if="!opponents" role="status">Ищем соперников…</p>
            <p v-else-if="!opponents.length">Соперников пока нет.</p>
            <div v-else class="arena-board__challengers">
              <article v-for="foe in opponents" :key="foe.inventory_id" class="arena-board__opponent">
                <PetFigure :species="foe.species" :traits="foe.traits" :size="62" :backdrop="false" flip />
                <div><strong>{{ foe.name }}</strong><small>{{ foe.owner?.username }} · {{ foe.level }} ур. · {{ ELEMENTS[foe.element]?.name }}</small><small v-if="matchup(foe)" class="arena-board__match" :class="matchup(foe).cls">{{ matchup(foe).text }}</small></div>
                <button type="button" :disabled="!arena.fights_left || !!busy" @click="challenge(foe)">В бой</button>
              </article>
            </div>
          </section>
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
</style>
