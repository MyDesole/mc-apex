<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import PixelSprite from '@/components/shop/PixelSprite.vue'
import { liteMode } from '@/composables/core/useLiteMode.js'
import { api } from '@/services/core/api.js'
import { useAuthStore } from '@/stores/core/auth.js'

const emit = defineEmits(['wallet-change'])
const auth = useAuthStore()
const storeKey = `apex:luck-spin:${auth.user.id}`
const colors = ['#7d5539', '#42645a', '#514a75', '#486078', '#76612f', '#ca9d4b']
const duration = 2400
const wheel = ref(null)
const busy = ref(false)
const loading = ref(false)
const error = ref('')
const landed = ref(null)
const spinAngle = ref(0)
const pendingId = ref(readPending())
let timer
let disposed = false

function readPending() {
  try {
    return sessionStorage.getItem(storeKey)
  } catch {
    return null
  }
}

function rememberPending(id) {
  pendingId.value = id
  try {
    if (id) sessionStorage.setItem(storeKey, id)
    else sessionStorage.removeItem(storeKey)
  } catch {
    // The pending ID is still retained while the room is open.
  }
}

const fmt = new Intl.NumberFormat('ru-RU')
const prizeLabel = (prize) => prize.material
  ? `${prize.name} ×${prize.amount}`
  : `${fmt.format(prize.amount)} ApexCoin`

const sectors = computed(() => {
  const prizes = wheel.value?.prizes ?? []
  const total = prizes.reduce((sum, prize) => sum + prize.chance, 0)
  let start = 0

  return prizes.map((prize, index) => {
    const end = start + prize.chance * 360 / total
    const center = (start + end) / 2
    const radians = center * Math.PI / 180
    const sector = {
      ...prize,
      start,
      end,
      center,
      color: colors[index % colors.length],
      left: 50 + 34 * Math.sin(radians),
      top: 50 - 34 * Math.cos(radians),
    }
    start = end
    return sector
  })
})

const wheelPaint = computed(() => `conic-gradient(${sectors.value.map(
  sector => `${sector.color} ${sector.start}deg ${sector.end}deg`,
).join(', ')})`)

async function load(clearError = true) {
  loading.value = true
  if (clearError) error.value = ''
  try {
    wheel.value = await api.get('/world/luck')
    if (!disposed) emit('wallet-change', wheel.value)
  } catch (e) {
    if (clearError) error.value = e.message || 'Не удалось открыть колесо удачи.'
  } finally {
    loading.value = false
  }
}

async function spin() {
  if (busy.value || loading.value || !wheel.value) return
  const canRetry = Boolean(pendingId.value)
  if (!canRetry && wheel.value.tokens < wheel.value.cost) return

  busy.value = true
  error.value = ''
  landed.value = null

  try {
    if (!canRetry) rememberPending(crypto.randomUUID())
    const data = await api.post('/world/luck/spin', { request_id: pendingId.value })
    rememberPending(null)
    if (disposed) return

    const { spin, tokens, coins } = data
    wheel.value = { ...wheel.value, tokens, coins }
    emit('wallet-change', wheel.value)

    const sector = sectors.value.find(item => item.code === spin.prize.code)
    const restingAngle = sector ? (360 - sector.center) % 360 : 0
    const distance = (restingAngle - spinAngle.value % 360 + 360) % 360
    const animated = !canRetry && !liteMode.value
    spinAngle.value += distance + (animated ? 360 * 4 : 0)

    function finish() {
      landed.value = spin
      wheel.value.history = [spin, ...wheel.value.history.filter(item => item.id !== spin.id)].slice(0, 5)
      busy.value = false
    }

    if (animated) timer = setTimeout(finish, duration)
    else finish()
  } catch (e) {
    if (disposed) return
    error.value = e.message || 'Не удалось получить результат.'
    if (e.status === 422) {
      rememberPending(null)
      await load(false)
    }
    busy.value = false
  }
}

onMounted(load)
onBeforeUnmount(() => {
  disposed = true
  clearTimeout(timer)
})
</script>

