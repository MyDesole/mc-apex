<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/core/auth.js'
import { duelsApi } from '@/services/minecraft/duels.js'
import AppIcon from '@/components/core/AppIcon.vue'
import ServerAddresses from '@/components/core/ServerAddresses.vue'
import ModeStatsPanel from '@/components/minecraft/ModeStatsPanel.vue'
import DuelMatchList from '@/components/minecraft/DuelMatchList.vue'
import { siteApi } from '@/services/site/site.js'

const route = useRoute(), router = useRouter(), auth = useAuthStore()
const MODES = {
  duels: { title: 'Дуэли', icon: 'sword', caption: 'Поединки один на один', command: '/d ник', text: 'Выбери набор и вызови соперника. От короткого Sumo до затяжного NoDebuff — найди свой формат и следи за результатами.', details: ['Пригласи соперника через /d ник или выбери дуэль в игровом меню.', 'Раскладки доступны через /layouts. Предметы, броня и количество вещей определяются набором.', 'Приватная дуэль через /private проходит без общего рейтинга и наград.'] },
  bedwars: { title: 'BedWars', icon: 'shield', caption: 'Команды, кровати и ресурсы', command: 'Компас → BedWars', text: 'Карты на 2, 4 и 8 команд. Защищай кровать, собирай ресурсы и уничтожай базы соперников. Пока кровать цела, можно возродиться.', details: ['Выбери карту через компас в главном лобби. Размер команды указан в таблице арен ниже.', 'Пати: /party invite ник. После разрушения кровати следующая смерть становится финальной.', 'APEX и LEGEND могут создать /private. Друзья участвуют бесплатно; общие награды и статистика в такой игре отключены.'] },
  fastbridge: { title: 'FastBridge', icon: 'bolt', caption: 'Скорость, попытки и рекорды', command: '/fb', text: 'Тренируй мосты с подъёмом, диагонали и movement-паркур или выбери бесконечную дорожку. Результаты разных трасс и версий карты хранятся отдельно.', details: ['Таймер начинается с первого поставленного блока. Обычный вход на остров не завершает попытку.', 'Реплеи: /fb replays; вид от первого лица: /fb camera first. Пауза и скорость доступны всем.', 'Настройки: /fb settings; история: /fb history. Приватные тренировки не попадают в общий топ.'] },
  buildffa: { title: 'BuildFFA', icon: 'pickaxe', caption: 'Бои на островах и строительство', command: '/bffa join', text: 'Строй мосты из шерсти, сражайся на островах и собирай серии убийств. После смерти можно сразу вернуться в бой.', details: ['Войди через /bffa join или выбери BuildFFA в меню сервера.', 'Шерсть игроков временная: мосты постепенно исчезают. В зоне спавна бой и строительство запрещены.', 'Статистика: /bffa stats. Магазин: /bffa shop; задания: /bffa quests; выход: /leave.'] },
  gemrush: { title: 'GemRush', icon: 'trophy', caption: 'Командная охота за кристаллами', command: '/gemrush', text: 'Выбери класс, собирай кристаллы и удерживай преимущество своей команды. В статистике — победы и убийства из завершённых игр.', details: ['Зайди через /gemrush или NPC в лобби режима. Доступны команды 2×2, 3×3 и 4×4.', 'Собирай кристаллы и защищай свою команду. После смерти можно вернуться в бой.', 'На сайте показаны те же победы и убийства, что в топах игрового лобби. Выход из режима: /l.'] },
}
const mode = computed(() => Object.hasOwn(MODES, route.query.mode) ? route.query.mode : 'duels')
const current = computed(() => MODES[mode.value])
const scope = ref(route.params.id ? 'player' : 'server'), kit = ref(''), page = ref(1)
const data = ref(null), loading = ref(false), error = ref(''), server = ref(null)
const serverAddress = computed(() => server.value?.address || 'apexpvp.pro')
const playerId = computed(() => route.params.id || auth.user?.id)
const displayedStats = computed(() => data.value?.server_stats || data.value?.stats)
const kitNames = ['Boxing','Sumo','BedFight','NoDebuff','Classic','Gapple','Cobweb','BuildUHC','BlockFight','Archer']
let requestId = 0
function pickMode(value) { router.replace({ name: 'duels', params: route.params.id ? {id:route.params.id} : {}, query: { ...route.query, mode: value } }) }
function pickKit(value) { kit.value = kit.value === value ? '' : value; page.value = 1 }
function pickScope(value) { scope.value = value; page.value = 1; kit.value = '' }
async function load() {
  const request = ++requestId; error.value = ''; data.value = null
  if (mode.value !== 'duels') { loading.value = false; return }
  if (scope.value === 'player' && !playerId.value) { loading.value = false; return }
  loading.value = true
  try {
    const params = { page: page.value, kit: kit.value }
    const fresh = scope.value === 'server' ? await duelsApi.recent(params) : await duelsApi.player(playerId.value,params)
    if (request === requestId) data.value = fresh
  } catch(e) { if (request === requestId) error.value = e.message || 'Не удалось загрузить историю.' }
  finally { if (request === requestId) loading.value = false }
}
watch([mode,scope,kit,page,playerId],load,{immediate:true})
watch(() => route.params.id, value => { if (value) scope.value = 'player'; page.value = 1 })
siteApi.serverStatus().then(value => { server.value = value }).catch(() => {})
onBeforeUnmount(() => { requestId++ })
</script>

