<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import PixelSprite from '@/components/shop/PixelSprite.vue'
const props=defineProps({mission:{type:Object,required:true},state:{type:Object,required:true},busy:Boolean})
const emit=defineEmits(['action','leave'])
const viewport=ref(null), showMap=ref(false)
const position=computed(()=>props.state[props.state.active])
const blocked=computed(()=>new Set(props.state.blocked.map(p=>p.join(','))))
const tiles=computed(()=>props.mission.map.flatMap((row,y)=>[...row].map((type,x)=>({type,x,y,key:`${x},${y}`}))))
const eq=(a,b)=>a?.[0]===b?.[0]&&a?.[1]===b?.[1]
const at=(p,t)=>eq(p,[t.x,t.y])
const style=p=>({left:`${(p[0]+.5)*32}px`,top:`${(p[1]+.5)*32}px`})
const task=computed(()=>props.state.tasks.find(t=>!t.done)?.label||'Дорога восстановлена')
function mark(t){
 const d=props.mission.duo
 const gate=d.gates.find(g=>at(g.at,t));if(gate)return props.state.gates.includes(gate.id)?'╎':'▥'
 const lever=d.gates.find(g=>at(g.lever,t));if(lever)return lever.id==='west'?'I':'II'
 const plate=d.gates.find(g=>at(g.plate,t));if(plate)return plate.id==='west'?'I':'II'
 if(at(d.final_plate,t))return 'III'
 if(t.type==='C')return '↔'
 if(t.type==='P')return '□'
 if(t.type==='L')return props.state.lamp?'✦':'◇'
 if(at(props.mission.objects.exit,t))return '↓'
 if(at(props.mission.objects.fragment,t)&&props.state.lamp&&!props.state.fragment)return '◆'
 if(props.mission.objects.notes.some((p,i)=>at(p,t)&&!props.state.notes.includes(i)))return '≡'
 return ''
}
function step(t){
 if(props.busy||props.state.completed)return
 const [x,y]=position.value,dx=t.x-x,dy=t.y-y
 if(Math.abs(dx)+Math.abs(dy)===1)emit('action',dx===1?'right':dx===-1?'left':dy===1?'down':'up')
}
async function center(){await nextTick();const v=viewport.value;if(v&&!showMap.value)v.scrollTo({left:(position.value[0]+.5)*32-v.clientWidth/2,top:(position.value[1]+.5)*32-v.clientHeight/2,behavior:'auto'})}
let observer
watch(viewport,v=>{observer?.disconnect();if(v){observer=new ResizeObserver(center);observer.observe(v)}})
watch(position,center,{deep:true})
onBeforeUnmount(()=>observer?.disconnect())
</script>
<template>
 <section class="echo-duo">
  <header class="echo-duo__crew"><button type="button" :class="{'is-active':state.active==='player'}" :disabled="busy||state.completed" @click="state.active!=='player'&&emit('action','switch')"><svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="6" r="4"/><path d="M5 24V14a7 7 0 0 1 14 0v10"/></svg><span>Вы<small>Рычаги и тяжёлые затворы</small></span></button><button type="button" :class="{'is-active':state.active==='echo'}" :disabled="busy||state.completed" @click="state.active!=='echo'&&emit('action','switch')"><PixelSprite sprite="echo" :size="32"/><span>Эхо<small>Узкие каналы и следы памяти</small></span></button></header>
  <div class="echo-duo__objective"><b>{{ task }}</b><small>X — сменить персонажа · E — рычаг / пульт · ход {{ state.turn }}</small></div>
  <div ref="viewport" class="echo-duo__viewport" :class="{'is-overview':showMap}"><div class="echo-duo__map" :style="{width:mission.map[0].length*32+'px',height:mission.map.length*32+'px'}" role="group" aria-label="Совместный маршрут">
   <button v-for="t in tiles" :key="t.key" type="button" tabindex="-1" class="echo-duo__tile" :class="[`duo-${t.type==='#'?'wall':t.type}`,{'is-closed':t.type==='G'&&blocked.has(t.key),'is-pressed':t.type==='p'&&at(state.echo,t)||t.type==='P'&&at(state.player,t),'is-on':t.type==='L'&&state.lamp}]" :aria-label="`Клетка ${t.x}, ${t.y}`" @click="step(t)">{{ mark(t) }}</button>
   <div class="echo-duo__actor" :class="{'is-controlled':state.active==='player'}" :style="style(state.player)" aria-label="Положение человека"><svg viewBox="0 0 24 30" shape-rendering="crispEdges"><path d="M6 3h12v10H6z" fill="#b59c83"/><path d="M5 2h14v5H5z" fill="#485968"/><path d="M4 13h16v11H4z" fill="#7d89b0"/><path d="M6 23h5v7H6zm7 0h5v7h-5z" fill="#283443"/><path d="M8 8h2v2H8zm6 0h2v2h-2z" fill="#293443"/></svg><small>Вы</small></div>
   <div class="echo-duo__actor" :class="{'is-controlled':state.active==='echo'}" :style="style(state.echo)" aria-label="Положение Эхо"><PixelSprite sprite="echo" :size="30"/><small>Эхо</small></div>
  </div></div>
  <p class="echo-duo__message" aria-live="polite">{{ state.message || 'Напарник остаётся на месте, пока вы управляете другим. Здесь нет таймера: можно спокойно продумать путь.' }}</p>
  <div v-if="!state.completed" class="echo-duo__controls"><div class="echo-duo__pad"><button type="button" aria-label="Шаг вверх" :disabled="busy" @click="emit('action','up')">↑</button><button type="button" aria-label="Шаг влево" :disabled="busy" @click="emit('action','left')">←</button><button type="button" aria-label="Шаг вниз" :disabled="busy" @click="emit('action','down')">↓</button><button type="button" aria-label="Шаг вправо" :disabled="busy" @click="emit('action','right')">→</button></div><button type="button" :disabled="busy" @click="emit('action','switch')">{{state.active==='player'?'К Эхо':'К человеку'}} <small>X</small></button><button type="button" :disabled="busy" @click="emit('action','interact')">Взаимодействовать <small>E</small></button></div>
  <div class="echo-duo__footer"><button type="button" @click="showMap=!showMap;center()">{{showMap?'Следить за персонажем':'Обзор карты'}}</button><span>Записи {{state.notes.length}}/2 · пластинка {{state.fragment?'с вами':'на пульте'}}</span><button v-if="!state.completed" type="button" :disabled="busy" @click="emit('action','rescue')">Вернуться вдвоём ко входу</button></div>
  <details class="echo-duo__guide"><summary>Схема механизмов и записи</summary><p>Римская цифра связывает звёздную плиту Эхо с рычагом человека. Квадратная плита человека питает восточный узкий канал. Открытый затвор остаётся открытым. III — последняя плита Эхо: с неё он помогает запустить фонарь у ромба. Затем заберите пластинку под пультом и подведите обоих к стрелке выхода.</p><p>Для движения используйте стрелки, WASD или соседнюю клетку. Переключение не переносит напарника. Можно вернуться ко входу без потери находок.</p><p v-for="n in state.notes" :key="n">{{mission.note_texts[n]}}</p></details>
  <div v-if="state.completed" class="echo-duo__ending"><h3>На дороге снова светло</h3><p>{{mission.outro}}</p><button v-if="state.notes.length<2" type="button" :disabled="busy" @click="emit('action','explore')">Вернуться за записями</button> <button type="button" @click="emit('leave')">К маршрутам</button></div>
 </section>
