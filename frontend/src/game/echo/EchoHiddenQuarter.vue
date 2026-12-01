<script setup>
import { computed,nextTick,onBeforeUnmount,onMounted,ref,watch } from 'vue'
import { api } from '@/services/core/api.js'
import EchoQuarterPipes from './EchoQuarterPipes.vue'
import PixelSprite from '@/components/shop/PixelSprite.vue'
import EchoPortrait from './EchoPortrait.vue'
const props=defineProps({wallet:{type:Object,default:null}})
const emit=defineEmits(['leave','updated'])
const state=ref(null),loading=ref(true),busy=ref(false),error=ref(''),desynced=ref(false),selected=ref(null),line=ref(0),dialog=ref(null)
let alive=true,opener=null,entryTimer=null
const entering=ref(null)
const fmt=n=>Number(n??0).toLocaleString('ru-RU')
const layout={dock:{x:15,y:52,kind:'dock'},post:{x:50,y:53,kind:'post'},pump:{x:81,y:53,kind:'pump'},garden:{x:25,y:94,kind:'garden'},bell:{x:65,y:93,kind:'bell'}}
const placed=computed(()=>state.value?.places.map(p=>({...p,...layout[p.key]}))||[])
const words=computed(()=>selected.value?.lines[line.value])
const atEnd=computed(()=>selected.value&&line.value===selected.value.lines.length-1)
async function load(){
 if(busy.value)return
 loading.value=true;error.value=''
 try{const data=await api.get('/world/echo/quarter');if(alive){state.value=data;desynced.value=false;selected.value=null}}
 catch(e){if(alive)error.value=e.message||'Не удалось найти проход.'}
 finally{if(alive)loading.value=false}
}
async function act(action,extra={}){
 if(busy.value||desynced.value||!state.value)return
 busy.value=true;error.value=''
 try{
  const data=await api.post('/world/echo/quarter/act',{action,revision:state.value.revision,request_id:crypto.randomUUID(),...extra})
  if(!alive)return
  const wasDone=!!state.value.choice;state.value=data
  if(data.scene){if(selected.value?.key!==data.scene.key)line.value=0;selected.value=data.scene}
  if(action==='visit')line.value=0
  if(!wasDone&&data.choice)emit('updated')
 }catch(e){if(alive){desynced.value=true;error.value=e.message||'Связь прервалась. Обновите карту перед продолжением.'}}
 finally{if(alive)busy.value=false}
}
function close(){selected.value=null;line.value=0}
function enter(place){
 if(busy.value||desynced.value||entering.value||place.locked)return
 entering.value=place.key
 entryTimer=setTimeout(()=>{entering.value=null;if(alive)act('visit',{place:place.key})},window.matchMedia?.('(prefers-reduced-motion: reduce)').matches?0:420)
}
watch(selected,async(value,old)=>{
 if(value){
  if(!old)opener=document.activeElement
  await nextTick()
  if(alive&&!old)dialog.value?.querySelector('button')?.focus({preventScroll:true})
 }else if(opener?.isConnected)opener.focus({preventScroll:true})
})
function roomKeys(e){
 if(e.key==='Escape'){e.preventDefault();e.stopPropagation();if(!busy.value)close();return}
 if(e.key!=='Tab')return
 const buttons=[...dialog.value.querySelectorAll('button:not(:disabled),a[href],[tabindex="0"]')].filter(x=>x.getClientRects().length)
 if(!buttons.length)return
 const first=buttons[0],last=buttons[buttons.length-1]
 if(e.shiftKey&&document.activeElement===first){e.preventDefault();last.focus()}
 else if(!e.shiftKey&&document.activeElement===last){e.preventDefault();first.focus()}
}
onMounted(load)
onBeforeUnmount(()=>{alive=false;clearTimeout(entryTimer)})
</script>
<template>
 <section class="echo-quarter painted-world world__scene world__scene--quarter" :class="{'is-dim':selected,'is-entering':entering,'is-drained':state?.drained,'has-beacon':state?.choice==='beacon','is-shelter':state?.choice==='shelter'}" :inert="selected?true:null" :aria-hidden="selected?'true':undefined" aria-label="Затопленный квартал">
  <header class="painted-world__bar"><button class="quarter-back" type="button" :disabled="busy" @click="emit('leave')">← В деревню</button><h1>Затопленный квартал</h1><div class="painted-world__wallet"><span>₳ {{fmt(props.wallet?.coins)}}</span></div></header>
  <div class="painted-world__viewport"><div class="painted-world__map">
   <img class="painted-world__art" src="/images/world/game/quarter-edition.webp" alt="" fetchpriority="high" draggable="false"/>
   <div class="painted-world__air" aria-hidden="true"><i v-for="n in 8" :key="n" :style="{'--x':n*37%97+'%','--y':n*23%89+'%','--delay':-n*1.7+'s'}"/></div>
   <template v-if="state"><button v-for="place in placed" :key="place.key" type="button" class="painted-world__place quarter-painted-place" :class="{'is-locked':place.locked,'is-entering':entering===place.key,'is-visited':place.visited}" :style="{left:place.x+'%',top:place.y+'%'}" :disabled="busy||desynced||!!entering||place.locked" :aria-label="`Осмотреть: ${place.title}`" @click="enter(place)"><span>{{place.title}}<b v-if="place.visited">✓</b><small v-else-if="place.locked">Закрыто</small></span></button></template>
   <button type="button" class="painted-world__place" style="left:91%;top:88%" :disabled="busy||!!entering" @click="emit('leave')"><span>В деревню →</span></button>
  </div></div>
  <p v-if="loading" class="painted-world__error">Спускаемся к водохранилищу…</p>
  <p v-if="error" class="painted-world__error" role="alert">{{error}} <button type="button" :disabled="busy" @click="load">Обновить карту</button></p>
  <footer v-if="state" class="quarter-painted-status"><b>Осмотрено {{state.visited.length}} / 5</b><span>{{state.outcome?.title || (state.drained?'Водоотвод работает. Нижний мостик открыт.':'Нижний мостик под водой. Найдите насосную.')}}</span></footer>
 </section>
 <Teleport to="body"><Transition name="room"><section v-if="selected&&state" ref="dialog" class="room quarter-room" :class="`quarter-room--${selected.key}`" role="dialog" aria-modal="true" :aria-label="selected.title" @keydown="roomKeys">
  <div class="room__doors" aria-hidden="true"><i/><i/></div>
  <header class="room__top"><button type="button" class="room__exit" aria-label="Выйти на карту квартала" :disabled="busy" @click="close">← На улицу</button><div class="room__sign">{{selected.title}}</div><div class="room__wallet"><span class="w-chip">₳ {{fmt(props.wallet?.coins)}}</span></div></header>
  <div class="room__wall" aria-hidden="true"><i v-for="n in 6" :key="n"/></div>
  <div class="room__body"><div class="quarter-room__content">
   <div class="quarter-interior" :class="`quarter-interior--${selected.key}`" :style="{backgroundImage:`url(/images/world/game/${({post:'quarter-post',pump:'pump',garden:'garden',bell:'bell',dock:'dock'})[selected.key]}-edition.webp)`}" aria-hidden="true">
    <div class="quarter-interior__window"/><div class="quarter-interior__floor"/>
    <template v-if="selected.key==='post'"><div class="quarter-post-shelves"><i v-for="n in 12" :key="n"/></div><div class="quarter-desk"><i/><b/></div><div class="quarter-sack"/></template>
    <template v-else-if="selected.key==='pump'"><div class="quarter-pipe quarter-pipe--a"/><div class="quarter-pipe quarter-pipe--b"/><div class="quarter-pump-wheel" :class="{'is-running':state.drained}"><i/><b/></div><div class="quarter-machine"><i/><i/></div></template>
    <template v-else-if="selected.key==='garden'"><div class="quarter-planters"><i/><i/><i/></div><svg class="quarter-gardener" viewBox="0 0 24 34" shape-rendering="crispEdges"><path d="M6 3h12v9H6z" fill="#b4a780"/><path d="M3 2h18v4H3z" fill="#557d58"/><path d="M4 12h16v15H4z" fill="#948369"/><path d="M0 13h4v12H0zm20 0h4v12h-4z" fill="#b3a17a"/><path d="M6 27h5v7H6zm7 0h5v7h-5z" fill="#3c6660"/><path d="M8 15h8v8H8z" fill="#ecd08b"/><path d="M8 7h2v2H8zm6 0h2v2h-2z" fill="#253f48"/></svg><span class="quarter-interior__caption">Садовник</span></template>
    <template v-else-if="selected.key==='bell'"><div class="quarter-light-post"/><div class="quarter-lantern" :class="{'is-on':state.choice}"><i/><b/></div><div class="quarter-shutters"><i/><i/></div></template>
    <template v-else><div class="quarter-dock-post"/><div class="quarter-crate"><i/></div><div class="quarter-rope"/><div class="quarter-waterline"/></template>
   </div>
   <article class="quarter-room__dialogue" aria-live="polite"><EchoPortrait person="narrator" :size="85" class="quarter-reader"/><small>{{words?.speaker}}</small><p>{{words?.text}}</p><footer><span>{{line+1}} / {{selected.lines.length}}</span><button type="button" :disabled="line===0||busy" @click="line--">Назад</button><button v-if="!atEnd" type="button" :disabled="busy" @click="line++">Далее →</button><button v-else type="button" :disabled="busy" @click="close">На улицу</button></footer></article>
   <EchoQuarterPipes v-if="selected.key==='pump'" class="quarter-room__puzzle" :pipes="state.pipes" :water="state.water" :drained="state.drained" :busy="busy||desynced" @rotate="act('turn',{cell:$event})" @activate="act('pump')"/>
   <section v-if="selected.key==='bell'" class="quarter-decision"><template v-if="state.outcome"><h3>{{state.outcome.title}}</h3><p>{{state.outcome.text}}</p></template><template v-else><h3>Куда направить свет?</h3><p v-if="!state.can_decide">Сначала осмотрите все пять мест квартала.</p><button type="button" :disabled="busy||desynced||!state.can_decide" @click="act('choose',{choice:'beacon'})"><b>Огонь для возвращающихся</b><span>Направить свет к внешней дороге и передать Нае безопасный маршрут.</span></button><button type="button" :disabled="busy||desynced||!state.can_decide" @click="act('choose',{choice:'shelter'})"><b>Тихое убежище</b><span>Осветить внутренние дома и сохранить укрытие у оранжереи.</span></button></template></section>
   <p v-if="error" class="quarter-room__error" role="alert">{{error}} <button type="button" :disabled="busy" @click="load">Обновить карту</button></p>
  </div></div><div class="room__floor" aria-hidden="true"/>
 </section></Transition></Teleport>
</template>
<style scoped>
@import '../../views/pets/WorldView.css';
@import './EchoHiddenQuarter.css';
@import './gameMap.css';
@import './gameQuarter.css';
</style>
