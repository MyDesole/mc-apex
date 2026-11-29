<script setup>
import { computed,nextTick,onBeforeUnmount,onMounted,ref,watch } from 'vue'
import { api } from '@/services/core/api.js'
import EchoQuarterPipes from './EchoQuarterPipes.vue'
import EchoQuarterScene from './EchoQuarterScene.vue'
const emit=defineEmits(['leave','updated'])
const state=ref(null),loading=ref(true),busy=ref(false),error=ref(''),desynced=ref(false),selected=ref(null),line=ref(0),dialog=ref(null)
let alive=true,opener=null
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
watch(selected,async value=>{
 if(value){if(!dialog.value?.open)opener=document.activeElement;await nextTick();if(dialog.value&&!dialog.value.open)dialog.value.showModal()}
 else{dialog.value?.close();opener?.isConnected&&opener.focus({preventScroll:true})}
})
onMounted(load)
onBeforeUnmount(()=>{alive=false;dialog.value?.close()})
</script>
<template>
 <section class="echo-quarter" aria-label="Затопленный квартал">
  <header class="echo-quarter__header"><button type="button" class="quarter-back" @click="emit('leave')">← В деревню</button><div><small>Найдено на старой карте</small><h1>{{state?.title||'Забытый проход'}}</h1></div><span v-if="state">{{state.visited.length}} / 5 мест</span></header>
  <p v-if="loading" class="echo-quarter__notice">Спускаемся к водохранилищу…</p>
  <p v-if="error" class="echo-quarter__error" role="alert">{{error}} <button type="button" :disabled="busy" @click="load">Обновить карту</button></p>
  <template v-if="state">
   <nav class="echo-quarter__nav" aria-label="Места квартала"><button v-for="p in state.places" :key="p.key" type="button" :disabled="busy||desynced||p.locked" :title="p.locked?'Сначала понизьте воду в насосной':p.visited?'Осмотреть снова':'Осмотреть'" :class="{'is-visited':p.visited}" @click="act('visit',{place:p.key})">{{p.title}}<span v-if="p.locked">Под водой</span><span v-else-if="p.visited">Осмотрено</span></button></nav>
   <div class="echo-quarter__viewport"><div class="echo-quarter__map"><EchoQuarterScene :drained="state.drained" :choice="state.choice"/><button v-for="p in state.places" :key="p.key" type="button" class="echo-quarter__marker" :style="{left:p.x+'%',top:p.y+'%'}" :disabled="busy||desynced||p.locked" :aria-label="`Осмотреть: ${p.title}`" @click="act('visit',{place:p.key})"><i :class="{'is-seen':p.visited}"/><b>{{p.title}}</b><small>{{p.locked?'Мостик под водой':p.visited?'Вернуться':'Осмотреть'}}</small></button></div></div>
   <footer class="echo-quarter__footer"><p v-if="!state.outcome">{{state.intro}}</p><div v-else><small>Решение сохранено</small><b>{{state.outcome.title}}</b><p>{{state.outcome.text}}</p></div><span>{{state.drained?'Водоотвод восстановлен · внутренний мостик открыт':'Старая насосная может понизить уровень воды'}}</span></footer>
  </template>
  <Teleport to="body"><dialog ref="dialog" class="quarter-room" @cancel.prevent="!busy&&close()" @close="selected=null"><template v-if="selected&&state">
   <header><div><small>Затопленный квартал</small><h2>{{selected.title}}</h2></div><button type="button" aria-label="Выйти на карту квартала" :disabled="busy" @click="close">×</button></header>
   <div class="quarter-room__body"><div class="quarter-room__picture" :class="`room-${selected.key}`" aria-hidden="true"><EchoQuarterScene :drained="state.drained" :choice="state.choice"/></div>
    <article class="quarter-room__dialogue" aria-live="polite"><small>{{words?.speaker}}</small><p>{{words?.text}}</p><footer><span>{{line+1}} / {{selected.lines.length}}</span><button type="button" :disabled="line===0||busy" @click="line--">Назад</button><button v-if="!atEnd" type="button" :disabled="busy" @click="line++">Далее →</button><button v-else type="button" :disabled="busy" @click="close">На карту</button></footer></article>
    <EchoQuarterPipes v-if="selected.key==='pump'" :pipes="state.pipes" :water="state.water" :drained="state.drained" :busy="busy||desynced" @rotate="act('turn',{cell:$event})" @activate="act('pump')"/>
    <section v-if="selected.key==='bell'" class="quarter-decision"><template v-if="state.outcome"><h3>{{state.outcome.title}}</h3><p>{{state.outcome.text}}</p></template><template v-else><h3>Куда направить свет?</h3><p v-if="!state.can_decide">Сначала осмотрите все пять мест квартала. У решения нет награды в монетах: оно определяет, каким останется это место.</p><button type="button" :disabled="busy||desynced||!state.can_decide" @click="act('choose',{choice:'beacon'})"><b>Огонь для возвращающихся</b><span>Направить свет к внешней дороге и передать Нае безопасный маршрут.</span></button><button type="button" :disabled="busy||desynced||!state.can_decide" @click="act('choose',{choice:'shelter'})"><b>Тихое убежище</b><span>Осветить внутренние дома и сохранить укрытие у оранжереи.</span></button></template></section>
    <p v-if="error" class="echo-quarter__error" role="alert">{{error}} <button type="button" :disabled="busy" @click="load">Обновить карту</button></p>
   </div>
  </template></dialog></Teleport>
 </section>
