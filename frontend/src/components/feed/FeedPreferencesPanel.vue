<script setup>
import { ref, watch } from 'vue'
import { feedApi } from '@/services/feed/feed.js'
import { useAuthStore } from '@/stores/core/auth.js'
const auth = useAuthStore(), opened = ref(false), hidden = ref([]), loading = ref(false), busy = ref(null), error = ref('')
let revision = 0
watch(() => auth.user?.id, () => { revision++; opened.value = false; hidden.value = []; loading.value = false; busy.value = null; error.value = '' })
async function toggle() {
  opened.value = !opened.value
  if (!opened.value) return
  const ticket = ++revision
  loading.value = true; error.value = ''
  try { const data = await feedApi.preferences(); if (ticket === revision) hidden.value = data.hidden }
  catch (e) { if (ticket === revision) error.value = e.message }
  finally { if (ticket === revision) loading.value = false }
}
async function restore(row) {
  if (busy.value) return
  const ticket = revision
  busy.value = `${row.kind}:${row.target_id}`; error.value = ''
  try {
    await feedApi.preference(row.kind, row.target_id, false)
    if (ticket !== revision) return
    hidden.value = hidden.value.filter(item => item !== row)
    window.dispatchEvent(new CustomEvent('apex:feed-preference', { detail: { ...row, enabled: false } }))
  } catch (e) { if (ticket === revision) error.value = e.message }
  finally { if (ticket === revision) busy.value = null }
}
</script>
<template>
  <div v-if="auth.user" class="feed-preferences">
    <button type="button" class="feed-preferences__toggle" :aria-expanded="opened" @click="toggle">Скрытые авторы</button>
    <section v-if="opened" aria-label="Скрытые авторы" class="feed-preferences__panel">
      <p v-if="loading" role="status">Загрузка…</p><p v-else-if="!hidden.length">Ты пока никого не скрывал.</p>
      <ul v-else><li v-for="row in hidden" :key="`${row.kind}:${row.target_id}`"><span>{{ row.name }}<small>{{ row.kind === 'hide_clan' ? 'Клан' : 'Игрок' }}</small></span><button type="button" :disabled="!!busy" @click="restore(row)">Вернуть в ленту</button></li></ul>
      <p v-if="error" role="alert">{{ error }}</p>
    </section>
  </div>
</template>
<style scoped>
.feed-preferences{margin:0 0 16px}.feed-preferences__toggle{border:0;background:transparent;padding:4px 0;color:#96909f;font:inherit;font-size:12px;cursor:pointer}.feed-preferences__panel{margin-top:8px;padding:14px 18px;border:1px solid #302936;border-radius:10px;background:#15121a;font-size:13px;color:#b5acbf}.feed-preferences__panel p{margin:0}.feed-preferences ul{list-style:none;padding:0;margin:0}.feed-preferences li{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:8px 0}.feed-preferences small{display:block;color:#82798f;font-size:11px;margin-top:3px}.feed-preferences li button{border:1px solid #493957;border-radius:6px;padding:7px 10px;background:transparent;color:#cebddf;font:inherit;cursor:pointer}.feed-preferences button:focus-visible{outline:2px solid #bba1dd;outline-offset:3px}
</style>
