<script setup>
import MountainJourney from '@/components/core/MountainJourney.vue'
import { computed, onMounted, onUnmounted, onUpdated, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { useWindowVirtualizer } from '@tanstack/vue-virtual'
import { playersApi } from '@/services/players/players.js'
import { userLink } from '@/utils/links.js'
import { rankShort, rankLabel, rankColor, scoreOf } from '@/utils/playerStyling.js'
import ClanRanking from '@/components/clan/ClanRanking.vue'
import RankingPlayerVisual from '@/components/players/RankingPlayerVisual.vue'
import UserName from '@/components/players/UserName.vue'
import RankingSources from '@/components/players/RankingSources.vue'

const mode = ref('overall'), search = ref(''), query = ref('')
const players = ref([]), loading = ref(true), loadingMore = ref(false), error = ref('')
const cursor = ref(null), hasMore = ref(false)
const modes = [{ value:'overall',label:'Общий рейтинг' },{ value:'pvp',label:'PvP' },{ value:'bedwars',label:'BedWars' },{ value:'bridge',label:'Бридж' },{ value:'clans',label:'Кланы' }]
let version = 0, searchTimer
const isSearching = computed(() => Boolean(query.value))
const listElement = ref(null), listOffset = ref(0)
const rowVirtualizer = useWindowVirtualizer(computed(() => ({
  count: players.value.length,
  estimateSize: () => 150,
  overscan: 6,
  getItemKey: index => players.value[index]?.id ?? index,
  scrollMargin: listOffset.value,
  initialRect: { width: window.innerWidth, height: window.innerHeight },
  measureElement: element => element.getBoundingClientRect().height || 150,
})))
const virtualRows = computed(() => rowVirtualizer.value.getVirtualItems())
const virtualPlayers = computed(() => virtualRows.value.map(row => ({ row, player: players.value[row.index] })).filter(item => item.player))
const virtualHeight = computed(() => rowVirtualizer.value.getTotalSize())
function updateListOffset() {
  if (listElement.value) listOffset.value = listElement.value.getBoundingClientRect().top + window.scrollY
}
function measureRow(element) { rowVirtualizer.value.measureElement(element) }
watch([() => virtualRows.value.at(-1)?.index, hasMore, loading, loadingMore], () => {
  if (!error.value && !loading.value && !loadingMore.value && hasMore.value &&
      (virtualRows.value.at(-1)?.index ?? -1) >= players.value.length - 7) loadMore()
})
onUpdated(updateListOffset)

async function load() {
  const request = ++version
  const top = listElement.value?.getBoundingClientRect().top
  if (top !== undefined && top < 100) window.scrollTo({ top: Math.max(0, window.scrollY + top - 100), behavior: 'instant' })
  rowVirtualizer.value.measure()
  players.value = []; cursor.value = null; hasMore.value = false; error.value = ''; loadingMore.value = false
  if (mode.value === 'clans') { loading.value = false; return }
  loading.value = true
  try {
    const data = await playersApi.ranking({ mode:mode.value,limit:30,...(query.value ? { search:query.value } : {}) })
    if (request !== version) return
    players.value = data.data ?? []; cursor.value = data.next_cursor; hasMore.value = Boolean(data.has_more)
  } catch { if (request === version) error.value = 'Не удалось загрузить рейтинг.' }
  finally { if (request === version) loading.value = false }
}
async function loadMore() {
  if (loading.value || loadingMore.value || !hasMore.value || !cursor.value) return
  const request = version
  loadingMore.value = true; error.value = ''
  try {
    const data = await playersApi.ranking({ mode:mode.value,limit:30,cursor:cursor.value,...(query.value ? { search:query.value } : {}) })
    if (request !== version) return
    const known = new Set(players.value.map(p=>p.id))
    players.value.push(...(data.data ?? []).filter(p=>!known.has(p.id)))
    cursor.value = data.next_cursor; hasMore.value = Boolean(data.has_more)
  } catch { if (request === version) error.value = 'Не удалось загрузить следующих игроков.' }
  finally { if (request === version) loadingMore.value = false }
}
watch(search, value => { clearTimeout(searchTimer); searchTimer = setTimeout(()=>{ query.value=value.trim() },300) })
watch([mode, query], load)
onMounted(() => { updateListOffset(); window.addEventListener('resize', updateListOffset); load() })
onUnmounted(()=>{ ++version; clearTimeout(searchTimer); window.removeEventListener('resize', updateListOffset) })
</script>

<template>
  <div class="rating-page">
    <MountainJourney />
    <header class="rating-head">
      <div><span class="rating-eyebrow">ИГРОКИ APEX</span><h1>Рейтинг<span>.</span></h1></div>
      <RouterLink to="/?tierTest=1" class="rating-apply">Пройти тир-тест ↗</RouterLink>
    </header>
    <nav class="rating-modes" aria-label="Режим рейтинга">
      <button v-for="item in modes" :key="item.value" type="button" :aria-pressed="mode===item.value" @click="mode=item.value">{{ item.label }}</button>
    </nav>
    <ClanRanking v-if="mode==='clans'" />
    <template v-else>
      <div class="rating-tools">
        <label><svg class="rating-search-icon" width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 4 4"/></svg><span class="sr-only">Поиск игрока</span><input v-model="search" type="search" maxlength="100" placeholder="Поиск по нику" /></label>
        <RouterLink to="/rules#rating">Как считается рейтинг ↗</RouterLink>
      </div>
      <div class="rating-labels" aria-hidden="true"><span>Место</span><span></span><span>Игрок</span><span>Клан</span><span>Ранг</span><span>Очки</span><span></span></div>
      <div v-if="loading" class="rating-state" role="status">Загружаем рейтинг…</div>
      <div v-else-if="!players.length && !error" class="rating-state">{{ isSearching ? 'Игроки не найдены.' : 'В этом режиме пока нет результатов.' }}</div>
      <div ref="listElement" class="rating-list" :aria-busy="loading || loadingMore" :style="{ height: `${virtualHeight}px` }">
        <div v-for="{row, player: p} in virtualPlayers" :key="row.key" :ref="measureRow" :data-index="row.index" class="rating-virtual-item" :style="{ transform: `translateY(${row.start - listOffset}px)` }">
        <RouterLink :to="userLink(p)" class="rating-row" :data-place="p.position" :aria-label="`${p.username}, место ${p.position ?? 'не указано'}`">
          <span class="rating-place">{{ p.position ? String(p.position).padStart(2,'0') : '—' }}</span>
          <RankingPlayerVisual :player="p" />
          <span class="rating-player"><strong><UserName :user="p" clan-tag="" compact /> <span v-if="p.is_verified" class="rating-verified" aria-label="Подтверждён">✓</span></strong><small v-if="p.clan_tag">[{{ p.clan_tag }}]</small><RankingSources v-if="mode==='overall' && p.rating_breakdown" :rating="p.rating_breakdown" /></span>
          <span class="rating-clan">{{ p.clan_tag ? `[${p.clan_tag}]` : '—' }}</span>
          <span class="rating-tier" :style="{ color:rankColor(p) }" :title="rankLabel(p)">{{ rankShort(p) }}</span>
          <span class="rating-score">{{ Number(scoreOf(p)).toLocaleString('ru-RU') }}</span><span class="rating-arrow" aria-hidden="true">↗</span>
        </RouterLink>
        </div>
      </div>
      <div v-if="error" class="rating-state" role="alert">{{ error }} <button type="button" @click="players.length ? loadMore() : load()">Повторить</button></div>
      <div v-if="loadingMore" class="rating-loading-more" role="status">Загружаем игроков…</div>
    </template>
  </div>
</template>

<style scoped>
@import './PlayersView.css';
</style>
