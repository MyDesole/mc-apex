<script setup>
import { onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/core/auth.js'
import { feedApi } from '@/services/feed/feed.js'
import FeedPostCard from '@/components/feed/FeedPostCard.vue'
const route = useRoute(), auth = useAuthStore(), post = ref(null), error = ref(''), loading = ref(false), deleted = ref(false)
let revision = 0
async function load() {
  const request = ++revision; loading.value = true; error.value = ''; post.value = null; deleted.value = false
  try { const data = await feedApi.show(route.params.id); if (request === revision) post.value = data.post }
  catch (e) { if (request === revision) error.value = e.status === 404 ? 'Публикация удалена или не найдена.' : e.message }
  finally { if (request === revision) loading.value = false }
}
watch(() => [route.params.id, auth.user?.id], load, { immediate: true })
onUnmounted(() => { revision++ })
</script>
<template><main class="feed-post-page"><RouterLink to="/feed">← В ленту</RouterLink><h1>Публикация</h1><p v-if="loading" role="status">Загрузка…</p><p v-else-if="error" role="alert">{{ error }} <button type="button" @click="load">Повторить</button></p><p v-else-if="deleted">Публикация удалена.</p><FeedPostCard v-else-if="post" :post="post" :expand-comments="route.query.comments === '1'" @removed="deleted = true" /></main></template>
<style scoped>.feed-post-page{max-width:1120px;margin:0 auto;padding:28px 24px 64px;color:var(--text,#eeeaf4)}.feed-post-page>a{color:#c2a5df;font-size:13px}.feed-post-page h1{font-size:25px;margin:20px 0}.feed-post-page>p{line-height:1.7;font-size:14px}.feed-post-page button{font:inherit;background:transparent;border:1px solid #594769;border-radius:5px;color:inherit;padding:6px 12px}@media(max-width:600px){.feed-post-page{padding:24px 12px 48px}}</style>
