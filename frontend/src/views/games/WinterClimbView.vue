<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { api } from '@/services/core/api.js'
import { mountClimb } from '@/game/winter/canvas.js'
import { fresh, metres, platform, pack, LEFT, RIGHT, JUMP, RETURN, RESERVE, BUFFS, hasBuff } from '@/game/winter/rules.mjs'

const auth = useAuthStore()
const canvas = ref(null)
const notice = ref('')
const active = ref(false), started = ref(false), loading = ref(false)
const error = ref(''), saving = ref(false), savedTick = ref(0)
const snapshot = ref({ ...fresh(), santaIn: 15 })
const quotedPrice = ref(10000)
const board = ref(null)
const shopError = ref('')
const upgradeOrder = new Map()
const shopItems = computed(() => Object.entries(board.value?.shop ?? {}).map(([key,item])=>{const level=board.value?.me?.upgrades?.[key] ?? 0;return {...item,key,level,max:level>=item.prices.length,price:item.prices[level],effect:item.effects[Math.min(level,item.effects.length-1)]}}))
const practiceBest = ref(Number(localStorage.getItem('apex:winter:practice:best') || 0))
let fatalError=false, purchaseId, game, run, sequence = 0, pending = [], inFlight, timer, destroyed = false
const lives = computed(() => started.value ? snapshot.value.lives : 5)
const exhausted = computed(() => started.value && snapshot.value.lives===0)
const lifePrice = computed(() => quotedPrice.value)
const balance = computed(() => Number(board.value?.me?.balance ?? auth.user?.apex_coins ?? 0))
const activeBuffs = computed(() => Object.entries(BUFFS).filter(([key]) => hasBuff(snapshot.value,key) && (key!=='shield' || snapshot.value.shields>0)).map(([key,buff])=>({key,name:buff.name,seconds:Math.ceil((snapshot.value.buffs[key]-snapshot.value.tick)/60)})))
const clock = seconds => `${Math.floor(seconds/60)}:${String(seconds%60).padStart(2,'0')}`
const trailCount = computed(() => (snapshot.value.crystals ?? []).filter(i=>i>snapshot.value.checkpoint && i<snapshot.value.checkpoint+10).length)
const fmt = n => Number(n).toLocaleString('ru-RU')
const height = computed(() => metres(snapshot.value.y))
const record = computed(() => Math.max(metres(snapshot.value.best), board.value?.me?.height ?? 0, auth.isAuthenticated ? 0 : practiceBest.value))
const camp = computed(() => metres(platform(snapshot.value.checkpoint).y))
const ended = computed(() => board.value?.open === false)
const status = computed(() => !auth.isAuthenticated ? 'Тренировка · без записи в топ' : saving.value ? 'Сохраняем прохождение…' : pending.length ? 'Проверяем прохождение' : savedTick.value ? 'Прогресс сохранён' : 'Рекорд сохраняется автоматически')
const endLabel = computed(() => board.value?.ends_at ? new Date(board.value.ends_at).toLocaleDateString('ru-RU', { day: 'numeric', month: 'long', timeZone: 'Europe/Moscow' }) : '8 января')

