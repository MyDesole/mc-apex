<script setup>
/**
 * Карта-мир: вся игровая механика на одной сцене. Постройки — это
 * механики; клик открывает дверь и ведёт внутрь: у каждого здания свой
 * интерьер (стены, пол, декор), а не вкладка. Выйти можно через дверь.
 * Питомцы игрока бродят по дорожке. Сводка для значков — GET /api/world.
 */
import { computed, defineAsyncComponent, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { api } from '@/services/core/api.js'
import { confirm as confirmDialog } from '@/utils/dialog.js'
import RoomInterior from '@/game/echo/RoomInterior.vue'
import PaintedWorldMap from '@/game/echo/PaintedWorldMap.vue'
import '@/game/gameKit.css'
import '@/game/battleSkin.css'
import '@/game/worldInteriors.css'
import '@/game/farmLive.css'
import '@/game/worldWorkshop.css'

const route = useRoute()
const router = useRouter()

const EchoHiddenQuarter = defineAsyncComponent(() => import('@/game/echo/EchoHiddenQuarter.vue'))
const EchoCampaign = defineAsyncComponent(() => import('@/game/echo/EchoCampaign.vue'))

const FarmView = defineAsyncComponent(() => import('@/views/pets/FarmView.vue'))
const HouseScene = defineAsyncComponent(() => import('@/game/HouseScene.vue'))
const ExpeditionScene = defineAsyncComponent(() => import('@/game/ExpeditionScene.vue'))
const ArenaScene = defineAsyncComponent(() => import('@/game/ArenaScene.vue'))
const ForgeScene = defineAsyncComponent(() => import('@/game/ForgeScene.vue'))
const MuseumScene = defineAsyncComponent(() => import('@/game/MuseumScene.vue'))
const HallScene = defineAsyncComponent(() => import('@/game/HallScene.vue'))
const DungeonView = defineAsyncComponent(() => import('@/views/pets/DungeonView.vue'))
const MineScene = defineAsyncComponent(() => import('@/game/MineScene.vue'))
const TalentScene = defineAsyncComponent(() => import('@/game/TalentScene.vue'))
const QuestScene = defineAsyncComponent(() => import('@/game/QuestScene.vue'))
const RaidScene = defineAsyncComponent(() => import('@/game/RaidScene.vue'))
const LavkaScene = defineAsyncComponent(() => import('@/game/LavkaScene.vue'))
const MarketScene = defineAsyncComponent(() => import('@/game/MarketScene.vue'))
const AuctionView = defineAsyncComponent(() => import('@/views/shop/AuctionView.vue'))
const PetBag = defineAsyncComponent(() => import('@/components/pets/PetBag.vue'))

/**
 * Постройки. x, y — точка на земле (в процентах сцены), где здание стоит;
 * only — какая вкладка механики живёт внутри (остальные скрыты).
 */
/*
 * Две локации. Деревня — мирные занятия (фермы, шахта, экспедиции, торговля),
 * открыта всем. Цитадель — бои (подземелья, Разлом, арена, Академия, Кузница):
 * вход покупается один раз, а сервер отказывает в боевых действиях без него.
 */
const PLACES = [
  // Деревня, верхний ряд
  { loc: 'village', id: 'quests', name: 'Задания', kind: 'board', x: 15, y: 28, view: QuestScene, hint: 'Задания дня и недели, Жетоны удачи', badge: 'quests' },
  { loc: 'village', id: 'farm', name: 'Общая ферма', kind: 'barn', x: 37, y: 28, view: FarmView, props: { only: 'common' }, hint: 'Бронь и выкуп питомцев', badge: 'farm' },
  { loc: 'village', id: 'miner', name: 'Шахта', kind: 'mine', x: 61, y: 29, view: MineScene, hint: 'Копай руду, зарабатывай ApexCoin' },
  { loc: 'village', id: 'museum', name: 'Питомцедекс', kind: 'museum', x: 86, y: 29, view: MuseumScene, hint: 'Коллекция видов и окрасов' },
  { loc: 'village', id: 'hall', name: 'Доска почёта', kind: 'hall', x: 12, y: 58, view: HallScene, hint: 'Лучшие питомцы сервера' },
  { loc: 'village', id: 'to-citadel', name: 'Врата Цитадели', kind: 'castle', x: 50, y: 25, gate: 'citadel', hint: 'Вторая локация: бои, подземелья, рейд. Вход покупается один раз' },
  // Деревня, нижний ряд
  { loc: 'village', id: 'pets', name: 'Дом питомцев', kind: 'house', x: 63, y: 58, view: HouseScene, hint: 'Уход, уровни, перки и трюки' },
  { loc: 'village', id: 'personal', name: 'Личная ферма', kind: 'gate', x: 87, y: 58, view: FarmView, props: { only: 'personal' }, hint: 'Грядки, Кладовка и горн', badge: 'personal' },
  { loc: 'village', id: 'expeditions', name: 'Экспедиции', kind: 'camp', x: 21, y: 92, view: ExpeditionScene, hint: 'Поход за монетами и ключами', badge: 'expeditions' },
  { loc: 'village', id: 'auction', name: 'Аукцион', kind: 'stall', x: 49, y: 93, view: AuctionView, hint: 'Торги питомцами' },
  { loc: 'village', id: 'lavka', name: 'Лавка', kind: 'lavka', x: 75, y: 93, view: LavkaScene, hint: 'Привилегии за Рубли, вещи за Осколки и ApexCoin' },
  // Цитадель, верхний ряд
  { loc: 'citadel', id: 'dungeon', name: 'Подземелья', kind: 'dungeon', x: 16, y: 44, view: DungeonView, hint: 'Отряд, боссы и добыча', badge: 'dungeon' },
  { loc: 'citadel', id: 'raid', name: 'Разлом', kind: 'rift', x: 38, y: 44, view: RaidScene, hint: 'Рейд на группу в 18:00 и 22:00' },
  { loc: 'citadel', id: 'arena', name: 'Арена', kind: 'arena', x: 61, y: 44, view: ArenaScene, hint: 'Пошаговые бои питомцев' },
  { loc: 'citadel', id: 'academy', name: 'Академия', kind: 'academy', x: 83, y: 44, view: TalentScene, props: { beta: true }, hint: 'Таланты питомцев: ярость, бастион, дух, стихия', badge: 'talents' },
  // Цитадель, нижний ряд
  { loc: 'citadel', id: 'gear', name: 'Кузница', kind: 'forge', x: 15, y: 78, view: ForgeScene, hint: 'Снаряжение питомцев' },
  { loc: 'citadel', id: 'bag', name: 'Склад питомцев', kind: 'store', x: 38, y: 78, view: PetBag, hint: 'Инвентарь питомцев: снаряжение, материалы, ключи' },
  { loc: 'citadel', id: 'market', name: 'Рынок', kind: 'market', x: 61, y: 78, view: MarketScene, hint: 'Продать и купить материалы и снаряжение' },
  { loc: 'citadel', id: 'to-village', name: 'Дорога в Деревню', kind: 'signpost', x: 84, y: 84, gate: 'village', hint: 'Вернуться в мирную Деревню' },
]

const world = ref(null)
const storyWorld = ref({ quests: [], ending: null, encounters: [], village: [] })
const storyController = ref(null)
const storyHUD=ref({visible:false,expanded:false,desktop:false})
const talkVisual=ref({active:false})
const interiorBusy=ref(false)
const guideTarget=ref(null)
const error = ref('')
const entering = ref(null)
let timer = null
let enterTimer = null

const openId = computed(() => (PLACES.some((p) => p.id === route.query.at && p.view) ? route.query.at : null))
const open = computed(() => PLACES.find((p) => p.id === openId.value) ?? null)
const requestedStation = computed(() => openId.value === 'quests' && route.query.activity === 'luck' ? 'luck' : null)

function updateWallet({ coins, tokens }) {
  if (world.value) world.value = { ...world.value, coins, tokens }
}

// Локация: открытое здание определяет её само, иначе берём из адреса
const loc = computed(() => open.value?.loc ?? (route.query.loc === 'quarter' ? 'quarter' : route.query.loc === 'citadel' ? 'citadel' : 'village'))
const places = computed(() => PLACES.filter((p) => p.loc === loc.value))
const citadelOpen = computed(() => !!world.value?.citadel?.unlocked)

const fmt = (n) => Number(n ?? 0).toLocaleString('ru-RU')

async function load() {
  try {
    world.value = await api.get('/world')
    error.value = ''
  } catch (e) {
    error.value = e.message || 'Не удалось загрузить карту.'
  }
}

const locQuery = (to) => (to === 'quarter' ? { loc: 'quarter' } : to === 'citadel' ? { loc: 'citadel' } : {})

/** Ворота между локациями: в Цитадель пускают после единоразовой покупки. */
async function travel(to) {
  if (to === 'citadel' && !citadelOpen.value) {
    const price = world.value?.citadel?.price ?? 0
    const ok = await confirmDialog(
      `Вход в Цитадель стоит ${fmt(price)} ApexCoin и покупается один раз. Там подземелья, рейд «Разлом», арена, Академия, Кузница, Склад и Рынок.`,
      { title: 'Вход в Цитадель', confirmText: 'Купить вход' },
    )
    if (!ok) return

    try {
      world.value = await api.post('/world/citadel')
      error.value = ''
    } catch (e) {
      error.value = e.message || 'Не удалось купить вход.'
      return
    }
  }

  await router.replace({ query: locQuery(to) })
  await nextTick()
  const arrival = to === 'citadel' ? 'to-village' : to === 'village' ? 'to-citadel' : null
  if (arrival) document.querySelector(`[data-world-place="${arrival}"]`)?.focus()
}

/** Открыть дверь и зайти: сначала дверь светится, потом сменяется интерьер. */
function enter(place) {
  guideTarget.value=null
  if (entering.value) return
  if (place.gate) return travel(place.gate)

  entering.value = place.id

  enterTimer = setTimeout(() => {
    entering.value = null
    router.replace({ query: { at: place.id, ...locQuery(place.loc) } })
  }, 420)
}

async function showStoryPath(id){
 const destination=PLACES.find(p=>p.id===id)
 if(!destination)return
 const target=destination.loc==='citadel'&&!citadelOpen.value?PLACES.find(p=>p.id==='to-citadel'):destination
 guideTarget.value=target.id
 await router.replace({query:locQuery(target.loc)})
 await nextTick()
 if(window.matchMedia('(max-width:760px)').matches)document.querySelector(`[data-world-place="${target.id}"]`)?.scrollIntoView({block:'center',inline:'center',behavior:window.matchMedia('(prefers-reduced-motion:reduce)').matches?'auto':'smooth'})
}
function storyNavigate(id) {
  if (id === 'quarter') return travel('quarter')
  const place = PLACES.find((p) => p.id === id)
  if (!place) return
  if (place.loc === 'citadel' && !citadelOpen.value) return travel('citadel')
  enter(place)
}

function leave() {
  router.replace({ query: locQuery(open.value?.loc) })
  // Вышли на улицу — значки могли измениться
  load()
}

// Ссылка прямо в боевое здание без купленного входа ведёт к воротам, а не внутрь
watch([open, world], () => {
  if (open.value?.loc === 'citadel' && world.value && !citadelOpen.value) {
    router.replace({ query: {} })
    error.value = 'Эта локация закрыта: купи вход у Врат Цитадели.'
  }
})


onMounted(() => {
  load()
  timer = setInterval(load, 60000)
})

onBeforeUnmount(() => {
  clearInterval(timer)
  clearTimeout(enterTimer)
})
</script>

<template>
  <div class="world" :class="{'has-story-sidebar':storyHUD.visible&&storyHUD.expanded&&storyHUD.desktop,'has-story-hud':storyHUD.visible,'is-story-conversation':talkVisual.active}">
    <EchoCampaign ref="storyController" :place="openId" :suspend-hud="Boolean(open) || interiorBusy" hide-launch @navigate="storyNavigate" @guide="showStoryPath" @hud-change="storyHUD=$event" @dialogue-change="talkVisual=$event" @world-change="storyWorld = { ...storyWorld, ...$event }" />
    <EchoHiddenQuarter v-if="loc === 'quarter'" :wallet="world" @leave="travel('village')" @updated="storyController?.refresh()"><template #settings><slot name="settings" /></template></EchoHiddenQuarter>
    <PaintedWorldMap v-else :key="loc" :loc="loc" :inert="open?true:null" :aria-hidden="open?'true':undefined" :places="places" :world="world" :story="storyWorld" :journal-ready="!!storyController" :target="guideTarget" :entering="entering" :error="error" @enter="enter" @clear="guideTarget=null" @open-journal="storyController?.openJournal()" @journal="storyController?.openVillageJournal($event)" @mill="storyController?.meet({kind:'mill'})" @quarter="travel('quarter')"><template #settings><slot name="settings" /></template></PaintedWorldMap>

    <!-- Интерьер здания: стены, пол, декор — вместо вкладки -->
    <transition name="room">
      <div v-if="open" class="room" :class="`room--${open.kind}`" role="dialog" :aria-label="open.name" @keydown.esc="leave">
        <div class="room__doors" aria-hidden="true"><i /><i /></div>

        <header class="room__top">
          <button type="button" class="room__exit" @click="leave"><span aria-hidden="true">←</span> {{ open.loc === 'citadel' ? 'Во двор' : 'На улицу' }}</button>
          <div class="room__sign">{{ open.name }}</div>
          <slot name="settings" />
          <div class="room__wallet">
            <span class="w-chip">₳ {{ fmt(world?.coins) }}</span>
            <span class="w-chip w-chip--ruble">₽ {{ fmt(world?.rubles) }}</span>
          </div>
        </header>


        <div class="room__body">
          <RoomInterior :place="open" :requested-station="requestedStation" :encounters="storyWorld.encounters" :talk="talkVisual" @workspace-change="interiorBusy=$event" @journal="storyController?.openJournal()" @meet="storyController?.meet($event)"><component :is="open.view" :key="open.id" v-bind="open.props" @wallet-change="updateWallet" /></RoomInterior>
        </div>

        <div class="room__floor" aria-hidden="true" />
      </div>
    </transition>
  </div>
</template>

<style scoped>
@import "./WorldView.css";
@import "../../game/echo/gameWorld.css";
</style>
