<script setup>
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { userLink } from '@/utils/links.js'
import UserName from '@/components/players/UserName.vue'
import AppIcon from '@/components/core/AppIcon.vue'
import { openReport } from '@/composables/core/useReport.js'
import ImageLightbox from '@/components/core/ImageLightbox.vue'
import LinkifiedText from '@/components/core/LinkifiedText.vue'

const props = defineProps({
  topicAuthorId: {type:Number,default:null},
  editingId: {type:Number,default:null},
  reply: {
    type: Object,
    required: true,
  },

  maxIndent: {
    type: Number,
    default: 3,
  },

  canReply: {
    type: Boolean,
    default: true,
  },
})

const emit = defineEmits([
  'reply',
  'like',
  'edit',
  'delete',
])

const collapsed = ref(false)

const children = computed(() => props.reply.children ?? [])

const hasChildren = computed(() => children.value.length > 0)

const hiddenCount = computed(() => {
  let total = 0

  const count = (items) => {
    for (const item of items) {
      total += 1
      count(item.children ?? [])
    }
  }

  count(children.value)

  return total
})

const depth = computed(() => {
  return Math.max(0, Number(props.reply.depth ?? 0))
})

const indent = computed(() => {
  return Math.min(depth.value, props.maxIndent)
})

const isDeep = computed(() => {
  return depth.value >= props.maxIndent
})

const isDeleted = computed(() => {
  return Boolean(props.reply.deleted_at || props.reply.is_deleted)
})

const isLiked = computed(() => {
  return Boolean(
      props.reply.liked ||
      props.reply.is_liked ||
      props.reply.user_liked
  )
})

const likeCount = computed(() => {
  return Number(props.reply.likes_count ?? props.reply.like_count ?? 0)
})

const author = computed(() => {
  return props.reply.user ?? props.reply.author ?? {}
})

/** Ссылка на профиль автора: по нику, а не по id. */
const authorLink = computed(() => {
  const person = author.value

  if (!person?.id && !person?.username) return null

  return userLink(person)
})

const authorName = computed(() => {
  return (
      author.value.username ||
      author.value.name ||
      props.reply.username ||
      'Пользователь'
  )
})

const avatar = computed(() => {
  return (
      author.value.avatar_url ||
      author.value.avatar ||
      props.reply.avatar_url ||
      null
  )
})

const userId = computed(() => {
  return author.value.id ?? props.reply.user_id ?? null
})

const isVerified = computed(() => {
  return Boolean(
      author.value.email_verified ||
      author.value.verified ||
      author.value.is_verified ||
      props.reply.user_verified
  )
})

const isAuthorMedia = computed(() => {
  return Boolean(
      author.value.is_media ||
      author.value.media ||
      props.reply.is_media
  )
})

const authorRole = computed(() => {
  if (author.value.role === 'curator') return 'CURATOR'
  if (author.value.role === 'admin') return 'ADMIN'
  if (author.value.role === 'moderator') return 'MOD'
  if (author.value.role === 'tester') return 'TESTER'

  return null
})

const body = computed(() => {
  return props.reply.body ?? props.reply.content ?? ''
})

const attachments = computed(() => {
  return props.reply.attachments ?? []
})

/** Просмотр картинок ответа: { images, start } или null. */
const lightbox = ref(null)

function openImage(attachment) {
  const images = attachments.value
      .filter((a) => isImage(a))
      .map((a) => ({ url: attachmentUrl(a), name: attachmentName(a) }))

  const start = images.findIndex((image) => image.url === attachmentUrl(attachment))

  lightbox.value = { images, start: Math.max(0, start) }
}

function formatDate(value) {
  if (!value) return ''

  const date = new Date(value)

  if (Number.isNaN(date.getTime())) {
    return ''
  }

  const diff = Date.now() - date.getTime()

  if (diff < 60_000) {
    return 'только что'
  }

  if (diff < 3_600_000) {
    return `${Math.floor(diff / 60_000)} мин назад`
  }

  if (diff < 86_400_000) {
    return `${Math.floor(diff / 3_600_000)} ч назад`
  }

  if (diff < 604_800_000) {
    return `${Math.floor(diff / 86_400_000)} дн назад`
  }

  return new Intl.DateTimeFormat('ru-RU', {
    day: '2-digit',
    month: 'short',
    year:
        date.getFullYear() !== new Date().getFullYear()
            ? 'numeric'
            : undefined,
  }).format(date)
}

function attachmentUrl(item) {
  return item.url || item.file_url || item.path || ''
}

function attachmentName(item) {
  return (
      item.name ||
      item.filename ||
      item.original_name ||
      'Файл'
  )
}

function isImage(item) {
  if (item.type?.startsWith?.('image/')) return true

  const url = attachmentUrl(item)

  return /\.(png|jpe?g|gif|webp|avif)$/i.test(url)
}

function toggleCollapsed() {
  if (!hasChildren.value) return

  collapsed.value = !collapsed.value
}

