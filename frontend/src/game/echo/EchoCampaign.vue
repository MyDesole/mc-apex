<script setup>
import { defineAsyncComponent, computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { api } from '@/services/core/api.js'
import { gameSceneArt } from './gameSceneArt.js'
import EchoFilm from './EchoFilm.vue'
import EchoGameStage from './EchoGameStage.vue'
import EchoPortrait from './EchoPortrait.vue'
import EchoStoryHUD from './EchoStoryHUD.vue'
import EchoDialogueDock from './EchoDialogueDock.vue'
import PixelSprite from '@/components/shop/PixelSprite.vue'
import AppIcon from '@/components/core/AppIcon.vue'

const EchoChronicle = defineAsyncComponent(() => import('./EchoChronicle.vue'))
const EchoExpeditions = defineAsyncComponent(() => import('./EchoExpeditions.vue'))

const props = defineProps({ place: { type: String, default: null }, hideLaunch: Boolean, suspendHud:Boolean, initialEdition: { type: String, default: 'season' } })
const emit = defineEmits(['navigate', 'world-change', 'guide', 'hud-change', 'dialogue-change'])
const state = ref(null)
const edition = ref(props.initialEdition)
const endpoint = computed(() => edition.value === 'legacy' ? '/world/echo' : '/world/echo/season')
const total = computed(() => state.value?.total ?? (edition.value === 'legacy' ? 6 : 10))
const ending = ref('')
const confirmation = ref('')
const activity = ref(null)
const answers = ref([])
const hasLegacy = ref(false)
const shown = ref(false)
const presentation = ref('journal')
const expandedTalk = ref(false)
const meeting=ref(false)
const worldPending=computed(()=>presentation.value==='world'&&meeting.value&&!scene.value&&!activity.value)
const hudLayout = ref({expanded:false,desktop:false})
const inlineScene = computed(()=>presentation.value==='world' && !expandedTalk.value && !activity.value && ['encounter','side'].includes(scene.value?.part))
const showHUD = computed(()=>!props.hideLaunch && !props.suspendHud && state.value && edition.value==='season' && (!shown.value||inlineScene.value||worldPending.value))
const nextLabel = computed(()=>lineIndex.value < (scene.value?.lines.length||0)-1?'Далее':isReplay.value?'Закрыть разговор':scene.value?.part==='intro'?'Начать поиски':['side','encounter'].includes(scene.value?.part)?(scene.value?.activity&&!scene.value.activity.solved?'Перейти к действию':'Сохранить встречу'):scene.value?.part==='release'?'Освободить Эхо':scene.value?.chapter===total.value?'Завершить историю':'Завершить главу')
const busy = ref(false)
const error = ref('')
const scene = ref(null)
const lineIndex = ref(0)
const selected = ref(1)
const choice = ref('')
const tab = ref('chapters')
const journalBody = ref(null)
const sideKey = ref(null)
const sideQuest = computed(() => {
  const quests = state.value?.side_quests ?? []
  return quests.find(quest => quest.key === sideKey.value)
    ?? quests.find(quest => quest.unlocked && !quest.done)
    ?? quests[0]
})
const sidePortrait = { Тесса:'tessa', Ная:'naya', Бран:'bran', Ивар:'ivar', Сава:'sava', Рута:'ruta', Вель:'vel', Эхо:'echo' }
watch(tab, async () => {
  await nextTick()
  if (journalBody.value) journalBody.value.scrollTop = 0
})
const dialog = ref(null)
const sound = ref(false)
const cinemaFrame = ref(null)
const dialoguePanel = ref(null)
const dialogueHeight = ref(220)
const stageViewport = ref({ width: 1280, height: 720 })
const actorSize = computed(() => stageViewport.value.height <= 570 ? 128 : stageViewport.value.width <= 760 ? (stageViewport.value.height <= 700 ? 144 : 168) : 300)
const echoSize = computed(() => stageViewport.value.height <= 570 ? 128 : stageViewport.value.width <= 760 ? (stageViewport.value.height <= 700 ? 132 : 150) : 280)
let stageObserver = null
let alive = true
let previousFocus = null
let audio = null
let polling = null
let oldOverflow = ''
let loadVersion = 0
const art = name => gameSceneArt({art:name})
const freedInScene = computed(() => scene.value?.ending && scene.value.ending !== 'keeper' && lineIndex.value >= (scene.value.free_at ?? Infinity))
const echoSprite = computed(() => {
  if (edition.value === 'legacy') return scene.value ? (scene.value.part === 'epilogue' || (scene.value.chapter === 6 && scene.value.part === 'outro' && lineIndex.value >= 8) ? 'echo_free' : 'echo') : state.value?.completed ? 'echo_free' : 'echo'
  if (scene.value?.part === 'release') return lineIndex.value >= 3 ? 'echo_free' : 'echo'
  if (scene.value?.ending) return freedInScene.value ? 'echo_free' : 'echo'
  return state.value?.completed && state.value.ending?.key !== 'keeper' ? 'echo_free' : 'echo'
})
const line = computed(() => scene.value?.lines?.[lineIndex.value])
const actorMap = { Лика:'lika', Бран:'bran', Ренар:'renar', Ная:'naya', Тесса:'tessa', Ивар:'ivar', Сава:'sava', Рута:'ruta', Вель:'vel', Март:'mart', Мира:'mira', Орен:'oren', 'Запись Миры':'mira', 'Голос Миры':'mira' }
const filmShot = computed(() => [...(scene.value?.lines?.slice(0,lineIndex.value+1) || [])].reverse().find(l=>l.shot && Object.hasOwn(l.shot,'film'))?.shot || {})
const film = computed(() => filmShot.value.film || null)
const shotArt = computed(() => line.value?.shot?.art || scene.value?.art)
const actor = computed(() => actorMap[line.value?.speaker] ?? null)
const echoVisible = computed(() => edition.value === 'legacy' || !(scene.value?.part === 'epilogue' && state.value?.ending?.key === 'departure') && ((scene.value?.chapter ?? 1) > 1 || scene.value?.part === 'outro'))
const shot = computed(() => {
  const frame = line.value?.shot ?? {}
  return { '--shot-x': `${frame.x ?? (actor.value ? -1 : 1)}%`, '--shot-y': `${frame.y ?? 0}%`, '--shot-scale': frame.scale ?? (actor.value ? 1.08 : 1.03) }
})
const roomEncounters = computed(() => {
  if (edition.value !== 'season' || !state.value?.started || (!state.value.intro_seen && !state.value.completed) || !props.place) return []
  const main = state.value.objectives?.filter(o => !o.collected && o.place === props.place).slice(0, 1).map(o => ({ kind:'main', key:o.key, title:o.title, npc:o.npc, portrait:o.portrait || 'echo', ready:o.ready })) ?? []
  const side = state.value.side_quests?.filter(q => q.unlocked && !q.done && q.current?.place === props.place && (!state.value.completed || state.value.ending?.key === 'keeper')).map(q => ({ kind:'side', key:q.key, step:q.step, title:q.title, npc:q.npc, portrait:q.portrait || 'echo', ready:q.ready })) ?? []
  const unique = new Map()
  for (const item of [...main, ...side]) if (!unique.has(item.npc) || (!unique.get(item.npc).ready && item.ready)) unique.set(item.npc, item)
  return [...unique.values()]
})

const currentCard = computed(() => state.value?.chapters?.find((c) => c.id === selected.value))
const currentChapter = computed(() => selected.value === state.value?.chapter && !state.value?.completed)
const canAdvance = computed(() => state.value?.ready && (edition.value === 'legacy' ? (state.value.chapter !== 5 || choice.value) : (!state.value.decision || choice.value) && (state.value.chapter !== total.value || (ending.value && (ending.value !== 'silence' || confirmation.value === 'Я выбираю Час тишины')))))
const isReplay = computed(() => ['side', 'encounter'].includes(scene.value?.part) ? !!scene.value.replay : scene.value?.part === 'release' ? false : !!state.value?.completed || (scene.value?.chapter ?? 1) < (state.value?.chapter ?? 1))
const journal = computed(() => state.value?.journal?.filter((e) => e.chapter === selected.value) ?? [])
const seals = computed(() => scene.value?.ending ? (freedInScene.value ? 0 : 1) : scene.value?.seals ?? (scene.value?.part === 'epilogue' ? 0 : edition.value === 'legacy' && scene.value?.part === 'outro' ? Math.max(0, 6 - scene.value.chapter) : state.value?.seals ?? 5))
const ringing = computed(() => /звон|замок|печать|печати/i.test(line.value?.text ?? ''))

async function chooseConversation(key, choice) {
  await run(async () => { state.value = await api.post('/world/echo/season/conversation', { key, choice }) })
}

async function load() {
  const version = ++loadVersion
  try {
    const data = await api.get(endpoint.value)
    if (alive && version === loadVersion) { state.value = data; error.value = '' }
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
  if (!state.value?.started || (!state.value.intro_seen && !state.value.completed) || (state.value.completed && edition.value === 'legacy') || !place) return
  if (!['museum', 'pets', 'farm', 'miner', 'expeditions', 'arena', 'academy', 'gear', 'dungeon', 'lavka'].includes(place)) return
  const requestedEndpoint = endpoint.value
  const requestedVersion = loadVersion
  try {
    const data = await api.post(`${requestedEndpoint}/visit`, { place })
    if (alive && endpoint.value === requestedEndpoint && requestedVersion === loadVersion) { ++loadVersion; state.value = data }
  } catch (e) { if (alive && shown.value) error.value = e.message }
}

async function openJournal() {
  presentation.value='journal'; expandedTalk.value=false
  previousFocus = document.activeElement
  shown.value = true
  scene.value = null
  tab.value = 'chapters'
  ending.value = ''; confirmation.value = ''
  await load()
  if (!alive) return
  selected.value = state.value?.chapter ?? 1
  await visit(props.place)
}

async function play(chapter, part, endingOverride = null) {
  await run(async () => {
    const data = await api.get(`${endpoint.value}/scene`, { params: { chapter, part, ...(choice.value ? { choice: choice.value } : {}), ...((endingOverride || ending.value) ? { ending: endingOverride || ending.value } : {}) } })
    if (!alive) return
    scene.value = data
    lineIndex.value = 0
    chime()
  })
}

async function start() {
  await run(async () => { const data = await api.post(`${endpoint.value}/start`); if (alive) { ++loadVersion; state.value = data } })
  if (!error.value && alive) await play(1, 'intro')
}

async function collect(key) {
  const objective = state.value?.objectives?.find(o => o.key === key)
  if (objective?.activity && !objective.activity.solved) {
    activity.value = { kind: 'main', key, chapter: state.value.chapter, data: objective.activity }; answers.value = []; return
  }
  await run(async () => {
    const data = await api.post(`${endpoint.value}/act`, { action: 'collect', chapter: state.value.chapter, key })
    if (alive) { ++loadVersion; state.value = data; chime() }
  })
}

async function finishScene() {
  if (!scene.value || busy.value) return
  if (isReplay.value) { scene.value = null; if(presentation.value==='world')shown.value=false; return }
  const finished = scene.value
  if (['side', 'encounter'].includes(finished.part) && finished.activity && !finished.activity.solved) {
    activity.value = { kind: finished.part === 'side' ? 'side' : 'main', key: finished.part === 'side' ? finished.quest : finished.key, chapter: state.value.chapter, step: finished.step, data: finished.activity }; answers.value = []; scene.value = null; return
  }
  await run(async () => {
    const data = finished.part === 'side'
      ? await api.post(`${endpoint.value}/side`, { quest: finished.quest, step: finished.step })
      : finished.part === 'release'
        ? await api.post(`${endpoint.value}/release`)
        : await api.post(`${endpoint.value}/act`, {
      action: finished.part === 'intro' ? 'intro' : finished.part === 'encounter' ? 'collect' : 'complete', chapter: finished.chapter,
      ...(finished.part === 'encounter' ? { key: finished.key } : {}),
      ...(choice.value ? { choice: choice.value } : {}),
      ...(ending.value ? { ending: ending.value } : {}),
      ...(confirmation.value ? { confirmation: confirmation.value } : {}),
    })
    if (!alive) return
    ++loadVersion
    state.value = data
    scene.value = null
    selected.value = data.chapter
    choice.value = data.choice || ''
    ending.value = ''
    confirmation.value = ''
    if (finished.part === 'side' || finished.part === 'release') tab.value = finished.part === 'side' ? 'side' : 'world'
    await visit(props.place)
  })
  if(presentation.value==='world'&&!scene.value&&!activity.value&&!error.value)shown.value=false
}

async function switchEdition(next) {
  if (busy.value) return
  edition.value = next
  activity.value = null; answers.value = []; scene.value = null; state.value = null; error.value = ''; choice.value = ''; ending.value = ''; confirmation.value = ''
  await load()
  selected.value = state.value?.chapter ?? 1
  tab.value = 'chapters'
}

async function playSide(quest, step) {
  await run(async () => {
    const data = await api.get(`${endpoint.value}/scene`, { params: { chapter: state.value.chapter, part: 'side', quest, step } })
    if (alive) {
      if (data.activity && !data.activity.solved) { activity.value = { kind:'side', key:quest, chapter:state.value.chapter, step, data:data.activity, afterScene:true }; answers.value = []; scene.value = null }
      else { scene.value = data; lineIndex.value = 0; chime() }
    }
  })
}

function pickAnswer(key) {
  if (busy.value) return
  if (answers.value.includes(key)) answers.value = answers.value.filter(k => k !== key)
  else answers.value = [...answers.value, key]
  error.value = ''
}

async function solveActivity() {
  if (!activity.value) return
  const current = activity.value
  await run(async () => {
    const payload = { kind: current.kind, key: current.key, chapter: current.chapter, answers: answers.value, ...(current.kind === 'side' ? { step: current.step } : {}) }
    const solved = await api.post(`${endpoint.value}/activity`, payload)
    if (!alive) return
    state.value = solved
    const alreadySaved = current.kind === 'side' ? (solved.side_quests?.find(q => q.key === current.key)?.step ?? 0) > current.step : solved.chapter !== current.chapter || solved.objectives?.find(o => o.key === current.key)?.collected
    if (alreadySaved) { ++loadVersion; activity.value = null; answers.value = []; tab.value = current.kind === 'side' ? 'side' : 'chapters'; return }
    if (current.afterScene) {
      const next = await api.get(`${endpoint.value}/scene`, { params: { chapter:current.chapter, part:current.kind === 'side' ? 'side' : 'encounter', ...(current.kind === 'side' ? { quest:current.key, step:current.step } : { key:current.key }) } })
      if (alive) { ++loadVersion; scene.value = next; activity.value = null; answers.value = []; lineIndex.value = 0; chime() }
      return
    }
    const data = current.kind === 'side'
      ? await api.post(`${endpoint.value}/side`, { quest: current.key, step: current.step })
      : await api.post(`${endpoint.value}/act`, { action: 'collect', chapter: current.chapter, key: current.key })
    if (!alive) return
    ++loadVersion; state.value = data; activity.value = null; answers.value = []; chime()
    tab.value = current.kind === 'side' ? 'side' : 'chapters'
  })
}

async function meet(encounter) {
  if(busy.value||meeting.value)return
  meeting.value=true
  try{
  presentation.value='world'; expandedTalk.value=false
  previousFocus = document.activeElement
  shown.value = true; scene.value = null; activity.value = null
  await load(); await visit(props.place)
  selected.value = state.value?.chapter ?? 1
  if (encounter.kind === 'mill') {
    tab.value = 'side'
    if (state.value?.completed) await play(total.value, 'epilogue')
    else if (edition.value === 'season' && state.value?.side_quests?.find(q => q.key === 'mill')?.done) await playSide('mill', 2)
    return
  }
  if (encounter.kind === 'side') {
    tab.value = 'side'
    const current = state.value?.side_quests?.find(q => q.key === encounter.key)
    if (current?.ready) await playSide(encounter.key, current.step)
  } else {
    tab.value = 'chapters'
    await run(async () => {
      const data = await api.get(`${endpoint.value}/scene`, { params: { chapter: state.value.chapter, part: 'encounter', key: encounter.key } })
      if (alive) {
        if (data.activity && !data.activity.solved && !data.replay) { activity.value = { kind:'main', key:encounter.key, chapter:state.value.chapter, data:data.activity, afterScene:true }; answers.value = []; scene.value = null }
        else { scene.value = data; lineIndex.value = 0; chime() }
      }
    })
  }
  }finally{meeting.value=false}
}
async function openSection(key){await openJournal();if(alive)tab.value=key}
async function continueJourney(kind){
  if(busy.value)return
  if(kind==='ending'){await openJournal();return}
  if(kind==='refresh'){await load();return}
  previousFocus=document.activeElement;presentation.value='world';expandedTalk.value=false;shown.value=true
  selected.value=state.value?.chapter||1;activity.value=null;scene.value=null;tab.value='chapters'
  if(kind==='start')await start()
  else if(kind==='release')await play(total.value,'release')
  else if(kind==='epilogue')await play(total.value,'epilogue')
  else if(kind==='intro')await play(state.value.chapter,'intro')
  else if(kind==='outro'&&(!state.value.decision||choice.value))await play(state.value.chapter,'outro')
}
function guide(place){emit('guide',place)}
function reviewChapter(id){if(busy.value)return;scene.value=null;presentation.value='journal';tab.value='chapters';selected.value=id}
async function openVillageJournal(key) { await openJournal(); if (alive) tab.value = key === 'lantern' ? 'expeditions' : 'side' }
defineExpose({ openJournal, meet, openVillageJournal, refresh: load })

function chooseEnding(key) { ending.value = key; confirmation.value = '' }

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

function close() { shown.value = false; scene.value = null; activity.value = null; answers.value = [] }
function go(place) { close(); emit('navigate', place) }
function keydown(e) {
  if (!shown.value) return
  if (inlineScene.value) {
    if(e.key==='Escape'){e.preventDefault();e.stopImmediatePropagation();if(!busy.value)close();return}
    if(e.key==='Tab')return
    if(['INPUT','TEXTAREA','SELECT'].includes(e.target.tagName))return
    if(e.key==='ArrowRight'){e.preventDefault();nextLine()}
    if(e.key==='ArrowLeft'){e.preventDefault();lineIndex.value=Math.max(0,lineIndex.value-1)}
    return
  }
  if (e.key === 'Escape') { e.preventDefault(); e.stopImmediatePropagation(); const nested = dialog.value?.querySelector('[data-echo-dismiss]'); if(nested){nested.click();return} activity.value ? activity.value = null : scene.value ? scene.value = null : close(); return }
  if (e.key === 'Tab') {
    const scope = dialog.value?.querySelector('[data-echo-modal]') || dialog.value
    const controls = [...(scope?.querySelectorAll('button:not(:disabled), input:not(:disabled), a[href], [tabindex="0"]') ?? [])].filter((el) => !el.hidden && el.getClientRects().length > 0)
    const first = controls[0], last = controls.at(-1)
    if (!scope?.contains(document.activeElement)) { e.preventDefault(); (e.shiftKey ? last : first)?.focus({ preventScroll: true }); return }
    if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last?.focus({ preventScroll: true }) }
    else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first?.focus({ preventScroll: true }) }
  }
  if (scene.value && e.key === 'ArrowRight') { e.preventDefault(); nextLine() }
  if (scene.value && e.key === 'ArrowLeft') { e.preventDefault(); lineIndex.value = Math.max(0, lineIndex.value - 1) }
}

