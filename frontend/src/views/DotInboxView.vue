<script setup>
import { onMounted, ref } from 'vue'
import { api } from '@/services/core/api.js'

const messages = ref([])
const body = ref('')
const error = ref('')
const busy = ref(false)
const ready = ref(false)

async function refresh() {
  error.value = ''
  try {
    messages.value = (await api.get('/dot-inbox')).messages
    ready.value = true
  } catch (e) {
    if (e?.status === 404 || e?.status === 401) {
      ready.value = false
      messages.value = []
      body.value = ''
    }
    error.value = e?.status === 404 || e?.status === 401
      ? 'Этот канал доступен только владельцу.'
      : 'Не удалось загрузить сообщения.'
  }
}

async function send() {
  const text = body.value.trim()
  if (!text || busy.value || !ready.value) return
  busy.value = true
  try {
    await api.post('/dot-inbox', { body: text })
    body.value = ''
    await refresh()
  } catch {
    error.value = 'Не удалось отправить сообщение.'
  } finally {
    busy.value = false
  }
}

onMounted(refresh)
</script>

<template>
  <main class="dot-inbox">
    <h1>Связь с Оксаной</h1>
    <p>Закрытый канал. Ответ может прийти не сразу.</p>
    <button type="button" class="dot-inbox__button" :disabled="busy" @click="refresh">Обновить</button>
    <p v-if="error" role="alert">{{ error }}</p>
    <ol class="dot-inbox__messages" aria-label="Последние сообщения">
      <li v-for="message in messages" :key="message.id">
        <strong>{{ message.sender === 'dot' ? 'Оксана' : 'Ты' }}</strong>
        <p>{{ message.body }}</p>
      </li>
    </ol>
    <form v-if="ready" class="dot-inbox__form" @submit.prevent="send">
      <label for="dot-message">Сообщение</label>
      <textarea id="dot-message" v-model="body" maxlength="4000" rows="4" :disabled="busy"></textarea>
      <button class="dot-inbox__button" type="submit" :disabled="busy || !body.trim()">Отправить</button>
    </form>
  </main>
</template>

<style scoped src="./DotInboxView.css"></style>