async function loadBoard() {
  try { board.value = await api.get('/winter') }
  catch (e) { error.value = e.message || 'Не удалось загрузить рейтинг. Попробуйте ещё раз.' }
}
function pause() {
  game?.pause(); active.value = false
  if (run) void flush(true).then(() => !destroyed && loadBoard())
}
async function begin() {
  if (loading.value || ended.value) return
  loading.value = true; error.value = ''
  try {
    if (auth.isAuthenticated) {
      if (!run) {
        run = await api.post('/winter/start')
        sequence = run.sequence; pending = []; savedTick.value = run.state.tick;quotedPrice.value=run.life_price
        snapshot.value={...run.state,santaIn:15}
        game.start(run.state)
      } else {
        await flush(true)
        if(error.value) return
        game.start()
      }
    } else {
      const state=started.value ? undefined : fresh()
      if(state)snapshot.value={...state,santaIn:15}
      game.start(state)
    }
    started.value = true; active.value = snapshot.value.lives>0
  } catch (e) { error.value = e.message || 'Не удалось начать подъём.' }
  finally { loading.value = false }
}
async function flush(all = false) {
  if (inFlight) { await inFlight; if(!error.value && all && pending.length) return flush(true); return }
  if (!run || !pending.length || destroyed) return
  const count = Math.min(120,pending.length)
  const data = { run_id:run.run_id, sequence:sequence+1, inputs:pack(pending.slice(0,count)) }
  saving.value = true
  inFlight = (async () => {
    try {
      const response = await api.post('/winter/sync',data)
      pending.splice(0,count); game.reconcile(response.state,pack(pending));sequence=response.sequence; savedTick.value=response.state.tick; error.value=''
    } catch (e) {
      game?.pause();active.value=false
      error.value=e.message || 'Не удалось сохранить прохождение. Нажмите «Повторить сохранение».'
      if(e.status===409){run=null;pending=[];started.value=false;void loadBoard()}
    } finally { saving.value=false }
  })()
  await inFlight; inFlight=null
  if(all && !error.value && pending.length) return flush(true)
}
async function newRun() {
  if(fatalError){error.value='';run=null;pending=[];fatalError=false}
  pause();await flush(true)
  if(error.value)return
  run=null;pending=[];started.value=false;purchaseId=null
  await begin()
  await loadBoard()
}
async function buyUpgrade(item) {
  if(active.value || loading.value || saving.value || !auth.isAuthenticated)return
  loading.value=true;shopError.value=''
  try{
    await flush(true)
    if(error.value)return
    if(!upgradeOrder.has(item.key))upgradeOrder.set(item.key,crypto.randomUUID())
    const bought=await api.post('/winter/upgrades',{purchase_id:upgradeOrder.get(item.key),upgrade:item.key,expected_level:item.level})
    upgradeOrder.delete(item.key);game.setWallet(bought.snowflakes);snapshot.value={...snapshot.value,flakes:bought.snowflakes}
    await loadBoard()
  }catch(e){shopError.value=e.message || 'Не удалось купить улучшение.'}
  finally{loading.value=false}
}
function useReserve() {
  if(loading.value || saving.value || !started.value || !snapshot.value.reserves || snapshot.value.lives>=5)return
  game.start();game.press(RESERVE,true);active.value=true
  setTimeout(()=>game?.press(RESERVE,false),40)
}
async function buyLife() {
  if(loading.value || !auth.isAuthenticated || ended.value)return
  loading.value=true;error.value=''
  try{
    await flush(true)
    if(error.value)return
    purchaseId ??= crypto.randomUUID()
    const bought=await api.post('/winter/life',{purchase_id:purchaseId,expected_price:lifePrice.value})
    if(auth.user)auth.user.apex_coins=bought.balance
    purchaseId=null;pending=[];run=bought;sequence=run.sequence;savedTick.value=run.state.tick;quotedPrice.value=run.life_price
    await loadBoard()
    snapshot.value={...run.state,santaIn:15};started.value=true
    game.start(run.state);active.value=true
  }catch(e){error.value=e.message || 'Не удалось купить жизнь.';await loadBoard()}
  finally{loading.value=false}
}
async function retry() { error.value='';await flush(true);if(!error.value)await loadBoard() }
function press(event,bit) {
  if(!active.value)return
  event.currentTarget.setPointerCapture?.(event.pointerId)
  game.press(bit,true)
}
function release(bit){game?.press(bit,false)}
function returnToCamp() {
  if(!active.value)return
  game.press(RETURN,true);setTimeout(()=>game?.press(RETURN,false),40)
}
watch(() => auth.user?.id, () => { pause();run=null;pending=[];started.value=false;void loadBoard() })
onMounted(() => {
  game=mountClimb(canvas.value,{
    onNotice(value){notice.value=value},
    onStep(keys){
      if(run){pending.push(keys);if(pending.length>=120)void flush();if(pending.length>=600){game.pause();active.value=false}}
    },
    onUpdate(state){
      snapshot.value=state
      if(!auth.isAuthenticated){practiceBest.value=Math.max(practiceBest.value,metres(state.best));try{localStorage.setItem('apex:winter:practice:best',String(practiceBest.value))}catch{/* optional */}}

    },
    onError(){fatalError=true;active.value=false;error.value='Игровой цикл остановлен. Нажмите «Новый забег», чтобы начать заново; рекорд сохранён.'},
    onGameOver(state){
      snapshot.value={...state,santaIn:0};active.value=false
      if(run)void flush(true).then(()=>loadBoard())

    },
    onPause(){active.value=false;if(run)void flush(true).then(() => !destroyed && loadBoard())},
  })
  void loadBoard()
  timer=setInterval(()=>{void loadBoard()},30000)
})
onUnmounted(()=>{pause();destroyed=true;clearInterval(timer);game?.destroy()})
</script>

