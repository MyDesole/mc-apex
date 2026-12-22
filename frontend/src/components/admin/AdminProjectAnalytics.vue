<script setup>
import { computed, onMounted, ref } from 'vue'
import { Line } from 'vue-chartjs'
import { CategoryScale, Chart as ChartJS, Legend, LinearScale, LineElement, PointElement, Tooltip } from 'chart.js'
import { adminApi } from '@/services/core/admin.js'

ChartJS.register(CategoryScale, Legend, LinearScale, LineElement, PointElement, Tooltip)

const periods = { week: 'Неделя', month: 'Месяц', 'half-year': 'Полгода', all: 'Всё время' }
const sections = { audience: 'Аудитория', tests: 'Тир-тесты', economy: 'Экономика', activity: 'Активности' }
const methods = { queue: 'Из очереди', manual: 'Вручную', unknown: 'Не зафиксировано' }
const modes = { pvp: 'PvP', bedwars: 'BedWars' }
const statuses = { pending: 'Ожидает', in_progress: 'В работе', completed: 'Завершена', cancelled: 'Отменена' }
const chartMetrics = {
  audience: [['registrations', 'Регистрации', '#b69bff'], ['active', 'Активных в день', '#70d4c2']],
  tests: [['requests', 'Создано заявок / записей', '#b69bff'], ['completed', 'Завершено', '#70d4c2']],
  economy: [['credits', 'Начислено', '#70d4c2'], ['debits', 'Списано', '#b69bff']],
}

const period = ref('week')
const section = ref('audience')
const report = ref(null)
const loading = ref(false)
const downloading = ref(false)
const loadError = ref('')
const downloadError = ref('')
let request = 0

const fmt = (n) => n === null || n === undefined ? '—' : new Intl.NumberFormat('ru-RU').format(n)
const date = (value) => new Date(value + 'T12:00:00Z').toLocaleDateString('ru-RU', { timeZone: 'Europe/Moscow' })
const tick = (value) => value.slice(8, 10) + '.' + value.slice(5, 7)
const timeframe = computed(() => {
  const data = report.value?.period
  if (!data) return ''
  return date(data.from) + ' – ' + date(data.to) + ' · МСК'
})

const chartData = computed(() => {
  const series = report.value?.series ?? []
  return {
    labels: series.map((item) => item.from === item.to ? tick(item.from) : tick(item.from) + '–' + tick(item.to)),
    datasets: (chartMetrics[section.value] ?? []).map(([key, label, color]) => ({
      label,
      data: series.map((item) => item[key]),
      borderColor: color,
      backgroundColor: color,
      pointRadius: 2,
      pointHoverRadius: 5,
      tension: .2,
    })),
  }
})

const chartOptions = {
  maintainAspectRatio: false,
  interaction: { intersect: false, mode: 'index' },
  plugins: { legend: { align: 'start', labels: { color: '#cec6d9', usePointStyle: true, boxWidth: 8 } } },
  scales: {
    x: { ticks: { color: '#b5abc3', maxRotation: 0, maxTicksLimit: 8 }, grid: { display: false } },
    y: { beginAtZero: true, ticks: { color: '#b5abc3' }, grid: { color: '#ffffff12' } },
  },
}

const testModes = computed(() => Object.entries(modes).map(([key, label]) => ({
  label,
  count: (report.value?.tests.by_tester ?? []).filter((row) => row.mode === key).reduce((total, row) => total + Number(row.count), 0),
})))

async function load(key) {
  const id = ++request
  period.value = key
  loading.value = true
  loadError.value = ''
  downloadError.value = ''
  try {
    const data = await adminApi.projectAnalytics(key)
    if (id === request) report.value = data
  } catch (error) {
    if (id === request) {
      loadError.value = error.message
      report.value = null
    }
  } finally {
    if (id === request) loading.value = false
  }
}

