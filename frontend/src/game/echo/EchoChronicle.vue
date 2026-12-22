<script setup>
import { computed, ref, watch } from 'vue'
import PixelSprite from '@/components/shop/PixelSprite.vue'
const props=defineProps({threads:{type:Array,default:()=>[]},busy:Boolean})
const emit=defineEmits(['choose','expeditions'])
const selected=ref(null), page=ref(0), response=ref(false)
const thread=computed(()=>props.threads.find(t=>t.key===selected.value))
const script=computed(()=>response.value?thread.value?.response||[]:thread.value?.lines||[])
const line=computed(()=>script.value[page.value])
const finished=computed(()=>page.value>=script.value.length-1)
const sprite=computed(()=>{
 const portraits={Эхо:'echo',Ивар:'ivar',Тесса:'tessa',Лика:'lika',Ренар:'renar',Вель:'vel',Мира:'mira'}
 const key=portraits[line.value?.speaker];return key==='echo'?key:key?`echo-npc-${key}`:null
})
function open(t){if(!t.unlocked)return;selected.value=t.key;page.value=0;response.value=false}
watch([()=>selected.value,()=>thread.value?.choice],([key,value],[oldKey,oldValue])=>{if(key===oldKey&&value&&!oldValue){response.value=true;page.value=0}})
</script>
<template>
 <section class="echo-chronicle">
  <template v-if="!thread">
   <p class="echo-muted">Вещи подтверждают события. Разговоры показывают, что эти события сделали с людьми. Новые встречи открываются после вылазок и соответствующих глав; ответы сохраняются и отзываются в следующих сценах.</p>
   <div class="echo-thread-list"><article v-for="t in threads" :key="t.key" :class="{'is-locked':!t.unlocked}"><PixelSprite :sprite="t.portrait==='echo'?'echo':`echo-npc-${t.portrait}`" :size="52"/><div><small>{{ t.npc }} · {{ t.choice?'Ответ сохранён':t.unlocked?'Можно поговорить':'Ещё не открыто' }}</small><h3>{{ t.title }}</h3><p>{{ t.unlocked?t.premise:t.hint }}</p><button v-if="t.unlocked" type="button" @click="open(t)">{{ t.choice?'Пересмотреть встречу':'Начать разговор' }}</button><button v-else type="button" @click="emit('expeditions')">К вылазкам</button></div></article></div>
  </template>
  <article v-else class="echo-conversation">
   <header><button type="button" :disabled="busy" @click="selected=null">Все встречи</button><small>{{ thread.npc }} · {{ thread.recollection?'Архив расследования':response?'После разговора':'Личная встреча' }}</small><h3>{{ thread.title }}</h3></header>
   <div class="echo-conversation__scene"><div class="echo-conversation__portrait"><PixelSprite v-if="sprite" :sprite="sprite" :size="130"/><span v-else class="echo-conversation__ambient" aria-hidden="true"/></div><div class="echo-conversation__line" :key="`${response}-${page}`"><b>{{ line?.speaker }}</b><p aria-live="polite">{{ line?.text }}</p></div></div>
   <footer><span>{{ page+1 }} / {{ script.length }}</span><div><button type="button" :disabled="page===0||busy" @click="page--">Назад</button><button v-if="!finished" type="button" class="echo-primary" :disabled="busy" @click="page++">Далее</button><button v-else-if="thread.choice&&!response" type="button" @click="response=true;page=0">Сохранённый ответ</button><button v-else-if="response" type="button" @click="selected=null">В журнал встреч</button></div></footer>
   <fieldset v-if="finished&&!response&&!thread.choice&&thread.can_choose" class="echo-conversation__choices"><legend>Что вы предложите?</legend><button v-for="o in thread.options" :key="o.key" type="button" :disabled="busy" @click="emit('choose',thread.key,o.key)"><b>{{ o.title }}</b><span>{{ o.text }}</span></button><small>Ответ останется в этом прохождении. Награды и боевые характеристики от него не зависят.</small></fieldset>
   <div v-if="response&&finished" class="echo-conversation__aftermath"><small>Что изменилось</small><p>{{ thread.world }}</p></div>
  </article>
 </section>