</template>
<style scoped>
.echo-duo{max-width:980px;margin:auto;padding:16px;color:#dbe2ef}.echo-duo button{font:inherit;color:inherit;background:#162235;border:1px solid #aebbd033;border-radius:7px;padding:10px 14px;cursor:pointer}.echo-duo button:disabled{opacity:.5;cursor:default}.echo-duo button:focus-visible{outline:2px solid #c7b6ff;outline-offset:2px}.echo-duo__crew{display:flex;gap:10px}.echo-duo__crew button{display:flex;align-items:center;gap:12px;flex:1;text-align:left}.echo-duo__crew svg{width:24px;height:30px;fill:#b9c4dc}.echo-duo__crew .is-active{background:#71629238;border-color:#c4b0e8}.echo-duo small{display:block;font-size:11px;color:#9aaac0;margin-top:4px}.echo-duo__objective{padding:14px 0;line-height:1.5}.echo-duo__objective b{font-size:14px}.echo-duo__viewport{max-height:44dvh;min-height:235px;overflow:auto;overscroll-behavior:contain;border:1px solid #91a3bc33;background:#0b1421;border-radius:9px;scrollbar-width:thin}.echo-duo__viewport.is-overview{max-height:none}.echo-duo__map{position:relative;display:grid;grid-template-columns:repeat(23,32px);grid-auto-rows:32px;margin:14px auto}.echo-duo .echo-duo__tile{width:32px;height:32px;border:1px solid #b5bfda0c;border-radius:0;background:#1e2d3f;padding:0;font-size:13px;color:#b8c7da}.echo-duo .duo-wall{background:#0b1522;border-color:#3a4d6033;box-shadow:inset 0 3px #43546a22}.echo-duo .duo-C{background:repeating-linear-gradient(90deg,#a294c044 0 3px,#182431 3px 7px);color:#dcc8f9}.echo-duo .duo-p{background:#75628f55;border:2px solid #b4a1d2;border-radius:50%;color:#d1b4ec}.echo-duo .duo-P{background:#527b8b44;border:2px solid #95bec9;color:#a9d4dd}.echo-duo .is-closed{background:repeating-linear-gradient(90deg,#98a0ab88 0 3px,#172333 3px 8px)}.echo-duo .is-pressed,.echo-duo .is-on{box-shadow:inset 0 0 14px #d2b4f3;background:#8e73ad66}.echo-duo .duo-L{color:#edda9e}.echo-duo .duo-l{color:#e0cba5;background:#8c715233}.echo-duo__actor{position:absolute;z-index:2;pointer-events:none;transform:translate(-50%,-65%);width:28px;height:35px;display:flex;align-items:center;justify-content:center}.echo-duo__actor>svg{width:24px;height:30px}.echo-duo__actor small{position:absolute;top:-14px;font-size:10px;white-space:nowrap;background:#091322bb;border-radius:3px;padding:1px 4px}.echo-duo__actor.is-controlled:after{content:'';position:absolute;inset:-6px;border:1px solid #ceb7f2;border-radius:50%;box-shadow:0 0 8px #b9a0dd55}.echo-duo__message{font-size:13px;line-height:1.7;min-height:44px;color:#b7c7db;padding:4px 0}.echo-duo__controls{display:flex;gap:8px;flex-wrap:wrap}.echo-duo__controls button{min-height:45px}.echo-duo__pad{display:flex;gap:4px}.echo-duo__footer{display:flex;gap:12px;align-items:center;flex-wrap:wrap;margin:14px 0;font-size:11px;color:#9baabd}.echo-duo__footer button{font-size:11px;padding:7px 9px;background:transparent}.echo-duo__guide{font-size:12px;line-height:1.8;color:#a9bad0;border-top:1px solid #9bacc022;padding:12px 0}.echo-duo__guide summary{cursor:pointer}.echo-duo__ending{background:#b0a0d011;border:1px solid #b0a0d044;padding:20px;border-radius:8px;line-height:1.8}.echo-duo__ending h3{margin:0;font-size:19px}@media(max-width:600px){.echo-duo{padding:10px}.echo-duo__crew button{padding:9px;font-size:13px;gap:7px}.echo-duo__crew small{font-size:10px}.echo-duo__viewport{max-height:32dvh;min-height:210px}.echo-duo__controls{display:grid;grid-template-columns:1fr 1fr}.echo-duo__pad{grid-column:1/-1;justify-content:center}.echo-duo__pad button{width:54px}.echo-duo__controls>button{font-size:12px}.echo-duo__message{font-size:12px}.echo-duo__objective{padding:10px 0}.echo-duo__objective b{font-size:12px}}
</style>