</template>
<style scoped>
.echo-quarter{position:fixed;inset:56px 0 0;z-index:5;overflow:auto;background:#0d1a28;color:#d9e5ed;font-family:inherit}.echo-quarter button,.quarter-room button{font:inherit;color:inherit;cursor:pointer;border:1px solid #a2bbc533;background:#a7bdc10d;border-radius:6px;padding:10px 14px}.echo-quarter button:focus-visible,.quarter-room button:focus-visible{outline:2px solid #afcddd;outline-offset:3px}.echo-quarter button:disabled,.quarter-room button:disabled{opacity:.45;cursor:default}.echo-quarter__header{display:flex;align-items:center;gap:24px;padding:20px 32px;border-bottom:1px solid #91aab322;background:#10202d}.echo-quarter__header small{color:#8da7b4;font-size:10px;text-transform:uppercase;letter-spacing:1.5px}.echo-quarter__header h1{font-size:25px;line-height:1.3;font-weight:700;margin:5px 0 0}.echo-quarter__header>span{margin-left:auto;color:#9ab5be;font-size:12px;padding-right:190px}.echo-quarter__nav{display:flex;gap:7px;padding:12px 30px;overflow:auto;background:#0d1c29;scrollbar-width:thin}.echo-quarter__nav button{white-space:nowrap;font-size:12px;text-align:left;padding:8px 13px}.echo-quarter__nav span{display:block;font-size:9px;color:#829fac;margin-top:4px}.echo-quarter__nav .is-visited{border-color:#97b4a644}.echo-quarter__viewport{overflow:auto;overscroll-behavior:contain;scrollbar-width:thin}.echo-quarter__map{position:relative;width:min(100%,calc((100dvh - 300px)*1.842105));min-width:760px;aspect-ratio:1400/760;margin:auto;max-width:1600px}.echo-quarter__marker{position:absolute;transform:translate(-50%,-10%);display:grid;gap:4px;text-align:center;min-width:120px;max-width:200px;background:#0c202ccc!important;backdrop-filter:blur(6px);box-shadow:0 4px 15px #08131c66}.echo-quarter__marker b{font-size:12px}.echo-quarter__marker small{font-size:9px;color:#98b3bd}.echo-quarter__marker i{position:absolute;top:-10px;left:calc(50% - 4px);width:8px;height:8px;transform:rotate(45deg);background:#9dc4d4;border:2px solid #183543;box-shadow:0 0 12px #8bb7ca88}.echo-quarter__marker i.is-seen{background:#a1bfa8;box-shadow:none}.echo-quarter__footer{display:flex;gap:30px;justify-content:space-between;align-items:center;padding:18px 32px;border-top:1px solid #9ab1bc22;background:#0c1925}.echo-quarter__footer p{max-width:800px;color:#9db3c1;font-size:12px;line-height:1.8;margin:0}.echo-quarter__footer>span{font-size:10px;color:#8dafa8;max-width:200px;flex-shrink:0}.echo-quarter__footer b,.echo-quarter__footer small{display:block;margin-bottom:5px}.echo-quarter__footer small{font-size:9px;color:#92a8b9}.echo-quarter__notice,.echo-quarter__error{padding:20px 30px;font-size:13px}.echo-quarter__error{color:#e3bcbc;background:#6c3f4822}.quarter-room{width:min(690px,calc(100% - 24px));max-height:calc(100dvh - 40px);padding:0;border:1px solid #93adba44;border-radius:12px;color:#dbe5ed;background:#10212f;box-shadow:0 20px 90px #030b14aa;overflow:auto}.quarter-room::backdrop{background:#04101bba;backdrop-filter:blur(5px)}.quarter-room>header{display:flex;justify-content:space-between;align-items:center;gap:16px;padding:18px 24px;border-bottom:1px solid #9bb4bc22}.quarter-room h2{font-size:21px;margin:5px 0}.quarter-room small{font-size:10px;color:#9ab4c2}.quarter-room>header button{font-size:22px;padding:4px 12px;background:none}.quarter-room__body{padding:0 24px 22px}.quarter-room__picture{height:170px;overflow:hidden;margin:0 -24px;background:#102634}.quarter-room__picture :deep(svg){min-height:310px;transform:scale(1.45);transform-origin:50% 50%}.quarter-room__picture.room-post :deep(svg){transform-origin:33% 30%}.quarter-room__picture.room-garden :deep(svg){transform-origin:74% 40%}.quarter-room__picture.room-bell :deep(svg){transform-origin:90% 60%}.quarter-room__dialogue{padding:22px 0 10px}.quarter-room__dialogue>p{font-size:15px;line-height:1.95;min-height:86px;margin:12px 0 20px}.quarter-room__dialogue>small{color:#c0b0d7;font-size:11px}.quarter-room__dialogue footer{display:flex;align-items:center;gap:8px}.quarter-room__dialogue footer span{font-size:10px;color:#7f9ba9;margin-right:auto}.quarter-room__dialogue footer button{font-size:12px}.quarter-decision{padding:14px 0;border-top:1px solid #9fb5be22}.quarter-decision h3{font-size:17px;margin:8px 0}.quarter-decision p{font-size:13px;line-height:1.8;color:#9fb7c3}.quarter-decision>button{width:100%;display:block;text-align:left;margin:8px 0;padding:14px}.quarter-decision b{font-size:13px}.quarter-decision button span{font-size:11px;line-height:1.7;color:#9fb6c2;display:block;margin-top:6px}@media(max-width:760px){.echo-quarter__header{padding:17px 14px;gap:12px;flex-wrap:wrap}.echo-quarter__header .quarter-back{padding:9px;font-size:11px}.echo-quarter__header h1{font-size:20px}.echo-quarter__header small{font-size:8px;letter-spacing:1px}.echo-quarter__header>span{width:100%;padding:0;margin:0;font-size:10px}.echo-quarter__nav{padding:10px 12px}.echo-quarter__map{min-width:940px}.echo-quarter__footer{display:block;padding:16px}.echo-quarter__footer>span{display:block;margin-top:10px;max-width:none}.quarter-room>header{padding:14px 18px}.quarter-room h2{font-size:18px}.quarter-room__body{padding:0 16px 18px}.quarter-room__picture{margin:0 -16px;height:140px}.quarter-room__dialogue>p{font-size:14px}.quarter-room{max-height:calc(100dvh - 20px)}}
</style>
