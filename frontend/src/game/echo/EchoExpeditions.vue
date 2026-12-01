<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { api } from '@/services/core/api.js'
import AppIcon from '@/components/core/AppIcon.vue'
import PixelSprite from '@/components/shop/PixelSprite.vue'
import EchoGuardian from './EchoGuardian.vue'
import EchoDuo from './EchoDuo.vue'
import EchoFilm from './EchoFilm.vue'
import { routeTo, sameTile } from './echoField.js'
const emit = defineEmits(['back','completed'])
let previousFilmFocus = null
const filmDialog = ref(null), fieldRoot = ref(null)
const filmPanel = ref(null), mapViewport = ref(null), selectedAct = ref('all')
const selectedMission = ref(null)
const missions = ref([]), run = ref(null), busy = ref(false), loading = ref(true), error = ref(''), message = ref(''), help = ref(false)
let alive = true, timer = null, finishFrame = null
const s = computed(() => run.value?.state)
const m = computed(() => run.value?.mission)
const bossWarning = computed(() => new Set((s.value?.guardian?.warning || []).map(p=>p.join(','))))
const bossNear = computed(() => m.value?.guardian && near(m.value.guardian.at))
const nearResonator = computed(() => m.value?.guardian?.resonators.some(near))
const cols = computed(() => m.value?.map[0]?.length || 19)
const rows = computed(() => m.value?.map.length || 13)
const acts = computed(() => [...new Set(missions.value.map(x=>x.act||'Первые находки'))])
const listed = computed(() => selectedAct.value==='all'?missions.value:missions.value.filter(x=>(x.act||'Первые находки')===selectedAct.value))
const routePreview = computed(() => listed.value.find(mission => mission.key === selectedMission.value)
  ?? listed.value.find(mission => mission.started && !mission.completed)
  ?? listed.value.find(mission => mission.unlocked && !mission.completed)
  ?? listed.value[0])
function missionStatus(mission) {
  if (mission.completed) return 'Пройдено'
  if (mission.started) return 'Есть сохранение'
  if (mission.unlocked) return 'Доступно'
  return `Откроется с главы ${mission.chapter || 1}`
}
const near = p => p && s.value && Math.abs(s.value.player[0]-p[0])+Math.abs(s.value.player[1]-p[1])<=1
const nearLever = computed(() => m.value?.ruins?.levers.some(l=>near(l.at)))
const nearEscort = computed(() => near(s.value?.escort || m.value?.ruins?.escort))
const tiles = computed(() => m.value?.map.flatMap((row,y) => [...row].map((type,x) => ({type,x,y,key:`${x},${y}`}))) || [])
const seen = computed(() => new Set(s.value?.seen || []))
const objective = computed(() => m.value?.ruins ? (s.value.completed?'Маршрут завершён':s.value.tasks?.find(t=>!t.done)?.label || 'Вернитесь к выходу с находками') : s.value?.completed ? 'Маршрут завершён' : s.value?.fragment ? 'Доберитесь до выхода внизу справа' : s.value?.door ? 'Найдите пластинку в восточном зале' : s.value?.key ? 'Откройте внутреннюю дверь ключом' : 'Найдите ключ за мостом памяти')
const nearMirror = computed(() => m.value?.ruins ? m.value.ruins.mirrors.some(near) : m.value?.mirror && Math.abs(s.value.player[0]-6)+Math.abs(s.value.player[1]-2)<=1)
const nearDoor = computed(() => s.value && !s.value.door && near(m.value?.ruins?.door || [12,6]))
const beam = computed(() => new Set((s.value?.beam || []).map(p=>p.join(','))))
function at(p,t) { return sameTile(p,[t.x,t.y]) }
function guard(t) { return s.value?.patrols.find(g=>at(g.position,t)) }
function danger(t) {
  if(!seen.value.has(t.key) || s.value.turn < s.value.frozen_until)return false
  return s.value.patrols.some(g=>{
    for(let n=0;n<=2;n++){
      const p=[g.position[0]+g.direction[0]*n,g.position[1]+g.direction[1]*n],tile=m.value.map[p[1]]?.[p[0]]
      if(s.value.blocked?.some(a=>sameTile(a,p)))return false
      if(!tile || tile==='#' || tile==='G'&&!s.value.gate || tile==='D'&&!s.value.door)return false
      if(at(p,t))return true
    }
    return false
  })
}
function rayPath(t) {
  const points=[m.value?.ruins?.source || [2,2],...(s.value.beam || [])],i=points.findIndex(p=>at(p,t)),prev=points[i-1],next=points[i+1]
  const edge=p=>p?`${20+(p[0]-t.x)*20},${20+(p[1]-t.y)*20}`:'20,20'
  return `${edge(prev)} 20,20 ${edge(next)}`
}