<template>
  <main class="content-page modes-page">
    <header class="content-page__head modes-heading">
      <div><h1>Игровые режимы</h1><p>Дуэли один на один, командные бои и тренировка моста.</p></div>
      <RouterLink class="modes-heading__link" to="/status">Как начать играть <span aria-hidden="true">↗</span></RouterLink>
    </header>

    <section class="modes-connection" aria-label="Подключение к серверу">
      <ServerAddresses :address="serverAddress" />
      <div class="modes-connection__status">
        <span v-if="server?.online" class="mode-online"><svg width="8" height="8" viewBox="0 0 8 8" aria-hidden="true"><circle cx="4" cy="4" r="4" fill="currentColor" /></svg>Сервер работает<span class="mode-online__count">{{ server.players }} онлайн</span></span>
        <span v-else-if="server" class="mode-online mode-online--offline">Сервер недоступен</span>
        <span v-else class="mode-online">Проверяем сервер…</span>
        <span class="modes-connection__hint">Нажми на адрес, чтобы скопировать</span>
      </div>
    </section>

    <nav class="modes-tabs" aria-label="Игровой режим">
      <button v-for="(m,key) in MODES" :key="key" type="button" :class="{active:mode===key}" :aria-pressed="mode===key" @click="pickMode(key)">
        <AppIcon :icon="m.icon" :size="24" aria-hidden="true" />
        <span class="modes-tabs__text"><strong>{{ m.title }}</strong><span>{{ m.caption }}</span></span>
        <span class="modes-tabs__arrow" aria-hidden="true">↗</span>
      </button>
    </nav>

    <section class="content-card mode-intro" :aria-label="current.title">
      <div class="mode-intro__body">
        <header class="mode-section-head"><h2>{{ current.title }}</h2><code>{{ current.command }}</code></header>
        <p>{{ current.text }}</p>
        <div v-if="mode==='duels'" class="mode-kits" aria-label="Быстрый выбор набора">
          <button v-for="name in kitNames" :key="name" type="button" :aria-pressed="kit===name.toLowerCase()"
            :class="{active:kit===name.toLowerCase()}" @click="pickKit(name.toLowerCase())">{{ name }}</button>
        </div>
      </div>
      <details class="mode-guide"><summary>Правила и команды <span aria-hidden="true">+</span></summary><ol><li v-for="text in current.details" :key="text">{{ text }}</li></ol></details>
    </section>
    <ModeStatsPanel v-if="mode!=='duels'" :key="mode" :mode="mode" :user-id="route.params.id || null" />
    <section v-else class="content-card mode-history">
      <header class="mode-section-head mode-history__heading"><div><h2><AppIcon icon="clock" :size="20" aria-hidden="true" />История дуэлей</h2><span v-if="data?.meta" class="mode-history__count">Всего матчей: {{ Number(data.meta.total).toLocaleString('ru-RU') }}</span></div><button class="mode-refresh" :disabled="loading" @click="load"><span aria-hidden="true">↻</span> Обновить</button></header>
      <div class="mode-history__controls"><div aria-label="Область истории"><button :aria-pressed="scope==='server'" :class="{active:scope==='server'}" @click="pickScope('server')">Матчи сервера</button><button :aria-pressed="scope==='player'" :class="{active:scope==='player'}" @click="pickScope('player')">{{ route.params.id && route.params.id != auth.user?.id ? 'История игрока' : 'Моя история' }}</button></div><label>Набор<select v-model="kit" @change="page=1"><option value="">Все наборы</option><option v-for="name in kitNames" :key="name" :value="name.toLowerCase()">{{ name }}</option></select></label></div>
      <p v-if="scope==='player' && !playerId" class="mode-state"><RouterLink :to="{name:'login',query:{redirect:'/duels'}}">Войди в аккаунт</RouterLink>, чтобы открыть свою историю. Матчи сервера доступны всем.</p>
      <p v-if="scope==='player' && data?.player" class="mode-history__player">Игрок: <strong>{{ data.player.minecraft_username || data.player.username }}</strong><RouterLink v-if="!data.player.minecraft_username && data.player.id===auth.user?.id" to="/profile">Привязать Minecraft →</RouterLink></p>
      <div v-if="displayedStats" class="mode-numbers"><div><strong>{{ displayedStats.total.games }}</strong><span>Матчей</span></div><div><strong>{{ displayedStats.total.wins }}</strong><span>Побед</span></div><div><strong>{{ displayedStats.total.losses }}</strong><span>Поражений</span></div><div><strong>{{ displayedStats.total.win_rate }}%</strong><span>Побед</span></div></div>
      <p v-if="data?.server_stats" class="mode-note">Статистика сервера: обычные матчи из очереди. В истории сайта сохранено {{ data.meta.total }} матчей{{ kit ? ' по этому набору' : '' }}. Старые итоги, для которых сохранились только общие счётчики, не содержат списка соперников и времени.</p>
      <p v-if="loading" class="mode-state" role="status">Загружаю матчи…</p><div v-else-if="error" class="mode-state mode-state--error" role="alert">{{ error }} <button @click="load">Попробовать ещё</button></div>
      <template v-else-if="data">
        <DuelMatchList v-if="data.duels.length" :matches="data.duels" :player="data.player" :kits="kitNames" />
        <p v-else class="mode-state">{{ data.server_stats?.total.games ? 'Подробности прошлых матчей не были переданы на сайт. Новые завершённые дуэли будут появляться здесь.' : 'Завершённых дуэлей по этому фильтру пока нет.' }}</p><nav v-if="data.meta.last_page>1" class="mode-pager" aria-label="Страницы истории"><button :disabled="page<=1" @click="page--">← Назад</button><span>{{ data.meta.current_page }} / {{ data.meta.last_page }} · {{ data.meta.total }} матчей</span><button :disabled="page>=data.meta.last_page" @click="page++">Дальше →</button></nav></template>
      <p class="mode-note mode-fairplay">Приватные тренировки не влияют на общую статистику. Донат добавляет оформление и удобство; предметы, урон и ресурсы обычного матча одинаковы для всех.</p>
    </section>
  </main>
</template>
<style src="./DuelsView.css"></style>
