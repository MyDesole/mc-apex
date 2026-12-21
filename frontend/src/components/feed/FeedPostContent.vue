<script setup>
import LinkifiedText from '@/components/core/LinkifiedText.vue'
import { onDeactivated, ref, useTemplateRef } from 'vue'
import FeedImageViewer from './FeedImageViewer.vue'
import UserName from '@/components/players/UserName.vue'
defineProps({ post: { type: Object, required: true }, quoted: Boolean })
const imageOpen = ref(false), content = useTemplateRef('content')
onDeactivated(() => { imageOpen.value = false; content.value?.querySelectorAll('video').forEach(video => video.pause()) })
const size = bytes => bytes >= 1048576 ? `${(bytes / 1048576).toFixed(1)} МБ` : `${Math.ceil(bytes / 1024)} КБ`
</script>
<template>
  <div ref="content" class="feed-content" :class="{ 'feed-content--quote': quoted }">
    <header v-if="quoted" class="feed-content__source"><RouterLink :to="`/feed/posts/${post.id}`"><span v-if="post.clan">[{{ post.clan.tag }}] {{ post.clan.name }}</span><UserName v-else :user="post.author" compact/> · оригинальная запись</RouterLink></header>
    <p v-if="post.body" class="feed-content__text"><LinkifiedText :text="post.body" /></p>
    <template v-if="post.attachment">
      <button v-if="post.attachment.kind === 'image'" type="button" class="feed-content__image" aria-label="Открыть фотографию" @click="imageOpen = true"><img :src="post.attachment.url" :alt="post.attachment.name || 'Изображение к посту'" loading="lazy" decoding="async"></button>
      <div v-else-if="post.attachment.kind === 'video'" class="feed-content__video"><video controls playsinline preload="metadata" :src="post.attachment.url"><a :href="post.attachment.url">Скачать видео</a></video><a :href="post.attachment.url" target="_blank" rel="noopener">Открыть видео · {{ size(post.attachment.size) }}</a></div>
      <a v-else class="feed-content__file" :href="post.attachment.url">↓ {{ post.attachment.name }} <small>{{ size(post.attachment.size) }}</small></a>
      <FeedImageViewer v-if="imageOpen && post.attachment.kind === 'image'" v-model="imageOpen" :attachment="post.attachment"/>
    </template>
  </div>
</template>
<style scoped src="./FeedPostContent.css"></style>
