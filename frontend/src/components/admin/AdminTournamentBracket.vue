<script setup>
import { computed } from 'vue'
import { avatarLetter } from '@/utils/playerStyling.js'

const props = defineProps({
  matches: { type: Array, default: () => [] },
  tournamentType: { type: String, default: 'solo' }, // solo / clan
  // В админке матч с двумя участниками кликабелен — открывает ввод результата
  editable: { type: Boolean, default: false },
  selectedId: { type: Number, default: null },
})

const emit = defineEmits(['pick'])

function canPick(match) {
  return props.editable && !match.is_bye && match.participant1 && match.participant2
}

function pick(match) {
  if (canPick(match)) emit('pick', match)
}

const rounds = computed(() => {
  const grouped = {}
  props.matches.forEach(m => {
    if (!grouped[m.round]) grouped[m.round] = []
    grouped[m.round].push(m)
  })

  Object.keys(grouped).forEach(r => {
    grouped[r].sort((a, b) => a.position - b.position)
  })

  return grouped
})

const roundNumbers = computed(() =>
    Object.keys(rounds.value).map(Number).sort((a, b) => a - b)
)

const maxRound = computed(() =>
    roundNumbers.value[roundNumbers.value.length - 1] ?? 0
)

function roundName(round) {
  const left = maxRound.value - round
  if (left === 0) return 'Финал'
  if (left === 1) return 'Полуфинал'
  if (left === 2) return 'Четвертьфинал'
  if (left === 3) return '1/8 финала'
  return `Раунд ${round}`
}

function displayName(participant) {
  if (!participant) return 'Уточняется'
  if (participant.user) return participant.user.username
  if (participant.clan) return `[${participant.clan.tag}] ${participant.clan.name}`
  return '—'
}

/**
 * Первая буква участника: у игрока — из ника, у клана — из тега.
 *
 * Имя игрока разбирает общий avatarLetter, чтобы поведение совпадало
 * с остальными карточками.
 */
function participantLetter(participant) {
  if (!participant) return '?'

  if (participant.user) return avatarLetter(participant.user.username)
  if (participant.clan) return avatarLetter(participant.clan.tag)

  return '?'
}

function avatarBg(participant) {
  if (participant?.clan?.banner_color) return participant.clan.banner_color
  return undefined
}

function isWinner(match, slot) {
  if (!match.winner_id) return false
  if (slot === 1) return match.winner_id === match.participant1_id
  return match.winner_id === match.participant2_id
}

function slotHasScore(match, slot) {
  return slot === 1 ? match.score1 !== null : match.score2 !== null
}

function slotScore(match, slot) {
  return slot === 1 ? match.score1 : match.score2
}
</script>

<template>
  <div v-if="!matches.length" class="bracket-empty">
    <div class="bracket-empty__title">Сетка ещё не сформирована</div>
    <div class="bracket-empty__hint">
      Ждём окончания регистрации и жеребьёвки
    </div>
  </div>

  <div v-else class="bracket-wrap">
    <div class="bracket">
      <div
          v-for="r in roundNumbers"
          :key="r"
          class="round"
      >
        <!-- Заголовок раунда -->
        <header class="round-head">
          <div class="round-head__title">{{ roundName(r) }}</div>
        </header>

        <!-- Матчи раунда -->
        <div class="round-matches">
          <article
              v-for="m in rounds[r]"
              :key="m.id"
              class="match"
              :class="[
                            `match--${m.status}`,
                            {
                                'match--pickable': canPick(m),
                                'match--selected': selectedId === m.id,
                            }
                        ]"
              :role="canPick(m) ? 'button' : undefined"
              :tabindex="canPick(m) ? 0 : undefined"
              @click="pick(m)"
              @keydown.enter="pick(m)"
          >
            <div
                v-for="(participant, index) in [m.participant1, m.participant2]"
                :key="index"
                class="slot"
                :class="{
                  'slot--empty': !participant,
                  'slot--winner': isWinner(m, index + 1),
                }"
            >
              <div class="slot__avatar" :style="{ background: avatarBg(participant) }" aria-hidden="true">
                <img
                    v-if="participant?.user?.avatar_url || participant?.clan?.avatar_url"
                    :src="participant.user?.avatar_url || participant.clan?.avatar_url"
                    class="slot__avatar-img"
                    alt=""
                />
                <template v-else>{{ participantLetter(participant) }}</template>
              </div>

              <div class="slot__name" :title="displayName(participant)">
                {{ displayName(participant) }}
              </div>

              <div class="slot__score" :class="{ 'slot__score--empty': !slotHasScore(m, index + 1) }">
                {{ slotHasScore(m, index + 1) ? slotScore(m, index + 1) : '—' }}
              </div>
            </div>

            <div v-if="m.status === 'live'" class="match__status match__status--live">
              Идёт матч
            </div>

            <!-- Подпись статуса -->
            <div v-else-if="m.is_bye" class="match__status match__status--pending">
              Пропуск — без соперника
            </div>

            <div v-else-if="m.status === 'completed'" class="match__status">
              Завершён
            </div>

            <div v-else-if="canPick(m)" class="match__status match__status--action">
              Ввести результат
            </div>

            <div v-else-if="m.status === 'cancelled'" class="match__status match__status--cancelled">
              Отменён
            </div>

            <div v-else-if="m.status === 'pending' && (!m.participant1 || !m.participant2)" class="match__status match__status--pending">
              Ждём участников
            </div>
          </article>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
@import "@/components/admin/AdminTournamentBracket.css";

.match--pickable {
  cursor: pointer;
}

.match--pickable:hover {
  border-color: var(--accent);
}

.match--selected {
  border-color: var(--accent);
  box-shadow: 0 0 0 2px var(--accent-soft);
}

.match__status--action {
  color: var(--accent-light);
}
</style>
