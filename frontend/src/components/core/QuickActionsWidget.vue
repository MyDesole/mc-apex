<script setup>
import { openFeedComposer } from '@/composables/feed/useFeedComposer.js'
import { computed, nextTick, onMounted, onUnmounted, ref, useTemplateRef, watch } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { api } from '@/services/core/api.js'
import { siteApi } from '@/services/site/site.js'
import { tierChatApi } from '@/services/tiers/tierChat.js'
import { tierTestsApi } from '@/services/tiers/tierTests.js'
import { useQuickActionsPosition } from '@/composables/core/useQuickActionsPosition.js'
import { QUICK_ACTIONS, useQuickActionsPreferences, quickActionsSettingsOpen as settingsOpen, openQuickActionsSettings, closeQuickActionsSettings } from '@/composables/core/useQuickActionsPreferences.js'
import AppIcon from './AppIcon.vue'
import TierTestChat from '@/components/tiers/TierTestChat.vue'
import TierTestForm from '@/components/tiers/TierTestForm.vue'

const auth = useAuthStore()
const widget = useTemplateRef('widget')
const { position, point, dragging, start, move, finish, keydown, setEdge, toggle, layout } = useQuickActionsPosition(widget)
const event = ref(null)
const chat = ref(null)
const chatOpen = ref(false)
const { preferences, setHidden, setButton, reset } = useQuickActionsPreferences(computed(() => auth.user?.id))
const settingsDialog = useTemplateRef('settingsDialog')
const selected = computed(() => new Set(preferences.value.buttons))
const actions = computed(() => QUICK_ACTIONS.filter(action => selected.value.has(action.key) && (action.key !== 'event' || event.value)))
function hide() { setHidden(true); chatOpen.value = false }
watch(settingsOpen, async (open) => {
  await nextTick()
  const dialog = settingsDialog.value
  if (settingsOpen.value && dialog && !dialog.open) dialog.showModal()
  else if (!settingsOpen.value && dialog?.open) dialog.close()
})
watch(() => selected.value.has('tester-chat'), enabled => { if (!enabled) chatOpen.value = false; else void pollChat() })
watch(() => preferences.value.hidden, hidden => { if (hidden) chatOpen.value = false; else void pollChat(); nextTick(layout) })
const formOpen = ref(false)
const activeTest = ref(null)
const error = ref('')
const opening = ref(false)
const unread = computed(() => chat.value?.unread ?? 0)
let chatTimer, eventTimer, revision = 0, mounted = false, polling = false

async function pollChat() {
  if (!mounted || !auth.user || preferences.value.hidden || !selected.value.has('tester-chat') || document.hidden || polling) return
  const account = auth.user.id, current = revision
  polling = true
  try {
    const data = await tierChatApi.active()
    if (mounted && auth.user?.id === account && revision === current) {
      chat.value = data.chats?.find(row => row.role === 'player') ?? null
    }
  } catch { /* Keep the last known chat until the next poll. */ }
  finally { if (revision === current) polling = false }
}
async function refreshEvent() {
  try {
    const data = await api.get('/site')
    if (mounted) event.value = data.quick_actions_event ?? null
  } catch { /* Keep the last known event. */ }
}
function focus() { void pollChat(); void refreshEvent() }
function markRead() { if (chat.value) chat.value.unread = 0 }
async function openTest() {
  if (opening.value) return
  const account = auth.user?.id
  opening.value = true
  error.value = ''
  try {
    const data = await tierTestsApi.list()
    if (auth.user?.id !== account) return
    activeTest.value = data.my_tests?.find(row => ['pending', 'in_progress'].includes(row.status)) ?? null
    formOpen.value = true
  } catch (e) { error.value = e.message || 'Не удалось открыть запись на тест.' }
  finally { opening.value = false }
}
function created() { void auth.fetchMe(); void pollChat() }
watch(() => auth.user?.id, () => {
  revision++; polling = false; chat.value = null; chatOpen.value = false; formOpen.value = false; error.value = ''
  void pollChat(); void nextTick(layout)
})
watch([chatOpen, actions, () => position.value.collapsed], () => nextTick(layout))
onMounted(async () => {
  mounted = true
  void pollChat()
  chatTimer = setInterval(pollChat, 15000)
  eventTimer = setInterval(refreshEvent, 60000)
  window.addEventListener('focus', focus)
  document.addEventListener('visibilitychange', focus)
  window.addEventListener('apex:site-settings-updated', refreshEvent)
  try { const data = await siteApi.info(); if (mounted) event.value = data.quick_actions_event ?? null } catch { /* Rest of widget works without event. */ }
})
onUnmounted(() => {
  mounted = false; revision++; clearInterval(chatTimer); clearInterval(eventTimer)
  window.removeEventListener('focus', focus); document.removeEventListener('visibilitychange', focus)
  window.removeEventListener('apex:site-settings-updated', refreshEvent)
})
</script>

