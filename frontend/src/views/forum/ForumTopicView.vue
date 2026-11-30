<script setup>
import { confirm as confirmDialog } from '@/utils/dialog.js'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { forumApi } from '@/services/forum/forum.js'
import { userLink } from '@/utils/links.js'
import { useAuthStore } from '@/stores/core/auth.js'
import { openReport } from '@/composables/core/useReport.js'
import UserName from '@/components/players/UserName.vue'
import AppIcon from '@/components/core/AppIcon.vue'
import ForumAttachmentsInput from '@/components/forum/ForumAttachmentsInput.vue'
import ForumReplyNode from '@/components/forum/ForumReplyNode.vue'
import FileDropOverlay from '@/components/core/FileDropOverlay.vue'
import ImageLightbox from '@/components/core/ImageLightbox.vue'
import LinkifiedText from '@/components/core/LinkifiedText.vue'
import { filesFromClipboard, useFileDrop } from '@/composables/core/useFileDrop.js'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const loading = ref(true)
const error = ref('')
const notice = ref('')

const topic = ref(null)
const replies = ref([])
const repliesCount = ref(0)
const maxDepth = ref(8)
const canReply = ref(true)

const replyBody = ref('')
const replyAttachments = ref([])
const replyParent = ref(null)
const sending = ref(false)
const replyEditSaving=ref(false)
const replyUploadState=ref({uploading:false,errors:false})
const replyOrder=ref('oldest')
const displayReplies=computed(()=>[...replies.value].sort((a,b)=>(replyOrder.value==='oldest'?1:-1)*((new Date(a.created_at)-new Date(b.created_at))||a.id-b.id)))
let alive=true,loadVersion=0

const editingTopic = ref(false)
const editTitle = ref('')
const editBody = ref('')

const editingReply = ref(null)
const editReplyBody = ref('')

const topicId = computed(() => route.params.id)

/*
 * Скриншот из буфера (Ctrl+V в ответе) и файлы, брошенные на форму
 * ответа, — во вложения. Обычный текст вставляется как раньше.
 */
const replyAttachInput = ref(null)

function onReplyPaste(event) {
  const files = filesFromClipboard(event)

  if (!files.length) return

  event.preventDefault()
  replyAttachInput.value?.addFiles(files)
}

const { dragging: dropActive, dropHandlers } = useFileDrop((files) => replyAttachInput.value?.addFiles(files),{enabled:()=>!sending.value})

/** Картинки темы поверх страницы: { images, start } или null. */
const lightbox = ref(null)

function openTopicImage(file) {
  const images = (topic.value?.attachments || []).filter((a) => a.is_image)

  lightbox.value = { images, start: Math.max(0, images.findIndex((a) => a.id === file.id)) }
}

const parentReply = computed(() => {
  if (!replyParent.value) return null
  return findReply(replies.value, replyParent.value.id)
})

const replyProgress = computed(() => {
  return Math.min(100, Math.round((replyBody.value.length / 20000) * 100))
})

const topicCategoryColor = computed(() => {
  return topic.value?.category?.color || 'var(--accent)'
})

const topicInitial = computed(() => {
  return (topic.value?.author?.username || 'И').charAt(0).toUpperCase()
})

const topicStatus = computed(() => {
  if (topic.value?.is_locked) {
    return {
      label: 'Закрыто',
      icon: 'close',
      class: 'status--locked',
    }
  }

  if (topic.value?.is_pinned) {
    return {
      label: 'Закреплено',
      icon: 'target',
      class: 'status--pinned',
    }
  }

  return {
    label: 'Активно',
    icon: 'sparkles',
    class: 'status--active',
  }
})

function findReply(list, id) {
  for (const item of list) {
    if (item.id === id) return item

    const found = findReply(item.children ?? [], id)

    if (found) return found
  }

  return null
}

async function load(quiet=false) {
 const version=++loadVersion,target=topicId.value
 if(!quiet)loading.value=true
 error.value=''
 try{
  const data=await forumApi.topic(target)
  if(!alive||version!==loadVersion)return
  topic.value=data.topic;replies.value=data.replies??[];repliesCount.value=data.replies_count??0;maxDepth.value=data.max_depth??8;canReply.value=data.can_reply!==false
 }catch(e){if(alive&&version===loadVersion)error.value=e.status===404?'Тема не найдена или удалена.':e.message||'Не удалось загрузить тему.'}
 finally{if(alive&&version===loadVersion)loading.value=false}
}
function focusComposer(){nextTick(()=>{document.getElementById('reply-composer')?.scrollIntoView({block:'center',behavior:window.matchMedia?.('(prefers-reduced-motion: reduce)').matches?'instant':'smooth'});document.getElementById('reply-input')?.focus({preventScroll:true})})}

