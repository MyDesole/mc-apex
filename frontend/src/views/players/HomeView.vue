<script setup>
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
    <section class="home-hero" aria-labelledby="home-title">
      <p class="home-eyebrow">Тир-тесты и рейтинг · Minecraft 1.8</p>
      <h1 id="home-title">Узнай свой тир.<br>Поднимайся выше.</h1>
      <p class="home-hero__description">Пройди тест у опытного тестера, получи оценку<br class="desktop-break"> своей игры и рекомендации для роста.</p>
      <div class="home-hero__actions">
        <button class="home-primary" type="button" :disabled="!auth.initialized || openingTest" @click="openTest">{{ openingTest ? 'Открываем заявку…' : 'Записаться на тир-тест' }} <span aria-hidden="true">↗</span></button>
        <RouterLink to="/players" class="home-text-link">Смотреть рейтинг <span aria-hidden="true">→</span></RouterLink>
      </div>
      <RouterLink to="/rules" class="home-tiers" aria-label="Узнать о тирах от E до S"><span v-for="tier in tiers" :key="tier" :style="{ color: tierColors[tier] }">{{ tier }}</span><small>У каждого уровня есть следующий.</small></RouterLink>
    </section>
    <section class="home-disciplines" aria-labelledby="disciplines-title">
      <header class="home-section-head"><h2 id="disciplines-title">В чём твоя сила?</h2><p>Две дисциплины. Твой настоящий уровень.</p></header>
      <div class="home-disciplines__grid">
        <button type="button" :disabled="!auth.initialized || openingTest" @click="openTest('pvp')"><span class="home-eyebrow">Личное мастерство</span><h3>PvP</h3><p>Механики боя, движение и контроль.<br>Покажи свою лучшую игру в дуэлях.</p><span class="home-arrow" aria-hidden="true">↗</span></button>
        <button type="button" :disabled="!auth.initialized || openingTest" @click="openTest('bedwars')"><span class="home-eyebrow">Мышление и командная игра</span><h3>BedWars</h3><p>Бриджинг, решения и взаимодействие.<br>Докажи себя в бою и в команде.</p><span class="home-arrow" aria-hidden="true">↗</span></button>
      </div>
    </section>
    <section class="home-hall" aria-labelledby="ranking-title">
      <header class="home-hall__head"><div><p class="home-eyebrow">Рейтинг игроков</p><h2 id="ranking-title">Те, кто задаёт уровень.</h2><p class="home-hall__description">Их имена уже здесь. Следующим может быть твоё.</p></div><RouterLink to="/players" class="home-hall__all">Весь рейтинг <span aria-hidden="true">↗</span></RouterLink></header>
      <p v-if="loading" class="home-status" role="status">Загружаем рейтинг…</p>
      <div v-else-if="loadError" class="home-status" role="alert">Не удалось загрузить рейтинг. <button type="button" @click="loadHome">Повторить</button></div>
      <p v-else-if="!topPlayers.length" class="home-status">Рейтинг ещё формируется. Стань одним из первых.</p>
      <template v-else>
        <ol class="home-ranking home-hall__podium"><li v-for="(player, index) in topPlayers.slice(0, 3)" :key="player.id" :class="`home-hall__place--${index + 1}`"><HomeHonorCard :entry="player" :position="index + 1" /></li></ol>
        <ol v-if="topPlayers.length > 3" class="home-hall__runners" start="4"><li v-for="(player, index) in topPlayers.slice(3)" :key="player.id"><RouterLink :to="userLink(player)" class="home-rank-row"><span class="home-rank-row__position">{{ String(index + 4).padStart(2, '0') }}</span><span class="home-avatar"><img v-if="player.avatar_url" :src="player.avatar_url" :alt="player.username" loading="lazy" decoding="async"><span v-else>{{ player.username?.charAt(0) }}</span></span><span class="home-rank-row__name"><UserName :user="player" /></span><span class="home-rank-row__score">{{ player.rating_points ?? 0 }} <small>очк.</small></span><strong class="home-rank-row__tier" :style="{ color: rankColor(player) }" :title="rankLabel(player)">{{ rankShort(player) }}</strong></RouterLink></li></ol>
      </template>
      <div class="home-hall__invitation"><span>Твой уровень заслуживает места в рейтинге.</span><button type="button" :disabled="!auth.initialized || openingTest" @click="openTest">Пройти тир-тест <span aria-hidden="true">→</span></button></div>
    </section>
    <section v-if="topClans.length" class="home-hall home-hall--clans" aria-labelledby="clans-title"><header class="home-hall__head"><div><p class="home-eyebrow">Рейтинг кланов</p><h2 id="clans-title">Команды, с которыми считаются.</h2><p class="home-hall__description">За каждым тегом — люди. За каждой победой — команда.</p></div><RouterLink to="/clans" class="home-hall__all">Все кланы <span aria-hidden="true">↗</span></RouterLink></header><ol class="home-hall__podium"><li v-for="(clan, index) in topClans" :key="clan.id" :class="`home-hall__place--${index + 1}`"><HomeHonorCard :entry="clan" :position="index + 1" clan /></li></ol><div class="home-hall__invitation"><span>Собери своих. Сделайте имя вместе.</span><RouterLink to="/clans/create">Создать клан <span aria-hidden="true">→</span></RouterLink></div></section>
    <section class="home-guide home-guide--strip" aria-labelledby="guide-title"><p id="guide-title" class="home-eyebrow">Твой путь в рейтинг</p><ol><li><span>01</span><div><h3>Оставь заявку</h3><p>Выбери PvP или BedWars и удобное время.</p></div></li><li><span>02</span><div><h3>Пройди тест</h3><p>Сыграй с тестером и покажи свои навыки.</p></div></li><li><span>03</span><div><h3>Получи свой тир</h3><p>Оценка, рекомендации и место в рейтинге.</p></div></li></ol></section>
    <details v-if="auth.isAuthenticated" class="home-personal"><summary>Твой APEX <span>Награды, питомцы и личные дела</span><b aria-hidden="true">+</b></summary><HomeDashboard /></details>
    <section v-if="visibleNews.length" class="home-news" aria-labelledby="news-title">
      <header class="home-section-head"><div><p class="home-eyebrow">В сообществе</p><h2 id="news-title">APEX делают люди.</h2></div><RouterLink to="/news">Все новости ↗</RouterLink></header>
      <div class="home-news__grid"><RouterLink v-for="(item, index) in visibleNews" :key="item.id" :to="`/news/${item.id}`" class="home-news-card" :class="{ 'home-news-card--featured': index === 0 }">
        <img v-if="item.cover_url" :src="item.cover_url" alt="" loading="lazy" decoding="async"><div><p class="home-news-card__meta"><span>{{ typeLabels[item.type] ?? 'Новость' }}</span><time :datetime="item.published_at ?? item.created_at">{{ formatDate(item.published_at ?? item.created_at) }}</time></p><h3>{{ item.title }}</h3><p v-if="item.excerpt" class="home-news-card__excerpt">{{ item.excerpt }}</p></div>
      </RouterLink></div>
    </section>
    <div class="home-server"><span>Хочешь потренироваться? <RouterLink to="/duels">Дуэли, BedWars и FastBridge →</RouterLink></span><button type="button" @click="copyServer" aria-live="polite">{{ serverCopied ? 'IP скопирован ✓' : 'apexpvp.pro ↗' }}</button></div>
    <TierTestForm v-if="showTest" v-model="showTest" :active-test="activeTest" :initial-mode="selectedMode" @created="onTestCreated" />
  </div>
</template>
<style scoped>
@import "@/views/players/HomeView.css";
</style>
