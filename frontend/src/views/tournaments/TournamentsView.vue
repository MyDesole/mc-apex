<script setup>
import PageLoader from '@/components/core/PageLoader.vue'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { tournamentsApi } from '@/services/tournaments/tournaments.js'

const tournaments = ref([])
const loading = ref(true)
const search = ref('')
const typeFilter = ref('')
const statusFilter = ref('')
const page = ref(1)
const lastPage = ref(1)

let timer = null

async function load() {
  loading.value = !tournaments.value.length
  try {
    const params = { page: page.value }
    if (search.value) params.search = search.value
    if (typeFilter.value) params.type = typeFilter.value
    if (statusFilter.value) params.status = statusFilter.value

    const data = await tournamentsApi.list(params)
    tournaments.value = data.data
    lastPage.value = data.last_page
  } finally {
    loading.value = false
  }
}

watch(search, () => {
  clearTimeout(timer)
  timer = setTimeout(() => { page.value = 1; load() }, 300)
})

watch([typeFilter, statusFilter], () => { page.value = 1; load() })
watch(page, load)

const STATUS = {
  draft: { label: 'Черновик', tone: 'muted' },
  registration: { label: 'Регистрация', tone: 'open' },
  ongoing: { label: 'Идёт', tone: 'live' },
  completed: { label: 'Завершён', tone: 'done' },
  cancelled: { label: 'Отменён', tone: 'muted' },
}

const STATUS_FILTERS = [
  ['', 'Все'],
  ['registration', 'Регистрация'],
  ['ongoing', 'Идут'],
  ['completed', 'Завершены'],
]

const TYPE_FILTERS = [
  ['', 'Любой формат'],
  ['solo', '1 на 1'],
  ['clan', 'Клан на клан'],
]

// Главный турнир: первый, куда можно записаться или что идёт прямо сейчас
const featured = computed(() =>
    !search.value && !statusFilter.value && page.value === 1
        ? tournaments.value.find((t) => ['registration', 'ongoing'].includes(t.status)) ?? null
        : null,
)

const rest = computed(() => tournaments.value.filter((t) => t !== featured.value))

/* ---------- Отсчёт для главного турнира ---------- */

const now = ref(Date.now())
const clock = setInterval(() => { now.value = Date.now() }, 1000)
onUnmounted(() => {
  clearInterval(clock)
  clearTimeout(timer)
})

function countdown(t) {
  const target = t.status === 'registration' && t.registration_ends_at
      ? new Date(t.registration_ends_at).getTime()
      : t.starts_at ? new Date(t.starts_at).getTime() : null

  if (!target || target <= now.value) return null

  const left = target - now.value
  return {
    label: t.status === 'registration' ? 'До конца регистрации' : 'До старта',
    parts: [
      [Math.floor(left / 86400000), 'дн'],
      [Math.floor((left % 86400000) / 3600000), 'ч'],
      [Math.floor((left % 3600000) / 60000), 'мин'],
      [Math.floor((left % 60000) / 1000), 'сек'],
    ],
  }
}

function prize(t) {
  const amount = Number(t.prize_pool || 0)
  const currency = t.prize_currency?.toUpperCase() === 'RUB' ? '₽' : t.prize_currency || ''
  return amount > 0 ? [amount.toLocaleString('ru-RU'), currency].filter(Boolean).join(' ') : null
}

const featuredCountdown = computed(() => featured.value ? countdown(featured.value) : null)

function shortDate(value) {
  if (!value) return null
  return new Date(value).toLocaleDateString('ru-RU', { day: 'numeric', month: 'short' })
}

function avatarOf(p) {
  return p.user?.avatar_url || p.clan?.avatar_url || null
}

function letterOf(p) {
  return (p.user?.username || p.clan?.tag || '?').charAt(0).toUpperCase()
}

onMounted(load)
</script>