/* ---------------- Ответы ---------------- */

function setReplyParent(reply) {
  replyParent.value = reply

  focusComposer()
}

function clearReplyParent() {
  replyParent.value = null
}

async function sendReply() {
  if (sending.value||!auth.isAuthenticated||!canReply.value||replyUploadState.value.uploading||replyUploadState.value.errors||replyAttachInput.value?.uploading||replyAttachInput.value?.hasErrors||!replyBody.value.trim()) return
  const target=topicId.value

  sending.value = true
  error.value = ''
  notice.value = ''

  try {
    const result=await forumApi.reply(target, {
      body: replyBody.value,
      parent_id: replyParent.value?.id ?? null,
      attachments: replyAttachments.value.map((a) => a.id),
    })

    if(!alive||target!==topicId.value)return
    replyBody.value = ''
    replyAttachments.value = []
    replyParent.value = null
    notice.value = 'Ответ добавлен.'

    await load(true)
    if(result.reply?.id)nextTick(()=>document.getElementById('reply-'+result.reply.id)?.scrollIntoView({block:'center'}))
  } catch (e) {
    if(alive&&target===topicId.value)error.value = e.message || 'Не удалось отправить ответ.'
  } finally {
    sending.value = false
  }
}

async function toggleLike(reply) {
  if (!auth.isAuthenticated) {
    router.push({ name: 'login', query:{redirect:route.fullPath} })
    return
  }

  try {
    const result = await forumApi.like('reply', reply.id)

    reply.liked = result.liked
    reply.likes_count = result.count
  } catch (e) {
    error.value = e.message || 'Не удалось поставить лайк.'
  }
}

function startEditReply(reply) {
  editingReply.value = reply
  editReplyBody.value = reply.body

  nextTick(()=>document.querySelector('[data-edit-for="'+reply.id+'"] textarea')?.focus())

}

async function saveReply() {
  if (!editingReply.value||replyEditSaving.value||!editReplyBody.value.trim()) return
  replyEditSaving.value=true

  try {
    await forumApi.updateReply(editingReply.value.id, {
      body: editReplyBody.value,
    })

    editingReply.value = null
    notice.value = 'Сообщение обновлено.'

    await load(true)
  } catch (e) {
    error.value = e.message || 'Не удалось сохранить сообщение.'
  } finally {replyEditSaving.value=false}
}

async function removeReply(reply) {
  const hasChildren = (reply.children ?? []).length > 0

  const message = hasChildren
      ? 'Удалить это сообщение вместе со всеми ответами в ветке?'
      : 'Удалить это сообщение?'

  if (!await confirmDialog(message)) return

  try {
    await forumApi.deleteReply(reply.id)

    notice.value = 'Сообщение удалено.'

    await load(true)
  } catch (e) {
    error.value = e.message || 'Не удалось удалить сообщение.'
  }
}

/* ---------------- Тема ---------------- */

async function toggleTopicLike() {
  if (!auth.isAuthenticated) {
    router.push({ name: 'login', query:{redirect:route.fullPath} })
    return
  }

  try {
    const result = await forumApi.like('topic', topic.value.id)

    topic.value.liked = result.liked
    topic.value.likes_count = result.count
  } catch (e) {
    error.value = e.message || 'Не удалось поставить лайк.'
  }
}

function startEditTopic() {
  editingTopic.value = true
  editTitle.value = topic.value.title
  editBody.value = topic.value.body
}

async function saveTopic() {
  try {
    await forumApi.updateTopic(topicId.value, {
      title: editTitle.value,
      body: editBody.value,
    })

    editingTopic.value = false
    notice.value = 'Тема обновлена.'

    await load(true)
  } catch (e) {
    error.value = e.message || 'Не удалось сохранить тему.'
  }
}

async function removeTopic() {
  if (!await confirmDialog('Удалить тему? Действие необратимо.')) return

  try {
    await forumApi.deleteTopic(topicId.value)

    router.push({ name: 'forum' })
  } catch (e) {
    error.value = e.message || 'Не удалось удалить тему.'
  }
}

