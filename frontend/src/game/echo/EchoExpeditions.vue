<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { api } from '@/services/core/api.js'
import AppIcon from '@/components/core/AppIcon.vue'
import PixelSprite from '@/components/shop/PixelSprite.vue'
import { routeTo, sameTile } from './echoField.js'
const emit = defineEmits(['back'])
const missions = ref([]), run = ref(null), busy = ref(false), loading = ref(true), error = ref(''), message = ref(''), help = ref(false)
let alive = true, timer = null, finishFrame = null
const s = computed(() => run.value?.state)
const m = computed(() => run.value?.mission)
const tiles = computed(() => m.value?.map.flatMap((row,y) => [...row].map((type,x) => ({type,x,y,key:`${x},${y}`}))) || [])
const seen = computed(() => new Set(s.value?.seen || []))
const objective = computed(() => s.value?.completed ? 'Маршрут завершён' : s.value?.fragment ? 'Доберитесь до выхода внизу справа' : s.value?.door ? 'Найдите пластинку в восточном зале' : s.value?.key ? 'Откройте внутреннюю дверь ключом' : 'Найдите ключ за мостом памяти')
const nearMirror = computed(() => m.value?.mirror && Math.abs(s.value.player[0]-6)+Math.abs(s.value.player[1]-2)<=1)
const nearDoor = computed(() => s.value && !s.value.door && Math.abs(s.value.player[0]-12)+Math.abs(s.value.player[1]-6)<=1)
const beam = computed(() => new Set((s.value?.beam || []).map(p=>p.join(','))))
function at(p,t) { return sameTile(p,[t.x,t.y]) }
function guard(t) { return s.value?.patrols.find(g=>at(g.position,t)) }
function danger(t) {
  if(!seen.value.has(t.key) || s.value.turn < s.value.frozen_until)return false
  return s.value.patrols.some(g=>{
    for(let n=0;n<=2;n++){
      const p=[g.position[0]+g.direction[0]*n,g.position[1]+g.direction[1]*n],tile=m.value.map[p[1]]?.[p[0]]
      if(!tile || tile==='#' || tile==='G'&&!s.value.gate || tile==='D'&&!s.value.door)return false
      if(at(p,t))return true
    }
    return false
  })
}
function rayPath(t) {
  const points=[[2,2],...(s.value.beam || [])],i=points.findIndex(p=>at(p,t)),prev=points[i-1],next=points[i+1]
  const edge=p=>p?`${20+(p[0]-t.x)*20},${20+(p[1]-t.y)*20}`:'20,20'
  return `${edge(prev)} 20,20 ${edge(next)}`
}

