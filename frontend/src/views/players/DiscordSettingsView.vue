<script setup>
import { onMounted, ref } from 'vue'
import { api } from '@/services/core/api.js'

const account = ref(null)
const code = ref('')
const busy = ref(false)
const error = ref('')
const status = ref('')

async function load() {
  error.value = ''
  try {
    account.value = await api.get('/settings/discord')
  } catch (failure) {
    error.value = failure.data?.error?.message || failure.message
  }
}

async function changeLink() {
  if (busy.value || !account.value) return
  const wasLinked = account.value.linked
  busy.value = true
  error.value = ''
  status.value = ''
  try {
    if (wasLinked) {
      await api.delete('/settings/discord/link')
    } else {
      await api.post('/settings/discord/link', { code: code.value })
      code.value = ''
    }
    await load()
    status.value = wasLinked ? 'Discord отвязан.' : 'Discord привязан.'
  } catch (failure) {
    error.value = failure.data?.error?.message || failure.message
  } finally {
    busy.value = false
  }
}

function localDate(isoDate) {
  return new Intl.DateTimeFormat('ru', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(isoDate))
}

onMounted(load)
</script>

<template>
  <main class="discord-settings">
    <RouterLink class="discord-settings__back" :to="{ name: 'profile' }">Мой профиль</RouterLink>
    <h1>Привязка Discord</h1>
    <form v-if="account" @submit.prevent="changeLink">
      <template v-if="account.linked">
        <p>Привязан аккаунт <strong>{{ account.discord_username }}</strong>.</p>
        <p>После отвязки другой Discord можно привязать через 7 дней.</p>
        <button class="btn btn-secondary" type="submit" :disabled="busy">Отвязать Discord</button>
      </template>
      <template v-else>
        <p>Введи в Discord команду <code>/link</code> и вставь полученный код. Он действует 10 минут.</p>
        <p v-if="account.relink_at">Другой Discord можно привязать с {{ localDate(account.relink_at) }}.</p>
        <label for="discord-link-code">Код из Discord</label>
        <input
          id="discord-link-code"
          v-model.trim="code"
          type="text"
          autocomplete="off"
          autocapitalize="characters"
          :spellcheck="false"
          maxlength="8"
          pattern="[A-Za-z0-9]{8}"
          required
          :disabled="busy"
        >
        <button class="btn btn-primary" type="submit" :disabled="busy">Привязать Discord</button>
      </template>
    </form>
    <p v-else-if="!error" role="status">Загружаем настройки…</p>
    <p v-if="error" class="discord-settings__error" role="alert">{{ error }}</p>
    <p v-if="status" role="status">{{ status }}</p>
  </main>
</template>

<style scoped src="./DiscordSettingsView.css"></style>