<template>
  <div class="tl">
    <header class="tl-header">
      <h1>Турниры</h1>
    </header>

    <div class="tl-filters">
      <label class="tl-search">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true">
          <circle cx="11" cy="11" r="7" />
          <path d="m20 20-3.5-3.5" />
        </svg>
        <input v-model="search" type="search" aria-label="Найти турнир" placeholder="Найти турнир" />
      </label>

      <div class="tl-chips" role="group" aria-label="Статус турнира">
        <button
            v-for="[value, label] in STATUS_FILTERS"
            :key="value"
            type="button"
            class="tl-chip"
            :aria-pressed="statusFilter === value"
            @click="statusFilter = value"
        >{{ label }}</button>
      </div>

      <div class="tl-chips" role="group" aria-label="Формат турнира">
        <button
            v-for="[value, label] in TYPE_FILTERS"
            :key="value"
            type="button"
            class="tl-chip"
            :aria-pressed="typeFilter === value"
            @click="typeFilter = value"
        >{{ label }}</button>
      </div>
    </div>

    <PageLoader v-if="loading" />

    <template v-else>
      <RouterLink
          v-if="featured"
          :to="'/tournaments/' + featured.id"
          class="tl-featured"
          :class="'tl--' + STATUS[featured.status]?.tone"
      >
        <div class="tl-featured__main">
          <div class="tl-meta">
            <span class="tl-status">{{ STATUS[featured.status]?.label }}</span>
            <span>{{ featured.type === 'solo' ? '1 на 1' : 'Клан на клан' }}</span>
            <span v-if="shortDate(featured.starts_at)">{{ shortDate(featured.starts_at) }}</span>
          </div>
          <h2>{{ featured.name }}</h2>
          <p v-if="featured.description">{{ featured.description }}</p>
          <div v-if="featuredCountdown" class="tl-count">
            <span>{{ featuredCountdown.label }}</span>
            <span v-for="[value, unit] in featuredCountdown.parts" :key="unit">
              <strong>{{ value }}</strong> {{ unit }}
            </span>
          </div>
        </div>

        <div v-if="prize(featured)" class="tl-prize">
          <span>Призовой фонд</span>
          <strong>{{ prize(featured) }}</strong>
        </div>

        <div class="tl-featured__foot">
          <div class="tl-slots">
            <div class="tl-avatars" aria-hidden="true">
              <span v-for="p in featured.participants || []" :key="p.id" class="tl-avatar" :style="p.clan ? { background: p.clan.banner_color } : null">
                <img v-if="avatarOf(p)" :src="avatarOf(p)" alt="" />
                <template v-else>{{ letterOf(p) }}</template>
              </span>
            </div>
            <span>{{ featured.approved_count ?? featured.participants_count }} из {{ featured.max_participants }} мест</span>
          </div>
          <span class="tl-featured__cta">{{ featured.status === 'registration' ? 'Участвовать' : 'Смотреть сетку' }} <span aria-hidden="true">→</span></span>
        </div>
      </RouterLink>

      <p v-if="!tournaments.length" class="tl-empty">Турниров по этим фильтрам нет.</p>

      <div v-if="rest.length" class="tl-grid">
        <RouterLink
            v-for="t in rest"
            :key="t.id"
            :to="'/tournaments/' + t.id"
            class="tl-card"
            :class="'tl--' + STATUS[t.status]?.tone"
        >
          <div class="tl-meta">
            <span class="tl-status">{{ STATUS[t.status]?.label }}</span>
            <span>{{ t.type === 'solo' ? '1 на 1' : 'Клан на клан' }}</span>
          </div>
          <h2>{{ t.name }}</h2>
          <div v-if="prize(t)" class="tl-card__prize">
            <span>Призовой фонд</span>
            <strong>{{ prize(t) }}</strong>
          </div>
          <div v-if="shortDate(t.starts_at) || t.min_tier || t.max_tier" class="tl-meta">
            <span v-if="shortDate(t.starts_at)">{{ shortDate(t.starts_at) }}</span>
            <span v-if="t.min_tier || t.max_tier">Тиры {{ t.min_tier || 'E' }}–{{ t.max_tier || 'S' }}</span>
          </div>
          <div class="tl-slots tl-card__foot">
            <div class="tl-avatars" aria-hidden="true">
              <span v-for="p in t.participants || []" :key="p.id" class="tl-avatar" :style="p.clan ? { background: p.clan.banner_color } : null">
                <img v-if="avatarOf(p)" :src="avatarOf(p)" alt="" loading="lazy" />
                <template v-else>{{ letterOf(p) }}</template>
              </span>
            </div>
            <span>{{ t.approved_count ?? t.participants_count }} из {{ t.max_participants }} мест</span>
          </div>
        </RouterLink>
      </div>

      <div v-if="lastPage > 1" class="tl-pages">
        <button type="button" :disabled="page <= 1" @click="page--">← Назад</button>
        <span>{{ page }} / {{ lastPage }}</span>
        <button type="button" :disabled="page >= lastPage" @click="page++">Вперёд →</button>
      </div>
    </template>
  </div>
</template>

<style scoped>
@import "@/views/tournaments/TournamentsView.css";
</style>
