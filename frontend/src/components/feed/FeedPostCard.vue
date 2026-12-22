<script setup>
import { onActivated, onDeactivated, onUnmounted, onMounted, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { feedApi } from '@/services/feed/feed.js'
import { openFeedComposer } from '@/composables/feed/useFeedComposer.js'
import { openReport } from '@/composables/core/useReport.js'
import { confirm } from '@/utils/dialog.js'
import UserName from '@/components/players/UserName.vue'
import { useFeedRealtime } from '@/composables/feed/useFeedRealtime.js'
import FeedCommentRow from './FeedCommentRow.vue'
import FeedLikesDialog from './FeedLikesDialog.vue'
import { useFeedView } from '@/composables/feed/useFeedView.js'
import FeedPostContent from './FeedPostContent.vue'
import ShareToChatButton from '@/components/chat/ShareToChatButton.vue'

const props = defineProps({ post: { type: Object, required: true }, expandComments: Boolean, managed: Boolean })
const emit = defineEmits(['removed'])
const auth = useAuthStore(), entry = ref({ ...props.post })
const busy = ref(false), error = ref(''), commentsOpen = ref(false), comments = ref([]), commentBody = ref(''), commentBusy = ref(false), commentsLoading = ref(false), moreComments = ref(false), commentPage = ref(1)
const replyTo = ref(null), replies = ref({}), commentInput = useTemplateRef('commentInput')
const likesOpen = ref(false), viewTarget = useTemplateRef('viewTarget')
const editing = ref(false), editBody = ref(''), menuOpen = ref(false)
function startEdit() { editBody.value = entry.value.body; editing.value = true; menuOpen.value = false }
async function saveEdit() {
  if (busy.value) return
  busy.value = true; error.value = ''
  try { const data = await feedApi.update(entry.value.id, editBody.value); entry.value = data.post; editing.value = false }
  catch (e) { error.value = Object.values(e.errors || {}).flat()[0] || e.message }
  finally { busy.value = false }
}
async function preference(kind) {
  if (busy.value) return
  const target_id = kind === 'hide_post' ? entry.value.id : (entry.value.clan?.id ?? entry.value.author.id)
  const enabled = kind.startsWith('follow_') ? !entry.value.following : true
  busy.value = true; error.value = ''
  try {
    await feedApi.preference(kind, target_id, enabled)
    menuOpen.value = false
    window.dispatchEvent(new CustomEvent('apex:feed-preference', { detail: { kind, target_id, enabled } }))
  } catch (e) { error.value = e.message }
  finally { busy.value = false }
}
function changedPreference(event) {
  const { kind, target_id, enabled } = event.detail
  if (kind === (entry.value.clan ? 'follow_clan' : 'follow_user') && target_id === (entry.value.clan?.id ?? entry.value.author.id)) entry.value.following = enabled
}
onMounted(() => window.addEventListener('apex:feed-preference', changedPreference))
onUnmounted(() => window.removeEventListener('apex:feed-preference', changedPreference))

useFeedView(viewTarget, () => entry.value.id, count => { entry.value.views_count = Math.max(entry.value.views_count ?? 0, count) })
const when = value => new Date(value).toLocaleString('ru-RU', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
watch(() => props.post, value => { if (!busy.value && !commentBusy.value) entry.value = { ...value } })
async function like() {
  if (!auth.user || busy.value) return
  busy.value = true; error.value = ''
  try { Object.assign(entry.value, await feedApi.like(entry.value.id, !entry.value.liked)) } catch (e) { error.value = e.message } finally { busy.value = false }
}
async function loadComments(reset = false) {
  if (commentsLoading.value) return
  commentsLoading.value = true; error.value = ''
  try {
    const data = await feedApi.comments(entry.value.id, reset ? 1 : commentPage.value + 1)
    comments.value = reset ? data.data : [...comments.value, ...data.data.filter(c => !comments.value.some(existing => existing.id === c.id))]
    commentPage.value = data.current_page; moreComments.value = data.current_page < data.last_page
  } catch (e) { error.value = e.message } finally { commentsLoading.value = false }
}
watch(() => props.expandComments, expand => { if (expand && !commentsOpen.value) { commentsOpen.value = true; void loadComments(true) } }, { immediate: true })
function toggleComments() { commentsOpen.value = !commentsOpen.value; if (commentsOpen.value) void loadComments(true) }
async function addComment() {
  if (commentBusy.value || !commentBody.value.trim()) return
  commentBusy.value = true; error.value = ''
  try { const data = await feedApi.comment(entry.value.id, commentBody.value.trim(), replyTo.value?.id ?? null); if (data.comment.parent_id) {
      const root = comments.value.find(c => c.id === data.comment.parent_id)
      if (root) root.replies_count = (root.replies_count ?? 0) + 1
      const thread = replies.value[data.comment.parent_id]
      if (thread) { if (!thread.items.some(c => c.id === data.comment.id)) thread.items.push(data.comment) }
      else await loadReplies(data.comment.parent_id)
    } else { if (!comments.value.some(c => c.id === data.comment.id)) comments.value.unshift(data.comment) }
    entry.value.comments_count++; commentBody.value = ''; replyTo.value = null } catch (e) { error.value = Object.values(e.errors || {}).flat()[0] || e.message } finally { commentBusy.value = false }
}
async function remove() {
  if (busy.value || !await confirm('Удалить эту публикацию?', { title: 'Удалить пост', confirmText: 'Удалить' })) return
  busy.value = true
  try { await feedApi.remove(entry.value.id); emit('removed', entry.value.id) } catch (e) { error.value = e.message } finally { busy.value = false }
}
async function loadReplies(rootId, more = false) {
  const previous = replies.value[rootId]
  if (previous?.loading) return
  if (!replies.value[rootId]) replies.value[rootId] = { items: [], page: 0, more: false, loading: false }
  const thread = replies.value[rootId]
  thread.loading = true
  try {
    const result = await feedApi.comments(entry.value.id, more ? thread.page + 1 : 1, rootId)
    thread.items = more ? [...thread.items, ...result.data.filter(c => !thread.items.some(existing => existing.id === c.id))] : result.data
    thread.page = result.current_page; thread.more = result.current_page < result.last_page
  } catch (e) { error.value = e.message; if (!more) delete replies.value[rootId] } finally { thread.loading = false }
}
async function answer(comment) { replyTo.value = comment; await nextTick(); commentInput.value?.focus() }
function updatedComment(comment) {
  const current = comment.parent_id ? replies.value[comment.parent_id]?.items.find(c => c.id === comment.id) : comments.value.find(c => c.id === comment.id)
  if (current) Object.assign(current, comment)
}
async function removeComment(comment) {
  if (commentBusy.value) return
  commentBusy.value = true
  try {
    const result = await feedApi.removeComment(comment.id)
    if (comment.parent_id) {
      const thread = replies.value[comment.parent_id]
      if (thread) thread.items = thread.items.filter(c => c.id !== comment.id)
      const root = comments.value.find(c => c.id === comment.parent_id)
      if (root) root.replies_count = Math.max(0, (root.replies_count ?? 0) - 1)
    } else { comments.value = comments.value.filter(c => c.id !== comment.id); delete replies.value[comment.id] }
    if (replyTo.value?.id === comment.id || replyTo.value?.parent_id === comment.id) replyTo.value = null
    entry.value.comments_count = Math.max(0, entry.value.comments_count - (result.deleted_count ?? 1))
  } catch (e) { error.value = e.message } finally { commentBusy.value = false }
}
let alive = true, active = true, liveBusy = false, livePending = false, refreshPost = false
onActivated(() => { active = true }); onDeactivated(() => { active = false }); onUnmounted(() => { alive = false })
async function syncComments() {
  if (!alive || !active || !commentsOpen.value) return
  if (liveBusy || commentBusy.value || commentsLoading.value) { livePending = true; return }
  liveBusy = true
  try {
    const roots = []
    let last = 1
    for (let page = 1; page <= commentPage.value && page <= last; page++) {
      const result = await feedApi.comments(entry.value.id, page)
      roots.push(...result.data); last = result.last_page
    }
    const threads = {}
    for (const root of roots) {
      if (!replies.value[root.id] && !root.replies_count) continue
      const items = []; let current = 0, lastPage = 1
      const pages = Math.max(1, replies.value[root.id]?.page ?? 1)
      while (current < pages && current < lastPage) {
        const result = await feedApi.comments(entry.value.id, current + 1, root.id)
        items.push(...result.data); current = result.current_page; lastPage = result.last_page
      }
      threads[root.id] = { items, page: current, more: current < lastPage, loading: false }
    }
    if (!alive || commentBusy.value) { livePending = true; return }
    comments.value = roots; moreComments.value = commentPage.value < last
    replies.value = threads
  } catch { /* Preserve comments and draft until the next successful sync. */ }
  finally { liveBusy = false; if (livePending && alive && active) { livePending = false; setTimeout(syncComments, 500) } }
}
useFeedRealtime(async events => {
  if (!events.some(e => e.kind === 'catchup' || e.post_id === entry.value.id || e.post_id === entry.value.original?.id)) return
  if (events.some(e => e.kind === 'deleted' && e.post_id === entry.value.id)) { emit('removed', entry.value.id); return }
  if (refreshPost) return
  refreshPost = true
  try {
    if (!props.managed) {
      const result = await feedApi.show(entry.value.id)
      if (alive && !busy.value && !commentBusy.value) entry.value = result.post
    }
    if (events.some(e => e.kind === 'comment' || e.kind === 'catchup')) await syncComments()
  } catch (e) { if (alive && e.status === 404) emit('removed', entry.value.id) }
  finally { refreshPost = false }
})
</script>
<template>
  <article class="feed-post" :aria-label="`Публикация ${entry.clan?.name || entry.author.username}`">
    <header ref="viewTarget" class="feed-post__header">
      <RouterLink class="feed-post__avatar" :to="entry.clan ? `/clans/${entry.clan.id}` : `/user/${entry.author.username}`"><img v-if="entry.clan ? entry.clan.avatar_url : entry.author.avatar_url" :src="entry.clan ? entry.clan.avatar_url : entry.author.avatar_url" alt="" loading="lazy"><span v-else>{{ (entry.clan?.tag || entry.author.username).charAt(0) }}</span></RouterLink>
      <div class="feed-post__byline"><RouterLink class="feed-post__identity" :to="entry.clan ? `/clans/${entry.clan.id}` : `/user/${entry.author.username}`"><strong v-if="entry.clan">[{{ entry.clan.tag }}] {{ entry.clan.name }}</strong><UserName v-else :user="entry.author" compact /></RouterLink><div><RouterLink class="feed-post__time" :to="`/feed/posts/${entry.id}`"><time :datetime="entry.created_at">{{ when(entry.created_at) }}</time></RouterLink><span v-if="entry.edited_at" :title="when(entry.edited_at)"> · изменено</span><span v-if="entry.is_repost"> · репост</span><span v-else-if="entry.clan"> · <UserName :user="entry.author" compact /></span></div></div>
      <div v-if="auth.user" class="feed-post__menu" @keydown.esc="menuOpen = false">
        <button type="button" class="feed-post__menu-trigger" :aria-expanded="menuOpen" aria-label="Действия с постом" @click="menuOpen = !menuOpen">•••</button>
        <template v-if="menuOpen"><button class="feed-post__menu-backdrop" type="button" aria-label="Закрыть действия" @click="menuOpen = false"></button><div class="feed-post__menu-panel">
          <button v-if="entry.can_edit" type="button" @click="startEdit">Редактировать</button>
          <button v-if="entry.clan || auth.user.id !== entry.author.id" type="button" :disabled="busy" @click="preference(entry.clan ? 'follow_clan' : 'follow_user')">{{ entry.following ? 'Отписаться' : (entry.clan ? 'Подписаться на клан' : 'Подписаться') }}</button>
          <button type="button" :disabled="busy" @click="preference('hide_post')">Не интересно</button>
          <button v-if="entry.clan || auth.user.id !== entry.author.id" type="button" :disabled="busy" @click="preference(entry.clan ? 'hide_clan' : 'hide_user')">{{ entry.clan ? 'Скрыть публикации клана' : 'Скрыть публикации автора' }}</button>
        </div></template>
      </div>
      <button v-if="entry.can_delete" type="button" class="feed-post__delete" :disabled="busy" aria-label="Удалить пост" title="Удалить пост" @click="remove">×</button>
    </header>
    <form v-if="editing" class="feed-edit" @submit.prevent="saveEdit"><label :for="`feed-edit-${entry.id}`">Редактирование поста</label><textarea :id="`feed-edit-${entry.id}`" v-model="editBody" maxlength="5000" rows="4" :disabled="busy"></textarea><div><button type="button" :disabled="busy" @click="editing = false">Отмена</button><button type="submit" :disabled="busy || (!editBody.trim() && !entry.attachment && !entry.is_repost)">{{ busy ? 'Сохраняем…' : 'Сохранить' }}</button></div></form>
    <FeedPostContent v-else :post="entry" />
    <template v-if="entry.is_repost"><FeedPostContent v-if="entry.original" :post="entry.original" quoted /><p v-else class="feed-post__muted">Оригинальная запись удалена или недоступна.</p></template>
    <footer class="feed-post__actions">
      <div class="feed-post__likes"><button type="button" class="feed-post__like" :aria-pressed="entry.liked" :aria-label="entry.liked ? 'Убрать лайк' : 'Поставить лайк'" :disabled="!auth.user || busy" @click="like"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20.8 4.6a5.4 5.4 0 0 0-7.6 0L12 5.8l-1.2-1.2a5.4 5.4 0 0 0-7.6 7.6L12 21l8.8-8.8a5.4 5.4 0 0 0 0-7.6Z"/></svg><span>Нравится</span></button><button v-if="entry.likes_count" type="button" class="feed-post__like-count" :aria-label="`Кто поставил лайк · ${entry.likes_count}`" title="Кто поставил лайк" @click="likesOpen = true">{{ entry.likes_count }}</button></div>
      <button type="button" :aria-expanded="commentsOpen" @click="toggleComments"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2Z"/></svg><span>{{ entry.comments_count || 'Комментировать' }}</span></button>
      <button type="button" :disabled="!auth.user || (entry.is_repost && !entry.original)" @click="openFeedComposer({ source: entry })"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="m14 3 7 7-7 7v-4c-6 0-9 3-11 7 0-9 4-13 11-13V3Z"/></svg><span>{{ entry.reposts_count || 'Поделиться' }}</span></button>
      <button v-if="auth.user && auth.user.id !== entry.author.id" type="button" class="feed-post__report" @click="openReport({ type: 'feed_post', id: entry.id, name: `Пост ${entry.clan?.name || entry.author.username}` })">Пожаловаться</button>
      <ShareToChatButton :path="`/feed/posts/${entry.id}`" label="В сообщения" />
      <span class="feed-post__views" :title="`Просмотров: ${entry.views_count || 0}`" :aria-label="`Просмотров: ${entry.views_count || 0}`"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12Z"/><circle cx="12" cy="12" r="3"/></svg>{{ entry.views_count || 0 }}</span>
    </footer>
    <FeedLikesDialog v-if="likesOpen" v-model="likesOpen" :post-id="entry.id" />
    <p v-if="!auth.user" class="feed-post__muted"><RouterLink to="/login">Войди</RouterLink>, чтобы поставить лайк, написать комментарий или поделиться.</p>
    <section v-if="commentsOpen" class="feed-comments" aria-label="Комментарии к посту">
      <div class="feed-comments__list"><p v-if="commentsLoading" role="status">Загрузка комментариев…</p><p v-else-if="!comments.length" class="feed-post__muted">Комментариев пока нет. Будь первым.</p>
        <FeedCommentRow v-for="comment in comments" :key="comment.id" :comment="comment" :can-reply="!!auth.user" :busy="commentBusy" @reply="answer" @remove="removeComment" @updated="updatedComment">
          <button v-if="comment.replies_count && !replies[comment.id]" type="button" class="feed-comments__replies-toggle" @click="loadReplies(comment.id)">Показать ответы · {{ comment.replies_count }}</button>
          <div v-if="replies[comment.id]" class="feed-comments__replies"><FeedCommentRow v-for="reply in replies[comment.id].items" :key="reply.id" :comment="reply" :can-reply="!!auth.user" :busy="commentBusy" @reply="answer" @remove="removeComment" @updated="updatedComment"/><button v-if="replies[comment.id].more" type="button" class="feed-comments__replies-toggle" :disabled="replies[comment.id].loading" @click="loadReplies(comment.id,true)">Ещё ответы</button></div>
        </FeedCommentRow>
        <button v-if="moreComments" type="button" class="feed-comments__more" :disabled="commentsLoading" @click="loadComments()">Ещё комментарии</button>
      </div>
      <form v-if="auth.user" class="feed-comments__form" @submit.prevent="addComment">
        <div v-if="replyTo" class="feed-comments__reply-context">Ответ <UserName :user="replyTo.author" compact/><button type="button" aria-label="Отменить ответ" @click="replyTo = null">×</button></div>
        <label class="feed-comments__label" :for="`feed-comment-${entry.id}`">{{ replyTo ? 'Твой ответ' : 'Твой комментарий' }}</label>
        <div class="feed-comments__input"><span class="feed-comments__self"><img v-if="auth.user.avatar_url" :src="auth.user.avatar_url" alt=""><span v-else>{{ auth.user.username?.charAt(0) }}</span></span><textarea :id="`feed-comment-${entry.id}`" ref="commentInput" v-model="commentBody" maxlength="2000" rows="1" :placeholder="replyTo ? 'Написать ответ…' : 'Написать комментарий…'"></textarea><button type="submit" :disabled="commentBusy || !commentBody.trim()" :aria-label="commentBusy ? 'Отправляем' : 'Отправить комментарий'"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="m3 3 19 9-19 9 4-9-4-9Zm4 9h15"/></svg></button></div>
      </form>
    </section>
    <p v-if="error" class="feed-error" role="alert">{{ error }}</p>
  </article>
</template>
<style src="./FeedPostCard.css"></style>