<template>
  <section class="g-scene luck-wheel" data-room-section="luck" tabindex="-1" aria-label="Колесо удачи">
    <p v-if="error" class="g-msg g-msg--err" role="alert">{{ error }}</p>
    <p v-if="!wheel && loading" class="g-hint" role="status">Загружаем колесо…</p>
    <button v-else-if="!wheel" class="g-btn" type="button" @click="load()">Обновить</button>

    <template v-if="wheel">
      <div class="luck-wheel__stage">
        <div class="luck-wheel__game">
          <div class="luck-wheel__dial" aria-hidden="true">
            <div class="luck-wheel__pointer" />
            <div
                class="luck-wheel__disc"
                :style="{
                  background: wheelPaint,
                  transform: `rotate(${spinAngle}deg)`,
                  transitionDuration: liteMode ? '0ms' : `${duration}ms`,
                }"
            >
              <span
                  v-for="sector in sectors"
                  :key="sector.code"
                  class="luck-wheel__mark"
                  :class="{ 'luck-wheel__mark--narrow': sector.chance < 8 }"
                  :style="{ left: `${sector.left}%`, top: `${sector.top}%` }"
              >
                <PixelSprite v-if="sector.chance >= 8" :sprite="sector.sprite" :size="26" />
              </span>
              <span class="luck-wheel__hub"><PixelSprite sprite="gi-star-gold" :size="25" /></span>
            </div>
          </div>

          <div class="luck-wheel__controls">
            <span class="luck-wheel__balance">
              <PixelSprite sprite="gi-star-gold" :size="19" /> Жетоны удачи <b>{{ fmt.format(wheel.tokens) }}</b>
            </span>
            <button
                type="button"
                class="g-btn g-btn--gold luck-wheel__spin"
                :disabled="busy || loading || (wheel.tokens < wheel.cost && !pendingId)"
                @click="spin"
            >
              {{ busy ? 'Крутим…' : pendingId ? 'Получить результат' : `Крутить · ${wheel.cost} жетона` }}
            </button>
            <p v-if="wheel.tokens < wheel.cost && !pendingId && !busy" class="g-hint">Заработай жетоны на доске заданий.</p>
            <p v-if="landed" class="luck-wheel__result" role="status">
              <PixelSprite :sprite="landed.prize.sprite" :size="27" />
              <span>Получено <strong>{{ prizeLabel(landed.prize) }}</strong></span>
            </p>
          </div>
        </div>

        <section class="luck-wheel__prizes" aria-label="Призы и шансы">
          <h3>Призы и шансы</h3>
          <ul>
            <li v-for="sector in sectors" :key="sector.code" :class="{ 'is-landed': landed?.prize.code === sector.code }">
              <i aria-hidden="true" :style="{ background: sector.color }" />
              <PixelSprite :sprite="sector.sprite" :size="18" />
              <span>{{ prizeLabel(sector) }}</span>
              <b>{{ sector.chance }}%</b>
            </li>
          </ul>
        </section>
      </div>

      <section v-if="wheel.history.length" class="luck-wheel__history">
        <h3>Последние призы</h3>
        <ol>
          <li v-for="entry in wheel.history" :key="entry.id">
            <PixelSprite :sprite="entry.prize.sprite" :size="18" />
            <span>{{ prizeLabel(entry.prize) }}</span>
          </li>
        </ol>
      </section>
    </template>
  </section>
</template>

<style scoped>
.luck-wheel {
  width: min(100%, 900px);
  margin-inline: auto;
  padding: clamp(8px, 3vw, 24px);
  color: #f0e9d8;
}
.luck-wheel__stage {
  display: grid;
  grid-template-columns: minmax(0, 1.08fr) minmax(0, 1fr);
  align-items: start;
  gap: clamp(16px, 4vw, 42px);
}
.luck-wheel__game, .luck-wheel__controls {
  display: grid;
  justify-items: center;
  gap: 12px;
}
.luck-wheel__dial {
  position: relative;
  width: min(100%, 330px);
  aspect-ratio: 1;
  margin-top: 8px;
}
.luck-wheel__disc {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  border: 7px solid #5a452c;
  border-radius: 50%;
  box-shadow: inset 0 0 0 2px #d8ae6d, 0 0 0 1px #ba925c;
  transition-property: transform;
  transition-timing-function: cubic-bezier(.14,.66,.23,1);
}
.luck-wheel__pointer {
  position: absolute;
  top: -8px;
  left: 50%;
  z-index: 1;
  width: 20px;
  height: 24px;
  transform: translateX(-50%);
  background: #f4d184;
  clip-path: polygon(0 0, 100% 0, 50% 100%);
}
.luck-wheel__mark {
  position: absolute;
  transform: translate(-50%, -50%);
  line-height: 0;
}
.luck-wheel__mark--narrow {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #fff3c9;
}
.luck-wheel__hub {
  z-index: 1;
  display: grid;
  place-items: center;
  width: 52px;
  height: 52px;
  background: #30271f;
  border: 2px solid #c79956;
  border-radius: 50%;
}
.luck-wheel__balance, .luck-wheel__result, .luck-wheel__history li {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}
.luck-wheel__balance b, .luck-wheel__result strong {
  color: #f4d184;
}
.luck-wheel__spin { min-height: 44px; }
.luck-wheel__controls p { margin: 0; text-align: center; }
.luck-wheel__prizes, .luck-wheel__history {
  padding: 14px;
  background: #232923;
  border: 1px solid #565647;
  border-radius: 8px;
}
.luck-wheel h3 { margin: 0 0 10px; font-size: 15px; }
.luck-wheel ul, .luck-wheel ol { margin: 0; padding: 0; list-style: none; }
.luck-wheel__prizes li {
  display: grid;
  grid-template-columns: 8px 18px minmax(0, 1fr) auto;
  align-items: center;
  gap: 8px;
  padding: 9px 5px;
  font-size: 13px;
}
.luck-wheel__prizes li + li { border-top: 1px solid #494b40; }
.luck-wheel__prizes li.is-landed { background: #554929; }
.luck-wheel__prizes li i { width: 8px; height: 8px; border-radius: 2px; }
.luck-wheel__prizes li b { color: #ead7aa; font-variant-numeric: tabular-nums; }
.luck-wheel__history { margin-top: 20px; }
.luck-wheel__history ol { display: flex; flex-wrap: wrap; gap: 12px 20px; }
@media (max-width: 640px) {
  .luck-wheel__stage { grid-template-columns: minmax(0, 1fr); }
  .luck-wheel__dial { max-width: 252px; }
}
</style>