<template>
  <Teleport to="body">
    <aside v-if="auth.user && !preferences.hidden" ref="widget" class="quick-actions" :class="{ 'quick-actions--chat': chatOpen && !position.collapsed, 'is-dragging': dragging }" :style="{ left: point.x + 'px', top: point.y + 'px' }" aria-label="Быстрые действия">
      <header class="quick-actions__header">
        <button type="button" class="quick-actions__drag" aria-label="Переместить быстрые действия" title="Перетащи к любому краю. Стрелки на клавиатуре меняют край." @pointerdown="start" @pointermove="move" @pointerup="finish" @pointercancel="finish" @lostpointercapture="finish" @keydown="keydown"><span aria-hidden="true">⠿</span> Быстрые действия <b v-if="position.collapsed && selected.has('tester-chat') && unread" class="quick-actions__badge">{{ unread }}</b></button>
        <button type="button" class="quick-actions__control quick-actions__configure" aria-label="Настроить быстрые действия" title="Настройки" @click="openQuickActionsSettings">⚙</button>
        <button type="button" class="quick-actions__control" aria-label="Скрыть быстрые действия" title="Вернуть можно через меню профиля" @click="hide">×</button>
        <button type="button" class="quick-actions__collapse" :aria-label="position.collapsed ? 'Развернуть быстрые действия' : 'Свернуть быстрые действия'" :aria-expanded="!position.collapsed" @click="toggle">{{ position.collapsed ? '+' : '−' }}</button>
      </header>
      <div v-if="!position.collapsed" class="quick-actions__body">
        <nav aria-label="Быстрые переходы">
          <template v-for="action in actions" :key="action.key">
            <RouterLink v-if="action.key === 'event'" class="quick-actions__item quick-actions__event" :to="event.path"><AppIcon icon="sparkles" :size="18"/><span><strong>Ивент · {{ event.title }}</strong><small v-if="event.description">{{ event.description }}</small></span></RouterLink>
            <RouterLink v-else-if="action.path" class="quick-actions__item" :to="action.path"><AppIcon :icon="action.icon" :size="18"/><span>{{ action.label }}</span></RouterLink>
            <button v-else-if="action.key === 'tester-chat'" type="button" class="quick-actions__item" :aria-expanded="chatOpen" @click="chatOpen = !chatOpen"><AppIcon icon="chat" :size="18"/><span>Чат с тестером<small v-if="chat?.status === 'pending'">Заявка ждёт тестера</small><small v-else-if="chat?.other?.username">{{ chat.other.username }}</small></span><b v-if="unread" class="quick-actions__badge">{{ unread }}</b></button>
            <button v-else-if="action.key === 'compose'" type="button" class="quick-actions__item" @click="openFeedComposer()"><AppIcon icon="chat" :size="18"/><span>{{ action.label }}</span></button>
            <button v-else-if="action.key === 'tier-test'" type="button" class="quick-actions__item" :disabled="opening" @click="openTest"><AppIcon icon="trophy" :size="18"/><span>{{ opening ? 'Открываем…' : action.label }}</span></button>
          </template>
          <p v-if="!actions.length" class="quick-actions__empty">Добавь нужные кнопки в настройках.</p>
        </nav>
        <p v-if="error" class="quick-actions__error" role="alert">{{ error }}</p>
        <section v-if="chatOpen" class="quick-actions__chat" aria-label="Чат с тестером">
          <header><strong>Чат с тестером</strong><button type="button" aria-label="Свернуть чат с тестером" @click="chatOpen = false">×</button></header>
          <TierTestChat v-if="chat && chat.status !== 'pending'" :key="chat.tier_test_id" :test-id="chat.tier_test_id" @unread-cleared="markRead" />
          <p v-else-if="chat">Заявка ждёт тестера. Когда он возьмёт её в работу и напишет первым, здесь можно будет ответить.</p>
          <p v-else>Активного теста пока нет. После записи здесь появится чат с твоим тестером.</p>
        </section>
        <button type="button" class="quick-actions__position" @click="openQuickActionsSettings">Настроить виджет</button>
      </div>
    </aside>
    <dialog v-if="auth.user" ref="settingsDialog" class="quick-actions-preferences" aria-labelledby="quick-actions-title" @cancel.prevent="closeQuickActionsSettings" @close="closeQuickActionsSettings">
      <header><h2 id="quick-actions-title">Быстрые действия</h2><button type="button" aria-label="Закрыть настройки быстрых действий" @click="closeQuickActionsSettings">×</button></header>
      <div class="quick-actions-preferences__body">
        <label class="quick-actions-preferences__visibility"><input type="checkbox" :checked="!preferences.hidden" @change="setHidden(!$event.target.checked)"><span>Показывать виджет</span></label>
        <p>Выбери нужные кнопки. Настройки сохраняются в этом браузере для твоего аккаунта.</p>
        <fieldset><legend>Кнопки</legend><div class="quick-actions-preferences__choices">
          <label v-for="action in QUICK_ACTIONS" :key="action.key"><input type="checkbox" :checked="selected.has(action.key)" :data-action="action.key" @change="setButton(action.key, $event.target.checked)"><span>{{ action.label }}<small v-if="action.key === 'event'">Появится, когда на сайте есть ивент</small></span></label>
        </div></fieldset>
        <label class="quick-actions-preferences__edge">Край экрана<select :value="position.edge" @change="setEdge($event.target.value)"><option value="left">Слева</option><option value="right">Справа</option><option value="top">Сверху</option><option value="bottom">Снизу</option></select></label>
        <p>Виджет можно перетаскивать за заголовок. Если скроешь его, настройки останутся в меню профиля → «Быстрые действия».</p>
      </div>
      <footer><button type="button" @click="reset">По умолчанию</button><button type="button" class="quick-actions-preferences__done" @click="closeQuickActionsSettings">Готово</button></footer>
    </dialog>
    <TierTestForm v-model="formOpen" :active-test="activeTest" @created="created" />
  </Teleport>
</template>
<style src="./QuickActionsWidget.css"></style>
