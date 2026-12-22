<script setup>
import {ref,onMounted,onUnmounted,computed} from 'vue'
import {useAuthStore} from '@/stores/core/auth.js'
import {api} from '@/services/core/api.js'
const auth=useAuthStore(),data=ref(null),orders=ref([]),error=ref(''),selected=ref(null),email=ref(''),offer=ref(false),consent=ref(false),busy=ref(false),test=ref(false)
const money=n=>new Intl.NumberFormat('ru-RU',{style:'currency',currency:'RUB',maximumFractionDigits:0}).format(n/100)
const names={pending:'Ожидает оплаты',test_paid:'Тест пройден',fulfilled:'Статус выдан'}
const canBuy=computed(()=>auth.user&&data.value?.documents_ready)
async function loadOrders(){if(auth.user)try{orders.value=(await api.get('/donate/orders')).orders}catch{}}
async function buy(){busy.value=true;error.value='';try{const result=await api.post('/donate/checkout',{rank:selected.value.rank,email:email.value,accept_offer:offer.value,accept_data:consent.value,test:test.value});const form=document.createElement('form');form.method='POST';form.action=result.action;for(const [name,value] of Object.entries(result.fields)){const input=document.createElement('input');input.type='hidden';input.name=name;input.value=value;form.append(input)}document.body.append(form);form.submit()}catch(e){error.value=e.message}finally{busy.value=false}}
let timer
onMounted(async()=>{try{data.value=await api.get('/donate');email.value=auth.user?.email||'';test.value=data.value.preview;await loadOrders();timer=setInterval(loadOrders,15000)}catch(e){error.value='Магазин пока недоступен'}})
onUnmounted(()=>clearInterval(timer))
</script>
<template>
 <main class="donate-page">
  <div v-if="data?.preview" class="donate-preview">Предпросмотр для администраторов · реальные продажи выключены <RouterLink to="/admin?tab=donate">Настроить магазин →</RouterLink></div>
  <header v-if="data" class="donate-header"><div><h1>Поддержать APEX</h1><p>Выбери свой статус. Играть и побеждать по-прежнему решает скилл.</p></div><RouterLink to="/shop" class="btn btn-ghost">Магазин за ApexCoin ↗</RouterLink></header>
  <p v-if="error" class="donate-error" role="alert">{{error}}</p>
  <template v-if="data">
   <section class="donate-products" aria-label="Статусы сервера">
    <article v-for="(item,index) in data.products" :key="item.rank" class="donate-product" :class="{'donate-product--featured':item.rank==='apex'}">
     <div class="donate-emblem" aria-hidden="true"><svg viewBox="0 0 64 64" fill="none"><path d="M32 6 55 19v26L32 58 9 45V19L32 6Z" stroke="currentColor" stroke-width="2"/><path :d="index<2?'M20 39 32 19 44 39H20Z':'m18 39 7-17 7 11 7-11 7 17H18Z'" stroke="currentColor" stroke-width="2.5"/><path v-for="n in index+1" :key="n" :d="`M${22+n*3} 46h2`" stroke="currentColor" stroke-width="2"/></svg></div>
     <h2>{{item.title}}</h2><p class="donate-duration">на {{item.days}} дней</p>
     <ul><li v-for="perk in item.perks" :key="perk">{{perk}}</li></ul>
     <p class="donate-price">{{money(item.amount)}}</p>
     <button class="btn" :class="item.rank==='apex'?'btn-primary':'btn-ghost'" :disabled="!data.documents_ready" @click="selected=item;offer=false;consent=false">Выбрать {{item.title}}</button>
    </article>
   </section>
   <div class="donate-details"><section><h2>Одна покупка — 30 дней</h2><p>Повторная покупка того же статуса продлевает его срок. В чате отображается старший активный статус. Игровых преимуществ и подписки с автосписанием нет.</p></section><section><h2>Выдача автоматически</h2><p>Войди на сайт и проверь Minecraft-ник в профиле. После оплаты статус придёт на сервер, даже если ты сейчас не в игре. Чек отправит Robokassa на указанную почту.</p></section></div>
   <p v-if="!data.documents_ready" class="donate-preview">Заполните реквизиты исполнителя в настройках, чтобы открыть документы и тест оплаты.</p>
   <section v-if="orders.length" class="donate-orders"><h2>Мои заказы</h2><div v-for="order in orders" :key="order.id"><span>{{order.title}} · {{order.nickname}} <small v-if="order.test">тест</small></span><strong>{{money(order.amount)}}</strong><span>{{names[order.status]||order.status}}</span></div></section>
   <nav v-if="data.documents_ready" class="donate-legal" aria-label="Условия покупки"><RouterLink v-for="(doc,slug) in data.documents" :key="slug" :to="`/donate/documents/${slug}`">{{doc.title}}</RouterLink></nav>
  </template>
  <Teleport to="body"><div v-if="selected" class="donate-overlay" @click.self="selected=null"><section class="donate-checkout" role="dialog" aria-modal="true" aria-labelledby="checkout-title"><button class="donate-close" aria-label="Закрыть" @click="selected=null">×</button><h2 id="checkout-title">{{selected.title}} · {{money(selected.amount)}}</h2><p>{{selected.days}} дней для <strong>{{auth.user?.minecraft_username||'вашего аккаунта'}}</strong></p><RouterLink v-if="!auth.user" to="/login?redirect=/donate" class="btn btn-primary">Войти для покупки</RouterLink><form v-else @submit.prevent="buy"><label>Email для чека<input v-model="email" type="email" required maxlength="254" autocomplete="email"></label><label class="donate-check"><input v-model="offer" type="checkbox" required><span>Принимаю <RouterLink to="/donate/documents/offer" target="_blank">оферту</RouterLink> и ознакомлен с <RouterLink to="/donate/documents/refunds" target="_blank">условиями возврата</RouterLink>.</span></label><label class="donate-check"><input v-model="consent" type="checkbox" required><span>Даю отдельное <RouterLink to="/donate/documents/consent" target="_blank">согласие на обработку данных заказа</RouterLink>.</span></label><label v-if="data.admin" class="donate-check"><input v-model="test" type="checkbox" :disabled="data.preview">Тестовый платёж — статус не выдаётся</label><p v-if="error" class="donate-error">{{error}}</p><button class="btn btn-primary" :disabled="busy||!canBuy||!offer||!consent">{{busy?'Подготовка…':test?'Перейти к тестовой оплате':'Оплатить через Robokassa'}}</button><p class="donate-duration">Без автопродления. Реквизиты карты вводятся на странице Robokassa.</p></form></section></div></Teleport>
 </main>
</template>
<style src="./DonateView.css"></style>