function entity(t) {
  if (!s.value || !m.value || !seen.value.has(t.key)) return ''
  if (at(s.value.crate,t)) return 'crate'
  if (!s.value.door && at(m.value.objects.key,t) && !s.value.key) return 'key'
  if (!s.value.fragment && at(m.value.objects.fragment,t)) return 'fragment'
  if (at(m.value.objects.exit,t)) return 'exit'
  if (s.value.phase === 'memory' && m.value.objects.notes.some((p,i)=>at(p,t)&&!s.value.notes.includes(i))) return 'note'
  return ''
}
async function list() {
  try { const data=await api.get('/world/echo/expeditions'); if(alive) missions.value=data.missions }
  catch(e) { if(alive) error.value=e.message || 'Не удалось загрузить маршруты.' }
  finally { if(alive) loading.value=false }
}
async function open(key) {
  if(busy.value)return
  busy.value=true;error.value=''
  try { const data=await api.post('/world/echo/expeditions/open',{mission:key});if(alive){run.value=data;message.value=data.state.message || data.mission.intro} }
  catch(e){if(alive)error.value=e.message || 'Не удалось открыть маршрут.'}
  finally{if(alive)busy.value=false}
}
function sleep(ms) { return new Promise(resolve=>{finishFrame=resolve;timer=setTimeout(()=>{finishFrame=null;resolve()},ms)}) }
async function send(commands) {
  if(!run.value || busy.value || s.value.completed && commands[0] !== 'explore')return
  busy.value=true;error.value=''
  try {
    const data=await api.post('/world/echo/expeditions/command',{mission:m.value.key,revision:run.value.revision,request_id:crypto.randomUUID(),commands})
    for(const frame of data.frames || []) {
      if(!alive)return
      run.value={...run.value,state:frame}
      if(frame.message)message.value=frame.message
      if((data.frames?.length || 0)>1)await sleep(matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : 110)
    }
    if(alive){run.value=data;if(data.state.message)message.value=data.state.message;if(data.state.completed)await list()}
  } catch(e) {
    if(alive){error.value=e.message || 'Связь прервалась. Нажмите «Синхронизировать» перед продолжением.';run.value={...run.value,desynced:true}}
  } finally {if(alive)busy.value=false}
}
function command(c) { if(!run.value?.desynced)send([c]) }
function walk(t) {
  if(busy.value || run.value?.desynced || !seen.value.has(t.key))return
  const distance=Math.abs(t.x-s.value.player[0])+Math.abs(t.y-s.value.player[1])
  if(distance===1){command(t.x>s.value.player[0]?'right':t.x<s.value.player[0]?'left':t.y>s.value.player[1]?'down':'up');return}
  const path=routeTo(m.value.map,s.value,[t.x,t.y]);if(path.length)send(path);else message.value='Пройдите ближе стрелками или выберите свободную раскрытую клетку.'
}
function keydown(e) {
  if(!run.value || e.ctrlKey || e.metaKey || e.altKey || ['INPUT','TEXTAREA','SELECT'].includes(e.target.tagName))return
  const key={ArrowUp:'up',ArrowRight:'right',ArrowDown:'down',ArrowLeft:'left',w:'up',d:'right',s:'down',a:'left',ц:'up',в:'right',ы:'down',ф:'left',q:'shift',й:'shift',e:'interact',у:'interact',f:'pulse',а:'pulse',' ':'wait'}[e.key]
  if(key && !(e.key===' '&&e.target.closest('button'))){e.preventDefault();if(!e.repeat)command(key)}
}
async function leave(){if(busy.value)return;run.value=null;message.value='';error.value='';await list()}
onMounted(()=>{list();document.addEventListener('keydown',keydown)})
onBeforeUnmount(()=>{alive=false;clearTimeout(timer);finishFrame?.();document.removeEventListener('keydown',keydown)})
</script>
<template>
 <main class="echo-field" :class="{'is-memory':s?.phase==='memory'}">
  <header class="echo-field__header"><button type="button" :disabled="busy" @click="run ? leave() : emit('back')"><svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true"><path d="m14 6-6 6 6 6"/></svg>{{ run ? 'Маршруты' : 'В журнал' }}</button><div><small>Полевые исследования</small><h2>{{ m?.title || 'За пределами записей' }}</h2></div><button type="button" @click="help=!help" :aria-expanded="help">Управление</button></header>
  <p v-if="error" class="echo-field__error" role="alert">{{ error }} <button type="button" :disabled="busy" @click="run ? open(m.key) : list()">Синхронизировать</button></p>
  <div v-if="help" class="echo-field__help"><b>Мир движется, когда действуете вы.</b> Стрелки / WASD — шаг. Нажмите на раскрытый пол, чтобы пройти несколько клеток. Q — настоящее / память. E — повернуть зеркало или открыть дверь рядом. F — пульс: раскрывает область и останавливает патруль на 3 хода; восстанавливается за 6 ходов. Пробел — подождать. Ящики толкаются шагом только в настоящем. Мосты и записи доступны в памяти. Страж видит на 2 клетки перед собой; стены закрывают обзор. Красные клетки — текущий обзор стража. Ошибка возвращает ко входу, находки сохраняются. Если задвинули ящик в угол, кнопка «Ко входу» восстановит механизмы. На телефоне используйте кнопки под картой.</div>
  <p v-if="loading" class="echo-field__loading">Открываем маршруты…</p>
  <section v-else-if="!run" class="echo-routes"><p>Три вылазки в места, сохранившиеся под деревней. Исследуйте обе стороны мира, восстановите механизмы и принесите Эхо утраченные записи.</p><button v-for="(mission,i) in missions" :key="mission.key" type="button" :disabled="!mission.unlocked || busy" class="echo-route" @click="open(mission.key)"><img :src="`/images/world/echo/${mission.art}.webp`" alt=""/><span class="echo-route__number">0{{ i+1 }}</span><span><small>{{ mission.completed ? 'Пройдено · записи сохранены' : mission.unlocked ? mission.started ? 'Продолжить с сохранения' : 'Новый маршрут' : 'Завершите предыдущий маршрут' }}</small><b>{{ mission.title }}</b><span>{{ mission.intro }}</span></span><AppIcon :icon="mission.completed?'check':mission.unlocked?'footprints':'shield'" :size="22"/></button></section>
  <div v-else class="echo-field__layout">
   <section class="echo-field__scene" :style="{backgroundImage:`url(/images/world/echo/${m.art}.webp)`}">
    <div class="echo-field__status"><span>{{ s.phase==='memory'?'Память':'Настоящее' }}</span><span>Ход {{ s.turn }} · силы {{ s.hearts }}/3</span><span v-if="busy">{{ run.desynced?'Синхронизация':'Движение…' }}</span></div>
    <div class="echo-grid" role="group" aria-label="Карта вылазки. Движение стрелками или кнопками под картой" :aria-busy="busy">
     <button v-for="t in tiles" :key="t.key" type="button" tabindex="-1" class="echo-tile" :class="[`tile-${t.type==='#'?'wall':t.type==='~'?'bridge':t.type}`,`item-${entity(t)}`,{'is-fog':!seen.has(t.key),'is-danger':danger(t),'is-beam':beam.has(t.key)&&seen.has(t.key),'is-open':t.type==='G'&&s.gate||t.type==='D'&&s.door,'is-pressed':t.type==='p'&&at(s.crate,t)}]" :aria-label="`${t.x}, ${t.y}`" @click="walk(t)">
      <svg v-if="seen.has(t.key)" viewBox="0 0 40 40" aria-hidden="true">
       <polyline v-if="beam.has(t.key)" :points="rayPath(t)" fill="none" stroke="#e8deb1" stroke-width="3" class="echo-ray"/><g v-if="entity(t)==='crate'"><path d="M7 9h26v25H7z" fill="#987454" stroke="#d2b78c" stroke-width="2"/><path d="m9 11 22 21m0-21L9 32" stroke="#574337" stroke-width="3"/></g>
       <g v-else-if="entity(t)==='key'"><circle cx="14" cy="15" r="6" fill="none" stroke="#e2cb87" stroke-width="3"/><path d="m18 19 12 12m-4-4 4-4" stroke="#e2cb87" stroke-width="3"/></g>
       <g v-else-if="entity(t)==='fragment'"><path d="m20 5 10 15-10 16L10 20Z" fill="#c8bdff"/><path d="m20 5-2 14 12 1-10 16" fill="#7e72c3"/></g>
       <g v-else-if="entity(t)==='note'"><path d="M10 8h20v25H10z" fill="#c6c3de"/><path d="M14 15h12m-12 6h9m-9 6h11" stroke="#625787" stroke-width="2"/></g>
       <g v-else-if="entity(t)==='exit'"><path d="M9 34V10l11-6 11 6v24M20 13v16m-5-5 5 5 5-5" fill="none" stroke="#9ed4bd" stroke-width="3"/></g>
       <g v-if="t.type==='m'"><circle cx="20" cy="20" r="12" fill="#27394a" stroke="#819ead"/><path :d="s.mirror===0?'M10 30 30 10':'M10 10 30 30'" stroke="#d6e5ff" stroke-width="4"/></g>
       <g v-if="t.type==='s'||t.type==='r'"><circle cx="20" cy="20" r="8" :fill="t.type==='s'||s.gate?'#ddd4a9':'#485462'"/><circle cx="20" cy="20" r="13" fill="none" stroke="#9c9475"/></g>
       <g v-if="guard(t)"><path d="m20 7 10 13-3 13H13l-3-13Z" fill="#666584" stroke="#a6a1bd"/><path d="M15 19h10" stroke="#f19e9e" stroke-width="3"/><path :d="`M20 20l${guard(t).direction[0]*15} ${guard(t).direction[1]*15}`" stroke="#f19e9e" stroke-width="2"/></g>
      </svg>
     </button>
     <div class="echo-explorer" :class="{'is-moving':busy}" :style="{left:`${(s.player[0]+.5)/19*100}%`,top:`${(s.player[1]+.5)/13*100}%`}" aria-label="Ваш персонаж"><svg viewBox="0 0 24 30" shape-rendering="crispEdges"><path d="M6 3h12v10H6z" fill="#b59c83"/><path d="M5 2h14v5H5zM7 0h10v3H7z" fill="#485968"/><path d="M4 13h16v11H4z" fill="#7d89b0"/><path d="M6 23h5v7H6zm7 0h5v7h-5z" fill="#283443"/><path d="M1 15h4v9H1zm18 0h4v9h-4z" fill="#b59c83"/><path d="M8 8h2v2H8zm6 0h2v2h-2z" fill="#293443"/><path d="M15 15h6v9h-6z" fill="#827158"/><path d="M7 14h4v10H7z" fill="#bac1da"/></svg><PixelSprite sprite="echo" :size="20" class="echo-companion"/></div>
    </div>
    <div class="echo-field__message" aria-live="polite">{{ message || objective }}</div>
   </section>
   <aside class="echo-field__kit">
    <div><small>Задача</small><h3>{{ objective }}</h3><p v-if="!s.gate">{{ m.plate&&m.mirror?'Поставьте противовес на плиту и направьте свет в приёмник.':m.plate?'Противовес на плите откроет первую решётку.':'Поверните зеркало, чтобы луч попал в приёмник ниже.' }}</p><p v-else>Первая решётка открыта. Мост памяти ведёт в юго-западную комнату.</p></div>
    <div class="echo-field__inventory"><small>Находки</small><span :class="{'is-found':s.key||s.door}">Ключ <b>{{ s.door?'использован':s.key?'найден':'не найден' }}</b></span><span :class="{'is-found':s.fragment}">Пластинка <b>{{ s.fragment?'с вами':'не найдена' }}</b></span><span>Скрытые записи <b>{{ s.notes.length }}/2</b></span></div>
    <div class="echo-field__actions"><button type="button" :disabled="busy||run.desynced||s.completed" @click="command('shift')"><AppIcon icon="globe" :size="18"/><span>{{ s.phase==='present'?'Войти в память':'В настоящее' }}<small>Q · сменить слой мира</small></span></button><button type="button" :disabled="busy||run.desynced||s.completed||s.pulse_ready>0" @click="command('pulse')"><AppIcon icon="sparkles" :size="18"/><span>Пульс Эхо<small>{{ s.pulse_ready?`Ещё ${s.pulse_ready} ходов`:'F · раскрыть и замедлить' }}</small></span></button><button type="button" :disabled="busy||run.desynced||s.completed||!nearMirror&&!nearDoor" @click="command('interact')">{{ nearMirror?'Повернуть зеркало':nearDoor?'Открыть дверь':'Взаимодействовать' }} <small>E</small></button></div>
    <div v-if="!s.completed" class="echo-dpad"><button type="button" aria-label="Шаг вверх" :disabled="busy||run.desynced" @click="command('up')">↑</button><button type="button" aria-label="Шаг влево" :disabled="busy||run.desynced" @click="command('left')">←</button><button type="button" aria-label="Подождать один ход" :disabled="busy||run.desynced" @click="command('wait')">Ждать</button><button type="button" aria-label="Шаг вправо" :disabled="busy||run.desynced" @click="command('right')">→</button><button type="button" aria-label="Шаг вниз" :disabled="busy||run.desynced" @click="command('down')">↓</button></div>
    <button v-if="!s.completed" type="button" class="echo-field__rescue" :disabled="busy||run.desynced" @click="command('rescue')">Ко входу · вернуть механизмы</button><div v-if="s.notes.length" class="echo-field__notes"><small>Полевой дневник</small><p v-for="n in s.notes" :key="n">{{ m.note_texts[n] }}</p></div>
    <div v-if="s.completed" class="echo-field__complete"><small>Запись восстановлена</small><p>{{ m.outro }}</p><button v-if="s.notes.length<2" type="button" :disabled="busy" @click="send(['explore'])">Вернуться за скрытыми записями</button><button type="button" @click="leave">К маршрутам</button></div>
    <small class="echo-field__save">Прогресс сохраняется после действия. Без потери монет и предметов.</small>
   </aside>
  </div>
 </main>
</template>
<style scoped>
@import './EchoExpeditions.css';
</style>
