<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { api } from '@/services/core/api.js'
import PixelSprite from '@/components/shop/PixelSprite.vue'
import AppIcon from '@/components/core/AppIcon.vue'

const props = defineProps({ place: { type: String, default: null } })
const emit = defineEmits(['navigate'])
const state = ref(null)
const shown = ref(false)
const busy = ref(false)
const error = ref('')
const scene = ref(null)
const lineIndex = ref(0)
const selected = ref(1)
const choice = ref('')
const tab = ref('chapters')
const dialog = ref(null)
const sound = ref(false)
let alive = true
let previousFocus = null
let audio = null
let polling = null
let oldOverflow = ''
let loadVersion = 0
const art = (name) => `/images/world/echo/${['village', 'prison', 'rift'].includes(name) ? name : 'village'}.webp`
const echoSprite = computed(() => scene.value ? (scene.value.part === 'epilogue' || (scene.value.chapter === 6 && scene.value.part === 'outro' && lineIndex.value >= 8) ? 'echo_free' : 'echo') : state.value?.completed ? 'echo_free' : 'echo')
const line = computed(() => scene.value?.lines?.[lineIndex.value])
const currentCard = computed(() => state.value?.chapters?.find((c) => c.id === selected.value))
const currentChapter = computed(() => selected.value === state.value?.chapter && !state.value?.completed)
const canAdvance = computed(() => state.value?.ready && (state.value.chapter !== 5 || choice.value))
const isReplay = computed(() => !!state.value?.completed || (scene.value?.chapter ?? 1) < (state.value?.chapter ?? 1))
const journal = computed(() => state.value?.journal?.filter((e) => e.chapter === selected.value) ?? [])
const seals = computed(() => scene.value?.part === 'epilogue' ? 0 : scene.value?.part === 'outro' ? Math.max(0, 6 - scene.value.chapter) : state.value?.seals ?? 5)
const ringing = computed(() => /звон|замок|печать|печати/i.test(line.value?.text ?? ''))

async function load() {
  const version = ++loadVersion
  try {
    const data = await api.get('/world/echo')
    if (alive && version === loadVersion) state.value = data
  } catch (e) {
    if (alive && shown.value) error.value = e.message || 'Не удалось открыть историю.'
  }
}

async function run(fn) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  ++loadVersion
  try { await fn() } catch (e) { if (alive) error.value = e.message || 'Не удалось сохранить. Попробуйте ещё раз.' }
  finally { if (alive) busy.value = false }
}

async function visit(place) {
  if (!state.value?.started || !state.value.intro_seen || state.value.completed || !place) return
  if (!['museum', 'pets', 'farm', 'miner', 'expeditions', 'arena', 'academy', 'gear', 'dungeon'].includes(place)) return
  try {
    const data = await api.post('/world/echo/visit', { place })
    if (alive) { ++loadVersion; state.value = data }
  } catch (e) { if (alive && shown.value) error.value = e.message }
}

async function openJournal() {
  previousFocus = document.activeElement
  shown.value = true
  scene.value = null
  tab.value = 'chapters'
  await load()
  if (!alive) return
  selected.value = state.value?.chapter ?? 1
  await visit(props.place)
}

async function play(chapter, part) {
  await run(async () => {
    const data = await api.get('/world/echo/scene', { params: { chapter, part, ...(choice.value ? { choice: choice.value } : {}) } })
    if (!alive) return
    scene.value = data
    lineIndex.value = 0
    chime()
  })
}

async function start() {
  await run(async () => { const data = await api.post('/world/echo/start'); if (alive) { ++loadVersion; state.value = data } })
  if (!error.value && alive) await play(1, 'intro')
}

async function collect(key) {
  await run(async () => {
    const data = await api.post('/world/echo/act', { action: 'collect', chapter: state.value.chapter, key })
    if (alive) { ++loadVersion; state.value = data; chime() }
  })
}

async function finishScene() {
  if (!scene.value || busy.value) return
  if (isReplay.value) { scene.value = null; return }
  const finished = scene.value
  await run(async () => {
    const data = await api.post('/world/echo/act', {
      action: finished.part === 'intro' ? 'intro' : 'complete', chapter: finished.chapter,
      ...(choice.value ? { choice: choice.value } : {}),
    })
    if (!alive) return
    ++loadVersion
    state.value = data
    scene.value = null
    selected.value = data.chapter
    choice.value = data.choice || ''
    await visit(props.place)
  })
}