function onReply() {
  emit('reply', props.reply)
}

function onLike() {
  emit('like', props.reply)
}

function onEdit() {
  emit('edit', props.reply)
}

function onDelete() {
  emit('delete', props.reply)
}
</script>

<template>
 <article :id="'reply-'+reply.id" class="forum-reply" :class="{'forum-reply--deep':isDeep,'forum-reply--deleted':isDeleted}">
  <div class="forum-reply__content">
   <header class="forum-reply__header">
    <RouterLink v-if="authorLink" :to="authorLink" class="forum-reply__avatar" tabindex="-1" aria-hidden="true"><img v-if="avatar" :src="avatar" alt="" loading="lazy"/><span v-else>{{authorName.charAt(0).toUpperCase()}}</span></RouterLink>
    <span v-else class="forum-reply__avatar">{{authorName.charAt(0).toUpperCase()}}</span>
    <div class="forum-reply__identity"><div class="forum-reply__author-row"><RouterLink v-if="authorLink" :to="authorLink"><UserName :user="author" compact/></RouterLink><b v-else>{{authorName}}</b><span v-if="topicAuthorId&&Number(author.id)===Number(topicAuthorId)" class="forum-reply__op">Автор темы</span><span v-if="authorRole" class="forum-reply__role">{{authorRole}}</span></div><time :datetime="reply.created_at||reply.createdAt">{{formatDate(reply.created_at||reply.createdAt)}}</time></div>
    <div class="forum-reply__header-actions"><button v-if="hasChildren&&!collapsed" type="button" class="forum-reply__collapse" aria-label="Свернуть ветку" @click="toggleCollapsed">Свернуть</button><a :href="'#reply-'+reply.id" class="forum-reply__permalink" :aria-label="'Ссылка на ответ '+reply.id">#{{reply.id}}</a></div>
   </header>
   <slot v-if="editingId===reply.id" name="editor" :reply="reply"/>
   <div v-else class="forum-reply__body">
    <p v-if="isDeleted" class="forum-reply__deleted">Сообщение удалено</p>
    <div v-else class="forum-reply__text"><LinkifiedText :text="body"/></div>
    <div v-if="!isDeleted&&attachments.length" class="forum-reply__attachments">
     <template v-for="(attachment,index) in attachments" :key="attachment.id??index">
      <button v-if="isImage(attachment)" type="button" class="forum-reply__attachment-image" :aria-label="'Открыть '+attachmentName(attachment)" @click="openImage(attachment)"><img :src="attachmentUrl(attachment)" :alt="attachmentName(attachment)" loading="lazy"/></button>
      <a v-else :href="attachmentUrl(attachment)" target="_blank" rel="noopener noreferrer" class="forum-reply__attachment-file"><AppIcon icon="doc" :size="20"/><span><b>{{attachmentName(attachment)}}</b><small>{{attachment.size_human||attachment.size||'Файл'}}</small></span></a>
     </template>
    </div>
   </div>
   <footer v-if="!isDeleted&&editingId!==reply.id" class="forum-reply__footer">
    <button type="button" :class="{'is-liked':isLiked}" :aria-label="isLiked?'Убрать отметку нравится':'Нравится'" @click="onLike"><AppIcon icon="heart" :size="14"/><span v-if="likeCount">{{likeCount}}</span></button>
    <button v-if="canReply" type="button" @click="onReply">Ответить</button>
    <button v-if="reply.can_edit||reply.is_owner" type="button" @click="onEdit">Изменить</button>
    <details v-if="(canReply&&!reply.is_owner)||reply.can_delete" class="forum-reply__more"><summary aria-label="Действия с ответом">•••</summary><div><button v-if="canReply&&!reply.is_owner" type="button" @click="openReport({type:'forum_reply',id:reply.id,name:'Ответ от '+authorName})">Пожаловаться</button><button v-if="reply.can_delete" type="button" @click="onDelete">Удалить</button></div></details>
   </footer>
   <div v-if="hasChildren&&!collapsed" class="forum-reply__children">
    <ForumReplyNode v-for="child in children" :key="child.id" :reply="child" :max-indent="maxIndent" :topic-author-id="topicAuthorId" :editing-id="editingId" :can-reply="canReply" @reply="$emit('reply',$event)" @like="$emit('like',$event)" @edit="$emit('edit',$event)" @delete="$emit('delete',$event)"><template #editor="slotProps"><slot name="editor" v-bind="slotProps"/></template></ForumReplyNode>
   </div>
   <button v-if="hasChildren&&collapsed" type="button" class="forum-reply__collapsed" @click="toggleCollapsed">Показать ответы ({{hiddenCount}})</button>
  </div>
  <ImageLightbox v-if="lightbox" :images="lightbox.images" :start="lightbox.start" @close="lightbox=null"/>
 </article>
</template>
<style scoped>@import './ForumReplyNode.css';</style>
