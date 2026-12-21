<script setup>
import { onMounted, ref } from 'vue'
import { api } from '@/services/core/api.js'
const stats = ref(null), loading = ref(false), error = ref('')
const number = value => new Intl.NumberFormat('ru-RU').format(value || 0)
const date = value => value ? new Date(value.replace(' ', 'T') + (value.includes('T') ? '' : 'Z')).toLocaleString('ru-RU', { timeZone: 'Europe/Moscow' }) : '—'
async function load() {
  loading.value = true
  error.value = ''
  try { stats.value = await api.get('/admin/site-settings/launcher-downloads') }
  catch (e) { error.value = e.message || 'Не удалось загрузить статистику' }
  finally { loading.value = false }
}
onMounted(load)
</script>
<template>
  <section class="launcher-stats">
    <div class="launcher-stats__heading"><h3>Скачивания клиента</h3><button type="button" :disabled="loading" @click="load">{{ loading ? 'Загрузка…' : 'Обновить' }}</button></div>
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-if="stats">
      <dl><div><dt>Всего скачиваний</dt><dd>{{ number(stats.downloads) }}</dd></div><div><dt>Уникальных посетителей</dt><dd>{{ number(stats.people) }}</dd></div><div><dt>Новых за 7 дней</dt><dd>{{ number(stats.last_7_days) }}</dd></div></dl>
      <p class="launcher-stats__note">Учитываются загрузки установщика через кнопки сайта. Повторы одной версии в течение 10 минут объединяются. Автообновления и запросы докачки в счётчик не входят. Уникальность — по аккаунту или браузеру.</p>
      <div class="launcher-stats__table"><table><thead><tr><th>Версия</th><th>Посетителей</th><th>Скачиваний</th><th>Последнее скачивание · МСК</th></tr></thead><tbody><tr v-for="version in stats.versions" :key="version.version"><td>{{ version.version }}</td><td>{{ number(version.people) }}</td><td>{{ number(version.downloads) }}</td><td>{{ date(version.latest_download) }}</td></tr><tr v-if="!stats.versions.length"><td colspan="4">Скачиваний пока нет. Счётчик работает с момента подключения.</td></tr></tbody></table></div>
      <p v-if="stats.started_at" class="launcher-stats__note">Первое учтённое скачивание: {{ date(stats.started_at) }} МСК.</p>
    </template>
  </section>
</template>
<style scoped>
.launcher-stats{padding:24px 0}.launcher-stats__heading{display:flex;align-items:center;justify-content:space-between;gap:16px}.launcher-stats h3{margin:0}.launcher-stats button{padding:8px 14px;border:1px solid #554366;border-radius:6px;color:inherit;background:#21182c;cursor:pointer}.launcher-stats dl{display:flex;flex-wrap:wrap;gap:32px;margin:24px 0}.launcher-stats dt,.launcher-stats__note{color:var(--text-muted,#ad9fb9);font-size:13px;line-height:1.6}.launcher-stats dd{margin:8px 0 0;font-size:26px;font-weight:700}.launcher-stats__table{overflow-x:auto}.launcher-stats table{width:100%;border-collapse:collapse;font-size:13px}.launcher-stats th,.launcher-stats td{text-align:left;padding:12px;border-bottom:1px solid #44334e}.launcher-stats th{color:#bcabc9;font-weight:500;white-space:nowrap}
</style>
