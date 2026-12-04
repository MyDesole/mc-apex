<script setup>
import MountainJourney from '@/components/core/MountainJourney.vue'
import { computed, defineAsyncComponent, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { homeApi } from '@/services/players/home.js'
import { tierTestsApi } from '@/services/tiers/tierTests.js'
import { notifyError } from '@/utils/toast.js'
import { userLink } from '@/utils/links.js'
import { rankColor, rankLabel, rankShort } from '@/utils/playerStyling.js'
import { tierColors } from '@/data/players/profileCustomization.js'
import { useAuthStore } from '@/stores/core/auth.js'
import UserName from '@/components/players/UserName.vue'
import HomeDashboard from '@/components/players/HomeDashboard.vue'
import HomeForumPanel from '@/components/players/HomeForumPanel.vue'
import HomeHonorCard from '@/components/players/HomeHonorCard.vue'

const TierTestForm = defineAsyncComponent(() => import('@/components/tiers/TierTestForm.vue'))
const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const loading = ref(true)
const loadError = ref(false)
const players = ref([])
const clans = ref([])
const news = ref([])
const showTest = ref(false)
const selectedMode = ref('pvp')
const openingTest = ref(false)
const activeTest = ref(null)
const serverCopied = ref(false)
const tiers = ['E', 'D', 'C', 'B', 'A', 'S']
const topPlayers = computed(() => players.value.slice(0, 5))
const topClans = computed(() => clans.value.slice(0, 3))
const visibleNews = computed(() => news.value.slice(0, 4))
const typeLabels = { news: 'Новость', update: 'Обновление', event: 'Событие', announcement: 'Анонс' }

async function loadHome() {
  loading.value = true
  loadError.value = false
  try {
    const data = await homeApi.index()
    players.value = data.players ?? []
    clans.value = data.clans ?? []
    news.value = data.news ?? []
  } catch { loadError.value = true }
  finally { loading.value = false }
}

async function openTest(mode = 'pvp') {
  selectedMode.value = mode === 'bedwars' ? 'bedwars' : 'pvp'
  if (!auth.initialized || openingTest.value) return
  if (!auth.isAuthenticated) return router.push({ name: 'login', query: { redirect: selectedMode.value === 'bedwars' ? '/?tierTest=1&mode=bedwars' : '/?tierTest=1' } })
  openingTest.value = true
  try {
    const data = await tierTestsApi.list()
    activeTest.value = (data.my_tests ?? []).find(test => ['pending', 'in_progress'].includes(test.status)) ?? null
    showTest.value = true
  } catch (error) { notifyError(error, 'Не удалось открыть заявку. Попробуй ещё раз.') }
  finally { openingTest.value = false }
}

function onTestCreated(test) { activeTest.value = test; auth.fetchMe() }
async function copyServer() {
  try { await navigator.clipboard.writeText('apexpvp.pro'); serverCopied.value = true }
  catch { serverCopied.value = false }
}
function formatDate(value) { return value ? new Date(value).toLocaleDateString('ru-RU', { day: 'numeric', month: 'long' }) : '' }
watch(() => [auth.initialized, auth.isAuthenticated, route.query.tierTest], async ([ready, signedIn, requested]) => {
  if (!ready || !signedIn || requested !== '1') return
  const mode = route.query.mode
  const query = { ...route.query }; delete query.tierTest; delete query.mode
  await router.replace({ path: '/', query })
  openTest(mode)
}, { immediate: true })
onMounted(loadHome)
</script>

<template>
  <div class="home">
    <MountainJourney />
    <section class="home-hero" aria-labelledby="home-title">
      <div class="home-hero__main">
      <h1 id="home-title">Тир-тесты<br> Minecraft 1.8</h1>
      <p class="home-hero__description"><strong>PvP и BedWars.</strong> Оценка навыков и рекомендации.</p>
      <div class="home-hero__actions">
        <button class="home-primary" type="button" :disabled="!auth.initialized || openingTest" @click="openTest">{{ openingTest ? 'Открываем заявку…' : 'Записаться на тир-тест' }} <span aria-hidden="true">↗</span></button>
        <RouterLink to="/players" class="home-text-link">Смотреть рейтинг <span aria-hidden="true">→</span></RouterLink>
      </div>
      <RouterLink to="/rules" class="home-tiers" aria-label="Узнать о тирах от E до S"><span v-for="tier in tiers" :key="tier" :style="{ color: tierColors[tier] }">{{ tier }}</span><small>Шкала тиров →</small></RouterLink>
      </div>
      <aside class="home-spotlight" aria-label="Лидер рейтинга">
        <template v-if="topPlayers.length">
          <div class="home-spotlight__head"><span>Лидер рейтинга</span><b aria-hidden="true">01</b></div>
          <RouterLink :to="userLink(topPlayers[0])" class="home-spotlight__player">
            <span class="home-spotlight__avatar"><img v-if="topPlayers[0].avatar_url" :src="topPlayers[0].avatar_url" :alt="topPlayers[0].username" decoding="async"><span v-else>{{ topPlayers[0].username?.charAt(0).toUpperCase() }}</span><b aria-hidden="true">1</b></span>
            <span class="home-spotlight__name"><UserName :user="topPlayers[0]" /></span>
          </RouterLink>
          <div class="home-spotlight__stats"><div><strong>{{ topPlayers[0].rating_points ?? 0 }}</strong><span>очков рейтинга</span></div><div><strong :style="{ color: rankColor(topPlayers[0]) }">{{ rankShort(topPlayers[0]) }}</strong><span>{{ rankLabel(topPlayers[0]) === rankShort(topPlayers[0]) ? 'ранг' : rankLabel(topPlayers[0]) }}</span></div></div>
          <RouterLink to="/players" class="home-spotlight__link">Весь рейтинг <span aria-hidden="true">↗</span></RouterLink>
        </template>
        <div v-else-if="loading" class="home-spotlight__loading" role="status">Загружаем рейтинг…</div>
        <template v-else><h2>Тир-тесты</h2><button class="home-primary" type="button" :disabled="!auth.initialized || openingTest" @click="openTest('pvp')">PvP →</button><button class="home-primary" type="button" :disabled="!auth.initialized || openingTest" @click="openTest('bedwars')">BedWars →</button></template>
      </aside>
    </section>
    <HomeDashboard v-if="auth.isAuthenticated" class="home-access" />
    <nav v-else class="home-guest-access" aria-label="Быстрый доступ"><RouterLink to="/players">Рейтинг игроков ↗</RouterLink><RouterLink to="/clans">Кланы ↗</RouterLink><RouterLink to="/duels">Режимы ↗</RouterLink><RouterLink to="/news">Новости ↗</RouterLink></nav>
    <section class="home-hall" aria-labelledby="ranking-title">
      <header class="home-hall__head"><div><h2 id="ranking-title">Топ игроков</h2></div><RouterLink to="/players" class="home-hall__all">Весь рейтинг <span aria-hidden="true">↗</span></RouterLink></header>
      <p v-if="loading" class="home-status" role="status">Загружаем рейтинг…</p>
      <div v-else-if="loadError" class="home-status" role="alert">Не удалось загрузить рейтинг. <button type="button" @click="loadHome">Повторить</button></div>
      <p v-else-if="!topPlayers.length" class="home-status">Рейтинг ещё формируется. Стань одним из первых.</p>
      <template v-else>
        <ol class="home-ranking home-hall__podium"><li v-for="(player, index) in topPlayers.slice(0, 3)" :key="player.id" :class="`home-hall__place--${index + 1}`"><HomeHonorCard :entry="player" :position="index + 1" /></li></ol>
        <ol v-if="topPlayers.length > 3" class="home-hall__runners" start="4"><li v-for="(player, index) in topPlayers.slice(3)" :key="player.id"><RouterLink :to="userLink(player)" class="home-rank-row"><span class="home-rank-row__position">{{ String(index + 4).padStart(2, '0') }}</span><span class="home-avatar"><img v-if="player.avatar_url" :src="player.avatar_url" :alt="player.username" loading="lazy" decoding="async"><span v-else>{{ player.username?.charAt(0) }}</span></span><span class="home-rank-row__name"><UserName :user="player" /></span><span class="home-rank-row__score">{{ player.rating_points ?? 0 }} <small>очк.</small></span><strong class="home-rank-row__tier" :style="{ color: rankColor(player) }" :title="rankLabel(player)">{{ rankShort(player) }}</strong></RouterLink></li></ol>
      </template>
      <div class="home-hall__invitation"><span>Получи тир и место в рейтинге.</span><button type="button" :disabled="!auth.initialized || openingTest" @click="openTest">Пройти тир-тест <span aria-hidden="true">→</span></button></div>
    </section>
    <section class="home-frontier">
      <div>
        <h2>Война за хребет</h2>
        <p>Совместные операции, борьба за районы и эксклюзивные призы недели.</p>
      </div>
      <RouterLink class="btn btn-primary" to="/frontier">Открыть кампанию</RouterLink>
    </section>
    <HomeForumPanel />
    <section v-if="topClans.length" class="home-hall home-hall--clans" aria-labelledby="clans-title"><header class="home-hall__head"><div><h2 id="clans-title">Топ кланов</h2></div><RouterLink to="/clans" class="home-hall__all">Все кланы <span aria-hidden="true">↗</span></RouterLink></header><ol class="home-hall__podium"><li v-for="(clan, index) in topClans" :key="clan.id" :class="`home-hall__place--${index + 1}`"><HomeHonorCard :entry="clan" :position="index + 1" clan /></li></ol><div class="home-hall__invitation"><span>Создай клан или вступи в существующий.</span><RouterLink to="/clans/create">Создать клан <span aria-hidden="true">→</span></RouterLink></div></section>
    <section v-if="visibleNews.length" class="home-news" aria-labelledby="news-title">
      <header class="home-section-head"><div><h2 id="news-title">Новости</h2></div><RouterLink to="/news">Все новости ↗</RouterLink></header>
      <div class="home-news__grid"><RouterLink v-for="(item, index) in visibleNews" :key="item.id" :to="`/news/${item.id}`" class="home-news-card" :class="{ 'home-news-card--featured': index === 0 }">
        <img v-if="item.cover_url" :src="item.cover_url" alt="" loading="lazy" decoding="async"><div><p class="home-news-card__meta"><span>{{ typeLabels[item.type] ?? 'Новость' }}</span><time :datetime="item.published_at ?? item.created_at">{{ formatDate(item.published_at ?? item.created_at) }}</time></p><h3>{{ item.title }}</h3></div>
      </RouterLink></div>
    </section>
    <div class="home-server"><span>Сервер: <RouterLink to="/duels">Дуэли, BedWars и FastBridge →</RouterLink></span><button type="button" @click="copyServer" aria-live="polite">{{ serverCopied ? 'IP скопирован ✓' : 'apexpvp.pro ↗' }}</button></div>
    <TierTestForm v-if="showTest" v-model="showTest" :active-test="activeTest" :initial-mode="selectedMode" @created="onTestCreated" />
  </div>
</template>
<style scoped>
@import "@/views/players/HomeView.css";
.home-frontier{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:12px;padding:18px;border:1px solid #47524e;background:#242d2d;border-radius:8px}
.home-frontier h2{margin:0 0 4px}
.home-frontier p{margin:0;color:#c2c9bc}
</style>
