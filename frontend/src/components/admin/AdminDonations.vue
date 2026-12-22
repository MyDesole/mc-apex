<script setup>
import {ref,onMounted} from 'vue'
import {api} from '@/services/core/api.js'
const state=ref(null),form=ref({}),error=ref(''),saved=ref(false),busy=ref(false)
const keys=['password1','password2','test_password1','test_password2']
const labels={seller_name:'ФИО самозанятого',seller_inn:'ИНН (12 цифр)',seller_address:'Адрес для обращений',support_email:'Email поддержки',merchant_login:'Идентификатор магазина Robokassa'}
const secretLabels={password1:'Рабочий пароль №1',password2:'Рабочий пароль №2',test_password1:'Тестовый пароль №1',test_password2:'Тестовый пароль №2'}
const confirmations={npd_confirmed:'Статус НПД действующий, я вправе оказывать эти услуги',receipts_confirmed:'Робочеки СМЗ подключены и разрешены в «Мой налог»',provider_approved:'Robokassa одобрила магазин для реальных платежей',legal_approved:'Реквизиты и опубликованные условия проверены мной'}
function apply(value){state.value=value;form.value={...value.settings,discounts:{...value.settings.discounts},permanent_prices:{...value.settings.permanent_prices},descriptions:{...value.settings.descriptions},prices:{...value.settings.prices}};for(const key of keys)form.value[key]=''}
const label=rank=>rank==='mvp_plus'?'MVP+':rank.toUpperCase()
const rubles=new Intl.NumberFormat('ru-RU',{style:'currency',currency:'RUB',minimumFractionDigits:0,maximumFractionDigits:2})
function preview(price,days){
 const percent=form.value.discounts[days]??0
 return rubles.format(Math.max(1,Math.round(price*(days/30)*(100-percent)/50000))*5)
}
async function load(){try{apply(await api.get('/admin/donate'))}catch(e){error.value=e.message}}
async function save(){busy.value=true;error.value='';saved.value=false;try{apply(await api.put('/admin/donate',form.value));saved.value=true}catch(e){error.value=e.message}finally{busy.value=false}}
onMounted(load)
</script>
<template><section class="donation-admin"><header><h2>Продажа статусов</h2><RouterLink to="/donate" class="btn btn-ghost">Открыть предпросмотр ↗</RouterLink></header><p>Публикация каталога открывает цены и документы всем посетителям. Реальные платежи включаются отдельно. Секреты хранятся зашифрованными.</p><p v-if="error" class="donate-error" role="alert">{{error}}</p><p v-if="saved" role="status">Настройки сохранены.</p><form v-if="state" @submit.prevent="save"><fieldset><legend>Исполнитель</legend><div class="donation-fields"><label v-for="(label,key) in labels" :key="key">{{label}}<input v-model="form[key]" :type="key==='support_email'?'email':'text'" :autocomplete="key==='support_email'?'email':'off'"></label></div></fieldset><fieldset><legend>Robokassa</legend><p>В личном кабинете выберите алгоритм подписи <strong>SHA256</strong>. Укажите адреса ниже. Пароли в это окно обратно не возвращаются; пустое поле сохраняет прежний пароль.</p><dl><dt>ResultURL · POST</dt><dd>https://mc-apex.ru/api/donate/robokassa/result</dd><dt>SuccessURL · GET</dt><dd>https://mc-apex.ru/donate?payment=success</dd><dt>FailURL · GET</dt><dd>https://mc-apex.ru/donate?payment=failed</dd></dl><div class="donation-fields"><label v-for="key in keys" :key="key">{{secretLabels[key]}}<input v-model="form[key]" type="password" autocomplete="new-password" :placeholder="form[key+'_configured']?'Настроен · оставить прежний':'Не настроен'"></label></div></fieldset><fieldset><legend>Цены · рубли за 30 дней</legend><div class="donation-prices"><label v-for="(price,rank) in form.prices" :key="rank">{{label(rank)}}<input :value="price/100" type="number" min="1" max="100000" step="0.01" required @input="form.prices[rank]=Math.round(Number($event.target.value)*100)"></label></div></fieldset>
<fieldset>
 <legend>Скидки за срок</legend>
 <p>Цена округляется до ближайших 5 ₽ после расчёта скидки. Минимум 5 ₽. Процент действует на все привилегии. Укажите от 0 до 90%. Для более долгого срока скидка должна быть такой же или больше.</p>
 <div class="donation-prices discounts">
  <label v-for="days in [90,180,360]" :key="days">{{days}} дней · %
   <input type="number" v-model.number="form.discounts[days]" min="0" max="90" step="1" required @input="saved=false">
  </label>
 </div>
 <div class="price-table"><table>
  <thead><tr><th>Статус</th><th v-for="days in [30,90,180,360]" :key="days">{{days}} дней</th><th>Навсегда</th></tr></thead>
  <tbody><tr v-for="(price,rank) in form.prices" :key="rank"><th>{{label(rank)}}</th><td v-for="days in [30,90,180,360]" :key="days">{{preview(price,days)}}</td><td>{{preview(form.permanent_prices[rank],30)}}</td></tr></tbody>
 </table></div>
