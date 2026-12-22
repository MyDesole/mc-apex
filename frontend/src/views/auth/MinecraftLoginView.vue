<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/core/auth.js'
import { api } from '@/services/core/api.js'

const auth = useAuthStore(), route = useRoute()
const token = ref(''), request = ref(null), checked = ref(false), busy = ref(false), loading = ref(false), done = ref(false), error = ref('')
const storageKey = 'apex.minecraft-login.pending'
const loggedIn = computed(() => Boolean(auth.user))
let generation = 0
function remember() { try { sessionStorage.setItem(storageKey, token.value) } catch { /* Link remains usable on this page. */ } }
function forget() { try { sessionStorage.removeItem(storageKey) } catch { /* Optional storage. */ } }
async function load() {
  const current = ++generation
  request.value = null; checked.value = false; error.value = ''; done.value = false
  if (!loggedIn.value || !token.value) return
  loading.value = true
  try {
    const data = await api.post('/minecraft/browser-login', { token: token.value })
    if (current === generation) request.value = data
  } catch (e) { if (current === generation) error.value = e.message || 'Не удалось проверить ссылку.' }
  finally { if (current === generation) loading.value = false }
}
async function approve() {
  if (!checked.value || busy.value || !request.value) return
  const account = auth.user?.id, current = generation
  busy.value = true; error.value = ''
  try {
    await api.post('/minecraft/browser-login/approve', { token: token.value, code: request.value.code })
    if (account === auth.user?.id && current === generation) { done.value = true; forget() }
  } catch (e) { if (current === generation) error.value = e.message || 'Не удалось подтвердить вход.' }
  finally { busy.value = false }
}
onMounted(() => {
  const incoming = route.hash.slice(1)
  if (/^[a-f0-9]{64}$/.test(incoming)) {
    token.value = incoming; remember()
    window.history.replaceState(window.history.state, '', window.location.pathname + window.location.search)
  } else {
    try { token.value = sessionStorage.getItem(storageKey) || '' } catch { /* Start again from Minecraft if storage is unavailable. */ }
  }
  if (!/^[a-f0-9]{64}$/.test(token.value)) { token.value = ''; error.value = 'Открой ссылку из чата Minecraft, чтобы подтвердить вход.' }
  void load()
})
watch(() => auth.user?.id, load)
</script>

<template>
  <main class="minecraft-login">
    <h1>Вход на сервер</h1>
    <p v-if="done" class="minecraft-login__success" role="status">Вход подтверждён. Вернись в Minecraft — сервер пустит тебя автоматически.</p>
    <template v-else>
      <p v-if="!token">Открой ссылку из чата Minecraft. Она действует 5 минут.</p>
      <template v-else-if="!loggedIn">
        <p>Войди в аккаунт APEX, к которому привязан твой Minecraft-ник, затем подтверди вход.</p>
        <RouterLink class="minecraft-login__button" :to="{ name: 'login', query: { redirect: '/minecraft-login' } }" @click="remember">Войти на сайт</RouterLink>
      </template>
      <p v-else-if="loading" role="status">Проверяем запрос…</p>
      <form v-else-if="request" @submit.prevent="approve">
        <dl><div><dt>Ник в игре</dt><dd>{{ request.nickname }}</dd></div><div><dt>IP входа</dt><dd>{{ request.ip }}</dd></div><div><dt>Код из Minecraft</dt><dd class="minecraft-login__code">{{ request.code }}</dd></div></dl>
        <p>Сверь код с сообщением в игре. Подтверждай только свой вход, если сейчас заходишь на сервер.</p>
        <label><input v-model="checked" type="checkbox" required :disabled="busy"> Я захожу на сервер, код совпадает</label>
        <button class="minecraft-login__button" type="submit" :disabled="busy || !checked">{{ busy ? 'Подтверждаем…' : 'Подтвердить вход' }}</button>
        <p class="minecraft-login__note">Вход запомнится на 5 дней для этого IP. С другого адреса понадобится новое подтверждение.</p>
      </form>
      <p v-if="error" class="minecraft-login__error" role="alert">{{ error }}</p>
    </template>
  </main>
</template>
<style scoped>
.minecraft-login{width:min(480px,calc(100% - 32px));margin:48px auto 80px;padding:24px;border:1px solid var(--border);border-radius:8px;background:var(--bg-card);color:var(--text)}.minecraft-login h1{margin:0 0 20px;font-size:24px}.minecraft-login p{font-size:14px;line-height:1.6;margin:0 0 20px;color:var(--text-dim)}.minecraft-login dl{margin:0 0 24px}.minecraft-login dl>div{display:flex;justify-content:space-between;align-items:center;gap:16px;margin:12px 0}.minecraft-login dt{font-size:13px;color:var(--text-muted)}.minecraft-login dd{margin:0;font-size:14px;overflow-wrap:anywhere;min-width:0}.minecraft-login .minecraft-login__code{font-size:26px;font-variant-numeric:tabular-nums;letter-spacing:3px;font-weight:700;color:var(--accent-light)}.minecraft-login label{display:flex;align-items:center;gap:10px;font-size:14px;margin-bottom:20px;line-height:1.5}.minecraft-login input{accent-color:var(--accent);flex-shrink:0}.minecraft-login__button{display:inline-block;padding:11px 16px;font:inherit;font-size:14px;font-weight:600;background:var(--accent);color:#fff;border:0;border-radius:6px;cursor:pointer;text-decoration:none}.minecraft-login__button:disabled{opacity:.5;cursor:default}.minecraft-login :is(button,a,input):focus-visible{outline:2px solid var(--accent-light);outline-offset:3px}.minecraft-login .minecraft-login__note{font-size:12px;margin:16px 0 0}.minecraft-login .minecraft-login__error{margin:16px 0 0;color:#f5a6ac}.minecraft-login .minecraft-login__success{color:var(--text);margin:0}@media(max-width:420px){.minecraft-login{padding:20px;margin-top:24px}.minecraft-login h1{font-size:22px}}
</style>
