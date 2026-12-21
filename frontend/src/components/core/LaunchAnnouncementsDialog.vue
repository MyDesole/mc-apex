<script setup>
import { computed, useTemplateRef } from 'vue'
import { useLaunchAnnouncements } from '@/composables/core/useLaunchAnnouncements.js'
const dialog = useTemplateRef('dialog')
const { announcement, busy, error, acknowledge } = useLaunchAnnouncements(dialog)
const feed = computed(() => announcement.value?.kind === 'feed')
const prize = computed(() => Number(announcement.value?.first_prize_rubles ?? 1000).toLocaleString('ru-RU'))
const date = computed(() => announcement.value?.ends_at ? new Date(announcement.value.ends_at).toLocaleDateString('ru-RU',{day:'numeric',month:'long',timeZone:'Europe/Moscow'}) : '8 января')
</script>
<template>
  <Teleport to="body">
    <dialog ref="dialog" class="winter-launch" :class="{ 'launch-feed': feed }" aria-labelledby="winter-launch-title" aria-describedby="winter-launch-description" @cancel.prevent>
      <div class="winter-launch__scene">
        <svg v-if="feed" aria-hidden="true" viewBox="0 0 600 150"><path fill="#17131f" d="M0 0h600v150H0z"/><g fill="none" stroke="#554363" stroke-width="2"><path d="M70 45h90m-65 20h70M450 88h85m-60 20h45"/><rect x="207" y="17" width="185" height="116" rx="8" fill="#211c2b"/><path d="M262 40h95m-95 12h60M230 73h128m-128 12h128m-128 12h80"/></g><circle cx="240" cy="44" r="11" fill="#ac8bc9"/><path d="m246 118-10-8c-9-8 2-17 10-9 8-8 19 1 10 9Z" fill="#d3a0b6"/><path d="M278 105h22v12h-14l-8 5Z" fill="none" stroke="#bca2d6" stroke-width="2"/><path d="m333 106 11 8-11 8v-5c-10 0-13 3-16 7 0-11 6-16 16-16Z" fill="#ac8bc9"/></svg>
        <svg v-else aria-hidden="true" viewBox="0 0 600 150" preserveAspectRatio="xMidYMid slice"><path fill="#101b2c" d="M0 0h600v150H0z"/><g fill="#a6b8bf"><circle cx="39" cy="29" r="1.5"/><circle cx="121" cy="45" r="1"/><circle cx="253" cy="19" r="1.5"/><circle cx="348" cy="37" r="1"/><circle cx="548" cy="70" r="1.5"/><circle cx="570" cy="22" r="1"/></g><circle cx="489" cy="38" r="18" fill="#eadbb6"/><circle cx="496" cy="31" r="17" fill="#101b2c"/><path d="M-30 150 102 30l114 120 121-136 149 136 110-95 110 95Z" fill="#344b5c"/><path d="m61 68 41-38 44 47-27-10-19 9-17-20Zm231-4 45-50 52 47-31-10-21 12-17-22Z" fill="#c9dcda"/><path d="M-10 150 76 90l126 60 112-66 160 66 66-56 79 56Z" fill="#253b45"/><path d="m272 150 17-28 32-2 17-31" fill="none" stroke="#e7c186" stroke-width="2" stroke-dasharray="3 6"/><path d="M337 14V-8m0 1h32l-8 9h-24" stroke="#e7c186" stroke-width="3" fill="#e7c186"/><g fill="#acc5bb"><path d="m40 104-21 35h42Zm8 6-14 40h29Zm490-3-24 43h48Zm24 14-16 29h32Z"/></g><g transform="translate(202 105)"><path d="M0 0h21v23H0Z" fill="#ae5256"/><path d="M8 0h5v23H8ZM-3 5h27v4H-3Z" fill="#eadbb6"/><path d="m10 0-9-9-1 8Zm0 0 9-9 2 8Z" fill="#e7c186"/></g></svg>
        <button v-if="!feed && announcement" type="button" class="winter-launch__close" :disabled="busy" aria-label="Закрыть анонс" @click="acknowledge()">×</button>
      </div>
      <div class="winter-launch__body">
        <template v-if="feed">
          <h2 id="winter-launch-title">Встречайте, лента!</h2>
          <p id="winter-launch-description">Теперь у APEX есть своя лента. Делись игровыми моментами, выкладывай скрины и видео, следи за игроками и кланами.</p>
          <p>Ставь лайки, обсуждай посты и отправляй понравившиеся записи друзьям в личные сообщения.</p>
          <p>Публиковать можно от себя или от клана — если у тебя есть право на публикации.</p>
        </template>
        <template v-else>
        <h2 id="winter-launch-title">Встречайте новогоднее восхождение!</h2>
        <p id="winter-launch-description">Праздничная гонка за высотой уже началась. Впереди — бесконечная снежная гора, сани Санты и подарки на каждом маршруте.</p>
        <p>Покоряй уступы, собирай снежинки и усиливай снаряжение. Начинай новые забеги, побей свой рекорд и поднимись выше остальных!</p>
        <div class="winter-launch__prize"><strong>{{ prize }} ₽</strong><span>за первое место<br>в итоговом топе</span></div>
        <p class="winter-launch__date"><b>{{ date }} подводим итоги.</b> Победит игрок с самым высоким рекордом. При равной высоте — тот, кто достиг её раньше.</p>
        </template>
        <p v-if="error" class="launch-queue-error" role="alert">{{ error }}</p>
        <footer v-if="feed"><button type="button" class="winter-launch__play" :disabled="busy" autofocus @click="acknowledge('/feed')">{{ busy ? 'Открываем…' : 'Перейти в ленту' }} <span aria-hidden="true">→</span></button></footer>
        <footer v-else-if="announcement"><button type="button" class="winter-launch__dismiss" :disabled="busy" @click="acknowledge()">Закрыть</button><button type="button" class="winter-launch__play" :disabled="busy" autofocus @click="acknowledge('/winter')">{{ busy ? 'Сохраняем…' : 'На гору' }} <span aria-hidden="true">↑</span></button></footer>
      </div>
    </dialog>
  </Teleport>
</template>
<style src="./WinterLaunchDialog.css"></style>

<style scoped>
.launch-feed{background:#1b1721;border-color:#51405e;color:#ece5f4}.launch-feed .winter-launch__scene{border-color:#51405e}.launch-feed p{color:#c1b4cc}.launch-feed .winter-launch__play{background:#bc9ad8;border-color:#bc9ad8;color:#21152c}.winter-launch .launch-queue-error{color:#f3a5ae}.winter-launch button:disabled{opacity:.6;cursor:wait}
</style>
