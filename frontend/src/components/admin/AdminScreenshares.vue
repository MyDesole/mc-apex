<script setup>
import { onMounted, ref } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { api } from '@/services/core/api.js'

const auth = useAuthStore()
const checks = ref([])
const current = ref(null)
const messages = ref([])
const error = ref('')
const loading = ref(false)
const statuses = { requested: 'В очереди', claimed: 'Идёт проверка', finished: 'Завершена', expired: 'Истекла' }
const results = { clean: 'Чист', cheats: 'Читы', refuse: 'Отказ' }

async function load() {
  loading.value = true
  error.value = ''
  try {
    checks.value = (await api.get('/admin/screenshares')).checks
  } catch (failure) {
    error.value = failure.message
  } finally {
    loading.value = false
  }
}

async function select(check) {
  error.value = ''
  current.value = null
  messages.value = []
  try {
    const data = await api.get('/admin/screenshares/' + check.id)
    current.value = data.check
    messages.value = data.messages
  } catch (failure) {
    error.value = failure.message
  }
}

onMounted(load)
</script>

<template>
  <div class="screenshares">
    <button class="kit-btn" type="button" :disabled="loading" @click="load">Обновить</button>
    <p v-if="error" role="alert">{{ error }}</p>
    <p v-if="!loading && !checks.length" class="kit-muted">Проверок нет.</p>
    <ul class="screenshares__list">
      <li v-for="check in checks" :key="check.id">
        <button class="kit-btn" type="button" :disabled="auth.user?.role !== 'admin' && check.checker?.user_id !== auth.user?.id" @click="select(check)">
          №{{ check.id }} · {{ check.suspect.username }} · {{ statuses[check.status] }}
          <span v-if="check.checker"> · {{ check.checker.username }}</span>
        </button>
      </li>
    </ul>
    <section v-if="current" class="screenshares__detail">
      <h3>Проверка №{{ current.id }} · {{ current.suspect.username }}</h3>
      <p>{{ current.reason }}</p>
      <p>{{ statuses[current.status] }}<template v-if="current.result"> · {{ results[current.result] }}</template></p>
      <p v-if="current.comment">{{ current.comment }}</p>
      <p v-if="!messages.length" class="kit-muted">Сохранённых сообщений нет.</p>
      <ol class="screenshares__messages">
        <li v-for="message in messages" :key="message.id">
          <strong>{{ message.from === 'checker' ? 'Проверяющий' : 'Игрок' }}</strong>
          <p>{{ message.text }}</p>
        </li>
      </ol>
    </section>
  </div>
</template>

<style scoped>
.screenshares { display: grid; gap: 12px; }
.screenshares__list, .screenshares__messages { display: grid; gap: 8px; padding: 0; list-style: none; }
.screenshares__messages p { white-space: pre-wrap; overflow-wrap: anywhere; }
.screenshares__detail { padding: 16px; border: 1px solid var(--border, #ffffff20); border-radius: 12px; }
</style>
