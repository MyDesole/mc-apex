<script setup>
import {computed,onMounted,ref} from 'vue'
import {myClanApi} from '@/services/clan/myClan.js'
import {confirm as confirmDialog} from '@/utils/dialog.js'
import ClanStudioShell from './ClanStudioShell.vue'
import ClanCrest from '@/components/clan/ClanCrest.vue'
import ClanCoutureDecor from '@/components/clan/ClanCoutureDecor.vue'
const props=defineProps({clan:{type:Object,required:true}});const emit=defineEmits(['close','saved','balance'])
const loading=ref(true),saving=ref(false),buying=ref(null),error=ref(''),errors=ref({}),catalog=ref(null),premium=ref([]),balance=ref(0),level=ref(1)
const tab=ref('banner'),tryOn=ref({}),equipment=ref({banner:null,crest_effect:null,finish:null})
const form=ref({motto:'',emblem:null,theme:null,tag_color:'',recruit_text:'',min_rating:0})
const tabs=[['banner','Обложки'],['crest_effect','Герб'],['finish','Отделка'],['identity','Идентичность'],['recruit','Набор']]
const products=computed(()=>premium.value.filter(p=>p.slot===tab.value))
const look=computed(()=>({...equipment.value,...tryOn.value}))
const emblem=computed(()=>form.value.emblem || 'shield')
const previewing=computed(()=>Object.keys(tryOn.value).length>0)
const money=n=>Number(n).toLocaleString('ru-RU')
async function load(){loading.value=true;error.value='';try{const d=await myClanApi.style();catalog.value=d.catalog;premium.value=d.premium??[];balance.value=d.balance??0;level.value=d.level;const c=d.current;form.value={motto:c.motto??'',emblem:c.emblem?.key??null,theme:c.theme?.key??null,tag_color:c.tag_color??'',recruit_text:c.recruit_text??'',min_rating:c.min_rating??0};equipment.value={banner:null,crest_effect:null,finish:null,...c.cosmetics}}catch(e){error.value=e.message||'Не удалось загрузить мастерскую.'}finally{loading.value=false}}
function choose(item){tryOn.value={...tryOn.value,[item.slot]:item.key}}
function apply(item){if(item.slot==='crest_effect'&&!form.value.emblem)form.value.emblem='shield';equipment.value={...equipment.value,[item.slot]:item.key};const next={...tryOn.value};delete next[item.slot];tryOn.value=next}
function clearSlot(){equipment.value={...equipment.value,[tab.value]:null};const next={...tryOn.value};delete next[tab.value];tryOn.value=next}
async function purchase(item){if(buying.value||saving.value)return;buying.value=item.key;if(!await confirmDialog(`Купить «${item.title}» для клана за ${money(item.price)} ApexCoin с вашего баланса? Покупка останется у клана навсегда. Применение — после сохранения.`,{title:'Покупка оформления',confirmText:'Купить'})){buying.value=null;return};error.value='';try{const d=await myClanApi.buyCosmetic(item.key);premium.value=d.premium;balance.value=d.balance;emit('balance',d.balance);apply(item)}catch(e){error.value=e.message||'Не удалось приобрести оформление.'}finally{buying.value=null}}
function pick(field,item){if(item.unlocked)form.value[field]=form.value[field]===item.key?null:item.key}
async function save(){if(equipment.value.crest_effect&&!form.value.emblem)form.value.emblem='shield';saving.value=true;error.value='';errors.value={};try{await myClanApi.updateStyle({...form.value,tag_color:form.value.tag_color||null,min_rating:Number(form.value.min_rating)||0});await myClanApi.equipCosmetics(equipment.value);emit('saved');emit('close')}catch(e){errors.value=e.errors??{};error.value=e.message||'Не удалось сохранить оформление.'}finally{saving.value=false}}
onMounted(load)
</script>
<template>
 <ClanStudioShell title="Мастерская клана" subtitle="Соберите собственный стиль. Все покупки навсегда остаются у клана." :busy="saving || Boolean(buying)" @close="emit('close')">
  <template #preview>
   <div class="studio-preview-label">{{ previewing?'ПРИМЕРКА':'ПРЕДПРОСМОТР' }}</div>
   <div class="studio-preview-card" :style="{'--clan-color':form.tag_color||clan.banner_color,background:form.theme?'linear-gradient(135deg,'+catalog.themes.find(t=>t.key===form.theme)?.from+'33,'+catalog.themes.find(t=>t.key===form.theme)?.to+'33)':'#171522'}"><ClanCoutureDecor :cosmetics="look"/><ClanCrest class="studio-preview-crest" :emblem="emblem" :effect="look.crest_effect" :size="72"/><small :style="{color:form.tag_color||clan.banner_color}">[{{ clan.tag }}]</small><strong>{{ clan.name }}</strong><p v-if="form.motto">{{ form.motto }}</p></div>
   <div class="studio-summary"><div><span>Ваш баланс</span><b>{{ money(balance) }} ApexCoin</b></div><div><span>Открыто оформлений</span><b>{{ premium.filter(p=>p.owned).length }} / {{ premium.length }}</b></div><hr/><div v-for="[slot,label] in tabs.slice(0,3)" :key="slot"><span>{{ label }}</span><b>{{ premium.find(p=>p.key===look[slot])?.title || 'Стандарт' }}</b></div></div>
   <p class="studio-hint" style="margin-top:20px">Обложка и отделка видны на странице клана и в общем списке. Анимация герба — рядом с его эмблемой.</p>
   <button v-if="previewing" type="button" class="studio-btn studio-btn--quiet" @click="tryOn={}">Завершить примерку</button>
  </template>
  <p v-if="loading" class="studio-hint" role="status">Загружаем мастерскую…</p>
  <template v-else-if="catalog">
   <nav class="studio-tabs" aria-label="Раздел оформления"><button v-for="[key,label] in tabs" :key="key" type="button" :aria-selected="tab===key" :disabled="saving||Boolean(buying)" @click="tab=key">{{ label }}</button></nav>
   <template v-if="['banner','crest_effect','finish'].includes(tab)">
    <div class="studio-inline"><p class="studio-hint">{{ tab==='banner'?'Сюжетные обложки для вашей страницы.':tab==='crest_effect'?'Три анимации вокруг выбранного герба.':'Фактура и свет на карточке клана.' }}</p><button type="button" class="studio-btn studio-btn--quiet" :disabled="saving||Boolean(buying)" @click="clearSlot">Стандарт</button></div>
    <div class="studio-product-grid"><article v-for="item in products" :key="item.key" class="studio-product" :class="{'studio-product--selected':look[item.slot]===item.key}">
     <button type="button" class="studio-product-visual" :aria-label="`Примерить ${item.title}`" @click="choose(item)"><ClanCoutureDecor :cosmetics="{...look,[item.slot]:item.key}"/><ClanCrest v-if="item.slot!=='banner'" :emblem="emblem" :effect="item.slot==='crest_effect'?item.key:look.crest_effect" :size="46"/></button>
     <h3>{{ item.title }}</h3><p>{{ item.description }}</p><div class="studio-product-meta"><span>{{ item.owned?'В коллекции клана':`${money(item.price)} ApexCoin` }}</span><button v-if="item.owned" type="button" class="studio-btn studio-btn--quiet" :disabled="saving||Boolean(buying)" @click="apply(item)">{{ equipment[item.slot]===item.key?'Выбрано':'Выбрать' }}</button><button v-else type="button" class="studio-btn" :disabled="saving||Boolean(buying)||balance<item.price" @click="purchase(item)">{{ buying===item.key?'Покупаем…':'Купить' }}</button></div>
    </article></div>
   </template>
   <template v-else-if="tab==='identity'">
    <label class="studio-field">Девиз<input v-model="form.motto" :maxlength="catalog.motto_max" placeholder="Коротко о вашем клане"/></label>
    <div class="studio-field"><span>Герб <small>Уровень клана: {{ level }}</small></span><div class="studio-choice-grid"><button v-for="item in catalog.emblems" :key="item.key" type="button" class="studio-choice" :aria-pressed="form.emblem===item.key" :disabled="!item.unlocked" @click="pick('emblem',item)"><ClanCrest :emblem="item.key" :size="42"/><span>{{ item.title }}</span><small v-if="!item.unlocked">Ур. {{ item.level }}</small></button></div></div>
    <div class="studio-field"><span>Цветовая тема</span><div class="studio-choice-grid"><button v-for="item in catalog.themes" :key="item.key" type="button" class="studio-choice" :aria-pressed="form.theme===item.key" :disabled="!item.unlocked" @click="pick('theme',item)"><span class="studio-chip" :style="{background:`linear-gradient(120deg,${item.from},${item.to})`}"/>{{ item.title }}<small v-if="!item.unlocked">Ур. {{ item.level }}</small></button></div></div>
    <label class="studio-field">Цвет тега <div class="studio-inline"><input v-model="form.tag_color" type="color" :disabled="!catalog.tag_color_unlocked"/><button class="studio-btn studio-btn--quiet" type="button" @click="form.tag_color=''">Сбросить</button></div><small v-if="!catalog.tag_color_unlocked">Доступно с {{ catalog.tag_color_level }} уровня.</small></label>
   </template>
   <template v-else><label class="studio-field">Кого ищем<input v-model="form.recruit_text" :maxlength="catalog.recruit_max" placeholder="Режимы и удобное время игры"/></label><label class="studio-field">Минимум очков рейтинга для заявки<input v-model.number="form.min_rating" type="number" min="0" max="100000"/><small>0 — без ограничения. По приглашению порог не действует.</small></label></template>
  </template>
  <div v-if="error" class="studio-error" role="alert">{{ error }}<div v-for="(messages,key) in errors" :key="key">{{ messages[0] }}</div><button v-if="!catalog" class="studio-btn studio-btn--quiet" type="button" @click="load">Повторить</button></div>
  <template #footer><span class="studio-hint">{{ previewing?'Примерка не меняет клан. Сохранится только выбранное оформление.':'Покупки оплачиваются с личного баланса лидера.' }}</span><button class="studio-btn studio-btn--quiet" type="button" :disabled="saving||Boolean(buying)" @click="emit('close')">Закрыть</button><button class="studio-btn" type="button" :disabled="saving||loading||!catalog||Boolean(buying)" @click="save">{{ saving?'Сохраняем…':'Сохранить оформление' }}</button></template>
 </ClanStudioShell>
</template>
