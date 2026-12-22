<template>
<section class="clans-page clan-expedition">
<header class="ce-head"><div><span class="ce-eyebrow">КОМАНДЫ APEX</span><h1>Кланы<span>.</span></h1><p>Найди свою команду.</p></div><MountainJourney /></header>
<ClanInvitesBanner />
<div class="ce-controls"><label><input v-model="filters.search" type="search" placeholder="Название или тег клана" aria-label="Поиск клана" /></label><button @click="gallery=true" type="button">Гербы <b>24</b></button><RouterLink to="/clans/create">+ Создать клан</RouterLink></div>
<div class="ce-filters"><select v-model="filters.sort" aria-label="Сортировка кланов"><option v-for="s in SORTS" :key="s.value" :value="s.value">{{ s.label }}</option></select><label><input v-model="filters.open" type="checkbox" /> Открытый набор</label><label><input v-model="filters.has_slots" type="checkbox" /> Есть места</label><button v-if="isFiltered" @click="resetFilters">Сбросить</button></div>
<p v-if="error" role="alert" class="ce-state">{{ error }} <button @click="loadClans">Повторить</button></p>
<p v-else-if="loading" role="status" class="ce-state">Загрузка кланов…</p>
<template v-else>
<div class="ce-labels"><span>Место</span><span></span><span>Клан</span><span>Участники</span><span>Герб</span><span>Сила</span><span></span></div>
<div class="ce-table">
<article v-for="clan in clans" :key="clan.id" class="ce-row couture-surface" :class="lighting(clan).class" :data-place="clan.position" :style="{'--clan':accent(clan),'--clan-color':lighting(clan).style?.['--hl-color'],...lighting(clan).style}"><ClanCoutureDecor :cosmetics="clan.style?.cosmetics" compact />
<div v-if="lighting(clan).color" class="clan-effect" aria-hidden="true"><div class="clan-effect-bg"/><div class="clan-effect-glow"/><div class="clan-effect-shimmer"/></div><div class="ce-main"><span class="ce-place">{{ String(clan.position).padStart(2,'0') }}</span><RouterLink :to="isMine(clan)?'/my-clan':`/clans/${clan.id}`" class="ce-logo"><img v-if="clan.avatar_url" :src="clan.avatar_url" :alt="clan.name" loading="lazy" /><span v-else>{{ clan.tag?.slice(0,2) }}</span></RouterLink>
<RouterLink class="ce-identity" :to="isMine(clan)?'/my-clan':`/clans/${clan.id}`"><span class="ce-tag" :style="{color:clan.style?.tag_color || accent(clan)}">[{{ clan.tag }}]<i v-if="isMine(clan)">Мой клан</i></span><strong>{{ clan.name }}</strong><small>{{ clan.is_open?'Открытый набор':'По приглашению' }}</small></RouterLink>
<button type="button" class="ce-members" :aria-label="`Показать состав ${clan.name}`" :aria-expanded="expanded===clan.id" @click="toggle(clan)"><span v-for="m in (clan.members||[]).slice(0,5)" :key="m.id" class="ce-brick" :title="m.username"><PlayerHead :user="m" :size="28" /></span><span v-if="clan.members_count>5" class="ce-more">+{{ clan.members_count-5 }}</span><span v-if="!clan.members?.length" class="ce-muted">Состав пуст</span></button>
<span class="ce-crest"><ClanCrest :effect="clan.style?.cosmetics?.crest_effect" :emblem="clan.style?.emblem?.key" :size="43" /></span><strong class="ce-power">{{ clan.power }}</strong><button type="button" class="ce-expand" :aria-expanded="expanded===clan.id" :aria-label="`Состав ${clan.name}`" @click="toggle(clan)"><span :class="{'is-open':expanded===clan.id}">⌄</span></button>
</div>
<section v-if="expanded===clan.id" class="ce-details" :aria-label="`Участники ${clan.name}`"><div class="ce-facts"><span><small>Глава клана</small><b>{{ clan.leader?.username || '—' }}</b></span><span><small>Уровень</small><b>{{ clan.level }}</b></span><span><small>Клановые войны</small><b>{{ clan.wins }} побед · {{ clan.losses }} поражений</b></span><RouterLink :to="isMine(clan)?'/my-clan':`/clans/${clan.id}`">Страница клана</RouterLink></div><p v-if="clan.style?.motto" class="ce-motto">{{ clan.style.motto }}</p><div class="ce-roster"><RouterLink v-for="m in clan.members" :key="m.id" :to="`/user/${m.username}`" :data-role="m.role"><PlayerHead :user="m" :size="32" /><span><strong>{{ m.username }}</strong><small>{{ roles[m.role] || 'Участник' }}</small></span></RouterLink></div></section>
</article>
<p v-if="!clans.length" class="ce-state">{{ isFiltered?'Кланы не найдены':'Кланов пока нет' }}</p>
</div><button v-if="hasMore" class="ce-load" :disabled="loadingMore" @click="loadMore">{{ loadingMore?'Загрузка…':'Показать ещё' }}</button>
</template>
<dialog ref="galleryDialog" @cancel="gallery=false" class="ce-gallery" aria-modal="true" aria-labelledby="crest-title" @click.self="gallery=false"><div class="ce-gallery-panel"><header><div><span class="ce-eyebrow">КОЛЛЕКЦИЯ APEX</span><h2 id="crest-title">Гербы кланов</h2></div><button autofocus @click="gallery=false" aria-label="Закрыть">×</button></header><p>Выбрать герб можно в оформлении своего клана. Новые варианты открываются с уровнем.</p><div class="ce-crest-grid"><div v-for="crest in crestAtlas.sprites" :key="crest.key"><ClanCrest :emblem="crest.key" :size="64" /><span>{{ crest.title }}</span></div></div><RouterLink to="/my-clan" @click="gallery=false">Оформить свой клан</RouterLink></div></dialog>
</section>
</template>
<script setup>
import ClanCoutureDecor from '@/components/clan/ClanCoutureDecor.vue'
import { notifyError } from '@/utils/toast.js'
import { computed, onMounted, onUnmounted, nextTick, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { clansApi } from '@/services/clan/clans.js'
import ClanInvitesBanner from '@/components/clan/ClanInvitesBanner.vue'
import ClanCrest from '@/components/clan/ClanCrest.vue'
import PlayerHead from '@/components/players/PlayerHead.vue'
import MountainJourney from '@/components/core/MountainJourney.vue'
import crestAtlas from '@/data/clanCrests.json'
import { highlightStyle } from '@/data/clan/clanHighlight.js'

const router = useRouter()
const route = useRoute()

const clans = ref([])
const loading = ref(false)
const loadingMore = ref(false)
const error = ref('')
const page = ref(1)
const lastPage = ref(1)
const total = ref(0)

/*
 * ============================================================
 * ФИЛЬТРЫ
 * ============================================================
 *
 * Хранятся в адресе (?sort=wins&open=1): ссылкой можно поделиться,
 * а «назад» из клана возвращает к той же выдаче.
 */

const SORTS = [
  { value: 'power', label: 'По силе' },
  { value: 'rating', label: 'По рейтингу игроков' },
  { value: 'members', label: 'По составу' },
  { value: 'wins', label: 'По победам' },
  { value: 'winrate', label: 'По винрейту' },
  { value: 'new', label: 'Новые' },
]

const DEFAULTS = { search: '', sort: 'power', open: false, has_slots: false }

const filters = reactive({
  search: String(route.query.search ?? ''),
  sort: SORTS.some((s) => s.value === route.query.sort) ? route.query.sort : 'power',
  open: route.query.open === '1',
  has_slots: route.query.has_slots === '1',
})

const isFiltered = computed(() =>
    filters.search.trim() !== '' || filters.open || filters.has_slots,
)

const hasMore = computed(() => page.value < lastPage.value)

function queryParams(pageNumber) {
  const params = { page: pageNumber, sort: filters.sort }

  if (filters.search.trim()) params.search = filters.search.trim()
  if (filters.open) params.open = 1
  if (filters.has_slots) params.has_slots = 1

  return params
}

function syncUrl() {
  const query = {}

  if (filters.search.trim()) query.search = filters.search.trim()
  if (filters.sort !== DEFAULTS.sort) query.sort = filters.sort
  if (filters.open) query.open = '1'
  if (filters.has_slots) query.has_slots = '1'

  router.replace({ query })
}

function resetFilters() {
  Object.assign(filters, { ...DEFAULTS, sort: filters.sort })
}

function plural(n, [one, few, many]) {
  const mod10 = n % 10
  const mod100 = n % 100

  if (mod10 === 1 && mod100 !== 11) return one
  if (mod10 >= 2 && mod10 <= 4 && (mod100 < 10 || mod100 >= 20)) return few

  return many
}

// Поиск — с задержкой, чтобы не дёргать сервер на каждую букву
let searchTimer = null

watch(() => filters.search, () => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    syncUrl()
    loadClans()
  }, 300)
})