<template>
  <main class="winter">
    <header class="winter__heading">
      <div><h1>Новогоднее восхождение</h1><p>Бесконечная гора. Один общий маршрут. Твой самый высокий след.</p></div>
      <p class="winter__deadline">{{ ended ? 'Итоговый топ' : 'Итоги' }} <strong>{{ endLabel }}</strong><span>00:00 · Москва</span></p>
    </header>

    <div class="winter__layout">
      <section class="winter__game" aria-label="Восхождение на гору">
        <div class="winter__readings" aria-live="off">
          <div class="winter__altitude"><strong>{{ height.toLocaleString('ru-RU') }}</strong><span>метров</span></div>
          <div class="winter__trail"><span>Рекорд <b>{{ record }} м</b></span><span>Лагерь <b>{{ camp }} м</b></span></div>
          <div class="winter__lives" :class="{ 'winter__lives--low': lives<=1 }" :aria-label="`Осталось ${lives} из 5 жизней`"><span v-for="n in 5" :key="n" :class="{ 'winter__heart--empty': n>lives }" aria-hidden="true">♥</span><small>{{ lives }}/5</small></div>
          <div class="winter__loot"><span aria-label="Снежинки">❄ <b>{{ snapshot.flakes }}</b></span><span>{{ snapshot.collected }} подарков</span></div>
        </div>
        <canvas ref="canvas" tabindex="0" aria-label="Гора. Стрелки или A и D — движение, пробел — прыжок, Escape — пауза. Для игры нажмите кнопку начать."></canvas>
        <p v-if="notice" class="winter__notice" role="status">{{ notice }}</p>
        <div v-if="!active" class="winter__start">
          <div class="winter__start-box">
            <h2>{{ ended ? 'Восхождение завершено' : exhausted ? 'Жизни закончились' : started ? 'Костёр подождёт' : 'Выше только следующий уступ' }}</h2>
            <p>{{ ended ? 'Рекорды зафиксированы. Посмотри, кто поднялся выше всех.' : exhausted ? 'Рекорд и подарки сохранены. Начни новый забег или купи жизнь для продолжения этого.' : started ? 'Продолжай с того места, где остановился.' : 'Прыгай к вершине, которой нет. Санта уже запрягает оленей.' }}</p>
            <button v-if="!ended && !exhausted" type="button" class="winter__primary" :disabled="loading || saving || !!error" @click="begin">{{ loading ? 'Готовим маршрут…' : started ? 'Продолжить подъём' : auth.isAuthenticated ? 'Начать подъём' : 'Попробовать восхождение' }} <span aria-hidden="true">↑</span></button>
            <template v-if="exhausted && !ended">
              <button type="button" class="winter__restart" :disabled="loading || saving" @click="newRun">Новый забег · бесплатно</button>
              <button v-if="snapshot.reserves>0" type="button" class="winter__restart" :disabled="loading || saving" @click="useReserve">Использовать запасную жизнь · {{ snapshot.reserves }} осталось</button>
              <button v-if="auth.isAuthenticated" type="button" class="winter__primary" :disabled="loading || saving || balance<lifePrice" @click="buyLife">{{ loading ? 'Покупаем…' : `Купить 1 жизнь · ${fmt(lifePrice)} ₳` }}</button>
              <p v-if="auth.isAuthenticated" class="winter__purchase-info">Баланс: {{ fmt(balance) }} ₳ <span v-if="balance<lifePrice">· Не хватает {{ fmt(lifePrice-balance) }} ₳</span></p>
              <RouterLink v-else to="/login" class="winter__login">Войти для продолжения</RouterLink>
            </template>
            <p v-if="!auth.isAuthenticated && !ended" class="winter__guest"><RouterLink to="/login">Войди</RouterLink>, чтобы сохранить рекорд в общем топе.</p>
          </div>
        </div>
        <div v-if="active" class="winter__in-game"><span>Санта через {{ snapshot.santaIn }} с</span><button type="button" @click="pause" aria-label="Поставить восхождение на паузу">Ⅱ Пауза</button></div>
        <div class="winter__touch" aria-label="Управление на сенсорном экране">
          <div><button type="button" aria-label="Двигаться влево" @pointerdown.prevent="press($event,LEFT)" @pointerup="release(LEFT)" @pointercancel="release(LEFT)" @lostpointercapture="release(LEFT)">←</button><button type="button" aria-label="Двигаться вправо" @pointerdown.prevent="press($event,RIGHT)" @pointerup="release(RIGHT)" @pointercancel="release(RIGHT)" @lostpointercapture="release(RIGHT)">→</button></div>
          <button type="button" aria-label="Прыгнуть" @pointerdown.prevent="press($event,JUMP)" @pointerup="release(JUMP)" @pointercancel="release(JUMP)" @lostpointercapture="release(JUMP)">Прыжок ↑</button>
        </div>
        <footer class="winter__game-footer"><span>{{ status }}</span><button type="button" :disabled="loading || saving || ended" @click="newRun">Новый забег</button><button v-if="snapshot.reserves>0" type="button" :disabled="loading || saving || !started || snapshot.lives>=5" @click="useReserve">Запасная жизнь (E) · {{ snapshot.reserves }}</button><button type="button" :disabled="!active" @click="returnToCamp">К костру (−1 жизнь)</button></footer>
      </section>

      <aside class="winter__aside">
        <section class="winter__ranking" aria-labelledby="winter-top">
          <header><h2 id="winter-top">{{ ended ? 'Итоговый топ' : 'Выше всех' }}</h2><span>{{ board?.participants ?? 0 }} участников</span></header>
          <p v-if="auth.isAuthenticated" class="winter__my-rank">Твоё место <strong>{{ board?.me?.rank ? `№ ${board.me.rank}` : '—' }}</strong><span>{{ board?.me?.height ?? 0 }} м проверено</span></p>
          <ol v-if="board?.leaders?.length" class="winter__leaders">
            <li v-for="(player,index) in board.leaders" :key="player.user_id" :class="{ 'winter__leader--me': player.user_id===auth.user?.id }"><span class="winter__position">{{ index+1 }}</span><RouterLink :to="`/user/${encodeURIComponent(player.username)}`">{{ player.username }}</RouterLink><strong>{{ Number(player.height).toLocaleString('ru-RU') }}<small> м</small></strong></li>
          </ol>
          <div v-else class="winter__empty"><svg viewBox="0 0 80 64" aria-hidden="true"><path d="M4 57 29 15l15 24 11-17 22 35Z"/><path d="m21 29 8-14 9 15-9-5Z"/><path d="M29 15V3m0 0h17l-5 5H29"/></svg><p>Свежий снег.<br>Первый след может стать твоим.</p></div>
          <button type="button" class="winter__refresh" @click="loadBoard">Обновить топ ↻</button>
        </section>
        <section class="winter__buffs"><h2>Снаряжение</h2><p v-if="snapshot.extraJumps || snapshot.permanentShields || snapshot.reserves">На этот забег: прыжков {{ snapshot.extraJumps ?? 0 }}, защиты {{ snapshot.permanentShields ?? 0 }}, запасных жизней {{ snapshot.reserves ?? 0 }}.</p><ul v-if="activeBuffs.length"><li v-for="buff in activeBuffs" :key="buff.key"><span>{{ buff.name }} <small v-if="buff.key==='shield'">{{ snapshot.shields }} заряда</small></span><strong>{{ clock(buff.seconds) }}</strong></li></ul><p v-else>В подарках попадаются двойной прыжок, ×2 снежинок, щит, магнит и ледоступы.</p><p v-if="activeBuffs.some(b=>b.key==='doubleJump')">Для второго прыжка нажми пробел ещё раз в воздухе.</p></section>
        <section class="winter__challenge"><h2>Кристальная тропа</h2><p>Собери 3 кристалла до следующего лагеря — получи ещё 25 снежинок.</p><strong>{{ Math.min(3,trailCount) }} / 3</strong><span>Троп собрано: {{ snapshot.trails ?? 0 }}</span></section>
        <section class="winter__rules">
          <h2>Путь наверх</h2>
          <p><b>5 жизней на забег.</b> Падение минимум на 5 игровых блоков от последней опоры или попадание снежка отнимает одну. Костёр сохраняет точку возврата, но не восстанавливает жизни.</p>
          <p><b>Смотри в небо.</b> Санта пролетает каждые 45 секунд активной игры. Подарки лежат на уступах недолго и достаются только тебе.</p>
          <p><b>Смотри под ноги.</b> Хрупкий уступ осыпается через 0,6 с. Движущиеся уступы, трамплины и метели меняют темп подъёма. Предупреждение «Обстрел» — пора прыгать через снежок.</p>
          <p><b>Рекорд остаётся.</b> В топ идёт максимальная высота. При равенстве выше тот, кто добрался раньше.</p>
          <div class="winter__keys"><span><kbd>←</kbd> <kbd>→</kbd> движение</span><span><kbd>Пробел</kbd> прыжок</span><span><kbd>Esc</kbd> пауза</span></div>
        </section>
      </aside>
    </div>
    <section class="winter__shop" aria-labelledby="winter-shop-title">
      <header><div><h2 id="winter-shop-title">Магазин снаряжения</h2><p>Постоянные улучшения для всех следующих забегов. Временные бафы из подарков действуют отдельно.</p></div><strong>❄ {{ fmt(auth.isAuthenticated ? (board?.me?.snowflakes ?? 0) : snapshot.flakes) }}</strong></header>
      <p v-if="active" class="winter__shop-hint">Покупки доступны на паузе. <button type="button" @click="pause">Поставить на паузу</button></p>
      <p v-if="!auth.isAuthenticated" class="winter__shop-hint"><RouterLink to="/login">Войди</RouterLink>, чтобы покупать улучшения. Снежинки тренировки в магазин не переносятся.</p>
      <div class="winter__products"><article v-for="item in shopItems" :key="item.key"><div class="winter__product-title"><h3>{{ item.name }}</h3><span>{{ item.level }} / {{ item.prices.length }}</span></div><p>{{ item.effect }}</p><small v-if="item.level && !item.max">Сейчас: {{ item.effects[item.level-1] }}</small><button type="button" :disabled="item.max || loading || saving || active || ended || !auth.isAuthenticated || (board?.me?.snowflakes ?? 0)<item.price" @click="buyUpgrade(item)">{{ item.max ? 'Максимальный уровень' : `${item.level ? 'Улучшить' : 'Купить'} · ${fmt(item.price)} ❄` }}</button></article></div>
      <p v-if="shopError" class="winter__error" role="alert">{{ shopError }}</p>
    </section>
    <p v-if="error" class="winter__error" role="alert">{{ error }} <button type="button" @click="fatalError ? newRun() : retry()">{{ fatalError ? 'Новый забег' : 'Повторить сохранение' }}</button></p>
    <p class="winter__note">Подарки дают снежинки. Дополнительные жизни покупаются за ApexCoin: 10 000 → 20 000 → 50 000 → 100 000 → 200 000 → 500 000, далее ×2. Цена растёт в текущем забеге. Новый забег начинается с нуля и 5 жизней, рекорд сохраняется.</p>
  </main>
</template>
<style scoped src="./WinterClimbView.css"></style>