function formatDate(value) {
  if (!value) return ''

  return new Date(value).toLocaleString('ru-RU', {
    day: '2-digit',
    month: 'long',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

watch(topicId, () => {
  replyParent.value = null
  replyBody.value='';replyAttachments.value=[];editingReply.value=null;editingTopic.value=false;topic.value=null;replies.value=[];notice.value='';replyUploadState.value={uploading:false,errors:false}
  load()
})

onMounted(load)
onBeforeUnmount(()=>{alive=false;loadVersion++})
</script>

<template>
 <main class="topic-page ft">
  <nav class="ft-breadcrumbs" aria-label="Навигация темы"><RouterLink :to="{name:'forum',query:route.query}">← Форум</RouterLink><span v-if="topic?.category">/</span><RouterLink v-if="topic?.category" :to="{name:'forum',query:{category:topic.category.slug}}">{{topic.category.name}}</RouterLink></nav>
  <div v-if="loading&&!topic" class="ft-state" role="status">Загружаем обсуждение…</div>
  <div v-else-if="!topic" class="ft-state" role="alert"><p>{{error||'Тема не найдена'}}</p><button @click="load()">Попробовать снова</button></div>
  <template v-else>
   <header class="ft-title"><div><div class="ft-status"><span v-if="topic.is_pinned">Закреплено</span><span v-if="topic.is_locked">Тема закрыта</span></div><h1>{{topic.title}}</h1><p>{{repliesCount}} ответов <span>·</span> {{topic.views}} просмотров</p></div><button v-if="auth.isAuthenticated&&canReply" class="ft-primary" @click="focusComposer">Ответить в теме</button><RouterLink v-else-if="canReply" class="ft-primary" :to="{name:'login',query:{redirect:route.fullPath}}">Войти и ответить</RouterLink></header>
   <p v-if="error" class="ft-alert ft-alert--error" role="alert">{{error}}</p><p v-if="notice" class="ft-alert" role="status">{{notice}}</p>
   <div class="ft-layout">
    <div class="ft-main">
     <article class="ft-post">
      <header class="ft-post-author"><RouterLink v-if="topic.author" :to="userLink(topic.author)" class="ft-avatar" tabindex="-1" aria-hidden="true"><img v-if="topic.author.avatar_url" :src="topic.author.avatar_url" alt=""/><span v-else>{{topicInitial}}</span></RouterLink><div><RouterLink v-if="topic.author" :to="userLink(topic.author)"><UserName :user="topic.author" compact/></RouterLink><b v-else>Удалённый пользователь</b><time :datetime="topic.created_at">{{formatDate(topic.created_at)}}</time></div><span class="ft-original">Первое сообщение</span></header>
      <form v-if="editingTopic" class="ft-editor" @submit.prevent="saveTopic"><label for="edit-topic-title">Заголовок</label><input id="edit-topic-title" v-model="editTitle" maxlength="200" required/><label for="edit-topic-body">Сообщение</label><textarea id="edit-topic-body" v-model="editBody" rows="9" maxlength="30000" required/><div class="ft-editor-actions"><button type="button" @click="editingTopic=false">Отмена</button><button class="ft-primary" :disabled="!editTitle.trim()||!editBody.trim()">Сохранить</button></div></form>
      <div v-else class="ft-post-body"><LinkifiedText :text="topic.body"/></div>
      <div v-if="topic.attachments?.length" class="ft-attachments"><template v-for="file in topic.attachments" :key="file.id"><button v-if="file.is_image" type="button" class="ft-image" :aria-label="'Открыть '+file.name" @click="openTopicImage(file)"><img :src="file.url" :alt="file.name" loading="lazy"/></button><a v-else class="ft-file" :href="file.url" target="_blank" rel="noopener"><AppIcon icon="doc" :size="22"/><span><b>{{file.name}}</b><small>{{file.size}}</small></span></a></template></div>
      <footer class="ft-post-actions"><button type="button" :class="{'is-liked':topic.liked}" :aria-label="topic.liked?'Убрать отметку нравится':'Нравится'" @click="toggleTopicLike"><AppIcon icon="heart" :size="15"/>{{topic.likes_count||0}}</button><button v-if="auth.isAuthenticated&&canReply" type="button" @click="clearReplyParent();focusComposer()">Ответить</button><details v-if="auth.isAuthenticated" class="ft-more"><summary>Действия</summary><div><button v-if="topic.can_edit" type="button" @click="startEditTopic">Изменить тему</button><button type="button" @click="openReport({type:'forum_topic',id:topic.id,name:topic.title})">Пожаловаться</button><button v-if="topic.can_delete" type="button" @click="removeTopic">Удалить тему</button></div></details></footer>
     </article>
     <section id="thread-replies" class="ft-thread" aria-labelledby="replies-heading">
      <header class="ft-thread-header"><h2 id="replies-heading">Ответы <span>{{repliesCount}}</span></h2><select v-if="replies.length>1" v-model="replyOrder" aria-label="Порядок ответов"><option value="oldest">Сначала старые</option><option value="newest">Сначала новые</option></select></header>
      <p v-if="!replies.length" class="ft-empty">Ответов пока нет. Можно начать обсуждение.</p>
      <ForumReplyNode v-for="reply in displayReplies" :key="reply.id" :reply="reply" :topic-author-id="topic.author?.id" :editing-id="editingReply?.id" :can-reply="canReply&&auth.isAuthenticated" @reply="setReplyParent" @like="toggleLike" @edit="startEditReply" @delete="removeReply">
       <template #editor="{reply:target}"><form v-if="editingReply?.id===target.id" class="ft-editor ft-reply-editor" :data-edit-for="target.id" @submit.prevent="saveReply"><label :for="'edit-reply-'+target.id">Редактировать ответ</label><textarea :id="'edit-reply-'+target.id" v-model="editReplyBody" rows="5" maxlength="20000" :disabled="replyEditSaving" required/><div class="ft-editor-actions"><button type="button" :disabled="replyEditSaving" @click="editingReply=null">Отмена</button><button class="ft-primary" :disabled="replyEditSaving||!editReplyBody.trim()">{{replyEditSaving?'Сохраняем…':'Сохранить'}}</button></div></form></template>
      </ForumReplyNode>
      <div id="thread-end"/>
     </section>
     <section v-if="auth.isAuthenticated&&canReply" id="reply-composer" class="ft-composer" v-on="dropHandlers" aria-labelledby="composer-heading">
      <FileDropOverlay v-if="dropActive" hint="Можно перетащить несколько файлов до 10 МБ каждый"/>
      <header><h2 id="composer-heading">{{parentReply?'Ответ на сообщение':'Твой ответ'}}</h2><span>{{replyBody.length}} / 20 000</span></header>
      <div v-if="parentReply" class="ft-quote"><div><b>{{parentReply.author?.username||'Игрок'}}</b><p>{{(parentReply.body||'').slice(0,220)}}</p></div><button type="button" :disabled="sending" aria-label="Отменить ответ на сообщение" @click="clearReplyParent"><AppIcon icon="close" :size="15"/></button></div>
      <label class="ft-sr-only" for="reply-input">Текст ответа</label><textarea id="reply-input" v-model="replyBody" rows="6" maxlength="20000" :disabled="sending" placeholder="Напиши ответ…" @paste="onReplyPaste" @keydown.ctrl.enter.prevent="sendReply" @keydown.meta.enter.prevent="sendReply"/>
      <ForumAttachmentsInput :key="topicId" ref="replyAttachInput" v-model="replyAttachments" :disabled="sending" @state-change="replyUploadState=$event"/>
      <footer><span>Ctrl + Enter — отправить</span><button class="ft-primary" type="button" :disabled="sending||replyUploadState.uploading||replyUploadState.errors||!replyBody.trim()" @click="sendReply">{{sending?'Отправляем…':'Отправить ответ'}}</button></footer>
     </section>
     <div v-else-if="!canReply" class="ft-state ft-state--small">Тема закрыта. Новые ответы недоступны.</div>
     <div v-else class="ft-state ft-state--small"><p>Войди, чтобы ответить и прикрепить файлы.</p><RouterLink class="ft-primary" :to="{name:'login',query:{redirect:route.fullPath}}">Войти в аккаунт</RouterLink></div>
    </div>
    <aside class="ft-sidebar" aria-label="О теме"><div class="ft-sidebar-card"><h2>В обсуждении</h2><a href="#thread-replies">Ответы <b>{{repliesCount}}</b></a><a href="#thread-end">В конец обсуждения <span>↓</span></a><a v-if="auth.isAuthenticated&&canReply" href="#reply-composer">Написать ответ <span>↗</span></a><RouterLink :to="{name:'forum',query:route.query}">Вернуться к темам <span>↗</span></RouterLink></div><p>Отвечай по теме и уважай других участников.</p></aside>
   </div>
  </template>
  <ImageLightbox v-if="lightbox" :images="lightbox.images" :start="lightbox.start" @close="lightbox=null"/>
 </main>
</template>
<style scoped>@import './ForumTopicView.css';</style>
