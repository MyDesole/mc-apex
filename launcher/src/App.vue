<script setup>
import {t as __t,locale as __locale} from './i18n.js'

import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import logo from './assets/logo.svg'
import {changeLanguage} from './i18n.js'
import { rankLabel, rankColor } from './ranks.js'
import ClientTools from './components/ClientTools.vue'
import ModInspector from './components/ModInspector.vue'
import Messenger from './components/Messenger.vue'
import Devlog from './components/Devlog.vue'
import Workshop from './components/Workshop.vue'
import GameAccounts from './components/GameAccounts.vue'
import Icon from './components/Icon.vue'
import Avatar from './components/Avatar.vue'
import clientModules from '../resources/client/modules.json'
import mountains from './assets/mountains.webp'
import arena from './assets/arena.webp'
import clansArt from './assets/clans.webp'
import summit from './assets/summit.webp'
const api = window.apex
const reportBusy=ref(false),reportNotice=ref(''),dismissedError=ref('')
function dismissError(){dismissedError.value=state.value.message;error.value=''}
async function sendReport(){if(reportBusy.value)return;reportBusy.value=true;reportNotice.value='';try{await api.sendDiagnostics(error.value||state.value.message);reportNotice.value=__t("Лог отправлен MyDesole")}catch(e){reportNotice.value=e.message}finally{reportBusy.value=false}}
const importSources=ref([]),importBusy=ref(false),importResult=ref('')
async function importOptions(id){importBusy.value=true;importResult.value='';try{const result=await api.importGameSettings(id);importResult.value=__t("Настройки импортированы из ")+result.source+__t(". Предыдущие сохранены в резервной копии.")}catch(e){error.value=e.message}finally{importBusy.value=false}}
onMounted(()=>api.importSources().then(value=>{importSources.value=value}).catch(()=>{}))
const notificationPanel=ref(false),notificationState=ref({notifications:[],unread_count:0,connected:false}),notificationToast=ref(null),launcherUpdate=ref({phase:'idle'})
let lastNoticeSequence=0
let notificationTimer
async function openNotice(item){notificationPanel.value=false;notificationToast.value=null;await run(()=>api.openNotification(item.id))}
const page = ref('play'), user = ref(null), friends = ref([]), incoming = ref([]), conversations = ref([])
const query = ref(''), error = ref(''), loading = ref(false)
const messengerDestination = ref({ key: 0 }), messengerError = ref(0)
let messengerNavigation = 0
const settings = ref(null), state = ref({ phase: 'idle', message: __t("Готов к запуску") })
watch(()=>state.value.phase,phase=>{if(phase!=='error')dismissedError.value=''})
const inspected=ref('itemSize')
const modQuery = ref(''), modCategory = ref('all')
const visibleModules = computed(() => clientModules.map(m=>({...m,title:__t(m.title),description:__t(m.description)})).filter(m => (modCategory.value==='all'||(modCategory.value==='hud'?m.hud:m.category===modCategory.value))&&(m.title+' '+m.id).toLowerCase().includes(modQuery.value.toLowerCase())))
const clientTab=ref('profiles')
const tabs = [{ id: 'play', label: __t("Главная"), icon: 'home' }, { id: 'friends', label: __t("Друзья"), icon: 'users' }, { id: 'messages', label: __t("Сообщения"), icon: 'message' }, { id: 'mods', label: __t("Моды и HUD"), icon: 'grid' }, { id: 'client', label: __t("Ваш клиент"), icon: 'monitor' }, { id: 'workshop', label: __t("Мастерская"), icon: 'gem' }, { id: 'accounts', label: __t("Аккаунты Minecraft"), icon: 'shield' }, { id: 'devlog', label: __t("Девлог"), icon: 'news' }, { id: 'settings', label: __t("Настройки"), icon: 'settings' }]
const news = ref([]), newsLoaded = ref(false), newsFailed = ref(false), online = ref(null), onlineIds = ref([]), friendsLoaded = ref(false), copied = ref(false)

