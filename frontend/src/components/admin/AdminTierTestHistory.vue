<script setup>
import { onMounted, ref } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { confirm as confirmDialog } from '@/utils/dialog.js'
import { testerCabinetApi as api } from '@/services/testers/cabinet.js'

const auth = useAuthStore()
const tests = ref(null)
const assignee = ref('')
const saved = ref('')
const can = (permission) => auth.user?.staff_access?.owner || auth.user?.staff_access?.permissions.includes(permission)
const defaultDetail = () => can('tester-events') ? 'events' : can('tester-chat') ? 'messages' : 'summary'

const search = ref('')
const status = ref('')
const selected = ref(null)
const kind = ref('events')
const detail = ref(null)
const busy = ref(false)
const error = ref('')
let request = 0

const actions = {
    claimed: 'Взял заявку',
    staff_assigned: 'Назначил тестера',
    staff_released: 'Вернул заявку в очередь',
    released: 'Вернул в очередь',
    cancelled: 'Отменил тест',
    cancelled_by_player: 'Отозвал заявку',
    completed: 'Завершил тест',
    conducted_manually: 'Провёл тест вручную',
}
const states = { pending: 'В очереди', in_progress: 'В работе', completed: 'Завершён', cancelled: 'Отменён' }
const format = (value) => value ? new Date(value).toLocaleString('ru-RU') : '—'

async function fetchPage(load, assign) {
    const current = ++request
    busy.value = true
    error.value = ''
    try {
        const data = await load()
        if (current === request) assign(data)
    } catch (e) {
        if (current === request) error.value = e.message || 'Не удалось загрузить данные'
    } finally {
        if (current === request) busy.value = false
    }
}

function list(page = 1) {
    selected.value = null
    saved.value = ''
    return fetchPage(() => api.adminTests({ page, search: search.value.trim(), status: status.value }), (data) => { tests.value = data })
}

function open(test, view = defaultDetail(), page = 1) {
    if (selected.value?.id !== test.id || kind.value !== view) detail.value = null
    if (selected.value?.id !== test.id) assignee.value = ''
    selected.value = test
    kind.value = view
    if (view === 'summary') {
        request += 1
        busy.value = false
        return
    }
    return fetchPage(() => api.adminTestHistory(test.id, view, page), (data) => { detail.value = data })
}

async function assign(tester) {
    const test = selected.value
    if (!test || !await confirmDialog(tester ? 'Назначить тестера ' + tester + '?' : 'Вернуть заявку в очередь?')) return
    const id = test.id
    saved.value = ''
    await fetchPage(() => api.adminAssignTest(id, tester), () => {
        saved.value = 'Назначение обновлено.'
        test.claimer = tester ? { username: tester } : null
        test.status = tester ? 'in_progress' : 'pending'
    })
    if (saved.value) await open(test)
}

onMounted(() => list())
</script>

