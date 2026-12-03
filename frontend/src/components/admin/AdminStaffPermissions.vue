<script setup>
import { onMounted, ref } from 'vue'
import { adminApi } from '@/services/core/admin.js'

const users = ref(null)
const options = ref({})
const search = ref('')
const selected = ref(null)
const chosen = ref([])
const busy = ref(false)
const message = ref('')
const error = ref('')

async function list(page = 1) {
    busy.value = true
    error.value = ''
    message.value = ''
    selected.value = null
    try {
        const result = await adminApi.staffPermissions({ page, search: search.value.trim() })
        users.value = result.users
        options.value = result.options
    } catch (e) {
        error.value = e.message
    } finally {
        busy.value = false
    }
}

function edit(user) {
    selected.value = user
    chosen.value = [...user.permissions]
    message.value = ''
    error.value = ''
}

async function save() {
    busy.value = true
    error.value = ''
    message.value = ''
    try {
        const saved = await adminApi.updateStaffPermissions(selected.value.id, chosen.value)
        chosen.value = [...saved.permissions]
        selected.value.permissions = saved.permissions
        message.value = 'Права сохранены.'
    } catch (e) {
        error.value = e.message
    } finally {
        busy.value = false
    }
}

onMounted(() => list())
</script>

<template>
    <section class="permission-panel">
        <p>Права выдаются каждому аккаунту отдельно. Роль администратора сама по себе больше не открывает админку.</p>
        <form class="permission-row" @submit.prevent="list()">
            <label>Ник <input v-model="search" maxlength="32" /></label>
            <button type="submit" :disabled="busy">Найти</button>
        </form>
        <p v-if="error" role="alert">{{ error }}</p>
        <p v-if="message" role="status">{{ message }}</p>
        <p v-if="users && !users.data.length">Пользователи не найдены.</p>
        <ul v-if="users" class="permission-users">
            <li v-for="user in users.data" :key="user.id">
                <button type="button" :disabled="busy" :aria-pressed="selected?.id === user.id" @click="edit(user)">
                    {{ user.username }} · {{ user.permissions.length }} прав
                </button>
            </li>
        </ul>
        <div v-if="users?.last_page > 1" class="permission-row">
            <button type="button" :disabled="busy || users.current_page <= 1" @click="list(users.current_page - 1)">Назад</button>
            <span>{{ users.current_page }} / {{ users.last_page }}</span>
            <button type="button" :disabled="busy || users.current_page >= users.last_page" @click="list(users.current_page + 1)">Дальше</button>
        </div>
        <form v-if="selected" @submit.prevent="save">
            <fieldset :disabled="busy">
                <legend>Доступ для {{ selected.username }}</legend>
                <label v-for="(label, permission) in options" :key="permission">
                    <input v-model="chosen" type="checkbox" :value="permission" />
                    {{ label }}
                </label>
                <button type="submit">Сохранить права</button>
            </fieldset>
        </form>
    </section>
</template>

<style scoped>
.permission-panel, fieldset { display: grid; gap: .65rem; }
.permission-row, .permission-users { display: flex; flex-wrap: wrap; align-items: center; gap: .5rem; }
.permission-users { list-style: none; padding: 0; margin: 0; }
fieldset { padding: .65rem; border: 1px solid #8885; border-radius: .5rem; }
fieldset button { justify-self: start; }
button[aria-pressed="true"] { font-weight: bold; text-decoration: underline; }
</style>
