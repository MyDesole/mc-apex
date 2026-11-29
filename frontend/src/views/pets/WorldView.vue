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
import PetFigure from '@/components/pets/PetFigure.vue'
import PixelSprite from '@/components/shop/PixelSprite.vue'
import EchoVillage from '@/game/echo/EchoVillage.vue'
import '@/game/gameKit.css'
import '@/game/battleSkin.css'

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
  { loc: 'village', id: 'quests', name: 'Задания', kind: 'board', x: 8, y: 60, view: QuestScene, hint: 'Задания дня и недели, Жетоны удачи', badge: 'quests' },
  { loc: 'village', id: 'farm', name: 'Общая ферма', kind: 'barn', x: 24, y: 60, view: FarmView, props: { only: 'common' }, hint: 'Бронь и выкуп питомцев', badge: 'farm' },
  { loc: 'village', id: 'miner', name: 'Шахта', kind: 'mine', x: 40, y: 60, view: MineScene, hint: 'Копай руду, зарабатывай ApexCoin' },
  { loc: 'village', id: 'museum', name: 'Питомцедекс', kind: 'museum', x: 56, y: 60, view: MuseumScene, hint: 'Коллекция видов и окрасов' },
  { loc: 'village', id: 'hall', name: 'Доска почёта', kind: 'hall', x: 72, y: 60, view: HallScene, hint: 'Лучшие питомцы сервера' },
  { loc: 'village', id: 'to-citadel', name: 'Врата Цитадели', kind: 'castle', x: 88, y: 60, gate: 'citadel', hint: 'Вторая локация: бои, подземелья, рейд. Вход покупается один раз' },
  // Деревня, нижний ряд
  { loc: 'village', id: 'pets', name: 'Дом питомцев', kind: 'house', x: 10, y: 92, view: HouseScene, hint: 'Уход, уровни, перки и трюки' },
  { loc: 'village', id: 'personal', name: 'Личная ферма', kind: 'gate', x: 29, y: 92, view: FarmView, props: { only: 'personal' }, hint: 'Грядки, Кладовка и горн', badge: 'personal' },
  { loc: 'village', id: 'expeditions', name: 'Экспедиции', kind: 'camp', x: 48, y: 92, view: ExpeditionScene, hint: 'Поход за монетами и ключами', badge: 'expeditions' },
  { loc: 'village', id: 'auction', name: 'Аукцион', kind: 'stall', x: 67, y: 92, view: AuctionView, hint: 'Торги питомцами' },
  { loc: 'village', id: 'lavka', name: 'Лавка', kind: 'lavka', x: 86, y: 92, view: LavkaScene, hint: 'Привилегии за Рубли, вещи за Осколки и ApexCoin' },
  // Цитадель, верхний ряд
  { loc: 'citadel', id: 'dungeon', name: 'Подземелья', kind: 'dungeon', x: 13, y: 62, view: DungeonView, hint: 'Отряд, боссы и добыча', badge: 'dungeon' },
  { loc: 'citadel', id: 'raid', name: 'Разлом', kind: 'rift', x: 38, y: 62, view: RaidScene, hint: 'Рейд на группу в 18:00 и 22:00' },
  { loc: 'citadel', id: 'arena', name: 'Арена', kind: 'arena', x: 63, y: 62, view: ArenaScene, hint: 'Пошаговые бои питомцев' },
  { loc: 'citadel', id: 'academy', name: 'Академия', kind: 'academy', x: 88, y: 62, view: TalentScene, hint: 'Таланты питомцев: ярость, бастион, дух, стихия', badge: 'talents' },
  // Цитадель, нижний ряд
  { loc: 'citadel', id: 'gear', name: 'Кузница', kind: 'forge', x: 13, y: 92, view: ForgeScene, hint: 'Снаряжение питомцев' },
  { loc: 'citadel', id: 'bag', name: 'Склад питомцев', kind: 'store', x: 38, y: 92, view: PetBag, hint: 'Инвентарь питомцев: снаряжение, материалы, ключи' },
  { loc: 'citadel', id: 'market', name: 'Рынок', kind: 'market', x: 63, y: 92, view: MarketScene, hint: 'Продать и купить материалы и снаряжение' },
  { loc: 'citadel', id: 'to-village', name: 'Дорога в Деревню', kind: 'signpost', x: 88, y: 92, gate: 'village', hint: 'Вернуться в мирную Деревню' },
]