async function download() {
  const key = period.value
  downloading.value = true
  downloadError.value = ''
  try {
    const response = await fetch('/api/admin/project-analytics/pdf?period=' + encodeURIComponent(key), {
      headers: { Accept: 'application/pdf, application/json', 'X-Requested-With': 'XMLHttpRequest' },
      credentials: 'same-origin',
    })
    if (!response.ok) {
      const error = await response.json().catch(() => ({}))
      throw new Error(error.message || 'Не удалось сформировать PDF.')
    }
    const url = URL.createObjectURL(await response.blob())
    const link = document.createElement('a')
    link.href = url
    link.download = /filename="([^"]+)"/.exec(response.headers.get('Content-Disposition') ?? '')?.[1] ?? ('apex-report-' + key + '.pdf')
    document.body.append(link)
    link.click()
    link.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (error) {
    downloadError.value = error.message
  } finally {
    downloading.value = false
  }
}

onMounted(() => load(period.value))
</script>

<template>
  <section class="project-report">
    <div class="report-toolbar">
      <nav class="report-periods" aria-label="Период отчёта">
        <button v-for="(label, key) in periods" :key="key" type="button" class="report-button" :aria-pressed="period === key" @click="load(key)">
          {{ label }}
        </button>
      </nav>
      <button class="report-button report-download" type="button" :disabled="loading || downloading || !report" @click="download">
        {{ downloading ? 'Готовим PDF…' : 'Скачать PDF' }}
      </button>
    </div>

    <p v-if="downloadError" class="report-error" role="alert">{{ downloadError }}</p>
    <p v-if="loading" role="status">Собираем данные…</p>
    <div v-else-if="loadError" role="alert" class="report-error">{{ loadError }} <button class="report-button" type="button" @click="load(period)">Повторить</button></div>

    <template v-else-if="report">
      <p class="report-muted">{{ timeframe }}. Данные за последний день неполные.</p>
      <dl class="report-summary">
        <div><dt>Регистрации</dt><dd>{{ fmt(report.audience.registrations) }}</dd></div>
        <div><dt>Завершённые тир-тесты</dt><dd>{{ fmt(report.tests.completed) }}</dd></div>
        <div><dt>Аккаунты с действиями</dt><dd>{{ fmt(report.activity.people) }}</dd></div>
        <div><dt>Изменение кошельков, AC</dt><dd>{{ fmt(report.economy.net) }}</dd></div>
      </dl>

      <nav class="report-sections" aria-label="Раздел отчёта">
        <button v-for="(label, key) in sections" :key="key" type="button" :aria-pressed="section === key" @click="section = key">{{ label }}</button>
      </nav>

      <div v-if="chartMetrics[section]" class="report-chart">
        <Line :key="section" :data="chartData" :options="chartOptions" :aria-label="'Динамика: ' + sections[section]" />
      </div>

      <template v-if="section === 'audience'">
        <dl class="report-stats">
          <div><dt>Всего зарегистрировано сейчас</dt><dd>{{ fmt(report.audience.registered_all) }}</dd></div>
          <div><dt>Из новых аккаунтов подтвердили почту</dt><dd>{{ fmt(report.audience.email_verified_now) }}</dd></div>
          <div><dt>Из новых игроков прошли тир-тест за период</dt><dd>{{ fmt(report.audience.new_players_tested) }}</dd></div>
          <div><dt>Последняя активность попала в период</dt><dd>{{ fmt(report.audience.accounts_with_last_seen) }}</dd></div>
          <div><dt>Уникальные авторизованные посетители по журналу</dt><dd>{{ fmt(report.audience.tracked_visitors) }}</dd></div>
        </dl>
        <p class="report-muted">Журнал посещений {{ report.audience.tracking_since ? 'ведётся с ' + date(report.audience.tracking_since) : 'пока пуст' }}. Более ранняя статистика посещений недоступна. Последняя активность отражает только последнее сохранённое время. Гостевые заходы не учитываются.</p>
      </template>

      <template v-else-if="section === 'tests'">
        <dl class="report-stats">
          <div><dt>Создано заявок / записей за период</dt><dd>{{ fmt(report.tests.requested) }}</dd></div>
          <div v-for="mode in testModes" :key="mode.label"><dt>{{ mode.label }} завершено</dt><dd>{{ fmt(mode.count) }}</dd></div>
          <div><dt>Уникальных игроков прошли тест</dt><dd>{{ fmt(report.tests.players) }}</dd></div>
          <div><dt>Среднее ожидание до взятия, мин</dt><dd>{{ fmt(report.tests.average_wait_minutes) }}</dd></div>
          <div><dt>В очереди / в работе сейчас</dt><dd>{{ fmt(report.tests.pending_now) }} / {{ fmt(report.tests.in_progress_now) }}</dd></div>
        </dl>
        <p class="report-muted" v-if="Object.keys(report.tests.results).length">
          Результаты
          <span v-for="(count, tier) in report.tests.results" :key="tier"> · {{ tier }} — {{ fmt(count) }}</span>
        </p>
        <p class="report-muted" v-if="Object.keys(report.tests.requested_by_status).length">
          Текущий статус заявок периода
          <span v-for="(count, status) in report.tests.requested_by_status" :key="status"> · {{ statuses[status] ?? status }} — {{ fmt(count) }}</span>
        </p>
        <h3>Кто проводил</h3>
        <div class="report-table"><table>
          <thead><tr><th>Тестер</th><th>Режим</th><th>Способ оформления</th><th class="report-num">Тестов</th></tr></thead>
          <tbody>
            <tr v-for="row in report.tests.by_tester" :key="[row.tester_id, row.mode, row.method].join(':')">
              <td>{{ row.tester ?? 'Не указан' }}</td><td>{{ modes[row.mode] ?? row.mode }}</td><td>{{ methods[row.method] }}</td><td class="report-num">{{ fmt(row.count) }}</td>
            </tr>
            <tr v-if="!report.tests.by_tester.length"><td colspan="4">Завершённых тестов за этот период нет.</td></tr>
          </tbody>
        </table></div>
        <h3>Последние результаты</h3>
        <p class="report-muted">Полный журнал в PDF. Серверы указаны по желанию игрока в заявке.</p>
        <div class="report-table"><table>
          <thead><tr><th>Дата, МСК</th><th>Игрок</th><th>Тестер</th><th>Режим</th><th>Оформление</th><th>Результат</th><th>Серверы из заявки</th></tr></thead>
          <tbody>
            <tr v-for="test in report.tests.register" :key="test.id">
              <td>{{ test.completed_at }}</td><td>{{ test.player ?? '—' }}</td><td>{{ test.tester ?? '—' }}</td><td>{{ modes[test.mode] ?? test.mode }}</td>
              <td>{{ methods[test.method] }}</td><td>{{ test.result_tier ?? '—' }}<template v-if="test.score !== null"> · {{ fmt(test.score) }}%</template></td>
              <td>{{ test.servers?.join(', ') || '—' }}</td>
            </tr>
            <tr v-if="!report.tests.register.length"><td colspan="7">За этот период результатов нет.</td></tr>
          </tbody>
        </table></div>
      </template>

      <template v-else-if="section === 'economy'">
        <dl class="report-stats">
          <div><dt>Начислено / списано за период</dt><dd>{{ fmt(report.economy.credits) }} / {{ fmt(report.economy.debits) }}</dd></div>
          <div><dt>Операций / кошельков с операциями</dt><dd>{{ fmt(report.economy.transactions) }} / {{ fmt(report.economy.wallets_used) }}</dd></div>
          <div><dt>Монет на балансах сейчас</dt><dd>{{ fmt(report.economy.balance_now) }}</dd></div>
          <div><dt>Отправлено подарков</dt><dd>{{ fmt(report.economy.gifts) }}</dd></div>
        </dl>
        <p class="report-muted">В оборот кошельков входят обе стороны перевода.</p>
        <div class="report-table"><table>
          <thead><tr><th>Источник</th><th class="report-num">Операций</th><th class="report-num">Начислено</th><th class="report-num">Списано</th></tr></thead>
          <tbody>
            <tr v-for="row in report.economy.sources" :key="row.source">
              <td>{{ row.label }}</td><td class="report-num">{{ fmt(row.count) }}</td><td class="report-num">{{ fmt(row.credits) }}</td><td class="report-num">{{ fmt(row.debits) }}</td>
            </tr>
            <tr v-if="!report.economy.sources.length"><td colspan="4">Операций за этот период нет.</td></tr>
          </tbody>
        </table></div>
        <h3>Выплаты тестерам</h3>
        <dl class="report-stats">
          <div v-for="(label, key) in {tester_earned:'Начислено за период', tester_paid:'Выплачено за период', tester_pending_now:'Ждёт выплаты сейчас'}" :key="key">
            <dt>{{ label }}</dt><dd>{{ fmt(report.economy[key].rub) }} ₽ · {{ fmt(report.economy[key].coins) }} AC</dd>
          </div>
        </dl>
      </template>

      <template v-else>
        <h3>Действия на сайте</h3>
        <p class="report-muted">В разных строках может учитываться один и тот же аккаунт.</p>
        <div class="report-table"><table>
          <thead><tr><th>Раздел</th><th>Действие</th><th class="report-num">Событий</th><th class="report-num">Аккаунтов</th></tr></thead>
          <tbody>
            <tr v-for="row in report.activity.features" :key="row.label">
              <td>{{ row.group }}</td><td>{{ row.label }}</td><td class="report-num">{{ fmt(row.events) }}</td><td class="report-num">{{ fmt(row.people) }}</td>
            </tr>
          </tbody>
        </table></div>
        <h3>Игровой сервер</h3>
        <p>Передано на сайт {{ fmt(report.activity.duels) }} дуэлей. Рейтинговых — {{ fmt(report.activity.ranked_duels) }}.</p>
        <div class="report-table" v-if="report.activity.duel_modes.length"><table>
          <thead><tr><th>Режим дуэли</th><th class="report-num">Дуэлей</th></tr></thead>
          <tbody><tr v-for="row in report.activity.duel_modes" :key="row.kit"><td>{{ row.kit }}</td><td class="report-num">{{ fmt(row.count) }}</td></tr></tbody>
        </table></div>
      </template>
    </template>
  </section>