<template>
    <div class="history" :aria-busy="busy">
        <p v-if="saved" role="status">{{ saved }}</p>
        <p v-if="error" role="alert">{{ error }}</p>
        <template v-if="!selected">
            <form class="history-controls" @submit.prevent="list()">
                <label>Игрок или тестер <input v-model="search" maxlength="60" /></label>
                <label>Статус
                    <select v-model="status">
                        <option value="">Все</option>
                        <option v-for="(label, key) in states" :key="key" :value="key">{{ label }}</option>
                    </select>
                </label>
                <button type="submit" :disabled="busy">Найти</button>
            </form>
            <p v-if="tests && !tests.data.length">Заявок не найдено.</p>
            <ul v-if="tests" class="history-list">
                <li v-for="test in tests.data" :key="test.id">
                    <button class="history-open" type="button" @click="open(test)">
                        <strong>#{{ test.id }} · {{ test.user?.username ?? 'Игрок удалён' }}</strong>
                        <span>{{ states[test.status] ?? test.status }} · {{ test.mode }} · {{ format(test.created_at) }}</span>
                        <span v-if="test.claimer">Взял {{ test.claimer.username }} · {{ format(test.claimed_at) }}</span>
                        <span v-else-if="test.tester">Тестер: {{ test.tester.username }}</span>
                    </button>
                </li>
            </ul>
        </template>

        <template v-else>
            <div class="history-controls">
                <button type="button" @click="list(tests?.current_page ?? 1)">К заявкам</button>
                <strong>#{{ selected.id }} · {{ selected.user?.username ?? 'Игрок удалён' }}</strong>
                <button v-if="can('tester-events')" type="button" :aria-pressed="kind === 'events'" @click="open(selected, 'events')">Действия</button>
                <button v-if="can('tester-chat')" type="button" :aria-pressed="kind === 'messages'" @click="open(selected, 'messages')">Чат</button>
            </div>
            <p class="history-summary">{{ states[selected.status] ?? selected.status }} · {{ selected.mode }} · {{ format(selected.created_at) }}
                <span v-if="selected.claimer || selected.tester"> · {{ selected.claimer?.username ?? selected.tester?.username }}</span>
            </p>
            <form v-if="can('tester-assign') && ['pending', 'in_progress'].includes(selected.status) && !selected.scheduled_at"
                  class="history-controls" @submit.prevent="assign(assignee.trim())">
                <label>Ник тестера <input v-model="assignee" required maxlength="32" /></label>
                <button type="submit" :disabled="busy || !assignee.trim()">Назначить</button>
                <button v-if="selected.status === 'in_progress'" type="button" :disabled="busy" @click="assign(null)">Вернуть в очередь</button>
            </form>
            <p v-if="kind === 'events' && detail && !detail.data.length">
                Записей нет: прошлые действия показываются только если они были сохранены.
            </p>
            <p v-if="kind === 'messages' && detail && !detail.data.length">Сообщений нет.</p>
            <ul v-if="detail" class="history-list">
                <li v-for="entry in detail.data" :key="entry.id">
                    <strong>{{ entry.actor_name ?? entry.username ?? 'Пользователь удалён' }}</strong>
                    <time :datetime="entry.created_at">{{ format(entry.created_at) }}</time>
                    <div class="history-message">{{ entry.body ?? actions[entry.action] ?? entry.action }}<span v-if="entry.subject_name">: {{ entry.subject_name }}</span></div>
                </li>
            </ul>
        </template>
        <p v-if="busy" role="status">Загрузка…</p>
        <div v-if="(selected ? detail : tests)?.last_page > 1" class="history-controls">
            <button type="button" :disabled="busy || (selected ? detail : tests).current_page <= 1"
                    @click="selected ? open(selected, kind, detail.current_page - 1) : list(tests.current_page - 1)">Назад</button>
            <span>{{ (selected ? detail : tests).current_page }} / {{ (selected ? detail : tests).last_page }}</span>
            <button type="button" :disabled="busy || (selected ? detail : tests).current_page >= (selected ? detail : tests).last_page"
                    @click="selected ? open(selected, kind, detail.current_page + 1) : list(tests.current_page + 1)">Дальше</button>
        </div>
    </div>
</template>

<style scoped>
.history { display: grid; gap: .75rem; }
.history-controls { display: flex; flex-wrap: wrap; align-items: end; gap: .55rem; }
.history-controls label { display: grid; gap: .25rem; }
.history-list { display: grid; gap: .45rem; list-style: none; padding: 0; margin: 0; }
.history-list { gap: 0; border: 1px solid var(--color-border); border-radius: 8px; overflow: clip; }
.history-list li { padding: .75rem; border-bottom: 1px solid var(--color-border); }
.history-list li:last-child { border-bottom: 0; }
.history-controls button, .history-controls input, .history-controls select {
    padding: 7px 10px; border: 1px solid var(--color-border); border-radius: 6px;
    background: #1b1824; color: inherit; font: inherit; font-size: 13px;
}
.history-controls button { cursor: pointer; }
.history-controls :focus-visible, .history-open:focus-visible { outline: 2px solid #bb9df8; outline-offset: 1px; }
.history-summary { color: #b6afc3; margin: 0; font-size: 13px; }
.history-open {
    display: grid; width: 100%; gap: .25rem .75rem; text-align: left;
    grid-template-columns: minmax(160px, .7fr) minmax(190px, 1fr);
    color: inherit; font: inherit; background: transparent; border: 0; cursor: pointer;
}
.history-open span { color: #b6afc3; font-size: 13px; }
@media (max-width: 720px) { .history-open { grid-template-columns: 1fr; } }
time { margin-inline-start: .55em; opacity: .7; }
.history-message { white-space: pre-wrap; overflow-wrap: anywhere; }
button[aria-pressed="true"] { font-weight: bold; text-decoration: underline; }
</style>
