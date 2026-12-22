<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { feedApi } from '@/services/feed/feed.js'
import { openFeedComposer } from '@/composables/feed/useFeedComposer.js'
import { useFeedRealtime } from '@/composables/feed/useFeedRealtime.js'
import FeedPreferencesPanel from './FeedPreferencesPanel.vue'
import FeedVirtualList from './FeedVirtualList.vue'

const props = defineProps({ userId: { type: Number, default: null }, clanId: { type: Number, default: null }, heading: { type: String, default: 'Публикации' }, fullFeed: Boolean })
const auth = useAuthStore(), posts = ref([]), loading = ref(false), error = ref(''), more = ref(false), sort = ref('recommended'), cursor = ref({}), clans = ref([])
const hiddenNotice = ref(null), undoBusy = ref(false)
let revision = 0, mounted = false
const canWrite = computed(() => auth.user && (props.fullFeed || (props.userId && props.userId === auth.user.id) || (props.clanId && clans.value.some(c => c.id === props.clanId))))
async function load(reset = false) {
  if (loading.value && !reset) return
  const request = reset ? ++revision : revision
  if (reset) { cursor.value = {}; posts.value = [] }
  loading.value = true; error.value = ''
  try {
    const filters = { sort: props.fullFeed ? sort.value : 'new', user_id: props.userId, clan_id: props.clanId }
    let data
    try { data = await feedApi.list({ ...filters, ...cursor.value }) }
    catch (e) {
      if (!reset && cursor.value.snapshot && e.status === 422) data = await feedApi.list(filters)
      else throw e
    }
    if (!mounted || request !== revision) return
    const known = new Set(posts.value.map(p => p.id))
    posts.value.push(...data.posts.filter(p => !known.has(p.id)))
    more.value = data.has_more
    cursor.value = data.snapshot ? { snapshot: data.snapshot, page: data.page + 1 } : { before: data.before }
  } catch (e) { if (mounted && request === revision) error.value = e.message || 'Не удалось загрузить ленту.' }
  finally { if (request === revision) loading.value = false }
}
async function publishers() {
  const id = auth.user?.id
  clans.value = []
  if (!id || !props.clanId) return
  try { const data = await feedApi.publishers(); if (id === auth.user?.id) clans.value = data.clans ?? [] } catch { /* Read-only wall still works. */ }
}
let syncing = false, syncTimer, pendingCatchup = false, pendingNew = false
const dirtyIds = new Set()
async function syncLive() {
  if (!mounted || document.visibilityState === 'hidden') return
  if (syncing || loading.value) { clearTimeout(syncTimer); syncTimer = setTimeout(syncLive, 500); return }
  syncing = true
  const ticket = revision, full = pendingCatchup, newPosts = pendingNew
  const changed = new Set(dirtyIds)
  dirtyIds.clear(); pendingCatchup = false; pendingNew = false
  try {
    const ids = posts.value.map(p => p.id)
    const refreshedIds = full ? ids : ids.filter(id => changed.has(id) || changed.has(posts.value.find(p => p.id === id)?.original?.id))
    const fresh = full || newPosts ? await feedApi.list({ sort: props.fullFeed ? sort.value : 'new', user_id: props.userId, clan_id: props.clanId }) : null
    const known = []
    for (let offset = 0; offset < refreshedIds.length; offset += 100) {
      const result = await feedApi.sync(refreshedIds.slice(offset, offset + 100), { sort: props.fullFeed ? sort.value : 'new', user_id: props.userId, clan_id: props.clanId })
      known.push(...result.posts)
    }
    if (!mounted || ticket !== revision) return
    const refreshed = new Map(known.map(p => [p.id, p])), checked = new Set(refreshedIds)
    const stable = posts.value.filter(p => !checked.has(p.id) || refreshed.has(p.id)).map(p => refreshed.get(p.id) ?? p)
    const existing = new Set(stable.map(p => p.id))
    // Never reshuffle cards while someone is writing/reading comments. Ranking is chosen at refresh.
    const additions = fresh?.posts.filter(p => !existing.has(p.id)) ?? []
    const latest = new Map(fresh?.posts.map(p => [p.id, p]) ?? [])
    posts.value = [...additions, ...stable.map(p => latest.get(p.id) ?? p)]
    if (fresh && !ids.length) {
      more.value = fresh.has_more
      cursor.value = fresh.snapshot ? { snapshot: fresh.snapshot, page: fresh.page + 1 } : { before: fresh.before }
    }
  } catch { pendingCatchup = true }
  finally {
    syncing = false
    if (mounted && (pendingNew || dirtyIds.size)) { clearTimeout(syncTimer); syncTimer = setTimeout(syncLive, 500) }
  }
}
useFeedRealtime(events => {
  for (const event of events) {
    if (event.kind === 'catchup') pendingCatchup = true
    else {
      if (event.kind === 'created') pendingNew = true
      dirtyIds.add(event.post_id)
      if (event.kind === 'deleted') posts.value = posts.value.filter(p => p.id !== event.post_id)
    }
  }
  if (pendingCatchup || pendingNew || posts.value.some(p => dirtyIds.has(p.id) || dirtyIds.has(p.original?.id))) void syncLive()
  else dirtyIds.clear()
})
function preferenceChanged(event) {
  if (!props.fullFeed) return
  const change = event.detail
  if (change.enabled && change.kind.startsWith('hide_')) hiddenNotice.value = change
  refresh()
}
async function undoHide() {
  if (!hiddenNotice.value || undoBusy.value) return
  const change = hiddenNotice.value
  undoBusy.value = true
  try {
    await feedApi.preference(change.kind, change.target_id, false)
    hiddenNotice.value = null
    window.dispatchEvent(new CustomEvent('apex:feed-preference', { detail: { ...change, enabled: false } }))
  } catch (e) { error.value = e.message }
  finally { undoBusy.value = false }
}
function published() { pendingNew = true; void syncLive() }
function refresh() { dirtyIds.clear(); pendingCatchup = false; pendingNew = false; clearTimeout(syncTimer); void load(true) }
watch(() => [props.userId, props.clanId, auth.user?.id, sort.value], () => { if (!auth.user && ['friends', 'following'].includes(sort.value)) sort.value = 'recommended'; if (mounted) { hiddenNotice.value = null; void publishers(); refresh() } })
onMounted(() => { mounted = true; refresh(); void publishers(); window.addEventListener('apex:feed-published', published); window.addEventListener('apex:feed-preference', preferenceChanged) })
onUnmounted(() => { mounted = false; revision++; clearTimeout(syncTimer); window.removeEventListener('apex:feed-published', published); window.removeEventListener('apex:feed-preference', preferenceChanged) })
</script>
<template>
  <section class="feed-list" :class="{ 'feed-list--wall': userId || clanId }" :aria-label="heading">
    <header class="feed-list__head"><h2 v-if="!fullFeed">{{ heading }}</h2><div><button type="button" :disabled="loading" @click="refresh">Обновить</button><button v-if="canWrite" type="button" class="feed-list__write" @click="openFeedComposer({ clanId })">Написать пост</button></div></header>
    <nav v-if="fullFeed" class="feed-list__tabs" aria-label="Порядок ленты"><button type="button" :aria-pressed="sort === 'recommended'" @click="sort = 'recommended'">Для тебя</button><button v-if="auth.user" type="button" :aria-pressed="sort === 'friends'" @click="sort = 'friends'">Друзья</button><button v-if="auth.user" type="button" :aria-pressed="sort === 'following'" @click="sort = 'following'">Подписки</button><button type="button" :aria-pressed="sort === 'new'" @click="sort = 'new'">Новые</button></nav>
    <FeedPreferencesPanel v-if="fullFeed" />
    <p v-if="hiddenNotice" class="feed-list__notice" role="status">{{ hiddenNotice.kind === 'hide_post' ? 'Публикация скрыта.' : 'Публикации автора скрыты.' }} <button type="button" :disabled="undoBusy" @click="undoHide">Отменить</button><button type="button" aria-label="Закрыть сообщение" @click="hiddenNotice = null">×</button></p>
    <p v-if="error" class="feed-list__error" role="alert">{{ error }} <button type="button" @click="refresh">Обновить ленту</button></p>
    <p v-if="loading && !posts.length" class="feed-list__hint" role="status">Загружаем публикации…</p>
    <p v-else-if="!posts.length && !error && fullFeed && sort === 'friends'" class="feed-list__empty">У друзей пока нет публикаций. <RouterLink to="/friends">Найти друзей →</RouterLink></p>
    <p v-else-if="!posts.length && !error && fullFeed && sort === 'following'" class="feed-list__empty">Здесь будут посты игроков и кланов, на которых ты подпишешься. Подписаться можно через меню ••• у публикации.</p>
    <p v-else-if="!posts.length && !error" class="feed-list__empty">Пока нет публикаций{{ canWrite ? '. Поделись первой!' : '.' }}</p>
    <FeedVirtualList :key="`${userId || ''}:${clanId || ''}:${sort}:${auth.user?.id || ''}`" :posts="posts" :has-more="more && !error" :loading="loading" @more="load()" @removed="posts = posts.filter(p => p.id !== $event)" />
  </section>
</template>
<style scoped src="./FeedList.css"></style>
