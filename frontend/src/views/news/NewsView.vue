<script setup>
import { onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { newsApi } from '@/services/news/news.js'
import AppIcon from '@/components/core/AppIcon.vue'

const news = ref([])
const loading = ref(true)
const error = ref(null)

const typeLabels = {
  news: 'Новость',
  update: 'Обновление',
  event: 'Событие',
  announcement: 'Анонс',
}

const formatDate = (date) => {
  return new Date(date).toLocaleDateString('ru-RU', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  })
}

async function load() {
  loading.value = true
  error.value = null
  try {
    const data = await newsApi.list()
    news.value = Array.isArray(data.data) ? data.data : []
  } catch (e) {
    error.value = e.message || 'Не удалось загрузить новости'
  } finally {
    loading.value = false
  }
}
onMounted(load)
</script>

<template>
  <main class="news-page">
    <header class="news-head">
      <div><span class="news-eyebrow">APEX TIERS</span><h1>Новости проекта</h1><p>Обновления, турниры и события сообщества.</p></div>
      <span class="news-head__label">Будьте в курсе</span>
    </header>

    <div v-if="loading" class="news-state" role="status"><span class="news-spinner" />Загрузка новостей…</div>
    <div v-else-if="error" class="news-state" role="alert"><AppIcon icon="alert" :size="28" /><h2>Не удалось загрузить новости</h2><p>{{ error }}</p><button type="button" @click="load">Попробовать снова</button></div>
    <div v-else-if="!news.length" class="news-state"><AppIcon icon="doc" :size="28" /><h2>Публикаций пока нет</h2><p>Здесь появятся новости проекта.</p></div>

    <section v-else class="news-grid" aria-label="Публикации">
      <RouterLink v-for="(item, index) in news" :key="item.id" :to="`/news/${item.id}`" class="news-card" :class="{ 'news-card--lead': index === 0 }">
        <div class="news-card__cover">
          <img v-if="item.cover_url" :src="item.cover_url" alt="" :loading="index === 0 ? 'eager' : 'lazy'" decoding="async" width="1280" height="720" />
          <AppIcon v-else icon="doc" :size="40" />
        </div>
        <div class="news-card__body">
          <div class="news-card__meta"><span>{{ typeLabels[item.type] || 'Публикация' }}</span><time :datetime="item.published_at ?? item.created_at">{{ formatDate(item.published_at ?? item.created_at) }}</time><span v-if="item.is_pinned" class="news-card__pinned">Важно</span></div>
          <h2>{{ item.title }}</h2>
          <p v-if="item.excerpt">{{ item.excerpt }}</p>
          <span class="news-card__read">Читать подробнее<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true"><path d="M4 12h15m-6-6 6 6-6 6" /></svg></span>
        </div>
      </RouterLink>
    </section>
  </main>
</template>

<style scoped>
@import "@/views/news/NewsView.css";
</style>
