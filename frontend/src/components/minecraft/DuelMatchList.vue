<script setup>
import { nextTick, ref } from 'vue'
import { RouterLink } from 'vue-router'
import PlayerHead from '@/components/players/PlayerHead.vue'

const props = defineProps({
  matches: { type: Array, required: true },
  player: { type: Object, default: null },
  kits: { type: Array, required: true },
})

const dialog = ref(null)
const selected = ref(null)
const shortDate = new Intl.DateTimeFormat('ru-RU', {
  timeZone: 'Europe/Moscow', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit',
})
const fullDate = new Intl.DateTimeFormat('ru-RU', {
  timeZone: 'Europe/Moscow', dateStyle: 'long', timeStyle: 'short',
})

function kitTitle(kit) {
  return props.kits.find(name => name.toLowerCase() === kit.toLowerCase()) ?? kit
}

function participants(match) {
  if (props.player) {
    return [
      { name: props.player.minecraft_username || props.player.username, id: props.player.id, won: match.won },
      { name: match.opponent, id: match.opponent_user_id, won: !match.won },
    ]
  }

  return [
    { name: match.winner, id: match.winner_user_id, won: true },
    { name: match.loser, id: match.loser_user_id, won: false },
  ]
}

function skinPlayer(player) {
  return { id: player.id, username: player.name, minecraft_username: player.id ? player.name : null }
}

function duration(seconds) {
  if (!Number.isFinite(seconds) || seconds <= 0) return 'Нет данных'
  const minutes = Math.floor(seconds / 60)
  return minutes ? `${minutes} мин ${seconds % 60} сек` : `${seconds} сек`
}

async function openMatch(match) {
  selected.value = { ...match, players: participants(match) }
  await nextTick()
  if (selected.value && dialog.value && !dialog.value.open) dialog.value.showModal()
}

function closeMatch() {
  dialog.value?.close()
  selected.value = null
}
</script>

<template>
  <ul class="duel-match-list">
    <li v-for="match in matches" :key="match.id">
      <button class="duel-match-row" type="button" aria-haspopup="dialog" @click="openMatch(match)">
        <span v-for="(player, index) in participants(match)" :key="index" class="duel-match-row__player"
          :class="index === 0 ? 'duel-match-row__player--first' : 'duel-match-row__player--second'">
          <PlayerHead :user="skinPlayer(player)" :size="30" lazy aria-hidden="true">
            <template #placeholder><span class="duel-match-head-placeholder"></span></template>
          </PlayerHead>
          <span class="duel-match-row__identity">
            <strong>{{ player.name }}</strong>
            <small :class="player.won ? 'duel-match-won' : 'duel-match-lost'">{{ player.won ? 'Победа' : 'Поражение' }}</small>
          </span>
        </span>
        <span class="duel-match-row__meta">
          <strong>{{ kitTitle(match.kit) }}</strong>
          <time v-if="match.played_at" :datetime="match.played_at">{{ shortDate.format(new Date(match.played_at)) }}</time>
        </span>
        <span class="duel-match-row__arrow" aria-hidden="true">›</span>
      </button>
    </li>
  </ul>

  <Teleport to="body">
    <dialog ref="dialog" class="duel-match-dialog" aria-labelledby="duel-match-title"
      @click.self="closeMatch" @cancel.prevent="closeMatch">
      <div v-if="selected" class="duel-match-detail">
        <header class="duel-match-detail__header">
          <h2 id="duel-match-title">{{ kitTitle(selected.kit) }}</h2>
          <button type="button" aria-label="Закрыть детали матча" autofocus @click="closeMatch">×</button>
        </header>
        <div class="duel-match-detail__players">
          <div v-for="(player, index) in selected.players" :key="index" class="duel-match-detail__player">
            <PlayerHead :user="skinPlayer(player)" :size="48" aria-hidden="true">
              <template #placeholder><span class="duel-match-head-placeholder"></span></template>
            </PlayerHead>
            <strong>{{ player.name }}</strong>
            <span :class="player.won ? 'duel-match-won' : 'duel-match-lost'">{{ player.won ? 'Победитель' : 'Поражение' }}</span>
            <RouterLink v-if="player.id && String(player.id) !== String(props.player?.id)"
              :to="`/duels/${player.id}`" @click="closeMatch">История игрока</RouterLink>
          </div>
        </div>
        <dl class="duel-match-detail__facts">
          <div><dt>Тип матча</dt><dd>{{ selected.ranked ? 'Рейтинговый' : 'Обычный' }}</dd></div>
          <div><dt>Длительность</dt><dd>{{ duration(selected.duration_seconds) }}</dd></div>
          <div v-if="selected.played_at">
            <dt>Дата и время · МСК</dt>
            <dd><time :datetime="selected.played_at">{{ fullDate.format(new Date(selected.played_at)) }}</time></dd>
          </div>
        </dl>
      </div>
    </dialog>
  </Teleport>
</template>

<style src="./DuelMatchList.css"></style>