function nextLine() {
  if (busy.value || !scene.value) return
  if (lineIndex.value < scene.value.lines.length - 1) { lineIndex.value++; if (ringing.value) chime() }
  else finishScene()
}

function chime() {
  if (!sound.value) return
  try {
    const Ctx = window.AudioContext || window.webkitAudioContext
    if (!Ctx) return
    audio ??= new Ctx()
    audio.resume().catch(() => {})
    const now = audio.currentTime
    for (const [i, frequency] of [523.25, 783.99].entries()) {
      const oscillator = audio.createOscillator()
      const gain = audio.createGain()
      oscillator.type = 'sine'
      oscillator.frequency.value = frequency
      gain.gain.setValueAtTime(0, now)
      gain.gain.linearRampToValueAtTime(0.035, now + 0.02 + i * 0.08)
      gain.gain.exponentialRampToValueAtTime(0.0001, now + 1.2)
      oscillator.connect(gain); gain.connect(audio.destination)
      oscillator.start(now); oscillator.stop(now + 1.3)
    }
  } catch { sound.value = false }
}

function close() { shown.value = false; scene.value = null }
function go(place) { close(); emit('navigate', place) }
function keydown(e) {
  if (!shown.value) return
  if (e.key === 'Escape') { e.preventDefault(); e.stopImmediatePropagation(); scene.value ? scene.value = null : close(); return }
  if (e.key === 'Tab') {
    const controls = [...(dialog.value?.querySelectorAll('button:not(:disabled), a[href], [tabindex="0"]') ?? [])].filter((el) => !el.hidden)
    const first = controls[0], last = controls.at(-1)
    if (!dialog.value?.contains(document.activeElement)) { e.preventDefault(); (e.shiftKey ? last : first)?.focus(); return }
    if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last?.focus() }
    else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first?.focus() }
  }
  if (scene.value && e.key === 'ArrowRight') { e.preventDefault(); nextLine() }
  if (scene.value && e.key === 'ArrowLeft') { e.preventDefault(); lineIndex.value = Math.max(0, lineIndex.value - 1) }
}

watch(() => props.place, (place) => { load().then(() => visit(place)) })
watch(scene, async () => {
  await nextTick()
  if (shown.value) dialog.value?.querySelector(scene.value ? '.echo-dialogue .echo-primary' : '.echo-tabs button, .echo-primary, button')?.focus()
})
watch(shown, async (value) => {
  if (value) {
    oldOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    await nextTick()
    dialog.value?.querySelector('button')?.focus()
  } else {
    document.body.style.overflow = oldOverflow
    previousFocus?.focus?.()
  }
})
onMounted(() => {
  load()
  polling = setInterval(() => { if (!busy.value && !scene.value) load() }, 60000)
  document.addEventListener('keydown', keydown, true)
})
onBeforeUnmount(() => {
  alive = false
  clearInterval(polling)
  document.removeEventListener('keydown', keydown, true)
  if (shown.value) document.body.style.overflow = oldOverflow
  audio?.close?.().catch(() => {})
})
</script>

