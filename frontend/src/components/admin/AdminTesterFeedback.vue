<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { testerCabinetApi } from '@/services/testers/cabinet.js'

const search = ref('')
const rating = ref('')
const rows = ref([])
const page = ref(1)
const pages = ref(1)
const total = ref(0)
const loading = ref(false)
const error = ref('')
let revision = 0
let filters = {}

async function load(target = 1) {
  const request = ++revision
  loading.value = true
  error.value = ''
  try {
    const data = await testerCabinetApi.adminFeedback({ ...filters, page: target })
    if (request !== revision) return
    rows.value = data.data ?? []
    page.value = data.current_page
    pages.value = data.last_page
    total.value = data.total
  } catch (e) {
    if (request === revision) error.value = e.message || 'Не удалось загрузить отзывы.'
  } finally { if (request === revision) loading.value = false }
}
function applyFilters() {
  filters = { search: search.value.trim(), rating: rating.value }
  void load(1)
}
const date = value => value ? new Date(value).toLocaleString('ru-RU') : '—'
onMounted(() => load())
onUnmounted(() => { revision++ })
</script>

<template>
  <section class="tester-reviews" aria-label="Отзывы о тестерах">
    <form class="tester-reviews__filters" @submit.prevent="applyFilters">
      <label>Игрок или тестер<input v-model="search" type="search" maxlength="60" placeholder="Поиск по нику"></label>
      <label>Оценка<select v-model="rating"><option value="">Все оценки</option><option v-for="n in 5" :key="n" :value="n">{{ n }} из 5</option></select></label>
      <button type="submit" :disabled="loading">Найти</button>
      <button type="button" :disabled="loading" @click="load(page)">Обновить</button>
    </form>
    <p v-if="error" role="alert" class="tester-reviews__error">{{ error }} <button type="button" :disabled="loading" @click="load(page)">Повторить</button></p>
    <p v-if="loading" role="status">Загрузка отзывов…</p>
    <template v-else-if="!error">
      <p v-if="!rows.length">Отзывов по этим условиям пока нет.</p>
      <template v-else>
        <p>Найдено отзывов: {{ total }}</p>
        <div class="tester-reviews__table-wrap">
          <table><thead><tr><th>Тестер / игрок</th><th>Оценка</th><th>Комментарий</th><th>Тест и дата</th></tr></thead>
            <tbody><tr v-for="review in rows" :key="review.id">
              <td><strong>{{ review.tester?.username ?? 'Аккаунт удалён' }}</strong><small>от {{ review.user?.username ?? 'игрока' }}</small></td>
              <td><span class="tester-reviews__rating" :aria-label="`${review.rating} из 5`">{{ '★'.repeat(review.rating) }}{{ '☆'.repeat(5 - review.rating) }}</span><small>{{ review.rating }} / 5</small></td>
              <td class="tester-reviews__comment">{{ review.comment || 'Без комментария' }}</td>
              <td>#{{ review.tier_test_id }} · {{ review.tier_test?.mode === 'bedwars' ? 'BedWars' : 'PvP' }}<small>Тест: {{ date(review.tier_test?.completed_at) }}</small><small>Отзыв: {{ date(review.created_at) }}</small></td>
            </tr></tbody>
          </table>
        </div>
        <nav v-if="pages > 1" class="tester-reviews__pages" aria-label="Страницы отзывов">
          <button type="button" :disabled="page <= 1 || loading" @click="load(page - 1)">Назад</button><span>{{ page }} / {{ pages }}</span><button type="button" :disabled="page >= pages || loading" @click="load(page + 1)">Далее</button>
        </nav>
      </template>
    </template>
  </section>
</template>
<style scoped src="./AdminTesterFeedback.css"></style>
