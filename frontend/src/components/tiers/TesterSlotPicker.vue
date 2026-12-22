<script setup>
import { computed, ref, watch } from 'vue'

const props = defineProps({
  testers: { type: Array, default: () => [] },
  selectedId: { type: Number, default: null },
})
const emit = defineEmits(['select'])
const testerId = ref(null)
const day = ref('')
const dateKey = (value) => new Date(value).toLocaleDateString('sv-SE', { timeZone: 'Europe/Moscow' })
const time = (value) => new Date(value).toLocaleTimeString('ru-RU', { timeZone: 'Europe/Moscow', hour: '2-digit', minute: '2-digit' })
const date = (value) => new Date(value).toLocaleDateString('ru-RU', { timeZone: 'Europe/Moscow', weekday: 'short', day: 'numeric', month: 'long' })
const group = computed(() => props.testers.find(item => item.tester.id === testerId.value))
const days = computed(() => {
  const values = new Map()
  for (const slot of group.value?.slots ?? []) values.set(dateKey(slot.starts_at), slot.starts_at)
  return [...values].sort(([a], [b]) => a.localeCompare(b))
})
const slots = computed(() => (group.value?.slots ?? [])
  .filter(slot => dateKey(slot.starts_at) === day.value)
  .sort((a, b) => new Date(a.starts_at) - new Date(b.starts_at)))
const selected = computed(() => {
  for (const item of props.testers) {
    const slot = item.slots.find(slot => slot.id === props.selectedId)
    if (slot) return { slot, tester: item.tester }
  }
  return null
})
watch(() => props.testers, () => {
  if (!props.testers.some(item => item.tester.id === testerId.value))
    testerId.value = props.testers[0]?.tester.id ?? null
}, { immediate: true })
watch(days, (values) => {
  if (!values.some(([key]) => key === day.value)) day.value = values[0]?.[0] ?? ''
}, { immediate: true })
</script>

<template>
  <section class="tester-time" aria-label="Выбор времени теста">
    <div class="tester-time__filters">
      <label class="tester-time__filter">
        <span>Тестер</span>
        <select v-if="testers.length > 1" v-model="testerId" aria-label="Выбрать тестера">
          <option v-for="item in testers" :key="item.tester.id" :value="item.tester.id">{{ item.tester.username }}</option>
        </select>
        <span v-else class="tester-time__name">{{ group?.tester.username }}</span>
      </label>
      <label class="tester-time__filter">
        <span>День · МСК</span>
        <select v-model="day" aria-label="Выбрать день">
          <option v-for="[key, value] in days" :key="key" :value="key">{{ date(value) }}</option>
        </select>
      </label>
    </div>

    <div class="tester-time__slots" role="group" aria-label="Свободные интервалы">
      <button v-for="slot in slots" :key="slot.id" type="button" class="tester-time__slot"
        :class="{ 'is-selected': selectedId === slot.id }" :aria-pressed="selectedId === slot.id"
        @click="emit('select', slot)">
        <span>{{ time(slot.starts_at) }}–{{ time(slot.ends_at) }}</span>
        <svg v-if="selectedId === slot.id" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><path d="m5 12 4 4L19 6" /></svg>
      </button>
    </div>

    <div v-if="selected" class="tester-time__selected" aria-live="polite">
      <p><strong>{{ selected.tester.username }}</strong> · {{ date(selected.slot.starts_at) }}<br>{{ time(selected.slot.starts_at) }}–{{ time(selected.slot.ends_at) }} МСК</p>
      <button type="button" @click="emit('select', null)">Убрать</button>
    </div>
    <p v-else class="tester-time__hint">Выберите удобный интервал. Время указано по Москве.</p>
  </section>
</template>

<style scoped>
@import './TesterSlotPicker.css';
</style>