watch([state, () => props.place], ([data]) => {
  if (edition.value === 'legacy') { emit('world-change', { encounters: [] }); return }
  if (data) emit('world-change', { chapter:data.chapter,total:data.total, quests: data.side_quests?.filter(q => q.done).map(q => q.key) ?? [], ending: data.ending?.key ?? null, village: data.village ?? [], secret_location: data.secret_location ?? {unlocked:false}, encounters: roomEncounters.value })
})
watch(() => props.place, (place) => { if(inlineScene.value)close(); load().then(() => visit(place)) })
watch(()=>state.value?.chapter,()=>{if(!shown.value)choice.value=state.value?.choice||''})
watch([inlineScene,actor,echoSprite,echoVisible],()=>emit('dialogue-change',{active:shown.value&&inlineScene.value,actor:actor.value,echo:echoSprite.value,echoVisible:echoVisible.value}),{immediate:true})
watch([showHUD,hudLayout],()=>emit('hud-change',{visible:!!showHUD.value,expanded:!!showHUD.value&&hudLayout.value.expanded,desktop:hudLayout.value.desktop}),{deep:true,immediate:true})
watch(inlineScene,async value=>{await nextTick();if(value)document.querySelector('.echo-world-dialogue .echo-primary')?.focus({preventScroll:true});else if(shown.value)dialog.value?.querySelector('.echo-dialogue .echo-primary')?.focus({preventScroll:true})})
watch([cinemaFrame, dialoguePanel], ([frame, panel]) => {
  stageObserver?.disconnect()
  if (!frame) return
  const measure = () => {
    stageViewport.value = { width: window.innerWidth, height: window.innerHeight }
    if (panel) dialogueHeight.value = Math.ceil(panel.getBoundingClientRect().height)
  }
  measure()
  stageObserver = new ResizeObserver(measure)
  stageObserver.observe(frame)
  if (panel) stageObserver.observe(panel)
})
watch(activity, async () => { await nextTick(); if (activity.value) dialog.value?.querySelector('.echo-activity button')?.focus({ preventScroll: true }) })
watch(scene, async () => {
  await nextTick()
  if (shown.value && !inlineScene.value) dialog.value?.querySelector(scene.value ? '.echo-dialogue .echo-primary' : '.echo-tabs button, .echo-primary, button')?.focus({ preventScroll: true })
})
watch([selected, shown], async () => {
  await nextTick()
  if (!shown.value || !window.matchMedia('(max-width: 760px)').matches) return
  const rail = dialog.value?.querySelector('.echo-chapters')
  const current = rail?.querySelector('.is-selected')
  if (rail && current) rail.scrollTo({ left: current.offsetLeft - rail.offsetLeft - rail.clientWidth / 2 + current.clientWidth / 2, behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' })
})
watch(shown, async (value) => {
  if (value) {
    oldOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    await nextTick()
    dialog.value?.querySelector('button')?.focus({ preventScroll: true })
  } else {
    document.body.style.overflow = oldOverflow
    previousFocus?.focus?.({ preventScroll: true })
  }
})
onMounted(() => {
  load()
  if (edition.value !== 'legacy') api.get('/world/echo').then((data) => { if (alive) hasLegacy.value = !!data.started }).catch(() => {})
  polling = setInterval(() => { if (!busy.value && !scene.value) load() }, 60000)
  document.addEventListener('keydown', keydown, true)
})
onBeforeUnmount(() => {
  alive = false
  stageObserver?.disconnect()
  clearInterval(polling)
  document.removeEventListener('keydown', keydown, true)
  if (shown.value) document.body.style.overflow = oldOverflow
  audio?.close?.().catch(() => {})
})
</script>

<template>
  <Teleport to="body"><EchoStoryHUD v-if="showHUD" :state="state" :place="place" :busy="busy||meeting" :reading="inlineScene" :error="error" :choice="choice" @journal="openJournal" @section="openSection" @guide="guide" @continue="continueJourney" @encounter="meet({kind:'main',key:$event.key})" @choice="choice=$event" @refresh="load" @layout="hudLayout=$event"/><div v-if="shown&&worldPending" class="echo-talk-loading" role="status">Открываем разговор…</div><EchoDialogueDock v-if="shown&&inlineScene" :line="line" :index="lineIndex" :total="scene.lines.length" :portrait="actor?`echo-npc-${actor}`:echoSprite" :busy="busy" :label="nextLabel" :error="error" @next="nextLine" @back="lineIndex=Math.max(0,lineIndex-1)" @close="close" @expand="expandedTalk=true"/></Teleport>
  <button v-if="!hideLaunch && !suspendHud && !showHUD && !shown" class="echo-launch" type="button" :class="{ 'echo-launch--ready': state?.ready || (state?.available && !state?.started) }" @click="openJournal">
    <PixelSprite :sprite="echoSprite" :size="38" />
    <span><b>{{ state?.completed ? 'Эхо' : 'История Эхо' }}</b><small>{{ state?.completed ? 'Архив воспоминаний' : state?.started ? `Глава ${state.chapter} из ${total}` : 'Незваный гость' }}</small></span>
    <i v-if="state?.ready || (state?.available && !state?.started)" aria-label="Есть продолжение" />
  </button>

  <Teleport to="body">
    <Transition name="echo-reveal">
      <section v-if="shown&&!inlineScene&&!worldPending" ref="dialog" class="echo-overlay" :class="{'echo-overlay--episode':edition!=='legacy'&&scene,'echo-overlay--notebook':!scene&&!activity}" role="dialog" aria-modal="true" aria-labelledby="echo-heading" tabindex="-1">
        <div class="echo-backdrop" :style="{ backgroundImage: `url(${art(scene?.art || state?.art)})` }" aria-hidden="true" />
        <header class="echo-toolbar">
          <div><b id="echo-heading">{{ edition === 'legacy' ? 'Эхо · первая версия' : scene ? 'Эхо' : 'Журнал · Город, которого не было' }}</b></div>
          <div class="echo-toolbar__actions">
            <button type="button" :aria-pressed="sound" @click="sound = !sound; chime()">Звук: {{ sound ? 'вкл' : 'выкл' }}</button>
            <button type="button" aria-label="Закрыть историю" @click="close"><AppIcon icon="close" :size="20" /></button>
          </div>
        </header>
        <nav v-if="state?.started && !scene && !activity && tab !== 'expeditions'" class="echo-tabs" aria-label="Разделы журнала">
          <button type="button" :aria-pressed="tab === 'chapters'" @click="tab = 'chapters'">Глава</button>
          <button v-if="edition !== 'legacy'" type="button" :aria-pressed="tab === 'chronicle'" @click="tab = 'chronicle'">Между строк</button>
          <button type="button" :aria-pressed="tab === 'evidence'" @click="tab = 'evidence'">Находки <span>{{ journal.length }}</span></button>
          <button v-if="edition !== 'legacy'" type="button" :aria-pressed="tab === 'side'" @click="tab = 'side'">Жители <span>{{ state.side_quests?.filter(q => q.done).length || 0 }}/8</span></button>
          <button v-if="edition !== 'legacy'" type="button" :aria-pressed="tab === 'world'" @click="tab = 'world'">Состояние мира</button>
          <button v-if="edition !== 'legacy'" type="button" @click="tab = 'expeditions'"><AppIcon icon="footprints" :size="16" /> Вылазки</button>
        </nav>
        <p v-if="error" class="echo-error" role="alert">{{ error }}</p>
        <div v-if="!state" class="echo-loading"><p>Открываем журнал…</p><button type="button" @click="load">Повторить загрузку</button></div>

        <main v-else-if="activity" class="echo-activity">
          <header><p class="echo-eyebrow">{{ activity.kind === 'main' ? 'Исследование находки' : 'История жителя' }}</p><h2>{{ activity.data.title }}</h2><p>{{ activity.data.prompt }}</p></header>
          <div v-if="activity.data.visual" class="echo-study"><img :src="`/images/world/echo/film/${activity.data.visual.film}.webp`" alt="Иллюстрация исследуемого места"/><button v-for="pin in activity.data.visual.pins" :key="pin.key" type="button" :style="{left:`${pin.x}%`,top:`${pin.y}%`}" :aria-pressed="answers.includes(pin.key)" :disabled="busy" @click="pickAnswer(pin.key)"><span>{{ answers.includes(pin.key)?'✓':'+' }}</span><b>{{ activity.data.options.find(o=>o.key===pin.key)?.title }}</b></button></div>
          <p class="echo-activity__instruction">{{ activity.data.type === 'order' ? 'Выберите карточки по порядку. Нажмите выбранную карточку ещё раз, чтобы убрать её.' : activity.data.type === 'inspect' ? 'Осмотрите предметы. К каждому можно вернуться.' : 'Отметьте все подходящие выводы.' }}</p>
          <ol v-if="activity.data.type === 'order'" class="echo-activity__slots"><li v-for="(_, i) in activity.data.targets || activity.data.options" :key="i"><small>{{ activity.data.targets?.[i] || `Шаг ${i + 1}` }}</small><b>{{ activity.data.options.find(o => o.key === answers[i])?.title || 'Выберите ниже' }}</b></li></ol>
          <div class="echo-activity__options" :class="{ 'is-inspection': activity.data.type === 'inspect' }"><button v-for="option in activity.data.options" :key="option.key" type="button" :disabled="busy" :aria-pressed="answers.includes(option.key)" @click="pickAnswer(option.key)"><span class="echo-activity__marker">{{ answers.includes(option.key) ? activity.data.type === 'order' ? answers.indexOf(option.key) + 1 : '✓' : '·' }}</span><span><b>{{ option.title }}</b><small v-if="activity.data.type !== 'inspect' || answers.includes(option.key)">{{ option.text }}</small><small v-else>Осмотреть предмет</small></span></button></div>
          <footer><button type="button" :disabled="busy" @click="activity = null; answers = []; error = ''">Вернуться позже</button><button type="button" class="echo-primary" :disabled="busy || !answers.length" @click="solveActivity">{{ busy ? 'Проверяем…' : activity.data.type === 'inspect' ? 'Записать наблюдения' : 'Проверить результат' }}</button></footer>
          <p class="echo-help">Можно пробовать снова. Ошибка не отнимет монеты, предметы или пройденные главы.</p>
        </main>
        <EchoExpeditions v-else-if="tab === 'expeditions' && edition !== 'legacy'" @back="tab = 'chapters'" @completed="load" />
        <template v-else-if="scene">
          <div :key="`${scene.chapter}-${scene.part}-${scene.quest || ''}-${scene.step ?? ''}`" ref="cinemaFrame" class="echo-cinema" :style="{ '--echo-dialogue-height': `${dialogueHeight}px` }" :class="{ 'echo-cinema--film': !!film, 'echo-cinema--game':edition!=='legacy', 'echo-cinema--ringing': ringing, 'echo-cinema--memory': /Мир|Запись|Голос/.test(line?.speaker || ''), 'echo-cinema--threat': line?.speaker === 'Собиратель' }">
            <EchoGameStage v-if="edition!=='legacy'" :place="['encounter','side'].includes(scene?.part) ? props.place : undefined" :film="film" :art="shotArt" :actor="actor || (line?.speaker==='Собиратель'?'collector':null)" :echo="echoSprite" :echo-visible="echoVisible" :memory="/Мир|Запись|Голос/.test(line?.speaker || '')" :weather="filmShot.weather"/>
            <template v-else>            <EchoFilm v-if="film" :film="film" :focus="filmShot.focus" :weather="filmShot.weather || 'dust'" :detail="!!filmShot.detail" /><Transition v-else name="echo-shot"><div :key="shotArt" class="echo-cinema__camera" :style="{ backgroundImage: `url(${art(shotArt)})`, ...shot }" aria-hidden="true" /></Transition>
</template>
            <nav v-if="edition!=='legacy'" class="echo-episode-rail" aria-label="Главы истории"><button v-for="chapter in state.chapters" :key="chapter.id" type="button" :disabled="!chapter.unlocked||busy" :class="{'is-current':chapter.id===scene.chapter,'is-complete':chapter.completed}" :title="chapter.title" :aria-label="`Глава ${chapter.id}: ${chapter.title}`" :aria-current="chapter.id===scene.chapter?'step':undefined" @click="reviewChapter(chapter.id)">{{String(chapter.id).padStart(2,'0')}}</button></nav>
            <div class="echo-cinema__mist" aria-hidden="true" />
            <div class="echo-cinema__dust" aria-hidden="true"><i v-for="n in 16" :key="n" :style="{ '--x': `${(n * 37) % 100}%`, '--y': `${(n * 19) % 70}%`, '--delay': `${-n * 0.7}s` }" /></div>
            <div class="echo-cinema__heading"><span>Глава {{ scene.chapter }} / {{ scene.part === 'intro' ? 'Начало' : scene.part === 'epilogue' ? 'После истории' : scene.part === 'side' ? 'История жителя' : scene.part === 'encounter' ? 'Встреча' : scene.part === 'release' ? 'Освобождение' : 'Воспоминание' }}</span><h2>{{ scene.title }}</h2></div>
            <div v-if="edition==='legacy' && echoVisible && !film" class="echo-cinema__character" :class="{ 'is-speaking': line?.speaker === 'Эхо' }" aria-hidden="true"><PixelSprite :sprite="echoSprite" :size="echoSize" /></div>
            <Transition name="echo-actor"><div v-if="edition==='legacy' && actor && !film" :key="actor" class="echo-cinema__actor" :class="{ 'is-memory': /Мир|Запись|Голос/.test(line?.speaker || '') }" aria-hidden="true"><PixelSprite :sprite="`echo-npc-${actor}`" :size="actorSize" /><span class="echo-cinema__actor-name">{{ line.speaker }}</span></div></Transition>
            <div v-if="edition==='legacy' && !film" class="echo-cinema__seals" aria-label="Печати ошейника"><i v-for="n in 5" :key="n" :class="{ 'is-lit': n <= seals }" /></div>
            <div ref="dialoguePanel" class="echo-dialogue">
              <div v-if="edition!=='legacy'" class="echo-episode-portrait"><EchoPortrait :person="actor || (line?.speaker==='Собиратель'?'collector':line?.speaker==='Рассказчик'?'narrator':echoSprite)" :size="112"/></div>
              <div class="echo-dialogue__speaker">{{ line?.speaker }}</div>
              <p :key="lineIndex" class="echo-dialogue__text" aria-live="polite">{{ line?.text }}</p>
              <footer>
                <span>{{ lineIndex + 1 }} / {{ scene.lines.length }}</span>
                <div>
                  <button type="button" :disabled="lineIndex === 0 || busy" @click="lineIndex--">Назад</button>
                  <button type="button" class="echo-primary" :disabled="busy" @click="nextLine">{{ busy ? 'Сохраняем…' : lineIndex < scene.lines.length - 1 ? 'Далее' : isReplay ? 'В журнал' : scene.part === 'intro' ? 'Начать поиски' : ['side', 'encounter'].includes(scene.part) ? (scene.activity && !scene.activity.solved ? 'Перейти к действию' : 'Сохранить встречу') : scene.part === 'release' ? 'Освободить Эхо' : scene.chapter === total ? 'Завершить историю' : 'Завершить главу' }} <span aria-hidden="true">→</span></button>
                </div>
              </footer>
            </div>
            <button class="echo-cinema__skip" type="button" :disabled="busy" @click="presentation==='world'?close():finishScene()">{{presentation==='world'?'Вернуться в мир':isReplay?'Вернуться в журнал':'Пропустить сцену'}}</button>
          </div>
        </template>

        <main v-else ref="journalBody" class="echo-journal" :class="{ 'echo-journal--single': tab !== 'chapters' }">
          <aside v-if="tab === 'chapters'" class="echo-chapters">
            <p class="echo-eyebrow">Главы</p>
            <button v-for="chapter in state.chapters" :key="chapter.id" type="button" :disabled="!chapter.unlocked" :class="{ 'is-selected': selected === chapter.id, 'is-complete': chapter.completed }" @click="selected = chapter.id; tab = 'chapters'">
              <span class="echo-chapters__number">{{ String(chapter.id).padStart(2, '0') }}</span>
              <span>{{ chapter.title }}<small>{{ chapter.completed ? 'Пройдена' : chapter.unlocked ? 'В пути' : 'Не открыта' }}</small></span>
              <AppIcon v-if="chapter.completed" icon="check" :size="16" />
            </button>

            <button v-if="edition === 'legacy'" type="button" class="echo-edition" :disabled="busy" @click="switchEdition('season')">Новый сезон · 10 глав</button>
            <button v-else-if="hasLegacy || state.legacy_available" type="button" class="echo-edition" :disabled="busy" @click="switchEdition('legacy')">Первое прохождение · сохранено</button>
          </aside>

          <div class="echo-page">
            <template v-if="!state.started">
              <div class="echo-prologue"><PixelSprite :sprite="echoSprite" :size="110" /><p class="echo-eyebrow">{{ edition === 'legacy' ? 'Личная сюжетная кампания' : 'Сезон I · 10 глав и 8 историй жителей' }}</p><h2>Кое-кто помнит,<br>что было здесь раньше.</h2><p>Серебристый горностай. Пять замков на ошейнике. И город, которого нет ни в одной книге.</p>
                <button v-if="state.available" type="button" class="echo-primary" :disabled="busy" @click="start">{{ edition === 'legacy' ? 'Встретить Эхо' : 'Начать историю' }} <span aria-hidden="true">→</span></button>
                <template v-else><p class="echo-prologue__hint">Заберите награду за любую экспедицию — ваш питомец приведёт незваного гостя. Старые завершённые походы тоже считаются.</p><button type="button" class="echo-primary" @click="go('expeditions')">К экспедициям <span aria-hidden="true">→</span></button></template>
              </div>
            </template>
            <template v-else>
              <div v-if="tab === 'chapters'" class="echo-page__title"><p class="echo-eyebrow">Глава {{ selected }} из {{ total }} {{ currentCard?.completed ? '· пройдена' : '' }}</p><h2>{{ currentCard?.title }}</h2><p v-if="currentChapter">{{ state.subtitle }}</p></div>
              <h2 v-else-if="tab === 'chronicle'">Между строк</h2>
              <h2 v-else-if="tab === 'evidence'">Находки</h2>
              <h2 v-else-if="tab === 'world'">Состояние мира</h2>

              <EchoChronicle v-if="tab === 'chronicle'" :threads="state.chronicle || []" :busy="busy" @choose="chooseConversation" @expeditions="tab = 'expeditions'" />
              <section v-else-if="tab === 'side'" aria-labelledby="echo-resident-title">
                <h2 id="echo-resident-title">Истории жителей</h2>
                <div class="echo-residents">
                  <nav class="echo-residents__list" aria-label="Истории жителей">
                    <button v-for="quest in state.side_quests" :key="quest.key" type="button"
                      :aria-pressed="quest.key === sideQuest?.key" @click="sideKey = quest.key">
                      <EchoPortrait :person="sidePortrait[quest.npc]" :size="36" />
                      <span><b>{{ quest.npc }}</b><small>{{ quest.title }}</small></span>
                      <AppIcon :icon="quest.done ? 'check' : quest.unlocked ? 'footprints' : 'shield'" :size="16" />
                    </button>
                  </nav>
                  <article v-if="sideQuest" class="echo-side" :key="sideQuest.key">
                    <div class="echo-side__head">
                      <EchoPortrait :person="sidePortrait[sideQuest.npc]" :size="76" />
                      <div><h3>{{ sideQuest.title }}</h3><span>{{ sideQuest.npc }} · {{ sideQuest.done ? 'Завершено' : sideQuest.unlocked ? `${sideQuest.step}/${sideQuest.total}` : `Откроется в главе ${sideQuest.unlock}` }}</span></div>
                    </div>
                    <p>{{ sideQuest.summary }}</p>
                    <template v-if="sideQuest.unlocked && !sideQuest.done">
                      <h4>{{ sideQuest.current?.title }}</h4><p>{{ sideQuest.current?.hint }}</p>
                      <p v-if="state.completed && state.ending?.key !== 'keeper'" class="echo-muted">История осталась незавершённой. Записанные встречи доступны ниже.</p>
                      <button v-else-if="sideQuest.ready" type="button" class="echo-primary" :disabled="busy" @click="playSide(sideQuest.key, sideQuest.step)">Продолжить встречу</button>
                      <button v-else-if="sideQuest.current?.place" type="button" :disabled="busy" @click="go(sideQuest.current.place)">Отправиться <span aria-hidden="true">↗</span></button>
                    </template>
                    <p v-if="sideQuest.done" class="echo-side__world">{{ sideQuest.world }}</p>
                    <details v-if="sideQuest.memories?.length"><summary>Записанные встречи</summary><button v-for="memory in sideQuest.memories" :key="memory.step" type="button" :disabled="busy" @click="playSide(sideQuest.key, memory.step)">{{ memory.title }}</button></details>
                  </article>
                </div>
              </section>
              <template v-else-if="tab === 'world'">
                <article v-if="state.secret_location?.unlocked" class="echo-entry"><p class="echo-eyebrow">Найденная локация</p><h3>{{state.secret_location.record?.title || state.secret_location.title}}</h3><p>{{state.secret_location.record?.text || state.secret_location.hint}}</p><button type="button" class="echo-secondary" @click="shown=false;emit('navigate','quarter')">Спуститься в квартал</button></article>
                <article v-if="state.post_record" class="echo-entry"><p class="echo-eyebrow">Особая встреча · {{ state.post_record.outcome === 'restored' ? 'Пост восстановлен' : 'Боевой контур отключён' }}</p><h3>{{ state.post_record.title }}</h3><p>{{ state.post_record.text }}</p></article>
                <p class="echo-muted">Доверие Эхо: {{ state.trust >= 2 ? 'крепкое' : state.trust ? 'он начинает доверять' : 'вы ещё узнаёте друг друга' }}. Его укрепляют уважение к его решениям, помощь Саве и восстановление мельницы.</p><div class="echo-stations"><h3>Защита перехода <span>{{ state.preparation?.count }}/5</span></h3><p class="echo-muted">Для снятия ошейника все пять частей системы должны работать независимо от Эхо.</p><div v-for="station in state.preparation?.stations" :key="station.name"><AppIcon :icon="station.ready ? 'check' : 'clock'" :size="16" /><span>{{ station.name }}</span><small>{{ station.ready ? 'Готово' : 'Нужна подготовка' }}</small></div><button v-if="state.chapter >= 5 && !state.preparation?.ready" type="button" @click="tab = 'side'">К историям Брана, Савы и Вель</button></div>
                <article v-if="state.ending" class="echo-entry"><p class="echo-eyebrow">Выбранный финал</p><h3>{{ state.ending.title }}</h3><p>{{ state.ending.world }}</p><p>В журнале: {{ state.ending.memento }}</p><button type="button" :disabled="busy" @click="play(total, 'outro')">Пересмотреть финал</button><button v-if="state.ending_history?.includes('keeper') && state.ending.key !== 'keeper'" type="button" :disabled="busy" @click="play(total, 'outro', 'keeper')">Прежний финал: Хранитель</button></article>
                <article v-if="state.ending?.key === 'keeper'" class="echo-entry"><h3>Обещание вернуться</h3><p>Завершите истории Брана, Савы и Вель. После проверки независимого резерва можно вернуться и освободить Эхо.</p><button v-if="state.can_release" type="button" class="echo-primary" :disabled="busy" @click="play(10, 'release')">Вернуться за Эхо</button><button v-else type="button" @click="tab = 'side'">Продолжить подготовку</button></article>
                <article v-for="quest in state.side_quests?.filter(q => q.done)" :key="quest.key" class="echo-entry"><h3>{{ quest.title }}</h3><p>{{ quest.world }}</p></article>
                <p v-if="!state.side_quests?.some(q => q.done) && !state.ending" class="echo-muted">Помогайте жителям: здесь появятся изменения деревни, письма, приют и восстановленная мельница.</p>
              </template>
              <template v-else-if="tab === 'evidence'">
                <p v-if="!journal.length" class="echo-muted">Записи появятся здесь после исследования находок.</p>
                <article v-for="entry in journal" :key="entry.title" class="echo-entry"><h3>{{ entry.title }}</h3><p>{{ entry.text }}</p></article>
              </template>
              <template v-else-if="currentCard?.completed">
                <div class="echo-memory"><AppIcon icon="check" :size="24" /><h3>Эта глава осталась в памяти</h3><p>Вернитесь к началу или пересмотрите её развязку.</p><div><button type="button" :disabled="busy" @click="play(selected, 'intro')">Начало главы</button><button type="button" :disabled="busy" @click="play(selected, 'outro')">Воспоминание</button></div></div>
                <div v-if="state.completed && selected === total" class="echo-rewards"><p class="echo-eyebrow">История завершена</p><h3>Теперь ты — Свидетель</h3><p>Титул «Свидетель» и значок «След Эхо» добавлены в инвентарь. Их можно надеть самостоятельно.</p><blockquote>«Эхо, не возвращайся за мной. Живи достаточно долго, чтобы кто-нибудь узнал, что здесь было».<cite>Последняя страница Миры · сохранена в журнале</cite></blockquote><p>{{ state.ending?.world || 'Эхо остаётся у Дома питомцев. Дальние переходы всё ещё ждут исследователей.' }}</p><p v-if="state.ending">Памятная вещь: {{ state.ending.memento }}</p><button type="button" :disabled="busy" @click="play(total, 'epilogue')">Открыть эпилог</button></div>
              </template>
              <template v-else-if="currentChapter">
                <div v-if="!state.intro_seen" class="echo-memory"><h3>История продолжается</h3><p>Открой вступление, чтобы узнать, куда идти дальше.</p><button type="button" class="echo-primary" :disabled="busy" @click="play(state.chapter, 'intro')">Продолжить историю <span aria-hidden="true">→</span></button></div>
                <template v-else>
                  <div class="echo-objectives__heading"><h3>Что нужно выяснить</h3><button type="button" :disabled="busy" @click="run(async () => { await load(); await visit(props.place) })">Обновить</button></div>
                  <article v-for="objective in state.objectives" :key="objective.key" class="echo-objective" :class="{ 'is-collected': objective.collected }">
                    <div class="echo-objective__mark"><AppIcon :icon="objective.collected ? 'check' : 'search'" :size="18" /></div>
                    <div><h3>{{ objective.title }}</h3><p>{{ objective.collected ? objective.text : objective.hint }}</p><button v-if="!objective.collected && objective.ready" type="button" class="echo-primary" :disabled="busy" @click="collect(objective.key)">Исследовать находку</button><button v-else-if="!objective.collected" type="button" @click="go(objective.place)">Отправиться <span aria-hidden="true">↗</span></button><span v-else class="echo-objective__saved">Сохранено в журнале</span></div>
                  </article>
                  <fieldset v-if="edition === 'legacy' && state.chapter === 5 && state.ready" class="echo-choice"><legend>Кому доверить публикацию архива?</legend><button type="button" :aria-pressed="choice === 'renar'" @click="choice = 'renar'"><b>Поговорить с Ренаром</b><span>Дать ему возможность самому раскрыть правду.</span></button><button type="button" :aria-pressed="choice === 'lika'" @click="choice = 'lika'"><b>Доверить документы Лике</b><span>Открыть записи, не дожидаясь разрешения.</span></button><small>Выбор изменит диалоги. Награды одинаковые.</small></fieldset>
                  <fieldset v-if="edition !== 'legacy' && state.decision && state.ready" class="echo-choice"><legend>{{ state.decision.prompt }}</legend><button v-for="option in state.decision.options" :key="option.key" type="button" :aria-pressed="choice === option.key" @click="choice = option.key"><b>{{ option.title }}</b><span>{{ option.text }}</span></button><small>Ответ сохранится вместе с главой.</small></fieldset>
                  <section v-if="edition !== 'legacy' && state.chapter === total && state.ready" class="echo-endings">
                    <h3>Что будет с Эхо и городом?</h3><p class="echo-muted">Проверьте подготовку и незавершённые истории до решения. После финала закончить работы можно только на пути Хранителя.</p>
                    <button type="button" @click="tab = 'world'">Проверить станции</button>
                    <button v-for="option in state.endings" :key="option.key" type="button" class="echo-ending" :class="{ 'is-dangerous': option.dangerous }" :disabled="!option.available || busy" :aria-pressed="ending === option.key" @click="chooseEnding(option.key)"><b>{{ option.title }}</b><span>{{ option.summary }}</span><small>{{ option.available ? option.dangerous ? option.requirement : 'Этот путь доступен' : option.requirement }}</small></button>
                    <div v-if="ending === 'silence'" class="echo-silence" role="alert"><h4>Это осознанная потеря памяти</h4><p>Жители забудут расследование. Эхо перестанет говорить и узнавать вас. Вернуть прежнюю память в этом прохождении нельзя. Это не произойдёт из-за пропущенного задания.</p><label>Для продолжения напишите: <b>Я выбираю Час тишины</b><input v-model="confirmation" autocomplete="off" spellcheck="false" placeholder="Введите фразу подтверждения"></label></div>
                  </section>
                  <button v-if="state.ready" type="button" class="echo-primary echo-next" :disabled="busy || !canAdvance" @click="play(state.chapter, 'outro')">{{ state.chapter === total ? 'Посмотреть выбранный финал' : 'Продолжить историю' }} <span aria-hidden="true">→</span></button>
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
@import '@/game/echo/EchoJournalLayout.css';
</style>