</template>
<style scoped>
.echo-chronicle button{font:inherit;color:#dce4f0;background:#ffffff07;border:1px solid #9eacc633;border-radius:5px;padding:10px 15px;cursor:pointer;font-size:12px;line-height:1.6}.echo-chronicle button:hover:not(:disabled){background:#b6a6df18;border-color:#b6a6df77}.echo-chronicle button:focus-visible{outline:2px solid #bca9e7;outline-offset:3px}.echo-chronicle button:disabled{opacity:.4;cursor:default}.echo-chronicle button.echo-primary{background:#b8a6e626;border-color:#b8a6e65c}

.echo-thread-list{display:grid;gap:14px;margin-top:24px}.echo-thread-list article{display:flex;align-items:flex-start;gap:20px;padding:22px 0;border-bottom:1px solid #afbed521}.echo-thread-list article.is-locked{opacity:.65}.echo-thread-list h3{margin:5px 0 10px;font-size:18px;font-weight:550}.echo-chronicle small{color:#9aa9bf;font-size:11px;line-height:1.7}.echo-thread-list p{font-size:13px;line-height:1.8;color:#b4c0d3;margin:0 0 14px}.echo-thread-list button{font-size:12px}.echo-conversation{max-width:850px}.echo-conversation header small{display:block;margin-top:25px}.echo-conversation header h3{font-size:26px;font-weight:550;margin:7px 0 30px}.echo-conversation__scene{min-height:260px;display:grid;grid-template-columns:160px 1fr;align-items:center;gap:25px;background:linear-gradient(130deg,#192337aa,#151b2d66);padding:30px;border-block:1px solid #bac9e222}.echo-conversation__portrait{display:flex;justify-content:center}.echo-conversation__ambient{display:block;width:75px;height:1px;background:#a6b5d16b;box-shadow:0 0 30px 2px #b9a9e522}.echo-conversation__line{animation:echo-line-in .25s ease}.echo-conversation__line b{font-size:12px;color:#cfbfed;font-weight:500}.echo-conversation__line p{font-size:17px;line-height:1.9;margin:12px 0;color:#e0e6ee}.echo-conversation footer{display:flex;align-items:center;justify-content:space-between;padding:18px 0;color:#94a2b7;font-size:11px}.echo-conversation footer>div{display:flex;gap:10px}.echo-conversation__choices{border:0;padding:20px 0;margin:0;display:grid;gap:12px}.echo-conversation__choices legend{font-size:15px;color:#c7d1e1;margin-bottom:10px}.echo-conversation__choices button{display:grid;gap:8px;justify-items:start;text-align:left;padding:18px!important;background:#ffffff04!important;border:1px solid #a6b5cd33!important}.echo-conversation__choices button:hover:not(:disabled){background:#b7a5dd13!important;border-color:#b7a5dd88!important}.echo-conversation__choices button b{font-weight:500;font-size:14px}.echo-conversation__choices button span{font-size:12px;line-height:1.8;color:#aab8cf}.echo-conversation__aftermath{padding:20px;border-left:2px solid #a4c6bc;background:#a4c6bc09}.echo-conversation__aftermath p{font-size:14px;line-height:1.9;margin:8px 0 0}@keyframes echo-line-in{from{opacity:0;transform:translateY(3px)}to{opacity:1;transform:none}}@media(max-width:760px){.echo-thread-list article{gap:12px;padding:18px 0}.echo-thread-list h3{font-size:16px}.echo-conversation__scene{grid-template-columns:1fr;gap:12px;padding:22px;min-height:300px}.echo-conversation__portrait{min-height:90px}.echo-conversation__portrait .pixel-sprite{transform:scale(.7);margin:-15px}.echo-conversation__line p{font-size:15px}.echo-conversation header h3{font-size:22px}.echo-conversation footer button{font-size:11px;padding:10px!important}}@media(prefers-reduced-motion:reduce){.echo-conversation__line{animation:none}}
</style>