/** Декор Деревни: деревья, кусты, цветы. Координаты — проценты сцены, стоит основанием на точке. */
const TREES = [[2, 47], [11, 45], [20, 43], [31, 46], [42, 44], [57, 45], [69, 43], [82, 46], [96, 44], [2, 79], [98, 80]]
const BUSHES = [[16, 61], [32, 60], [48, 61], [64, 60], [80, 61], [14, 93], [28, 94], [42, 93], [56, 94], [70, 93], [84, 94]]
const FLOWERS = Array.from({ length: 36 }, (_, i) => [(i * 29.7 + 7) % 98 + 1, 66 + ((i * 13) % 5) * 0.4 + (i % 2 ? 8 : 0), i % 4])
const LAMPS = [[7, 72], [21, 72], [35, 72], [49, 72], [63, 72], [77, 72], [91, 72]]
const BIRDS = [[12, 14, 0], [48, 9, 7], [75, 18, 14]]
const BUTTERFLIES = [[18, 66], [44, 80], [70, 64], [88, 82]]

/** Декор Цитадели: колонны, факелы, знамёна и тлеющие угли. */
const PILLARS = [[4, 58], [35, 58], [65, 58], [96, 58], [4, 90], [35, 90], [65, 90], [96, 90]]
const TORCHES = [[12, 70], [28, 70], [43, 70], [58, 70], [73, 70], [88, 70]]
const BANNERS = [[10, 52], [34, 52], [66, 52], [90, 52]]
const EMBERS = Array.from({ length: 18 }, (_, i) => [(i * 37 + 5) % 96 + 2, 40 + ((i * 17) % 55), (i % 6) * -0.6])

const hour = ref(new Date().getHours())
const night = computed(() => hour.value >= 21 || hour.value < 6)
const dusk = computed(() => (hour.value >= 19 && hour.value < 21) || (hour.value >= 6 && hour.value < 8))
let clock = null

const world = ref(null)
const storyWorld = ref({ quests: [], ending: null, encounters: [], village: [] })
const storyController = ref(null)
const storyHUD=ref({visible:false,expanded:false,desktop:false})
const guideTarget=ref(null)
const routeGoal=computed(()=>PLACES.find(p=>p.id===guideTarget.value&&p.loc===loc.value))
const routePath=computed(()=>routeGoal.value?`M 50 74 L 50 70 L ${routeGoal.value.x} 70 L ${routeGoal.value.x} ${routeGoal.value.y-7}`:'')
const storyRemembered = computed(() => storyWorld.value.ending !== 'silence')
const error = ref('')
const entering = ref(null)
let timer = null
let enterTimer = null

const openId = computed(() => (PLACES.some((p) => p.id === route.query.at && p.view) ? route.query.at : null))
const open = computed(() => PLACES.find((p) => p.id === openId.value) ?? null)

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

  router.replace({ query: locQuery(to) })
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
 if(window.matchMedia('(max-width:760px)').matches)document.querySelector(`[data-world-place="${target.id}"]`)?.scrollIntoView({block:'center',behavior:window.matchMedia('(prefers-reduced-motion:reduce)').matches?'auto':'smooth'})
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

const badge = (place) => (place.badge ? (world.value?.badges?.[place.badge] ?? 0) : 0)
const locked = (place) => place.id === 'personal' && world.value && !world.value.personal_unlocked

// Мир занимает весь экран: прокрутку страницы убираем, пока он открыт
document.documentElement.style.overflow = 'hidden'

onMounted(() => {
  load()
  timer = setInterval(load, 60000)
  clock = setInterval(() => { hour.value = new Date().getHours() }, 60000)
})

onBeforeUnmount(() => {
  clearInterval(clock)
  document.documentElement.style.overflow = ''
  clearInterval(timer)
  clearTimeout(enterTimer)
})
</script>