const typeLabels = { update: __t("Обновление"), event: __t("Событие"), announcement: __t("Объявление"), news: __t("Новости") }
const community = [{title:__t("Дуэли и мини-игры"),text:__t("Найди свой режим"),image:arena,path:'/duels',icon:'swords'},{title:__t("Рейтинг игроков"),text:__t("Посмотри, кто на вершине"),image:summit,path:'/players',icon:'trophy'},{title:__t("Кланы APEX"),text:__t("Собери свою команду"),image:clansArt,path:'/clans',icon:'users'}]
const onlineFriends = computed(() => friends.value.filter(f => onlineIds.value.includes(f.id) || online.value?.players?.some(p => p.id === f.id)))
const sortedFriends = computed(() => [...filteredFriends.value].sort((a,b) => Number(onlineFriends.value.some(f=>f.id===b.id))-Number(onlineFriends.value.some(f=>f.id===a.id))))
const isRunning = computed(() => ['installing', 'starting', 'running'].includes(state.value.phase))
const filteredFriends = computed(() => friends.value.filter(f => f.username.toLowerCase().includes(query.value.toLowerCase())))
const unread = computed(() => conversations.value.reduce((n, c) => n + (c.unread_count || 0), 0))
let timer, metadataTimer, dispose, refreshing = false, generation = 0
async function run(fn) { error.value = ''; try { return await fn() } catch (e) { error.value = e.message } }
const selectedModule=computed(()=>visibleModules.value.find(m=>m.id===inspected.value)||visibleModules.value[0])
async function account() {
  try { const data = await api.call('account'); user.value = data.user }
  catch { user.value = null; friends.value = []; conversations.value = [] }
}
async function refresh() {
  if (!user.value || refreshing || document.hidden) return
  refreshing = true
  const epoch = generation, accountId = user.value.id
  try {
    const [f, c, presence] = await Promise.all([api.call('friends'), api.call('conversations'), api.call('presence').catch(() => ({online:[]}))])
    if (epoch !== generation || user.value?.id !== accountId) return
    onlineIds.value = presence.online || []; friendsLoaded.value = true; friends.value = f.friends || []; incoming.value = f.incoming_requests || []; conversations.value = c.conversations || []
  } catch (e) { error.value = e.message }
  finally { refreshing = false }
}
function conversationTitle(conversation) {
  return conversation.title || conversation.clan?.name
    || conversation.users?.find(member => member.id !== user.value?.id)?.username
    || __t("Диалог")
}
function openMessenger(id) {
  messengerError.value = 0
  messengerDestination.value = { id, key: ++messengerNavigation }
  notificationPanel.value = false
  page.value = 'messages'
}
function navigate(tab) {
  if (tab === 'messages' && page.value === tab && user.value) openMessenger()
  else page.value = tab
}
async function writeTo(friend) {
  await run(async () => {
    const { conversation } = await api.call('direct', { userId: friend.id })
    openMessenger(conversation.id)
  })
}
async function save(patch) { await run(async () => settings.value = await api.saveSettings(JSON.parse(JSON.stringify(patch)))) }
async function login() { await run(() => api.login()) }
async function logout() { await run(async () => { generation++; await api.logout(); user.value = null; messengerDestination.value = { key: ++messengerNavigation }; friends.value = []; incoming.value = []; conversations.value = []; onlineIds.value = [] }) }
function mediaUrl(value, fallback = null) {
  if (!value) return fallback
  try { const u = new URL(value, 'https://mc-apex.ru'); return u.origin === 'https://mc-apex.ru' ? u.href : fallback } catch { return fallback }
}
function friendStatus(id) {
  if (online.value?.players?.some(p => p.id === id)) return __t("На сервере")
  return onlineIds.value.includes(id) ? __t("В сети") : __t("Не в сети")
}
function date(value) {
  if (!value || Number.isNaN(new Date(value).getTime())) return ''
  return new Date(value).toLocaleDateString(__locale(), {day:'numeric', month:'long'})
}
async function metadata() {
  const results = await Promise.allSettled([api.call('news'), api.call('online')])
  if (results[0].status === 'fulfilled') { news.value = (results[0].value.data || []).slice(0, 4); newsFailed.value = false }
  else newsFailed.value = true
  newsLoaded.value = true
  online.value = results[1].status === 'fulfilled' ? results[1].value : null
}
async function play() {
  if (state.value.phase === 'running') return run(() => api.focusGame())
  if (!user.value) return login()
  if (!user.value.minecraft_username) return run(() => api.openSite('/profile'))
  return run(() => api.launch())
}
const playLabel = computed(() => state.value.phase === 'running' ? __t("Вернуться в игру") : state.value.phase === 'installing' ? __t("Подготовка клиента…") : state.value.phase === 'starting' ? __t("Открываем Minecraft…") : !user.value ? __t("Войти и играть") : !user.value.minecraft_username ? __t("Привязать ник") : __t("Запустить Minecraft"))
async function copyServer() {
  await run(async () => { await navigator.clipboard.writeText('apexpvp.pro'); copied.value = true; setTimeout(() => copied.value = false, 2000) })
}
onMounted(async () => {
  if (!api) { error.value = __t("Откройте приложение через APEX Client"); return }
  metadata(); settings.value = await api.settings(); state.value = await api.state();state.value.message=__t(state.value.message);if(api.notifications)notificationState.value=await api.notifications();if(state.value.launcherUpdate)launcherUpdate.value=state.value.launcherUpdate; await account(); await refresh()
  dispose = api.onState(async value => {
    if (value.openMessenger?.key && value.openMessenger.key !== state.value.openMessenger?.key) openMessenger(value.openMessenger.id)
    if (value.messengerError && value.messengerError !== state.value.messengerError) messengerError.value = value.messengerError
     if(value.openClientLibrary&&value.openClientLibrary!==state.value.openClientLibrary){page.value="client";clientTab.value=value.clientToolTab||"profiles";} if(value.notificationSnapshot)notificationState.value=value.notificationSnapshot;if(value.launcherUpdate)launcherUpdate.value=value.launcherUpdate;if(value.notificationSequence===0)lastNoticeSequence=0;if(value.notification&&value.notificationSequence!==lastNoticeSequence){lastNoticeSequence=value.notificationSequence;notificationToast.value=value.notification;clearTimeout(notificationTimer);notificationTimer=setTimeout(()=>notificationToast.value=null,6500);}
    const changed = value.accountChanged && value.accountChanged !== state.value.accountChanged; const prefsChanged=value.settingsChanged&&value.settingsChanged!==state.value.settingsChanged; state.value = {...value,message:__t(value.message)}; if(prefsChanged){const fresh=await api.settings();if(fresh.appearance?.language!==settings.value?.appearance?.language){window.location.reload();return;}settings.value={...settings.value,hud:fresh.hud,layout:fresh.layout,appearance:fresh.appearance};} if (changed) { await account(); await refresh() } })
  timer = setInterval(() => { if (!document.hidden) refresh() }, 12000)
  metadataTimer = setInterval(() => { if (!document.hidden) metadata() }, 60000)
})
onUnmounted(() => { clearInterval(timer);clearTimeout(notificationTimer); clearInterval(metadataTimer); dispose?.() })
</script>
<template>
  <div class="launcher">
    <header class="titlebar">
      <button class="wordmark" @click="page = 'play'" :aria-label='__t("APEX — главная")'><img :src="logo" alt=""><span>APEX<small>TIERS</small></span></button>
      <span class="titlebar-divider"></span><span class="titlebar-caption">{{__t("Клиент")}}</span>
      <div class="titlebar-actions"><button v-if="user" class="notification-button" :aria-label='__t("Уведомления")' :title='__t("Уведомления")' @click="notificationPanel=!notificationPanel"><Icon name="bell" :size="19"/><span v-if="notificationState.unread_count">{{ notificationState.unread_count>99?'99+':notificationState.unread_count }}</span></button><button class="header-site" @click="run(() => api.openSite('/'))">mc-apex.ru <Icon name="external" :size="13" /></button><button v-if="user" class="header-user" @click="page='accounts'" :title='__t("Аккаунты Minecraft")'><Avatar :user="user" :size="28" /><span>{{ user.username }}</span><Icon name="external" :size="12" /></button><button v-else class="header-login" @click="login">{{__t("Войти в аккаунт")}} <Icon name="arrow" :size="15" /></button><span class="titlebar-divider"></span><div class="window-actions"><button :aria-label='__t("Свернуть")' @click="api.window('minimize')"><Icon name="minimize" :size="16" /></button><button :aria-label='__t("Развернуть или восстановить окно")' @click="api.window('maximize')"><Icon name="maximize" :size="13" /></button><button class="window-close" :aria-label='__t("Закрыть клиент")' @click="api.window('close')"><Icon name="close" :size="17" /></button></div></div>
    </header>
    <div v-if="notificationToast" class="launcher-notice-toast"><button @click="openNotice(notificationToast)"><Icon name="bell" :size="19"/><span><strong>{{ notificationToast.title }}</strong><small>{{ notificationToast.body }}</small></span></button><button :aria-label='__t("Закрыть уведомление")' @click="notificationToast=null"><Icon name="close" :size="16"/></button></div>
    <aside v-if="notificationPanel" class="notification-panel"><div class="section-heading"><h2>{{__t("Уведомления")}}</h2><button class="icon-button" @click="notificationPanel=false" :aria-label='__t("Закрыть уведомления")'><Icon name="close"/></button></div><p class="notification-connection">{{ notificationState.connected?__t("Обновляются в реальном времени"):__t("Переподключение к сайту…") }}</p><button v-for="(item,index) in notificationState.notifications" :key="item.id||index" class="notification-item" :class="{unread:!item.read_at}" @click="openNotice(item)"><strong>{{ item.title }}</strong><span>{{ item.body }}</span><small>{{ date(item.created_at) }}</small></button><p v-if="!notificationState.notifications.length" class="muted">{{__t("Пока нет уведомлений.")}}</p></aside>
    <div class="workspace">
      <nav class="navigation" :aria-label='__t("Разделы клиента")'><div class="nav-main"><button v-for="tab in tabs.filter(t => t.id !== 'settings')" :key="tab.id" :class="{selected:page===tab.id}" :aria-current="page===tab.id?'page':undefined" :aria-label="tab.label" :title="tab.label" @click="navigate(tab.id)"><Icon :name="tab.icon" :size="23" /><span v-if="tab.id==='messages' && unread" class="nav-unread">{{ unread > 99 ? '99+' : unread }}</span></button></div><div class="nav-bottom"><button :title='__t("Новости сайта")' :aria-label='__t("Новости сайта")' @click="run(() => api.openSite('/news'))"><Icon name="news" :size="22" /></button><button :title='__t("Поддержка")' :aria-label='__t("Поддержка")' @click="run(() => api.openSite('/support'))"><Icon name="help" :size="22" /></button><span></span><button :title='__t("Настройки")' :aria-label='__t("Настройки")' :class="{selected:page==='settings'}" @click="page='settings'"><Icon name="settings" :size="23" /></button><button v-if="user" :title='__t("Выйти из аккаунта")' :aria-label='__t("Выйти из аккаунта")' @click="logout"><Icon name="logout" :size="21" /></button></div></nav>
      <main class="main" :class="{'main--chat':page==='messages','main--accounts':['accounts','workshop','devlog'].includes(page)}">