</template>

<style scoped>
.project-report { --line: #ffffff19; --muted: #b5abc3; min-width: 0; }
.report-toolbar, .report-periods, .report-sections { display: flex; flex-wrap: wrap; gap: 8px; }
.report-toolbar { justify-content: space-between; align-items: center; }
.report-button { background: #211e2a; color: inherit; border: 1px solid var(--line); border-radius: 6px; padding: 8px 12px; font: inherit; cursor: pointer; }
.report-button[aria-pressed='true'] { background: #35264b; border-color: #9a72e5; }
.report-download { background: #7242c5; color: #fff; font-weight: 600; }
.report-button:disabled { opacity: .5; cursor: default; }
.report-button:focus-visible, .report-sections button:focus-visible { outline: 2px solid #bb9df8; outline-offset: 2px; }
.report-muted { color: var(--muted); font-size: 13px; margin-block: 12px; }
.report-error { color: #ffabab; }
.report-summary { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); margin: 16px 0; border-block: 1px solid var(--line); }
.report-summary div { padding: 12px 10px; }
.report-summary dt { color: var(--muted); font-size: 13px; }
.report-summary dd { margin: 4px 0 0; font-size: clamp(18px, 2.4vw, 26px); font-weight: 700; }
.report-sections { border-bottom: 1px solid var(--line); }
.report-sections button { font: inherit; cursor: pointer; border: 0; border-bottom: 2px solid transparent; background: transparent; color: var(--muted); padding: 10px 12px; }
.report-sections button[aria-pressed='true'] { color: #d7bcff; border-color: #bb9df8; }
.report-chart { position: relative; overflow: hidden; height: 245px; min-width: 0; margin: 16px 0; padding: 12px; background: #17151e; border: 1px solid var(--line); border-radius: 8px; }
.report-stats { margin: 12px 0; }
.report-stats div { display: flex; justify-content: space-between; align-items: baseline; gap: 16px; padding: 8px 0; border-bottom: 1px solid var(--line); }
.report-stats dd { margin: 0; font-weight: 600; text-align: right; }
.report-table { overflow-x: auto; margin-bottom: 16px; }
.report-table table { width: 100%; border-collapse: collapse; text-align: left; }
.report-table th, .report-table td { border-bottom: 1px solid var(--line); padding: 8px 10px; vertical-align: top; }
.report-table th { color: var(--muted); background: #17151e; font-weight: 600; font-size: 13px; }
.report-table .report-num { text-align: right; white-space: nowrap; }
h3 { margin: 18px 0 8px; }
@media (max-width: 660px) {
  .report-summary { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .report-summary div { padding: 8px 4px; }
  .report-chart { height: 220px; }
}
</style>