<template>
  <div class="world" :class="{'has-story-sidebar':storyHUD.visible&&storyHUD.expanded&&storyHUD.desktop,'has-story-hud':storyHUD.visible}">
    <EchoCampaign ref="storyController" :place="openId" :hide-launch="loc === 'quarter'" @navigate="storyNavigate" @guide="showStoryPath" @hud-change="storyHUD=$event" @world-change="storyWorld = { ...storyWorld, ...$event }" />
    <EchoHiddenQuarter v-if="loc === 'quarter'" :wallet="world" @leave="travel('village')" @updated="storyController?.refresh()"/>
    <div v-else :key="loc" class="world__scene" :class="[`world__scene--${loc}`, { 'is-dim': open, 'is-entering': entering, 'is-night': night, 'is-dusk': dusk }]">
      <!-- Небо и холмы -->
      <div class="w-sky" aria-hidden="true">
        <i class="w-cloud w-cloud--a" /><i class="w-cloud w-cloud--b" /><i class="w-cloud w-cloud--c" />
        <i :class="night || loc === 'citadel' ? 'w-moon' : 'w-sun'" />
        <i v-for="n in 26" :key="`s${n}`" class="w-star" :style="{ left: (n * 37) % 100 + '%', top: (n * 53) % 34 + '%', animationDelay: (n % 5) * -0.7 + 's' }" />
        <template v-if="loc === 'village'">
          <i v-for="[x, y, d] in BIRDS" :key="`b${x}`" class="w-bird" :style="{ left: x + '%', top: y + '%', animationDelay: -d + 's' }" />
        </template>
      </div>
      <div class="w-hills" aria-hidden="true"><i /><i /><i /></div>
      <div class="w-ground" aria-hidden="true"><i class="w-path w-path--a" /><i class="w-path w-path--b" /></div>

      <div v-if="loc === 'village' && (storyWorld.quests.length || storyWorld.ending)" class="w-story-landmarks" aria-label="Изменения деревни">
        <button v-if="storyWorld.quests.includes('mill')" type="button" :aria-label="storyWorld.ending === 'departure' ? 'Прочитать письмо Эхо' : storyWorld.ending === 'keeper' ? 'Навестить Эхо на посту' : storyWorld.ending === 'silence' ? 'Посидеть рядом с горностаем' : 'Зайти к Эхо на мельницу'" @click="storyController?.meet({ kind: 'mill' })" class="w-story-mill" :title="storyRemembered ? 'Мельница восстановлена вместе с Эхо' : 'Старая мельница'"><i class="w-story-mill__tower" /><i class="w-story-mill__sails" /><span>Мельница</span></button>
        <div v-if="storyRemembered" class="w-story-notes"><span v-if="storyWorld.quests.includes('tessa')">Приют Элины открыт</span><span v-if="storyWorld.quests.includes('naya')">Карта старых дорог восстановлена</span><span v-if="storyWorld.quests.includes('ivar')">Комната памяти открыта</span><span v-if="storyWorld.ending">Архив переходов открыт</span></div>
      </div>
      <EchoVillage v-if="loc === 'village'" :places="storyWorld.village" @journal="storyController?.openVillageJournal($event)"/>
      <button v-if="loc === 'village' && storyWorld.secret_location?.unlocked" type="button" class="w-quarter-entry" @click="travel('quarter')"><svg viewBox="0 0 90 65" aria-hidden="true"><path d="M9 58V25l12-13h48l12 13v33z" fill="#526e75"/><path d="M27 58V31a18 18 0 0 1 36 0v27" fill="#142f42"/><path d="M5 58h80" stroke="#91a899" stroke-width="6"/><path d="M33 32v26m12-32v32m12-26v26" stroke="#859e9b" stroke-width="3"/><path d="m15 8 11-4 9 4" fill="none" stroke="#b7b08d" stroke-width="3"/></svg><span>Спуск у водохранилища</span><small>{{storyWorld.secret_location.completed?'Вернуться в квартал':'Найдено по старой почте'}}</small></button>
      <!-- Декор Деревни: растёт и живёт сам по себе -->
      <div v-if="loc === 'village'" class="w-decor" aria-hidden="true">
        <i v-for="[x, y, k] in FLOWERS" :key="`f${x}`" class="w-flower" :class="`w-flower--${k}`" :style="{ left: x + '%', top: y + '%' }" />
        <i v-for="[x, y] in BUSHES" :key="`h${x}${y}`" class="w-bush" :style="{ left: x + '%', top: y + '%' }" />
        <i v-for="[x, y] in TREES" :key="`t${x}${y}`" class="w-tree" :style="{ left: x + '%', top: y + '%', '--s': 0.85 + ((x * 7) % 5) / 10 }"><b /></i>
        <i v-for="[x, y] in LAMPS" :key="`l${x}`" class="w-lamp" :style="{ left: x + '%', top: y + '%' }" />
        <i v-for="[x, y] in BUTTERFLIES" :key="`p${x}`" class="w-fly" :style="{ left: x + '%', top: y + '%', animationDelay: -x / 10 + 's' }" />
        <div class="w-river"><i class="w-bridge" /></div>
      </div>

      <!-- Декор Цитадели: колонны, факелы, знамёна, угли, лава внизу -->
      <div v-else class="w-decor" aria-hidden="true">
        <i v-for="[x, y] in PILLARS" :key="`c${x}${y}`" class="w-pillar" :style="{ left: x + '%', top: y + '%' }" />
        <i v-for="[x, y] in BANNERS" :key="`n${x}`" class="w-banner" :style="{ left: x + '%', top: y + '%' }" />
        <i v-for="[x, y] in TORCHES" :key="`o${x}`" class="w-torchpost" :style="{ left: x + '%', top: y + '%' }" />
        <i v-for="[x, y, d] in EMBERS" :key="`e${x}${y}`" class="w-ember" :style="{ left: x + '%', top: y + '%', animationDelay: d + 's' }" />
        <div class="w-lava" />
      </div>
      <div class="w-dark" aria-hidden="true" />

      <!-- HUD -->
      <header class="w-hud">
        <div class="w-title">
          <PixelSprite sprite="paw" :size="22" />
          <h1>Мир APEX</h1>
          <span class="w-loc">{{ loc === 'citadel' ? 'Цитадель' : 'Деревня' }}</span>
        </div>
        <div class="w-wallet">
          <span class="w-chip" title="ApexCoin">₳ {{ fmt(world?.coins) }}</span>
          <span class="w-chip w-chip--ruble" title="Рубли: падают только в Рублёвых копях, тратятся на ускорения и привилегии. Не передаются.">₽ {{ fmt(world?.rubles) }}</span>
          <span class="w-chip" title="Жетоны удачи: дают задания, нужны для сундуков и колеса удачи">Жетоны {{ fmt(world?.tokens) }}</span>
        </div>
      </header>

      <p v-if="error" class="w-error">{{ error }}</p>

      <svg v-if="routeGoal" class="w-story-route" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true"><path :d="routePath"/><circle :cx="routeGoal.x" :cy="routeGoal.y-7" r="1.2"/></svg>
      <div v-if="routeGoal" class="w-story-guide" role="status"><span>Следующая остановка: <b>{{routeGoal.name}}</b></span><button type="button" @click="guideTarget=null">Убрать маршрут</button></div>
      <!-- Постройки: стоят на земле, дверь открывается при входе -->
      <button
          v-for="place in places"
          :key="place.id"
          :data-world-place="place.id"
          type="button"
          class="bld"
          :class="[`bld--${place.kind}`, { 'is-locked': locked(place), 'is-entering': entering === place.id, 'is-story-target':guideTarget===place.id }]"
          :style="{ left: place.x + '%', top: place.y + '%' }"
          :title="place.hint"
          @click="enter(place)"
      >
        <span class="bld__art" aria-hidden="true"><i class="bld__roof" /><i class="bld__wall" /><i class="bld__door" /><i class="bld__deco" /></span>
        <i v-if="guideTarget===place.id" class="bld__quest-pin" aria-label="Цель сюжетной задачи"/>
        <span class="bld__name">{{ place.name }}</span>
        <b v-if="badge(place) > 0" class="bld__badge">{{ badge(place) }}</b>
      </button>

      <!-- Питомцы бродят по дорожке -->
      <div class="w-herd" aria-hidden="true">
        <span v-for="(pet, i) in world?.pets ?? []" :key="pet.inventory_id" class="w-walker" :style="{ '--i': i }">
          <PetFigure :species="pet.species" :traits="pet.traits" :size="40" />
        </span>
      </div>

      <p v-if="loc === 'village'" class="w-legend">Деревня: фермы, шахта, экспедиции, аукцион и Лавка. Бои, Рынок и Склад ждут за Вратами Цитадели. ₳ — ApexCoin, ₽ — Рубли из Рублёвых копей.</p>
      <p v-else class="w-legend">Цитадель: подземелья, рейд, арена, Академия, Кузница, Склад и Рынок. Мирные дела остались в Деревне.</p>
    </div>

    <!-- Интерьер здания: стены, пол, декор — вместо вкладки -->
    <transition name="room">
      <div v-if="open" class="room" :class="`room--${open.kind}`" role="dialog" :aria-label="open.name" @keydown.esc="leave">
        <div class="room__doors" aria-hidden="true"><i /><i /></div>

        <header class="room__top">
          <button type="button" class="room__exit" @click="leave"><span aria-hidden="true">←</span> {{ open.loc === 'citadel' ? 'Во двор' : 'На улицу' }}</button>
          <div class="room__sign">{{ open.name }}</div>
          <div class="room__wallet">
            <span class="w-chip">₳ {{ fmt(world?.coins) }}</span>
            <span class="w-chip w-chip--ruble">₽ {{ fmt(world?.rubles) }}</span>
          </div>
        </header>

        <div class="room__wall" aria-hidden="true"><i v-for="n in 6" :key="n" /></div>

        <div class="room__body">
          <div v-if="storyWorld.encounters?.length" class="w-story-residents" aria-label="Сюжетные встречи здесь"><button v-for="person in storyWorld.encounters" :key="`${person.kind}-${person.key}`" type="button" @click="storyController?.meet(person)"><PixelSprite :sprite="person.portrait === 'echo' ? 'echo' : `echo-npc-${person.portrait}`" :size="38" /><span><b>{{ person.npc }}</b><small>{{ person.title }}</small></span><i>{{ person.ready ? 'Поговорить' : 'Узнать задачу' }}</i></button></div>
          <component :is="open.view" :key="open.id" v-bind="open.props" />
        </div>

        <div class="room__floor" aria-hidden="true" />
      </div>
    </transition>
  </div>
</template>

<style scoped>
@import "./WorldView.css";
</style>
