<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { api } from '@/services/core/api.js'

const auth = useAuthStore()
const isHelper = computed(() => auth.user?.role === 'helper')
const labels = { ban: 'Бан', mute: 'Мут', kick: 'Кик', rankban: 'Ранкбан', ticketban: 'Тикетбан' }
const statuses = { active: 'Действует', expired: 'Завершено', lifted: 'Снято' }
const draft = reactive({ target: '', type: isHelper.value ? 'mute' : 'ban', reason: '', duration: '', evidence_url: '' })
const filter = reactive({ player: '', status: 'active' })
const appliedFilter = ref({ ...filter })
const rows = ref([])
const next = ref(null)
const busy = ref(false)
const loading = ref(false)
const error = ref('')
const notice = ref('')
const lifting = ref(null)
const liftReason = ref('')
const pendingKeys = new Map()

function mutation(path, body) {
  const identity = JSON.stringify([path, body])
  const key = pendingKeys.get(identity) ?? crypto.randomUUID()
  pendingKeys.set(identity, key)
  return api.post(path, body, { headers: { 'Idempotency-Key': key } }).then(result => {
    pendingKeys.delete(identity)
    return result
  })
}

async function load(more = false) {
  if (loading.value) return
  loading.value = true
  error.value = ''
  if (!more) appliedFilter.value = { ...filter }
  try {
    const data = await api.get('/admin/punishments', {
      params: { ...appliedFilter.value, limit: 30, after_id: more ? next.value : 0 },
    })
    rows.value = more ? [...rows.value, ...data.punishments] : data.punishments
    next.value = data.next_after_id
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

async function issue() {
  if (busy.value) return
  busy.value = true
  error.value = notice.value = ''
  const body = { target: draft.target.trim(), type: draft.type, reason: draft.reason.trim(), evidence_url: draft.evidence_url.trim() || null }
  if (draft.type !== 'kick') body.duration_seconds = draft.duration === '' ? null : Number(draft.duration) * 60
  try {
    const { punishment } = await mutation('/admin/punishments', body)
    notice.value = `Наказание №${punishment.id} выдано`
    draft.reason = draft.evidence_url = ''
    await load()
  } catch (e) {
    error.value = e.message
  } finally {
    busy.value = false
  }
}

async function lift() {
  if (busy.value || !lifting.value) return
  busy.value = true
  error.value = notice.value = ''
  try {
    const id = lifting.value.id
    await mutation(`/admin/punishments/${id}/lift`, { reason: liftReason.value.trim() })
    lifting.value = null
    notice.value = `Наказание №${id} снято`
    await load()
  } catch (e) {
    error.value = e.message
  } finally {
    busy.value = false
  }
}

function date(value) {
  return new Date(value).toLocaleString('ru-RU', { dateStyle: 'medium', timeStyle: 'short' })
}

onMounted(load)
</script>

<template>
  <section class="kit-card punish-admin">
    <h2>Наказания</h2>
    <p v-if="error" role="alert" class="punish-admin__error">{{ error }}</p>
    <p v-if="notice" role="status">{{ notice }}</p>
    <form class="punish-admin__form" @submit.prevent="issue">
      <label>Игрок<input v-model="draft.target" class="kit-input" required maxlength="64" placeholder="Ник сайта или Minecraft"></label>
      <label>Вид<select v-model="draft.type" class="kit-select"><option v-for="(label, value) in (isHelper ? { mute: labels.mute } : labels)" :key="value" :value="value">{{ label }}</option></select></label>
      <label v-if="draft.type !== 'kick'">Срок в минутах<input v-model="draft.duration" class="kit-input" type="number" min="1" max="35791394" placeholder="Бессрочно"></label>
      <label class="punish-admin__full">Причина<textarea v-model="draft.reason" class="kit-input" rows="2" required maxlength="1000"></textarea></label>
      <label class="punish-admin__full">Ссылка на доказательства<input v-model="draft.evidence_url" class="kit-input" type="url" maxlength="2048"></label>
      <button class="kit-btn kit-btn--danger" :disabled="busy">Выдать</button>
    </form>

    <h3>История</h3>
    <form class="punish-admin__filters" @submit.prevent="load()">
      <label>Игрок<input v-model.trim="filter.player" class="kit-input" maxlength="64"></label>
      <label>Статус<select v-model="filter.status" class="kit-select"><option value="">Любой</option><option v-for="(label, value) in statuses" :key="value" :value="value">{{ label }}</option></select></label>
      <button class="kit-btn" :disabled="loading">Показать</button>
    </form>
    <p v-if="loading && !rows.length" role="status">Загрузка…</p>
    <p v-else-if="!rows.length">Записей пока нет.</p>
    <ul v-else class="punish-admin__list">
      <li v-for="item in rows" :key="item.id">
        <div>
          <strong>{{ item.target.username }} · {{ labels[item.type] }}</strong>
          <p>{{ item.reason }}</p>
          <small>{{ statuses[item.status] }} · {{ date(item.created_at) }} · {{ item.issued_by.username }}<template v-if="item.status === 'active'"> · {{ item.expires_at ? 'До ' + date(item.expires_at) : 'Бессрочно' }}</template></small>
        </div>
        <button v-if="item.status === 'active' && (!isHelper || item.type === 'mute') && lifting?.id !== item.id" type="button" class="kit-btn" @click="lifting = item; liftReason = ''">Снять</button>
        <form v-if="lifting?.id === item.id" class="punish-admin__filters" @submit.prevent="lift">
          <label>Причина снятия<input v-model="liftReason" class="kit-input" required maxlength="1000"></label>
          <button type="submit" class="kit-btn kit-btn--danger" :disabled="busy">Подтвердить</button>
          <button type="button" class="kit-btn" :disabled="busy" @click="lifting = null">Отмена</button>
        </form>
      </li>
    </ul>
    <button v-if="next" type="button" class="kit-btn" :disabled="loading" @click="load(true)">Следующие записи</button>
  </section>
</template>

<style scoped src="./AdminPunishments.css"></style>