</fieldset>
<fieldset>
 <legend>Навсегда · рубли</legend>
 <p>Отдельные цены без скидки за срок. Изменение тарифа за 30 дней на них не влияет.</p>
 <div class="donation-prices">
  <label v-for="(price,rank) in form.permanent_prices" :key="rank">{{label(rank)}}
   <input type="number" :value="price/100" min="1" max="1500000" step="0.01" required @input="form.permanent_prices[rank]=Math.round(Number($event.target.value)*100);saved=false">
  </label>
 </div></fieldset><fieldset><legend>Описание привилегий</legend>
<p>Каждая строка — отдельный пункт на карточке. Изменения текста не меняют права игрока на сервере.</p>
<div class="donation-fields">
 <label v-for="(_,rank) in form.prices" :key="rank">
  <strong>{{label(rank)}}</strong>
  <textarea v-model="form.descriptions[rank]" rows="5" required maxlength="600" @input="saved=false"></textarea>
 </label>
</div></fieldset><fieldset><legend>Подключение</legend><label v-for="(label,key) in confirmations" :key="key" class="donate-check"><input v-model="form[key]" type="checkbox"><span>{{label}}</span></label><ol class="donation-readiness"><li v-for="step in state.readiness" :key="step.key">{{step.ready?'✓':'○'}} {{step.label}}</li></ol><label class="donate-check"><input v-model="form.public_catalog" type="checkbox">Показывать каталог и документы всем при выключенных продажах</label><label class="donate-check"><input v-model="form.enabled" type="checkbox"><strong>Открыть магазин и реальные продажи всем</strong></label><p>Включение доступно после всех пунктов и успешного тестового платежа. Тест не выдаёт статус и не начисляет деньги.</p><button class="btn btn-primary" :disabled="busy">{{busy?'Сохранение…':'Сохранить настройки'}}</button></fieldset></form><section class="donation-connect"><h3>Что подготовить для подключения</h3><ol><li>Зарегистрироваться как плательщик НПД в «Мой налог» и скачать справку о постановке на учёт.</li><li>Создать магазин в Robokassa. Идентификацию и запрошенные документы передать в личном кабинете провайдера; паспорт на сайт APEX не загружать.</li><li>Указать получателя выплат и реквизиты счёта в личном кабинете Robokassa.</li><li>Подключить Робочеки СМЗ и разрешить партнёру формировать чеки в «Мой налог».</li><li>Заполнить реквизиты выше, проверить оферту, возвраты и документы о данных. Проверить необходимость уведомления Роскомнадзора об обработке персональных данных.</li><li>Сохранить тестовые ключи. Открыть предпросмотр, оформить тестовый платёж и дождаться состояния «Тест пройден».</li><li>После одобрения Robokassa сохранить рабочие ключи и включить продажи одним переключателем.</li></ol><p>Возвраты оформляются в личном кабинете Robokassa с корректировкой чека. Номер и сумму заказа можно сверить ниже. Условия подготовлены под текущую схему; перед запуском проверьте их применимость к своей деятельности.</p><nav><a href="https://robokassa.com/solutions/business/samozanyatye/" target="_blank" rel="noopener">Подключение Robokassa ↗</a><a href="https://npd.nalog.ru/" target="_blank" rel="noopener">Налог на профессиональный доход ↗</a></nav></section><section v-if="state?.orders?.length"><h3>Последние заказы</h3><div class="donation-order" v-for="order in state.orders" :key="order.id"><strong>{{order.title}} · {{Number(order.days)===0?'Навсегда':order.days+' дн.'}}</strong><span>{{order.nickname}}</span><span>{{order.amount/100}} ₽</span><span>{{order.test?'Тест · ':''}}{{order.status}}</span><small>Счёт Robokassa №{{order.invoice_id}} · {{order.id}}</small></div></section></section></template>
<style scoped>
.donation-fields textarea{resize:vertical;font:inherit;line-height:1.55;border:1px solid var(--border,#3c3349);border-radius:6px;padding:12px;background:#121019;color:inherit;width:100%}
.donation-fields textarea:focus{outline:2px solid #ac8cdb}
.donation-fields label{min-width:0}

.donation-admin{max-width:980px}.donation-admin header{display:flex;align-items:center;justify-content:space-between;gap:16px}.donation-admin p{font-size:13px;line-height:1.7;color:var(--text-muted,#aaa4b9)}.donation-admin fieldset{margin:24px 0;padding:24px;border:1px solid var(--border,#302a3c);border-radius:8px}.donation-admin legend{padding:0 10px;font-weight:600}.donation-fields{display:grid;grid-template-columns:1fr 1fr;gap:20px}.donation-fields label,.donation-prices label{display:grid;gap:8px;font-size:13px}.donation-admin input:not([type=checkbox]){background:#121019;border:1px solid #3c3349;color:#eee;border-radius:6px;padding:10px;width:100%}.donation-admin dl{font-size:13px;margin:20px 0}.donation-admin dd{margin:6px 0 16px;overflow-wrap:anywhere;color:#c5adde}.donation-prices{display:grid;grid-template-columns:repeat(5,1fr);gap:12px}.donate-check{display:flex;align-items:flex-start;gap:10px;font-size:13px;margin:16px 0;line-height:1.5}.donation-readiness{list-style:none;padding:0;line-height:2;font-size:13px}.donation-connect{border-top:1px solid #302a3c;padding-top:20px}.donation-connect li{line-height:1.8;font-size:13px;margin:8px 0}.donation-connect nav{display:flex;gap:20px;font-size:13px}.donation-order{display:flex;gap:16px;flex-wrap:wrap;font-size:13px;border-bottom:1px solid #302a3c;padding:14px 0}.donation-order small{width:100%;color:#aaa4b9}.donate-error{color:#f3a5b3}@media(max-width:650px){.donation-fields{grid-template-columns:1fr}.donation-prices{grid-template-columns:1fr 1fr}.donation-admin header{align-items:flex-start;flex-direction:column}}

.donation-admin fieldset{min-width:0}
.donation-prices.discounts{grid-template-columns:repeat(3,minmax(0,1fr));margin-top:16px}
.price-table{overflow:auto;margin-top:18px}
.price-table table{border-collapse:collapse;width:100%;font-size:13px;font-variant-numeric:tabular-nums}
.price-table td,.price-table th{border-bottom:1px solid var(--border,#302a3c);padding:10px 6px;text-align:right;white-space:nowrap}
.price-table th:first-child{text-align:left;color:#c5adde}
@media(max-width:520px){.donation-admin fieldset{padding:14px}.donation-prices.discounts{grid-template-columns:1fr}}
</style>
