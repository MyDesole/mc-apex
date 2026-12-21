<script setup>
import RankArt from './RankArt.vue'
import {ref,onMounted,onUnmounted,computed} from 'vue'
import {useAuthStore} from '@/stores/core/auth.js'
import {api} from '@/services/core/api.js'
const auth=useAuthStore(),data=ref(null),orders=ref([]),error=ref(''),selectedRank=ref(null),days=ref(30),dialog=ref(null),email=ref(''),offer=ref(false),consent=ref(false),busy=ref(false),test=ref(false)
const termLabel=n=>Number(n)===0?'Навсегда':n+' дней'
const money=n=>new Intl.NumberFormat('ru-RU',{style:'currency',currency:'RUB',minimumFractionDigits:0,maximumFractionDigits:2}).format(n/100)
const names={pending:'Ожидает оплаты',test_paid:'Тест пройден',fulfilled:'Статус выдан'}
const tones={vip:'#60e7b4',mvp:'#60d6ff',mvp_plus:'#9eafff',apex:'#ffbf62',legend:'#df97ff'}
const products=computed(()=>(data.value?.products||[]).map(item=>({
  ...item,...item.terms.find(term=>term.days===days.value)
})))
const selected=computed(()=>products.value.find(p=>p.rank===selectedRank.value))
function choose(item){
  selectedRank.value=item.rank
  error.value=''
  consent.value=offer.value=false
  dialog.value.showModal()
}
function duration(n){
  days.value=n
  consent.value=offer.value=false
}
const canBuy=computed(()=>auth.user&&data.value?.checkout_ready)
async function loadOrders(){if(auth.user)try{orders.value=(await api.get('/donate/orders')).orders}catch{}}
async function buy(){if(busy.value||!canBuy.value||!offer.value||!consent.value)return;busy.value=true;error.value='';try{const result=await api.post('/donate/checkout',{rank:selected.value.rank,days:selected.value.days,expected_amount:selected.value.amount,email:email.value,accept_offer:offer.value,accept_data:consent.value,test:test.value});const form=document.createElement('form');form.method='POST';form.action=result.action;for(const [name,value] of Object.entries(result.fields)){const input=document.createElement('input');input.type='hidden';input.name=name;input.value=value;form.append(input)}document.body.append(form);form.submit()}catch(e){error.value=e.message}finally{busy.value=false}}
let timer
onMounted(async()=>{try{data.value=await api.get('/donate');email.value=auth.user?.email||'';test.value=data.value.preview;await loadOrders();timer=setInterval(loadOrders,15000)}catch(e){error.value='Магазин пока недоступен'}})
onUnmounted(()=>clearInterval(timer))
</script>
<template>
 <main class="donate-page">
  <div v-if="data?.preview && data.admin" class="donate-preview">Предпросмотр для администраторов · реальные продажи выключены <RouterLink to="/admin?tab=donate">Настроить магазин →</RouterLink></div>
  <p v-else-if="data?.preview" class="donate-preview">Каталог открыт для просмотра. Оплата пока недоступна.</p>
  <header v-if="data" class="donate-header"><div><h1>Привилегии APEX</h1><p>Выбери, как будешь выглядеть в лобби, чате и на арене.</p></div><RouterLink to="/shop" class="btn btn-ghost">Магазин за ApexCoin ↗</RouterLink></header>
  <p v-if="error&&!selected" class="donate-error" role="alert">{{error}}</p>
  <template v-if="data">
   <div class="donate-options">
    <div class="donate-terms" role="group" aria-label="Срок привилегии">
      <button v-for="term in data.products[0].terms" :key="term.days" :aria-pressed="days===term.days" @click="duration(term.days)">{{termLabel(term.days)}}<small v-if="term.discount">−{{term.discount}}%</small></button>
    </div>
    <span>Разовая оплата · без автопродления</span>
   </div>
   <section class="donate-products" aria-label="Статусы сервера">
    <article v-for="item in products" :key="item.rank" class="donate-product" :style="{'--tone':tones[item.rank]}">
     <RankArt :rank="item.rank"/>
     <div class="donate-body">
      <h2>{{item.title}}</h2>
      <p class="donate-price">{{money(item.amount)}} <span>/ {{termLabel(item.days)}}</span></p>
      <div v-if="item.discount" class="donate-saving"><del>{{money(item.original)}}</del> <span>−{{money(item.original-item.amount)}}</span></div>
      <ul><li v-for="(perk,i) in item.perks" :key="i">{{perk}}</li></ul>
      <button class="btn" :class="item.rank==='apex'?'btn-primary':'btn-ghost'" @click="choose(item)">{{data.preview && !data.admin ? 'Подробнее' : 'Выбрать '+item.title}}</button>
     </div>
    </article>
   </section>
   <div class="donate-details"><section><h2>Как продлить статус</h2><p>При продлении дни прибавятся к оставшемуся сроку. «Навсегда» выдаётся без даты окончания за отдельную цену. В чате отображается старший активный статус. </p></section><section><h2>Выдача автоматически</h2><p>Войди на сайт и проверь Minecraft-ник в профиле. После оплаты статус придёт на сервер, даже если ты сейчас не в игре. Чек отправит Robokassa на указанную почту.</p></section></div>
   <p v-if="!data.documents_ready" class="donate-preview">Заполните реквизиты исполнителя в настройках, чтобы открыть документы и тест оплаты.</p>
   <section v-if="orders.length" class="donate-orders"><h2>Мои заказы</h2><div v-for="order in orders" :key="order.id"><span>{{order.title}} · {{termLabel(order.days)}} · {{order.nickname}} <small v-if="order.test">тест</small></span><strong>{{money(order.amount)}}</strong><span>{{names[order.status]||order.status}}</span></div></section>
   <nav v-if="data.documents_ready" class="donate-legal" aria-label="Условия покупки"><RouterLink v-for="(doc,slug) in data.documents" :key="slug" :to="`/donate/documents/${slug}`">{{doc.title}}</RouterLink></nav>
  </template>
  <Teleport to="body">
   <dialog ref="dialog" class="donate-checkout" aria-labelledby="checkout-title" @close="selectedRank=null;error=''" @cancel="busy&&$event.preventDefault()">
    <template v-if="selected">
     <button class="donate-close" aria-label="Закрыть" :disabled="busy" @click="dialog.close()">×</button>
     <h2 id="checkout-title">{{selected.title}} · {{money(selected.amount)}}</h2>
     <p>{{termLabel(selected.days)}} для <strong>{{auth.user?.minecraft_username||'вашего аккаунта'}}</strong></p>
     <div class="donate-terms" role="group" aria-label="Изменить срок">
      <button v-for="term in selected.terms" :key="term.days" :disabled="busy" :aria-pressed="days===term.days" @click="duration(term.days)">{{termLabel(term.days)}}<small v-if="term.discount">−{{term.discount}}%</small></button>
     </div>
     <p v-if="selected.discount" class="donate-saving"><del>{{money(selected.original)}}</del> <span>Экономия {{money(selected.original-selected.amount)}}</span></p>
     <p v-if="selected.days===0" class="donate-duration">Без даты окончания. Если этот статус уже активен, стоимость оставшихся дней не вычитается из цены.</p>
     <div v-if="data.preview && !data.admin"><ul><li v-for="perk in selected.perks" :key="perk">{{perk}}</li></ul><p class="donate-duration">Оплата пока недоступна. <RouterLink to="/donate/documents/refunds" @click="dialog.close()">Как получить статус и оформить возврат</RouterLink></p></div>
     <p v-else-if="!data.checkout_ready" class="donate-duration">Оплата станет доступна после настройки магазина. <RouterLink to="/admin?tab=donate" @click="dialog.close()">Настроить</RouterLink></p>
     <RouterLink v-else-if="!auth.user" to="/login?redirect=/donate" class="btn btn-primary">Войти для покупки</RouterLink><form v-else @submit.prevent="buy"><label>Email для чека<input v-model="email" type="email" required maxlength="254" autocomplete="email"></label><label class="donate-check"><input v-model="offer" type="checkbox" required><span>Принимаю <RouterLink to="/donate/documents/offer" target="_blank">оферту</RouterLink> и ознакомлен с <RouterLink to="/donate/documents/refunds" target="_blank">условиями возврата</RouterLink>.</span></label><label class="donate-check"><input v-model="consent" type="checkbox" required><span>Даю отдельное <RouterLink to="/donate/documents/consent" target="_blank">согласие на обработку данных заказа</RouterLink>.</span></label><label v-if="data.admin" class="donate-check"><input v-model="test" type="checkbox" :disabled="data.preview">Тестовый платёж — статус не выдаётся</label><p v-if="error" class="donate-error">{{error}}</p><button class="btn btn-primary" :disabled="busy||!canBuy||!offer||!consent">{{busy?'Подготовка…':test?'Перейти к тестовой оплате':'Оплатить через Robokassa'}}</button><p class="donate-duration">Без автопродления. Реквизиты карты вводятся на странице Robokassa.</p></form></template></dialog></Teleport>
 </main>
</template>
<style src="./DonateView.css"></style>
