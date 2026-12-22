<script setup>
import { computed, ref, useTemplateRef, watch } from 'vue'
import { useTierTestFeedback } from '@/composables/tiers/useTierTestFeedback.js'
import { useAuthStore } from '@/stores/core/auth.js'
import { tierTestsApi } from '@/services/tiers/tierTests.js'

import TierTestForm from './TierTestForm.vue'
import BridgeRankingHint from '@/components/bridge/BridgeRankingHint.vue'
import BridgeTechniqueForm from '@/components/bridge/BridgeTechniqueForm.vue'
const dialog = useTemplateRef('dialog')
const auth = useAuthStore()
const { test, saved, busy, error, canRequestTierTest, submit, dismiss } = useTierTestFeedback(dialog)
const rating = ref(0)
const comment = ref('')
const nextForm = ref(null)
const activeTest = ref(null)
const opening = ref(false)
const nextMode = ref('bedwars')
const modeName = computed(() => test.value?.mode === 'bedwars' ? 'BedWars' : 'PvP')
const nextModeName = computed(() => test.value?.mode === 'bedwars' ? 'PvP' : 'BedWars')
const ratingLabels = ['Очень плохо', 'Плохо', 'Нормально', 'Хорошо', 'Отлично']
watch(() => test.value?.id, () => { rating.value = 0; comment.value = '' })
watch(() => auth.user?.id, () => { nextForm.value = null })

async function openNext(kind) {
  if (busy.value || opening.value || (!saved.value && !rating.value)) return
  opening.value = true
  const account = auth.user?.id
  try {
    if (kind === 'tier') {
      const data = await tierTestsApi.list()
      if (auth.user?.id !== account) return
      activeTest.value = data.my_tests?.find(row => ['pending', 'in_progress'].includes(row.status)) ?? null
      nextMode.value = test.value?.mode === 'bedwars' ? 'pvp' : 'bedwars'
    }
    if (rating.value && !saved.value && !await submit(rating.value, comment.value)) return
    if (await dismiss() && auth.user?.id === account) {
      nextForm.value = kind
    }
  } catch (e) {
    if (auth.user?.id === account) error.value = e.message || 'Не удалось открыть форму. Попробуй ещё раз.'
  } finally { opening.value = false }
}
</script>

<template>
  <Teleport to="body">
    <dialog ref="dialog" class="test-feedback" aria-labelledby="test-feedback-title" @cancel.prevent="dismiss">
      <template v-if="test">
        <header class="test-feedback__header">
          <h2 id="test-feedback-title">Спасибо за прохождение тир-теста!</h2>
          <p>Тест по {{ modeName }} завершён<span v-if="test.result_tier">. Твой результат: {{ test.result_tier }}</span>.</p>
        </header>
        <form v-if="!saved" @submit.prevent="submit(rating, comment)">
          <fieldset :disabled="busy || opening">
            <legend>Как прошёл тест у {{ test.tester?.username || 'тестера' }}?</legend>
            <p class="test-feedback__hint">Выбери от 1 до 5 звёзд, чтобы продолжить. Комментарий — по желанию. Отзыв увидит администрация.</p>
            <div class="test-feedback__stars">
              <label v-for="star in 5" :key="star" :class="{ 'is-selected': star <= rating }">
                <input v-model="rating" type="radio" name="tester-rating" :value="star" :aria-label="`${star} из 5 — ${ratingLabels[star - 1]}`" required>
                <svg aria-hidden="true" viewBox="0 0 24 24"><path d="m12 2.8 2.85 5.78 6.38.93-4.62 4.5 1.09 6.35L12 17.36l-5.7 3 1.09-6.35-4.62-4.5 6.38-.93Z" /></svg>
              </label>
              <span aria-live="polite">{{ rating ? ratingLabels[rating - 1] : 'Выбери оценку' }}</span>
            </div>
            <label class="test-feedback__comment" for="test-feedback-comment">Комментарий <span>(необязательно)</span></label>
            <textarea id="test-feedback-comment" v-model="comment" rows="3" maxlength="2000" placeholder="Что понравилось или что стоит улучшить?" />
            <div class="test-feedback__submit"><button type="submit" class="test-feedback__primary" :disabled="!rating || busy || opening">{{ busy ? 'Отправляем…' : 'Отправить отзыв' }}</button></div>
          </fieldset>
        </form>
        <p v-else class="test-feedback__success" role="status">Отзыв отправлен. Спасибо, что поделился!</p>
        <section class="test-feedback__next" aria-labelledby="test-feedback-next-title">
          <h3 id="test-feedback-next-title">Как подняться выше в рейтинге</h3>
          <p>Чтобы подняться выше в общем рейтинге, попробуй пройти тир-тест по {{ nextModeName }} или сдать бридж. Несданные режимы дают ноль при подсчёте среднего результата.</p>
          <BridgeRankingHint v-if="saved" />
          <div class="test-feedback__actions">
            <button v-if="canRequestTierTest" type="button" :disabled="busy || opening || (!saved && !rating)" @click="openNext('tier')">Тир-тест по {{ nextModeName }}</button>
            <button type="button" :disabled="busy || opening || (!saved && !rating)" @click="openNext('bridge')">Сдать бридж</button>
          </div>
        </section>
        <p v-if="error" class="test-feedback__error" role="alert">{{ error }}</p>
        <footer v-if="saved"><button type="button" :disabled="busy || opening" @click="dismiss">Закрыть</button></footer>
      </template>
    </dialog>
    <TierTestForm :model-value="nextForm === 'tier'" :initial-mode="nextMode" :active-test="activeTest" @update:model-value="nextForm = null" @created="auth.fetchMe()" />
    <BridgeTechniqueForm :model-value="nextForm === 'bridge'" @update:model-value="nextForm = null" @created="auth.fetchMe()" />
  </Teleport>
</template>
<style src="./TierTestFeedbackDialog.css"></style>