function entity(t) {
  if (!s.value || !m.value || !seen.value.has(t.key)) return ''
  if (at(s.value.crate,t)) return 'crate'
  if (!s.value.door && at(m.value.objects.key,t) && !s.value.key) return 'key'
  if (m.value.ruins && m.value.ruins.fragments.some((p,i)=>at(p,t)&&!s.value.fragments.includes(i))) return 'fragment'
  if (!m.value.ruins && !s.value.fragment && at(m.value.objects.fragment,t)) return 'fragment'
  if (m.value.ruins?.escort && at(s.value.escort||m.value.ruins.escort,t)) return 'escort'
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
  try { const data=await api.post('/world/echo/expeditions/open',{mission:key});if(alive){run.value=data;message.value=data.state.message || data.mission.intro;if(data.mission.film&&data.state.turn===0)filmPanel.value={film:data.mission.film,title:data.mission.title,text:data.mission.intro};await nextTick();if(fieldRoot.value)fieldRoot.value.scrollTop=0;if(!filmPanel.value)fieldRoot.value?.querySelector('h2')?.focus({preventScroll:true})} }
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
    if(alive){run.value=data;if(data.state.message)message.value=data.state.message;if(data.state.completed){await list();emit('completed');if(data.mission.film)filmPanel.value={film:data.mission.guardian?'guardian-rest':data.mission.film,title:'Находки сохранены',text:data.mission.outro}}}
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
  if(!run.value || filmPanel.value || e.ctrlKey || e.metaKey || e.altKey || ['INPUT','TEXTAREA','SELECT'].includes(e.target.tagName))return
  const key={x:'switch',ч:'switch',ArrowUp:'up',ArrowRight:'right',ArrowDown:'down',ArrowLeft:'left',w:'up',d:'right',s:'down',a:'left',ц:'up',в:'right',ы:'down',ф:'left',r:'anchor',к:'anchor',t:'strike',е:'strike',g:'ward',п:'ward',v:'dodge',м:'dodge',q:'shift',й:'shift',e:'interact',у:'interact',f:'pulse',а:'pulse',' ':'wait'}[e.key]
  if(key && !(e.key===' '&&e.target.closest?.('button'))){e.preventDefault();if(!e.repeat)command(key)}
}
watch(filmPanel,async(value)=>{if(value){previousFilmFocus=document.activeElement;await nextTick();if(filmDialog.value){const top=fieldRoot.value?.closest('.echo-overlay')?.querySelector('.echo-toolbar')?.getBoundingClientRect().bottom || 0;filmDialog.value.style.top=`${top}px`;filmDialog.value.querySelector('button')?.focus({preventScroll:true})}}else if(previousFilmFocus?.isConnected)previousFilmFocus.focus({preventScroll:true});else fieldRoot.value?.querySelector('.echo-field__header button')?.focus({preventScroll:true})})
let mapObserver = null
function centerMap(){if(!m.value?.ruins)return;const v=mapViewport.value;if(v)v.scrollTo({left:(s.value.player[0]+.5)*32-v.clientWidth/2,top:(s.value.player[1]+.5)*32-v.clientHeight/2,behavior:'auto'})}
watch(mapViewport,value=>{mapObserver?.disconnect();if(value){mapObserver=new ResizeObserver(centerMap);mapObserver.observe(value)}})
watch(()=>s.value?.player,async()=>{await nextTick();centerMap()},{deep:true})
function gateOpen(t){return m.value?.ruins?m.value.ruins.gates.some(g=>at(g.at,t)&&s.value.gates.includes(g.id)):t.type==='G'&&s.value.gate}
function hazard(t){return s.value?.hazards?.find(h=>at(h.at,t))}
async function leave(){
 if(busy.value)return
 help.value=false
 run.value=null
 message.value=''
 error.value=''
 await list()
 await nextTick()
 fieldRoot.value?.querySelector('.expedition-atlas__route[aria-pressed=true]')?.focus({preventScroll:true})
}
onMounted(()=>{list();document.addEventListener('keydown',keydown)})
onBeforeUnmount(()=>{alive=false;mapObserver?.disconnect();clearTimeout(timer);finishFrame?.();document.removeEventListener('keydown',keydown)})
</script>
<template>
 <main ref="fieldRoot" class="echo-field" :class="{'is-memory':s?.phase==='memory','echo-field--large':!!m?.ruins}">
  <header class="echo-field__header"><button type="button" :disabled="busy" @click="run ? leave() : emit('back')"><svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true"><path d="m14 6-6 6 6 6"/></svg>{{ run ? 'Маршруты' : 'В журнал' }}</button><div><h2 tabindex="-1">{{ m?.title || 'Вылазки' }}</h2></div><button v-if="run" type="button" @click="help=!help" :aria-expanded="help">Управление</button></header>
  <p v-if="error" class="echo-field__error" role="alert">{{ error }} <button type="button" :disabled="busy" @click="run ? open(m.key) : list()">Синхронизировать</button></p>
  <div v-if="run && help" class="echo-field__help"><b>Мир движется, когда действуете вы.</b> Стрелки / WASD — шаг. В совместных маршрутах X переключает человека и Эхо; каждый остаётся на своём месте. Нажмите на раскрытый пол, чтобы пройти несколько клеток. T — удар по открытой защите Смотрителя. G — отразить один удар в текущем ходу. V — уворот на две безопасные клетки. R — оставить Эхо на плите или позвать обратно. Пока он остаётся на месте, пульс и память недоступны. Q — настоящее / память. E — повернуть зеркало или открыть дверь рядом. F — пульс: раскрывает область и останавливает патруль на 3 хода; восстанавливается за 6 ходов. Пробел — подождать. Ящики толкаются шагом только в настоящем. Мосты и записи доступны в памяти. Страж видит на 2 клетки перед собой; стены закрывают обзор. Красные клетки — текущий обзор стража. Ошибка возвращает ко входу, находки сохраняются. Если задвинули ящик в угол, кнопка «Ко входу» восстановит механизмы. В больших локациях карту можно прокручивать; она следует за персонажем. Фонари сохраняют точку возвращения. Красные контуры опасны три хода из шести; полосатые предупреждают о следующем импульсе. На телефоне используйте кнопки под картой.</div>
  <p v-if="loading" class="echo-field__loading">Открываем маршруты…</p>
  <section v-else-if="!run" class="expedition-atlas" aria-label="Маршруты вылазок">
   <div class="expedition-atlas__index">
    <label>Раздел <select v-model="selectedAct"><option value="all">Все маршруты</option><option v-for="act in acts" :key="act" :value="act">{{ act }}</option></select></label>
    <ul>
     <li v-for="mission in listed" :key="mission.key">
      <button type="button" class="expedition-atlas__route" :aria-pressed="mission.key === routePreview?.key" @click="selectedMission = mission.key">
       <AppIcon :icon="mission.completed ? 'check' : mission.unlocked ? 'footprints' : 'shield'" :size="17" />
       <span><b>{{ mission.title }}</b><small>{{ missionStatus(mission) }}</small></span>
      </button>
     </li>
    </ul>
   </div>
   <article v-if="routePreview" class="expedition-atlas__brief">
    <img :key="routePreview.art" :src="`/images/world/echo/${routePreview.art}.webp`" alt="" />
    <div>
     <h3>{{ routePreview.title }}</h3>
     <p>{{ routePreview.intro }}</p>
     <button v-if="routePreview.unlocked" class="expedition-atlas__go" type="button" :disabled="busy" @click="open(routePreview.key)">
      {{ routePreview.started || routePreview.completed ? 'Вернуться на маршрут' : 'Начать вылазку' }} →
     </button>
     <p v-else class="expedition-atlas__locked"><AppIcon icon="shield" :size="16" /> {{ missionStatus(routePreview) }}. Нужен предыдущий маршрут.</p>
    </div>
   </article>
   <p v-else class="echo-field__loading">Маршруты пока недоступны.</p>
  </section>
  <EchoDuo v-else-if="m.duo" :mission="m" :state="s" :busy="busy||!!run.desynced||!!filmPanel" @action="command" @leave="leave"/>
  <div v-else class="echo-field__layout">
   <section class="echo-field__scene" :style="{backgroundImage:`url(/images/world/echo/${m.art}.webp)`}">
    <EchoGuardian v-if="s.guardian" :boss="s.guardian" :busy="busy" :desynced="!!run.desynced" @action="command"/><div class="echo-field__status"><span>{{ s.phase==='memory'?'Память':'Настоящее' }}</span><span>Ход {{ s.turn }} · силы {{ s.hearts }}/3</span><span v-if="busy">{{ run.desynced?'Синхронизация':'Движение…' }}</span></div>
    <div ref="mapViewport" class="echo-map-viewport" :class="{'is-large':m.ruins}"><div class="echo-grid" :class="{'echo-grid--large':m.ruins}" :style="{'--cols':cols,'--rows':rows,gridTemplateColumns:`repeat(${cols},minmax(0,1fr))`,aspectRatio:`${cols}/${rows}`}" role="group" aria-label="Карта вылазки. Движение стрелками или кнопками под картой" :aria-busy="busy">
     <button v-for="t in tiles" :key="t.key" type="button" tabindex="-1" class="echo-tile" :class="[`tile-${t.type==='#'?'wall':t.type==='~'?'bridge':t.type}`,`item-${entity(t)}`,{'is-fog':!seen.has(t.key),'is-boss-danger':bossWarning.has(t.key)&&s.guardian?.windup>0,'is-danger':danger(t),'is-beam':beam.has(t.key)&&seen.has(t.key),'is-open':gateOpen(t)||t.type==='D'&&s.door,'is-hot':hazard(t)?.active,'is-warning':!hazard(t)?.active&&hazard(t)?.next,'is-pressed':t.type==='p'&&(at(s.crate,t)||at(s.anchor,t))}]" :aria-label="`${t.x}, ${t.y}`" @click="walk(t)">
      <svg v-if="seen.has(t.key)" viewBox="0 0 40 40" aria-hidden="true">
       <polyline v-if="beam.has(t.key)" :points="rayPath(t)" fill="none" stroke="#e8deb1" stroke-width="3" class="echo-ray"/><g v-if="entity(t)==='crate'"><path d="M7 9h26v25H7z" fill="#987454" stroke="#d2b78c" stroke-width="2"/><path d="m9 11 22 21m0-21L9 32" stroke="#574337" stroke-width="3"/></g>
       <g v-else-if="entity(t)==='key'"><circle cx="14" cy="15" r="6" fill="none" stroke="#e2cb87" stroke-width="3"/><path d="m18 19 12 12m-4-4 4-4" stroke="#e2cb87" stroke-width="3"/></g>
       <g v-else-if="entity(t)==='fragment'"><path d="m20 5 10 15-10 16L10 20Z" fill="#c8bdff"/><path d="m20 5-2 14 12 1-10 16" fill="#7e72c3"/></g>
       <g v-else-if="entity(t)==='note'"><path d="M10 8h20v25H10z" fill="#c6c3de"/><path d="M14 15h12m-12 6h9m-9 6h11" stroke="#625787" stroke-width="2"/></g>
       <g v-else-if="entity(t)==='exit'"><path d="M9 34V10l11-6 11 6v24M20 13v16m-5-5 5 5 5-5" fill="none" stroke="#9ed4bd" stroke-width="3"/></g>
       <g v-if="entity(t)==='escort'"><circle cx="20" cy="12" r="6" fill="#c7bba8"/><path d="M12 20h16v13H12z" fill="#96a7a5"/><path d="M15 33v5m10-5v5" stroke="#aebabb" stroke-width="3"/></g><g v-if="t.type==='R'"><path d="m20 7 11 13-11 13L9 20z" :fill="s.guardian?.resonators.includes(m.guardian.resonators.findIndex(p=>at(p,t)))?'#acccb7':s.phase==='memory'?'#bda8e9':'#495c73'"/><circle cx="20" cy="20" r="4" fill="#1b2739"/></g><g v-if="t.type==='B'"><path d="M13 13h14v20H13zM20 4v9m-8-3h16" fill="none" stroke="#d5c995" stroke-width="2"/><circle cx="20" cy="23" r="5" fill="#e0cd8c"/></g><g v-if="t.type==='l'"><path d="M10 32h20M20 30V15l8-6" fill="none" stroke="#adbacd" stroke-width="3"/><text x="6" y="14" fill="#cdd8e8" font-size="13">{{ m.ruins?.levers.find(l=>at(l.at,t))?.id.toUpperCase() }}</text></g><g v-if="t.type==='m'"><circle cx="20" cy="20" r="12" fill="#27394a" stroke="#819ead"/><path :d="(m.ruins?(s.mirrors[t.key]||0):s.mirror)===0?'M10 30 30 10':'M10 10 30 30'" stroke="#d6e5ff" stroke-width="4"/></g>
       <g v-if="t.type==='s'||t.type==='r'"><circle cx="20" cy="20" r="8" :fill="t.type==='s'||s.gate?'#ddd4a9':'#485462'"/><circle cx="20" cy="20" r="13" fill="none" stroke="#9c9475"/></g>
       <g v-if="guard(t)"><path d="m20 7 10 13-3 13H13l-3-13Z" fill="#666584" stroke="#a6a1bd"/><path d="M15 19h10" stroke="#f19e9e" stroke-width="3"/><path :d="`M20 20l${guard(t).direction[0]*15} ${guard(t).direction[1]*15}`" stroke="#f19e9e" stroke-width="2"/></g>
      </svg>
     </button>
     <div class="echo-explorer" :class="{'is-moving':busy}" :style="{left:`${(s.player[0]+.5)/cols*100}%`,top:`${(s.player[1]+.5)/rows*100}%`}" aria-label="Ваш персонаж"><svg viewBox="0 0 24 30" shape-rendering="crispEdges"><path d="M6 3h12v10H6z" fill="#b59c83"/><path d="M5 2h14v5H5zM7 0h10v3H7z" fill="#485968"/><path d="M4 13h16v11H4z" fill="#7d89b0"/><path d="M6 23h5v7H6zm7 0h5v7h-5z" fill="#283443"/><path d="M1 15h4v9H1zm18 0h4v9h-4z" fill="#b59c83"/><path d="M8 8h2v2H8zm6 0h2v2h-2z" fill="#293443"/><path d="M15 15h6v9h-6z" fill="#827158"/><path d="M7 14h4v10H7z" fill="#bac1da"/></svg><PixelSprite v-if="!s.anchor" sprite="echo" :size="20" class="echo-companion"/></div>
     <div v-if="m.guardian&&(s.guardian.awakened||seen.has(m.guardian.at.join(',')))" class="echo-map-guardian" :class="[`boss-${s.guardian.mode}`,{'is-restored':s.guardian.outcome==='restored'}]" :style="{left:`${(m.guardian.at[0]+.5)/cols*100}%`,top:`${(m.guardian.at[1]+.5)/rows*100}%`}" aria-hidden="true"><svg viewBox="0 0 64 76" shape-rendering="crispEdges"><ellipse cx="32" cy="68" rx="27" ry="7" fill="#060d1966"/><g class="guardian-arm guardian-arm--left"><path d="M6 30h10v23H6zM2 49h14v10H2z" fill="#777c80"/><path d="M5 31h10v9H5z" fill="#a99b7e"/></g><g class="guardian-arm guardian-arm--right"><path d="M48 30h10v23H48zM48 49h14v10H48z" fill="#777c80"/><path d="M49 31h10v9H49z" fill="#a99b7e"/></g><path d="M17 53h11v15H14V58zm19 0h11l3 15H36z" fill="#616d76"/><path d="M13 25h38v31H13z" fill="#8c806e"/><path d="M13 31h8v25h-8zm30 0h8v25h-8z" fill="#596a7a"/><path d="M13 25V14h5V7h9V3h10v4h9v7h5v11z" fill="#a49677"/><path d="M18 18h28v7H18z" fill="#29394a"/><path d="M24 20h16v3H24z" :fill="s.guardian.mode==='charging'?'#ccb3f2':'#e9cf93'"/><circle v-for="n in 3" :key="n" :cx="32" :cy="29+n*7" r="4" :fill="n<=s.guardian.hp?'#e9c987':'#343e4b'"/><path d="M15 25h34M21 7h22M15 55h34" stroke="#c0b18e" stroke-width="2"/></svg></div>
     <div v-if="s.anchor" class="echo-anchor" :style="{left:`${(s.anchor[0]+.5)/cols*100}%`,top:`${(s.anchor[1]+.5)/rows*100}%`}"><PixelSprite sprite="echo" :size="24"/></div>
    </div></div>
    <div class="echo-field__message" aria-live="polite">{{ message || objective }}</div>
   </section>
   <aside class="echo-field__kit">
    <div><small>Задача</small><h3>{{ objective }}</h3><details v-if="s.tasks" class="echo-task-details"><summary>Все задачи маршрута</summary><ol class="echo-route-tasks"><li v-for="task in s.tasks" :key="task.label" :class="{'is-done':task.done}">{{ task.done?'✓':'·' }} {{ task.label }}</li></ol></details><p v-else-if="!s.gate">{{ m.plate&&m.mirror?'Поставьте противовес на плиту и направьте свет в приёмник.':m.plate?'Противовес на плите откроет первую решётку.':'Поверните зеркало, чтобы луч попал в приёмник ниже.' }}</p><p v-else-if="!s.tasks">Первая решётка открыта. Мост памяти ведёт в юго-западную комнату.</p></div>
    <div class="echo-field__inventory"><small>Находки</small><span :class="{'is-found':s.key||s.door}">Ключ <b>{{ s.door?'использован':s.key?'найден':'не найден' }}</b></span><span :class="{'is-found':s.fragment}">Пластинка <b>{{ s.fragment?'с вами':'не найдена' }}</b></span><span>Скрытые записи <b>{{ s.notes.length }}/2</b></span></div>
    <div class="echo-field__actions"><button v-if="m.ruins" type="button" :disabled="busy||run.desynced||s.completed" @click="command('anchor')"><AppIcon icon="footprints" :size="18"/><span>{{ s.anchor?'Позвать Эхо':'Оставить Эхо здесь' }}<small>R · удерживать плиту</small></span></button><button type="button" :disabled="busy||run.desynced||s.completed" @click="command('shift')"><AppIcon icon="globe" :size="18"/><span>{{ s.phase==='present'?'Войти в память':'В настоящее' }}<small>Q · сменить слой мира</small></span></button><button type="button" :disabled="busy||run.desynced||s.completed||s.pulse_ready>0" @click="command('pulse')"><AppIcon icon="sparkles" :size="18"/><span>Пульс Эхо<small>{{ s.pulse_ready?`Ещё ${s.pulse_ready} ходов`:'F · раскрыть и замедлить' }}</small></span></button><button type="button" :disabled="busy||run.desynced||s.completed||!nearMirror&&!nearDoor&&!nearLever&&!nearEscort&&!bossNear&&!nearResonator" @click="command('interact')">{{ nearResonator?'Проверить резонатор':bossNear?'Служебная панель':nearMirror?'Повернуть зеркало':nearLever?'Включить рычаг':nearEscort?'Позвать проводника':nearDoor?'Открыть дверь':'Взаимодействовать' }} <small>E</small></button></div>
    <div v-if="!s.completed" class="echo-dpad"><button type="button" aria-label="Шаг вверх" :disabled="busy||run.desynced" @click="command('up')">↑</button><button type="button" aria-label="Шаг влево" :disabled="busy||run.desynced" @click="command('left')">←</button><button type="button" aria-label="Подождать один ход" :disabled="busy||run.desynced" @click="command('wait')">Ждать</button><button type="button" aria-label="Шаг вправо" :disabled="busy||run.desynced" @click="command('right')">→</button><button type="button" aria-label="Шаг вниз" :disabled="busy||run.desynced" @click="command('down')">↓</button></div>
    <button v-if="!s.completed" type="button" class="echo-field__rescue" :disabled="busy||run.desynced" @click="command('rescue')">Ко входу · вернуть механизмы</button><div v-if="s.notes.length" class="echo-field__notes"><small>Полевой дневник</small><p v-for="n in s.notes" :key="n">{{ m.note_texts[n] }}</p></div>
    <div v-if="s.completed" class="echo-field__complete"><small>Запись восстановлена</small><p>{{ m.outro }}</p><p v-if="s.guardian?.outcome">{{ s.guardian.outcome==='restored'?'Вы восстановили служебную память поста. Смотритель снова помогает выходить.':'Вы отключили боевой контур. Пост безопасен, журнал сохранён.' }}</p><button v-if="s.notes.length<2" type="button" :disabled="busy" @click="send(['explore'])">Вернуться за скрытыми записями</button><button type="button" @click="leave">К маршрутам</button></div>
    <button v-if="m.film" type="button" @click="filmPanel={film:m.film,title:m.title,text:m.intro}">Сцена маршрута</button><small class="echo-field__save">Прогресс сохраняется после действия. Без потери монет и предметов.</small>
   </aside>
  </div>
 <div v-if="s?.guardian&&!s.guardian.outcome&&s.guardian.inside" class="echo-battle-dock" aria-label="Боевые действия"><button type="button" :disabled="busy||run.desynced||!s.guardian.can_strike" @click="command('strike')">Удар</button><button type="button" :disabled="busy||run.desynced||s.guardian.ward_cooldown>0" @click="command('ward')">Защита <small v-if="s.guardian.ward_cooldown">{{ s.guardian.ward_cooldown }}</small></button><button type="button" :disabled="busy||run.desynced||s.guardian.dodge_cooldown>0" @click="command('dodge')">Уворот <small v-if="s.guardian.dodge_cooldown">{{ s.guardian.dodge_cooldown }}</small></button><button v-if="s.guardian.can_restore" type="button" :disabled="busy||run.desynced" @click="command('interact')">Протокол</button></div>
 <section v-if="filmPanel" ref="filmDialog" data-echo-modal class="echo-route-film" role="dialog" aria-modal="true" aria-label="Сцена маршрута"><EchoFilm :film="filmPanel.film"/><div><small>Полевое исследование</small><h2>{{ filmPanel.title }}</h2><p>{{ filmPanel.text }}</p><button type="button" data-echo-dismiss @click="filmPanel=null">Продолжить</button></div></section>
 </main>
</template>
<style scoped>
@import './EchoExpeditions.css';
@import '@/game/echo/EchoExpeditionLayout.css';
</style>
