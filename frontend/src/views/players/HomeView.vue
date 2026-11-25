<script setup>
import { computed, defineAsyncComponent, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { homeApi } from '@/services/players/home.js'
import { tierTestsApi } from '@/services/tiers/tierTests.js'
import { notifyError } from '@/utils/toast.js'
import { userLink, clanLink } from '@/utils/links.js'
import { rankColor, rankLabel, rankShort } from '@/utils/playerStyling.js'
import { tierColors } from '@/data/players/profileCustomization.js'
import { useAuthStore } from '@/stores/core/auth.js'
import UserName from '@/components/players/UserName.vue'
import HomeDashboard from '@/components/players/HomeDashboard.vue'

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
    <div class="home-ranking-guide">
      <section aria-labelledby="ranking-title">
        <header class="home-section-head"><h2 id="ranking-title">Игроки APEX</h2><RouterLink to="/players">Весь рейтинг ↗</RouterLink></header>
        <p v-if="loading" class="home-status" role="status">Загружаем рейтинг…</p>
        <div v-else-if="loadError" class="home-status" role="alert">Не удалось загрузить рейтинг. <button type="button" @click="loadHome">Повторить</button></div>
        <p v-else-if="!topPlayers.length" class="home-status">Рейтинг ещё формируется. Стань одним из первых.</p>
        <ol v-else class="home-ranking"><li v-for="(player, index) in topPlayers" :key="player.id"><RouterLink :to="userLink(player)" class="home-rank-row">
          <span class="home-rank-row__position">{{ String(index + 1).padStart(2, '0') }}</span>
          <span class="home-avatar"><img v-if="player.avatar_url" :src="player.avatar_url" :alt="player.username" loading="lazy" decoding="async"><span v-else>{{ player.username?.charAt(0) }}</span></span>
          <span class="home-rank-row__name"><UserName :user="player" /></span><span class="home-rank-row__score">{{ player.rating_points ?? 0 }} <small>очк.</small></span><strong class="home-rank-row__tier" :style="{ color: rankColor(player) }" :title="rankLabel(player)">{{ rankShort(player) }}</strong>
        </RouterLink></li></ol>
      </section>
      <section class="home-guide" aria-labelledby="guide-title"><p id="guide-title" class="home-eyebrow">Как это работает</p><ol>
        <li><span>01</span><div><h3>Оставь заявку</h3><p>Выбери PvP или BedWars и удобное время.</p></div></li><li><span>02</span><div><h3>Пройди тест</h3><p>Сыграй с тестером и покажи свои навыки.</p></div></li><li><span>03</span><div><h3>Получи свой тир</h3><p>Оценка, рекомендации и место в рейтинге.</p></div></li>
      </ol><RouterLink to="/rules" class="home-guide__link">Как устроена оценка →</RouterLink></section>
    </div>
    <details v-if="auth.isAuthenticated" class="home-personal"><summary>Твой APEX <span>Награды, питомцы и личные дела</span><b aria-hidden="true">+</b></summary><HomeDashboard /></details>
    <section v-if="visibleNews.length" class="home-news" aria-labelledby="news-title">
      <header class="home-section-head"><div><p class="home-eyebrow">В сообществе</p><h2 id="news-title">APEX делают люди.</h2></div><RouterLink to="/news">Все новости ↗</RouterLink></header>
      <div class="home-news__grid"><RouterLink v-for="(item, index) in visibleNews" :key="item.id" :to="`/news/${item.id}`" class="home-news-card" :class="{ 'home-news-card--featured': index === 0 }">
        <img v-if="item.cover_url" :src="item.cover_url" alt="" loading="lazy" decoding="async"><div><p class="home-news-card__meta"><span>{{ typeLabels[item.type] ?? 'Новость' }}</span><time :datetime="item.published_at ?? item.created_at">{{ formatDate(item.published_at ?? item.created_at) }}</time></p><h3>{{ item.title }}</h3><p v-if="item.excerpt" class="home-news-card__excerpt">{{ item.excerpt }}</p></div>
      </RouterLink></div>
    </section>
    <section v-if="topClans.length" class="home-clans" aria-labelledby="clans-title"><header class="home-section-head"><h2 id="clans-title">Сильнее вместе</h2><RouterLink to="/clans">Все кланы ↗</RouterLink></header><div class="home-clans__grid"><RouterLink v-for="(clan, index) in topClans" :key="clan.id" :to="clanLink(clan)"><span class="home-eyebrow">{{ String(index + 1).padStart(2, '0') }} / {{ clan.tag }}</span><h3>{{ clan.name }}</h3><p>{{ clan.members_count ?? 0 }} участников · {{ clan.power ?? 0 }} силы</p></RouterLink></div></section>
    <div class="home-server"><span>Хочешь потренироваться? <RouterLink to="/duels">Дуэли, BedWars и FastBridge →</RouterLink></span><button type="button" @click="copyServer" aria-live="polite">{{ serverCopied ? 'IP скопирован ✓' : 'apexpvp.pro ↗' }}</button></div>
    <TierTestForm v-if="showTest" v-model="showTest" :active-test="activeTest" :initial-mode="selectedMode" @created="onTestCreated" />
  </div>
</template>
<style scoped>
@import "@/views/players/HomeView.css";
</style>