watch(() => [filters.sort, filters.open, filters.has_slots], () => {
  syncUrl()
  loadClans()
})

/*
 * ============================================================
 * ЭФФЕКТЫ ПОДСВЕТКИ
 * ============================================================
 *
 * Ключи совпадают с effect_value предметов магазина
 * и с App\Support\ClanHighlight на сервере.
 */

// Номер запроса: ответ на устаревший фильтр не должен перетереть новый
let requestId = 0

const loadClans = async () => {
  const id = ++requestId

  loading.value = true
  error.value = ''

  try {
    const response = await clansApi.list(queryParams(1))

    if (id !== requestId) return

    // response.data — массив кланов страницы, остальное — пагинация
    clans.value = response?.data || []
    page.value = response?.current_page ?? 1
    lastPage.value = response?.last_page ?? 1
    total.value = response?.total ?? clans.value.length
  } catch (err) {
    console.error('Failed to load clans:', err)

    error.value =
        err?.message ||
        'Не удалось загрузить кланы. Обновите страницу.'
  } finally {
    if (id === requestId) loading.value = false
  }
}

async function loadMore() {
  if (loadingMore.value || !hasMore.value) return

  loadingMore.value = true
  const id = requestId

  try {
    const response = await clansApi.list(queryParams(page.value + 1))

    if (id !== requestId) return

    const known = new Set(clans.value.map((c) => c.id))
    clans.value = [...clans.value, ...(response?.data || []).filter((c) => !known.has(c.id))]
    page.value = response?.current_page ?? page.value + 1
    lastPage.value = response?.last_page ?? lastPage.value
  } catch (err) {
    console.error('Failed to load more clans:', err)
    notifyError(err, 'Не удалось загрузить ещё кланы. Попробуйте ещё раз.')
  } finally {
    loadingMore.value = false
  }
}

onMounted(loadClans)

/*
 * ============================================================
 * NAVIGATION
 * ============================================================
 */

const isMine = (clan) => {
  if (!clan || clan.my_clan_id === null || clan.my_clan_id === undefined) {
    return false
  }

  return Number(clan.my_clan_id) === Number(clan.id)
}

const expanded=ref(null), gallery=ref(false), galleryDialog=ref(null)
watch(gallery,async value=>{await nextTick();if(value)galleryDialog.value?.showModal();else galleryDialog.value?.close()})
const roles={leader:'Глава клана',officer:'Офицер',member:'Участник'}
function toggle(clan){expanded.value=expanded.value===clan.id?null:clan.id}
function lighting(clan){return highlightStyle({...clan,is_highlighted:clan.is_highlighted && (!clan.highlight_until || Date.parse(clan.highlight_until)>Date.now())})}
function accent(clan){return clan.style?.theme?.from || clan.banner_color || '#9774c7'}
function esc(event){if(event.key==='Escape')gallery.value=false}
onMounted(()=>window.addEventListener('keydown',esc))
onUnmounted(()=>{++requestId;clearTimeout(searchTimer);window.removeEventListener('keydown',esc)})
</script>
<style scoped src="./ClansExpedition.css"></style>
