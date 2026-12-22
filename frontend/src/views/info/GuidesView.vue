<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import AppIcon from '@/components/core/AppIcon.vue'
import { api } from '@/services/core/api.js'
import { buildGuides } from '@/data/guides/catalog.js'

const route = useRoute(), guides = ref([]), loading = ref(true), error = ref(''), query = ref('')
const current = computed(() => guides.value.find(g => g.id === route.params.topic) ?? null)
const unknown = computed(() => !!route.params.topic && guides.value.length && !current.value)
const normalized = computed(() => query.value.trim().toLocaleLowerCase('ru-RU'))
const results = computed(() => {
  if (!normalized.value) return []
  return guides.value.flatMap(g => g.sections.filter(s => [g.title, s.title, ...s.paragraphs, ...(s.steps ?? []), s.note ?? '', ...(s.table?.rows.flat() ?? [])].join(' ').toLocaleLowerCase('ru-RU').includes(normalized.value)).map(s => ({ ...s, guide: g })))
})
const sectionCount = count => `${count} ${count % 10 === 1 && count % 100 !== 11 ? 'раздел' : count % 10 >= 2 && count % 10 <= 4 && !(count % 100 >= 12 && count % 100 <= 14) ? 'раздела' : 'разделов'}`
function scrollTop() { window.scrollTo({ top: 0, behavior: 'smooth' }) }
async function jump() {
  if (!route.hash || !current.value) return
  await nextTick()
  document.getElementById(route.hash.slice(1))?.scrollIntoView({ block: 'start' })
}
async function load() {
  loading.value = true; error.value = ''
  try { guides.value = buildGuides(await api.get('/guides')); await jump() }
  catch (e) { error.value = e.message || 'Не удалось загрузить гайды.' }
  finally { loading.value = false; await jump() }
}
watch(() => route.fullPath, () => { query.value = ''; void jump() })
onMounted(load)
</script>

<template>
  <main class="guides-page">
    <header class="guides-page__header"><RouterLink v-if="current" class="guides-page__back" to="/guides">← Все гайды</RouterLink><h1>{{ current?.title ?? 'Гайды APEX' }}</h1><p>{{ current?.description ?? 'Разберись с тир-тестами, найди путь в топ или начни играть в Мир APEX.' }}</p></header>
    <label class="guides-search"><AppIcon icon="search" :size="18"/><span class="guides-sr">Поиск по всем гайдам</span><input v-model="query" type="search" placeholder="Поиск по гайдам: ферма, бридж, рейтинг…" :disabled="loading"/><button v-if="query" type="button" aria-label="Очистить поиск" @click="query = ''">×</button></label>
    <p v-if="loading" class="guides-state" role="status">Загружаем справочник…</p>
    <div v-else-if="error" class="guides-state" role="alert"><p>{{ error }}</p><button type="button" @click="load">Попробовать ещё раз</button></div>
    <section v-else-if="normalized" class="guides-results" aria-live="polite"><h2>Результаты поиска · {{ results.length }}</h2><p v-if="!results.length">Ничего не найдено. Попробуй другое слово.</p><RouterLink v-for="result in results" :key="`${result.guide.id}-${result.id}`" :to="`/guides/${result.guide.id}#${result.id}`"><span>{{ result.guide.title }}</span><strong>{{ result.title }} <span aria-hidden="true">↗</span></strong><p>{{ result.paragraphs[0] ?? result.steps?.[0] ?? result.table?.rows[0]?.join(' · ') }}</p></RouterLink></section>
    <template v-else-if="!current">
      <p v-if="unknown" class="guides-state">Такого гайда нет. Выбери один из разделов ниже.</p>
      <div class="guides-index"><RouterLink v-for="guide in guides" :key="guide.id" :to="`/guides/${guide.id}`"><AppIcon :icon="guide.icon" :size="24"/><div><h2>{{ guide.title }} <span aria-hidden="true">→</span></h2><p>{{ guide.description }}</p><small>{{ sectionCount(guide.sections.length) }}</small></div></RouterLink></div>
      <section class="guides-start"><h2>С чего начать?</h2><p>Хочешь оценить свои навыки — запишись на тир-тест. Уже получил результат — посмотри, что даёт очки рейтинга. Если хочется поиграть прямо на сайте, начни с первого питомца в Мире APEX.</p><RouterLink to="/guides/world#first-steps">Первые шаги в мире →</RouterLink></section>
    </template>
    <div v-else class="guides-layout">
      <aside class="guides-toc"><nav aria-label="Разделы гайдов"><RouterLink v-for="guide in guides" :key="guide.id" :to="`/guides/${guide.id}`" :class="{ 'is-current': current.id === guide.id }">{{ guide.title }}</RouterLink></nav><details open><summary>В этом гайде</summary><nav aria-label="Содержание гайда"><RouterLink v-for="(section,index) in current.sections" :key="section.id" :to="`/guides/${current.id}#${section.id}`" :class="{ 'is-active': route.hash === `#${section.id}` }"><span>{{ String(index + 1).padStart(2,'0') }}</span>{{ section.title }}</RouterLink></nav></details></aside>
      <article class="guides-article">
        <section v-for="(section,index) in current.sections" :id="section.id" :key="section.id" class="guides-section"><h2><span>{{ String(index + 1).padStart(2,'0') }}</span>{{ section.title }}</h2><p v-for="paragraph in section.paragraphs" :key="paragraph">{{ paragraph }}</p><ol v-if="section.steps"><li v-for="step in section.steps" :key="step">{{ step }}</li></ol><p v-if="section.formula" class="guides-formula">{{ section.formula }}</p><div v-if="section.table" class="guides-table" role="region" :aria-label="section.title" tabindex="0"><table><thead><tr><th v-for="column in section.table.columns" :key="column" scope="col">{{ column }}</th></tr></thead><tbody><tr v-for="(row,rowIndex) in section.table.rows" :key="rowIndex"><td v-for="(cell,cellIndex) in row" :key="cellIndex">{{ cell }}</td></tr></tbody></table></div><p v-if="section.note" class="guides-note">{{ section.note }}</p><div v-if="section.links" class="guides-links"><RouterLink v-for="link in section.links" :key="link.to" :to="link.to">{{ link.label }} <span aria-hidden="true">↗</span></RouterLink></div></section>
        <footer class="guides-article__footer"><p>Не нашёл ответ или заметил ошибку?</p><RouterLink to="/support">Написать в поддержку →</RouterLink><a href="#" @click.prevent="scrollTop">Наверх ↑</a></footer>
      </article>
    </div>
  </main>
</template>
<style src="./GuidesView.css"></style>