<template>
  <button class="echo-launch" type="button" :class="{ 'echo-launch--ready': state?.ready || (state?.available && !state?.started) }" @click="openJournal">
    <PixelSprite :sprite="echoSprite" :size="38" />
    <span><b>{{ state?.completed ? 'Эхо' : 'История Эхо' }}</b><small>{{ state?.completed ? 'Архив воспоминаний' : state?.started ? `Глава ${state.chapter} из 6` : 'Незваный гость' }}</small></span>
    <i v-if="state?.ready || (state?.available && !state?.started)" aria-label="Есть продолжение" />
  </button>

  <Teleport to="body">
    <Transition name="echo-reveal">
      <section v-if="shown" ref="dialog" class="echo-overlay" role="dialog" aria-modal="true" aria-labelledby="echo-heading" tabindex="-1">
        <div class="echo-backdrop" :style="{ backgroundImage: `url(${art(scene?.art || state?.art)})` }" aria-hidden="true" />
        <header class="echo-toolbar">
          <div><span>История мира APEX</span><b id="echo-heading">Эхо: право помнить</b></div>
          <div class="echo-toolbar__actions">
            <button type="button" :aria-pressed="sound" @click="sound = !sound; chime()">Звук: {{ sound ? 'вкл' : 'выкл' }}</button>
            <button type="button" aria-label="Закрыть историю" @click="close"><AppIcon icon="close" :size="20" /></button>
          </div>
        </header>
        <p v-if="error" class="echo-error" role="alert">{{ error }}</p>
        <div v-if="!state" class="echo-loading"><p>Открываем журнал…</p><button type="button" @click="load">Повторить загрузку</button></div>

        <template v-else-if="scene">
          <div :key="`${scene.chapter}-${scene.part}`" class="echo-cinema" :class="{ 'echo-cinema--ringing': ringing }">
            <div class="echo-cinema__camera" :style="{ backgroundImage: `url(${art(scene.art)})` }" aria-hidden="true" />
            <div class="echo-cinema__mist" aria-hidden="true" />
            <div class="echo-cinema__dust" aria-hidden="true"><i v-for="n in 16" :key="n" :style="{ '--x': `${(n * 37) % 100}%`, '--y': `${(n * 19) % 70}%`, '--delay': `${-n * 0.7}s` }" /></div>
            <div class="echo-cinema__heading"><span>Глава {{ scene.chapter }} / {{ scene.part === 'intro' ? 'Начало' : scene.part === 'epilogue' ? 'После истории' : 'Воспоминание' }}</span><h2>{{ scene.title }}</h2></div>
            <div class="echo-cinema__character" :class="{ 'is-speaking': line?.speaker === 'Эхо' }" aria-hidden="true"><PixelSprite :sprite="echoSprite" :size="140" /></div>
            <div class="echo-cinema__seals" aria-label="Печати ошейника"><i v-for="n in 5" :key="n" :class="{ 'is-lit': n <= seals }" /></div>
            <div class="echo-dialogue">
              <div class="echo-dialogue__speaker">{{ line?.speaker }}</div>
              <p :key="lineIndex" class="echo-dialogue__text" aria-live="polite">{{ line?.text }}</p>
              <footer>
                <span>{{ lineIndex + 1 }} / {{ scene.lines.length }}</span>
                <div>
                  <button type="button" :disabled="lineIndex === 0 || busy" @click="lineIndex--">Назад</button>
                  <button type="button" class="echo-primary" :disabled="busy" @click="nextLine">{{ busy ? 'Сохраняем…' : lineIndex < scene.lines.length - 1 ? 'Далее' : isReplay ? 'В журнал' : scene.part === 'intro' ? 'Начать поиски' : scene.chapter === 6 ? 'Завершить историю' : 'Завершить главу' }} <span aria-hidden="true">→</span></button>
                </div>
              </footer>
            </div>
            <button class="echo-cinema__skip" type="button" :disabled="busy" @click="finishScene">{{ isReplay ? 'Вернуться в журнал' : 'Пропустить сцену' }}</button>
          </div>
        </template>

        <main v-else class="echo-journal">
          <aside class="echo-chapters">
            <p class="echo-eyebrow">Шесть глав. Пять печатей.</p>
            <button v-for="chapter in state.chapters" :key="chapter.id" type="button" :disabled="!chapter.unlocked" :class="{ 'is-selected': selected === chapter.id, 'is-complete': chapter.completed }" @click="selected = chapter.id; tab = 'chapters'">
              <span class="echo-chapters__number">{{ String(chapter.id).padStart(2, '0') }}</span>
              <span>{{ chapter.title }}<small>{{ chapter.completed ? 'Пройдена' : chapter.unlocked ? 'В пути' : 'Не открыта' }}</small></span>
              <AppIcon v-if="chapter.completed" icon="check" :size="16" />
            </button>
            <p class="echo-chapters__note">Главы и находки сохраняются в аккаунте. Сцены можно пересматривать.</p>
          </aside>

          <div class="echo-page">
            <template v-if="!state.started">
              <div class="echo-prologue"><PixelSprite :sprite="echoSprite" :size="110" /><p class="echo-eyebrow">Личная сюжетная кампания</p><h2>Кое-кто помнит,<br>что было здесь раньше.</h2><p>Серебристый горностай. Пять замков на ошейнике. И город, которого нет ни в одной книге.</p>
                <button v-if="state.available" type="button" class="echo-primary" :disabled="busy" @click="start">Встретить Эхо <span aria-hidden="true">→</span></button>
                <template v-else><p class="echo-prologue__hint">Заберите награду за любую экспедицию — ваш питомец приведёт незваного гостя. Старые завершённые походы тоже считаются.</p><button type="button" class="echo-primary" @click="go('expeditions')">К экспедициям <span aria-hidden="true">→</span></button></template>
              </div>
            </template>
            <template v-else>
              <div class="echo-page__title"><p class="echo-eyebrow">Глава {{ selected }} из 6 {{ currentCard?.completed ? '· пройдена' : '' }}</p><h2>{{ currentCard?.title }}</h2><p v-if="currentChapter">{{ state.subtitle }}</p></div>
              <nav class="echo-tabs" aria-label="Разделы журнала"><button type="button" :class="{ 'is-active': tab === 'chapters' }" @click="tab = 'chapters'">Глава</button><button type="button" :class="{ 'is-active': tab === 'evidence' }" @click="tab = 'evidence'">Находки <span>{{ journal.length }}</span></button></nav>

              <template v-if="tab === 'evidence'">
                <p v-if="!journal.length" class="echo-muted">Записи появятся здесь после исследования находок.</p>
                <article v-for="entry in journal" :key="entry.title" class="echo-entry"><h3>{{ entry.title }}</h3><p>{{ entry.text }}</p></article>
              </template>
              <template v-else-if="currentCard?.completed">
                <div class="echo-memory"><AppIcon icon="check" :size="24" /><h3>Эта глава осталась в памяти</h3><p>Вернитесь к началу или пересмотрите её развязку.</p><div><button type="button" :disabled="busy" @click="play(selected, 'intro')">Начало главы</button><button type="button" :disabled="busy" @click="play(selected, 'outro')">Воспоминание</button></div></div>
                <div v-if="state.completed && selected === 6" class="echo-rewards"><p class="echo-eyebrow">История завершена</p><h3>Теперь ты — Свидетель</h3><p>Титул «Свидетель» и значок «След Эхо» добавлены в инвентарь. Их можно надеть самостоятельно.</p><blockquote>«Эхо, не возвращайся за мной. Живи достаточно долго, чтобы кто-нибудь узнал, что здесь было».<cite>Последняя страница Миры · сохранена в журнале</cite></blockquote><p>Эхо остаётся у Дома питомцев. Дальние переходы всё ещё ждут исследователей.</p><button type="button" :disabled="busy" @click="play(6, 'epilogue')">Поговорить с Эхо</button></div>
              </template>
              <template v-else-if="currentChapter">
                <div v-if="!state.intro_seen" class="echo-memory"><h3>История продолжается</h3><p>Открой вступление, чтобы узнать, куда идти дальше.</p><button type="button" class="echo-primary" :disabled="busy" @click="play(state.chapter, 'intro')">Продолжить историю <span aria-hidden="true">→</span></button></div>
                <template v-else>
                  <div class="echo-objectives__heading"><h3>Что нужно выяснить</h3><button type="button" :disabled="busy" @click="run(async () => { await load(); await visit(props.place) })">Обновить</button></div>
                  <article v-for="objective in state.objectives" :key="objective.key" class="echo-objective" :class="{ 'is-collected': objective.collected }">
                    <div class="echo-objective__mark"><AppIcon :icon="objective.collected ? 'check' : 'search'" :size="18" /></div>
                    <div><h3>{{ objective.title }}</h3><p>{{ objective.collected ? objective.text : objective.hint }}</p><button v-if="!objective.collected && objective.ready" type="button" class="echo-primary" :disabled="busy" @click="collect(objective.key)">Исследовать находку</button><button v-else-if="!objective.collected" type="button" @click="go(objective.place)">Отправиться <span aria-hidden="true">↗</span></button><span v-else class="echo-objective__saved">Сохранено в журнале</span></div>
                  </article>
                  <fieldset v-if="state.chapter === 5 && state.ready" class="echo-choice"><legend>Кому доверить публикацию архива?</legend><button type="button" :aria-pressed="choice === 'renar'" @click="choice = 'renar'"><b>Поговорить с Ренаром</b><span>Дать ему возможность самому раскрыть правду.</span></button><button type="button" :aria-pressed="choice === 'lika'" @click="choice = 'lika'"><b>Доверить документы Лике</b><span>Открыть записи, не дожидаясь разрешения.</span></button><small>Выбор изменит диалоги. Награды одинаковые.</small></fieldset>
                  <button v-if="state.ready" type="button" class="echo-primary echo-next" :disabled="busy || !canAdvance" @click="play(state.chapter, 'outro')">{{ state.chapter === 6 ? 'К последней двери' : 'Продолжить историю' }} <span aria-hidden="true">→</span></button>
                  <p class="echo-help">Прошлые победы в нужных подземельях засчитываются. Разговоры в зданиях проходят заново в каждой главе. Для боевых локаций нужен обычный доступ в Цитадель.</p>
                </template>
              </template>
            </template>
          </div>
        </main>
      </section>
    </Transition>
  </Teleport>
</template>

<style scoped>
@import './EchoCampaign.css';
</style>