<ClientTools v-if="page==='client'" :key="state.openClientLibrary||clientTab" :initial-tab="clientTab" />

        <div v-if="!['client','workshop'].includes(page)" class="page-heading"><div><h1>{{ page==='play' ? (user ? __t("С возвращением, {0}",[user.username]) : __t("Добро пожаловать в APEX")) : tabs.find(t=>t.id===page)?.label }}</h1><p v-if="page==='friends'">{{__t("Все друзья с mc-apex.ru.")}}</p><p v-else-if="page==='mods'">{{__t("Настрой интерфейс Minecraft.")}}</p><p v-else-if="page==='settings'">{{__t("Параметры запуска Minecraft.")}}</p></div><button v-if="page==='play'" class="server-pill" @click="copyServer" :title="copied ? __t(&quot;IP скопирован&quot;) : __t(&quot;Скопировать адрес сервера&quot;)"><Icon name="globe" :size="17" /><span>{{ copied ? __t("Скопировано") : 'apexpvp.pro' }}</span><span v-if="online!==null" class="player-count">{{ online.count }} {{__t("в игре")}}</span></button></div>
        <button v-if="page==='messages' && isRunning" class="text-button messenger-return"
          @click="run(() => api.focusGame())">{{ __t('Вернуться в игру') }}</button>
        <div v-if="['downloading','preparing','ready'].includes(launcherUpdate.phase)" class="update-banner"><Icon name="refresh" :size="17"/><span>{{ launcherUpdate.phase==='ready'?__t("Обновление {0} готово",[launcherUpdate.version]):launcherUpdate.phase==='preparing'?__t("Подготовка обновления…"):__t("Загрузка обновления: {0}%",[launcherUpdate.progress||0]) }}</span><button v-if="launcherUpdate.phase==='ready'" :disabled="isRunning" @click="run(()=>api.restartUpdate())">{{ isRunning?__t("Установится после игры"):__t("Перезапустить") }}</button></div>
        <div v-if="launcherUpdate.phase==='error'" class="error" role="alert"><span>{{__t("Не удалось обновить клиент:")}} {{ launcherUpdate.message }}</span><button @click="run(()=>api.checkUpdates())">{{__t("Повторить")}}</button></div>
        <div v-if="error||(state.phase==='error'&&dismissedError!==state.message)" class="error" role="alert"><Icon name="help" :size="18" /><span>{{ error||state.message }}</span><button class="diagnostic-error-button" :disabled="reportBusy" @click="sendReport">{{reportBusy?__t("Отправляем…"):__t("Отправить лог MyDesole")}}</button><button :aria-label='__t("Закрыть ошибку")' @click="dismissError"><Icon name="close" :size="16" /></button></div>
        <p v-if="reportNotice" class="diagnostic-notice" role="status">{{reportNotice}}</p>
        <Workshop v-if="page==='workshop'&&user" />
        <GameAccounts v-if="page==='accounts'&&user" :user="user" :running="isRunning" @changed="account" />
        <template v-if="page==='play'">
          <section class="launch-scene" :aria-label='__t("Запуск Minecraft")'><img class="scene-image" :src="mountains" alt="" fetchpriority="high"><div class="scene-shade"></div><div class="scene-content"><div class="scene-brand"><img :src="logo" alt="" width="30" height="30"><span>APEX</span></div><h2>{{__t("Поднимайся")}}<br>{{__t("выше.")}}</h2><p>{{__t("GemRush · Дуэли · BedWars")}}</p><div class="scene-launch"><button class="launch-button" :disabled="['installing','starting'].includes(state.phase)" @click="play"><Icon :name="state.phase==='running'?'monitor':'play'" :size="22" /><span>{{ playLabel }}</span><Icon v-if="!isRunning" name="arrow" :size="19" /></button><button class="scene-settings" :title='__t("Настройки запуска")' :aria-label='__t("Настройки запуска")' @click="page='settings'"><Icon name="settings" :size="21" /></button></div><div class="scene-version"><span class="version-dot"></span><span>Minecraft 1.8.9</span><span class="version-divider">/</span><span>Forge + APEX Mod</span></div></div><span class="scene-caption">mc-apex.ru</span><div v-if="isRunning || state.phase==='error'" class="launch-status" role="status"><span :class="{'progress-dot':state.phase!=='error'}"></span>{{ state.message }}</div></section>
          <div class="quick-links"><button @click="page='mods'"><Icon name="grid" :size="17" /><span>{{__t("Моды и HUD")}}</span><Icon name="chevron" :size="14" /></button><button @click="run(() => api.openSite('/guides'))"><Icon name="compass" :size="17" /><span>{{__t("Гайды APEX")}}</span><Icon name="external" :size="13" /></button><button @click="run(() => api.openSite('/players'))"><Icon name="trophy" :size="17" /><span>{{__t("Рейтинг игроков")}}</span><Icon name="external" :size="13" /></button></div>
          <section class="news-section" aria-labelledby="news-title"><div class="section-heading"><h2 id="news-title">{{__t("Новости APEX")}}</h2><button class="text-button" @click="run(() => api.openSite('/news'))">{{__t("Все новости")}} <Icon name="external" :size="13" /></button></div><div v-if="!newsLoaded" class="news-grid" :aria-label='__t("Загрузка новостей")'><div v-for="n in 2" :key="n" class="news-skeleton"></div></div><div v-else-if="news.length" class="news-grid"><button v-for="(item,index) in news" :key="item.id" class="news-card" @click="run(() => api.openSite(`/news/${item.id}`))"><div class="news-cover"><img :src="mediaUrl(item.cover_url,community[index%3].image)" alt="" loading="lazy" @error="event=>event.target.src=community[index%3].image"><span class="news-open"><Icon name="external" :size="16" /></span></div><div class="news-body"><div class="news-meta"><span>{{ typeLabels[item.type] || __t("Новости") }}</span><time>{{ date(item.published_at||item.created_at) }}</time></div><h3>{{ item.title }}</h3></div></button></div><div v-else-if="newsFailed" class="news-unavailable"><Icon name="news" :size="22" /><span>{{__t("Не удалось загрузить новости")}}</span><button class="text-button" @click="metadata">{{__t("Повторить")}} <Icon name="refresh" :size="14" /></button></div><div v-else class="news-unavailable"><span>{{__t("Новые объявления появятся здесь.")}}</span></div></section>
          <section class="community-section"><div class="section-heading"><h2>{{__t("В мире APEX")}}</h2></div><div class="community-grid"><button v-for="item in community" :key="item.path" class="community-card" @click="run(() => api.openSite(item.path))"><img :src="item.image" alt="" loading="lazy"><div><Icon :name="item.icon" :size="19" /><span>{{ item.title }}</span><Icon name="external" :size="13" /></div></button></div></section>
        </template>
        <section v-else-if="!user && ['friends','messages','accounts','workshop'].includes(page)" class="empty-state"><Icon :name="page==='friends'?'users':'message'" :size="40" /><h2>{{__t("Твои друзья уже здесь")}}</h2><p>{{__t("Войди в аккаунт, чтобы открыть друзей и переписку с сайта.")}}</p><button class="primary" @click="login">{{__t("Войти в APEX")}} <Icon name="arrow" :size="17" /></button></section>
        <section v-else-if="page==='friends'" class="friends-page"><div class="section-toolbar"><label class="search-field"><Icon name="search" :size="18" /><input v-model="query" :aria-label='__t("Поиск друга")' :placeholder='__t("Поиск по нику")'></label><button class="icon-button" :aria-label='__t("Обновить список друзей")' @click="run(refresh)"><Icon name="refresh" :size="19" /></button></div><div v-if="incoming.length" class="requests"><h2>{{__t("Заявки")}} <span>{{ incoming.length }}</span></h2><div class="friend-row" v-for="request in incoming" :key="request.id"><Avatar :user="request.user" :size="42" /><strong>{{ request.user?.username }}</strong><button class="primary" @click="run(async()=>{await api.call('accept',{userId:request.user.id});await refresh()})">{{__t("Принять")}}</button></div></div><div class="section-heading"><h2>{{__t("Все друзья")}} <span>{{ friends.length }}</span></h2><span class="muted">{{ onlineFriends.length }} {{__t("в сети")}}</span></div><div class="friends-list"><div v-for="friend in sortedFriends" :key="friend.id" class="friend-row"><div class="avatar-status"><Avatar :user="friend" :size="44" /><span v-if="friendStatus(friend.id)!==__t(&quot;Не в сети&quot;)" class="online-dot"></span></div><div class="friend-info"><strong><span v-if="friend.clan_tag" class="clan" :style="{color:friend.clan_color}">[{{ friend.clan_tag }}] </span>{{ friend.username }}</strong><small :class="{'online-text':friendStatus(friend.id)!==__t(&quot;Не в сети&quot;)}">{{ friendStatus(friend.id) }}</small></div><span v-if="rankLabel(friend)" class="friend-rank" :style="{color:rankColor(friend)}">{{ rankLabel(friend) }}</span><button @click="writeTo(friend)"><Icon name="message" :size="17" /> {{__t("Написать")}}</button></div></div><div v-if="!sortedFriends.length" class="empty-state"><Icon name="users" :size="36" /><h2>{{ query?__t("Никого не нашли"):__t("Собери свою команду") }}</h2><p>{{ query?__t("Попробуй другой ник."):__t("Добавляй друзей на сайте — они появятся и в клиенте.") }}</p><button v-if="!query" @click="run(()=>api.openSite('/players'))">{{__t("Найти игроков")}} <Icon name="external" :size="14" /></button></div></section>
        <Messenger v-else-if="page==='messages'" :key="user.id" :destination="messengerDestination"
          :covered="notificationPanel" :failed="messengerError" @error="messengerError = Date.now()" @retry="openMessenger(messengerDestination.id)" />
        <Devlog v-else-if="page==='devlog'" :language="settings?.appearance?.language" :installed-version="state.launcherVersion" />
        <section v-else-if="page==='mods'&&settings" class="mods-page"><div class="overlay-tip"><Icon name="grid" :size="21" /><div><strong>APEX Client</strong><p>{{__t("Моды, редактор HUD и друзья — в одном меню.")}}</p></div><kbd>{{clientModules.filter(m=>settings.hud[m.id]).length}} / {{clientModules.length}}</kbd></div><div class="mod-toolbar"><label class="search-field"><Icon name="search" :size="17"/><input v-model="modQuery" :placeholder='__t("Найти мод")' :aria-label='__t("Найти мод")'></label><div class="mod-categories"><button v-for="(label,key) in {all:__t(&quot;Все&quot;),hud:'HUD',gameplay:__t(&quot;Игровые&quot;),visual:__t(&quot;Визуальные&quot;),performance:'FPS'}" :key="key" :class="{selected:modCategory===key}" @click="modCategory=key">{{ label }}</button></div></div><div class="mod-grid"><article tabindex="0" @keydown.enter.self="inspected=module.id" @click="inspected=module.id" v-for="module in visibleModules" :key="module.id" class="mod-card" :class="{'mod-card--enabled':settings.hud[module.id],inspected:selectedModule?.id===module.id}"><div class="mod-card-top"><Icon :name="module.icon" :size="25" /><label class="toggle"><input type="checkbox" :aria-label="module.title" v-model="settings.hud[module.id]" @change="save({hud:{[module.id]:settings.hud[module.id]}})"><span></span></label></div><h2>{{ module.title }}</h2><p>{{ module.description }}</p><span class="mod-state">{{ settings.hud[module.id]?__t("Включено"):__t("Выключено") }}</span></article></div><div v-if="!visibleModules.length" class="empty-state"><Icon name="search" :size="32"/><p>{{__t("Ничего не найдено")}}</p></div></section>
        <section v-else-if="page==='settings'&&settings" class="settings-page"><div class="settings-group"><label class="setting-row"><div><strong>{{__t("Язык интерфейса")}}</strong><small>{{__t("Клиент и игровые меню")}}</small></div><select :aria-label='__t("Язык интерфейса")' :value="settings.appearance.language||'ru'" @change="changeLanguage($event.target.value)"><option value="ru">{{__t("Русский")}}</option><option value="en">English</option></select></label></div><div class="settings-group"><div class="settings-group-heading"><Icon name="folder" :size="22"/><h2>{{__t("Импорт настроек")}}</h2></div><p class="mods-footnote">{{__t("Перенеси управление, звук и графику из Minecraft или Lunar 1.8. VSync будет выключен, FPS — без лимита. Импорт доступен при закрытой игре.")}}</p><div v-for="source in importSources" :key="source.id" class="setting-row"><div><strong>{{ source.title }}</strong></div><button :disabled="importBusy||isRunning" @click="importOptions(source.id)">{{ importBusy?__t("Импортируем…"):__t("Импортировать") }}</button></div><p v-if="!importSources.length" class="mods-footnote">{{__t("Настройки Minecraft и Lunar 1.8 на этом компьютере не найдены.")}}</p><p v-if="importResult" role="status" class="mods-footnote">{{ importResult }}</p></div><div class="settings-group"><div class="settings-group-heading"><Icon name="bolt" :size="22"/><h2>{{__t("Производительность")}}</h2></div><label class="setting-row"><div><strong>{{__t("Профиль графики")}}</strong><small>{{__t("Отсечение частиц, очередь чанков и кэш HUD. Профиль применится при запуске.")}}</small></div><select v-model="settings.performance" @change="save({performance:settings.performance})"><option value="balanced">{{__t("Баланс")}}</option><option value="fast">{{__t("Максимум FPS")}}</option><option value="quality">{{__t("Качество")}}</option></select></label><label class="setting-row"><div><strong>OptiFine 1.8.9</strong><small>{{__t("Оптимизация рендера. Загружается с официального сайта автора.")}}</small></div><span class="toggle"><input type="checkbox" v-model="settings.optifine" @change="save({optifine:settings.optifine})"><span></span></span></label><p v-if="state.optimizationWarning" class="mods-footnote">{{ state.optimizationWarning }}</p><div class="setting-row"><div><strong>{{__t("Применить профиль заново")}}</strong><small>{{__t("Восстановить настройки графики выбранного профиля после импорта или ручных изменений")}}</small></div><button :disabled="isRunning" @click="run(async()=>{await api.applyPerformance();importResult=__t(&quot;Профиль графики применён.&quot;)})">{{__t("Применить")}}</button></div><label class="setting-row"><div><strong>{{__t("Сворачивать клиент во время игры")}}</strong><small>{{__t("Снижает нагрузку окна клиента; уведомления в Minecraft продолжают работать")}}</small></div><span class="toggle"><input type="checkbox" v-model="settings.minimizeOnPlay" @change="save({minimizeOnPlay:settings.minimizeOnPlay})"><span></span></span></label><p class="mods-footnote">{{__t("Ресурспаки автоматически импортируются из .minecraft/resourcepacks. Свои ресурспаки в папке APEX сохраняются.")}}</p></div><div class="settings-group"><div class="settings-group-heading"><Icon name="refresh" :size="22"/><h2>{{__t("Автообновление")}}</h2></div><div class="setting-row"><div><strong>APEX Client {{ state.launcherVersion || '…' }}</strong><small>{{__t("Обновления проверяются при запуске и устанавливаются после выхода из игры.")}}</small></div><button :disabled="['checking','downloading','preparing'].includes(launcherUpdate.phase)" @click="run(()=>api.checkUpdates())">{{ launcherUpdate.phase==='checking'?__t("Проверяем…"):__t("Проверить") }}</button></div><p v-if="launcherUpdate.phase==='current'" class="mods-footnote" role="status">{{__t("Установлена последняя версия.")}}</p></div><div class="settings-group"><div class="settings-group-heading"><Icon name="monitor" :size="22" /><h2>{{__t("Запуск Minecraft")}}</h2></div><label class="setting-row"><div><strong>{{__t("Оперативная память")}}</strong><small>{{__t("Выделяется только для игры")}}</small></div><select v-model.number="settings.memory" @change="save({memory:settings.memory})"><option v-for="m in [1024,2048,3072,4096,6144,8192]" :key="m" :value="m">{{ m/1024 }} {{__t("ГБ")}}</option></select></label><label class="setting-row"><div><strong>{{__t("Полноэкранный режим")}}</strong><small>{{__t("Применится при следующем запуске")}}</small></div><span class="toggle"><input type="checkbox" v-model="settings.fullscreen" @change="save({fullscreen:settings.fullscreen})"><span></span></span></label><div class="java-setting"><label for="java">Java 8</label><p>{{__t("Оставь путь пустым для автоматической установки.")}}</p><div class="input-action"><input id="java" v-model="settings.javaPath" :placeholder='__t("Установить автоматически")' @change="save({javaPath:settings.javaPath})"><button @click="run(async()=>{const file=await api.chooseJava();if(file){settings.javaPath=file;await save({javaPath:file})}})"><Icon name="folder" :size="17" /> {{__t("Выбрать")}}</button></div></div></div><div class="settings-group"><div class="settings-group-heading"><Icon name="folder" :size="22" /><h2>{{__t("Файлы игры")}}</h2></div><div class="setting-row"><div><strong>{{__t("Папка Minecraft")}}</strong><small>{{__t("Моды, скриншоты, ресурспаки и логи")}}</small></div><button @click="run(()=>api.openGameFolder())">{{__t("Открыть папку")}} <Icon name="external" :size="14" /></button></div></div></section>
      </main>
      <ModInspector v-if="page==='mods'&&settings&&selectedModule" :key="selectedModule.id" :mod="selectedModule" :settings="settings" @save="save"/>
      <aside class="social-panel" v-else-if="!['messages','accounts','workshop','devlog'].includes(page)"><div class="social-heading"><h2>{{__t("Друзья")}} <span>{{ onlineFriends.length }} {{__t("в сети")}}</span></h2><button class="icon-button" :title='__t("Все друзья")' :aria-label='__t("Все друзья")' @click="page='friends'"><Icon name="users" :size="18" /></button></div><template v-if="user"><label class="search-field social-search"><Icon name="search" :size="16" /><input v-model="query" :placeholder='__t("Найти друга")' :aria-label='__t("Найти друга в боковой панели")'></label><div class="social-friends" v-if="friendsLoaded"><button v-for="friend in sortedFriends.slice(0,8)" :key="friend.id" class="social-friend" @click="writeTo(friend)" :title="__t(&quot;Написать {0}&quot;,[friend.username])"><div class="avatar-status"><Avatar :user="friend" :size="36" /><span v-if="friendStatus(friend.id)!==__t(&quot;Не в сети&quot;)" class="online-dot"></span></div><span class="social-friend-info"><strong>{{ friend.username }}</strong><small :class="{'online-text':friendStatus(friend.id)!==__t(&quot;Не в сети&quot;)}">{{ friendStatus(friend.id) }}</small></span><Icon name="message" :size="16" /></button><p v-if="!sortedFriends.length" class="social-empty">{{ query?__t("Нет совпадений"):__t("Добавляй друзей на сайте и играйте вместе.") }}</p></div><div v-else class="friend-skeletons" :aria-label='__t("Загрузка друзей")'><div v-for="n in 4" :key="n"><span></span><i></i></div></div><button class="social-all text-button" @click="page='friends'">{{__t("Все друзья")}} <Icon name="arrow" :size="15" /></button><div v-if="conversations.length" class="recent-chats"><div class="social-heading"><h2>{{__t("Сообщения")}}</h2><span v-if="unread" class="count">{{ unread }}</span></div><button v-for="c in conversations.slice(0,3)" :key="c.id" class="recent-chat" @click="openMessenger(c.id)"><Avatar :user="c.users?.find(u=>u.id!==user.id)||{username:conversationTitle(c)}" :size="32" /><span><strong>{{ conversationTitle(c) }}</strong><small>{{ c.last_message?.body || __t("Вложение") }}</small></span><span v-if="c.unread_count" class="unread-dot"></span></button></div></template><div v-else class="social-guest"><Icon name="users" :size="30" /><strong>{{__t("Играйте вместе")}}</strong><p>{{__t("Войди в аккаунт, чтобы увидеть друзей.")}}</p><button @click="login">{{__t("Войти в APEX")}} <Icon name="arrow" :size="15" /></button></div><div class="social-bottom"><div class="overlay-shortcut"><Icon name="message" :size="18" /><span>{{__t("Друзья прямо в игре")}}<kbd>Right Shift</kbd></span></div><button class="clan-promo" @click="run(()=>api.openSite('/clans'))"><img :src="clansArt" alt=""><div><span>{{__t("Найди свою команду")}}</span><strong>{{__t("Кланы APEX")}} <Icon name="arrow" :size="17" /></strong></div></button></div></aside>
    </div>
    <footer class="statusbar"><span><Icon name="shield" :size="12" /> APEX Client <span class="status-version">{{ state.launcherVersion || '…' }}</span></span><span>Minecraft 1.8.9 <i></i> Forge + APEX Mod</span><button @click="run(()=>api.openSite('/support'))">{{__t("Есть вопрос?")}} <Icon name="external" :size="11" /></button></footer>
  </div>
</template>

<style scoped>
.main--chat {
  position: relative;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.messenger-return {
  position: absolute;
  top: 28px;
  right: 28px;
}
</style>
