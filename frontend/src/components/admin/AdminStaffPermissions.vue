<script setup>
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '@/services/core/admin.js'
import AppIcon from '@/components/core/AppIcon.vue'
import { confirm as confirmDialog } from '@/utils/dialog.js'

const users = ref(null)
const groups = ref({})
const options = ref({})
const requires = ref({})
const group = ref('admin')
const search = ref('')
const selected = ref(null)
const chosen = ref([])
const loading = ref(false)
const saving = ref(false)
const message = ref('')
const error = ref('')
const dirty = computed(() => selected.value && (
    chosen.value.length !== selected.value.permissions.length ||
    chosen.value.some((permission) => !selected.value.permissions.includes(permission))
))

async function list(page = 1) {
    loading.value = true
    error.value = ''
    try {
        const result = await adminApi.staffPermissions({ page, search: search.value.trim() })
        users.value = result.users
        groups.value = result.groups
        options.value = result.options
        requires.value = result.requires
    } catch (e) {
        error.value = e.message
    } finally {
        loading.value = false
    }
}

async function edit(user) {
    if (user.id === selected.value?.id) return
    if (dirty.value && !await confirmDialog('У текущего сотрудника есть несохранённые изменения. Сбросить их?')) return
    selected.value = user
    chosen.value = [...user.permissions]
    message.value = ''
    error.value = ''
}

function toggle(key, checked) {
    const selectedKeys = new Set(chosen.value)
    if (checked) {
        if (requires.value[key]) selectedKeys.add(requires.value[key])
        selectedKeys.add(key)
    } else {
        selectedKeys.delete(key)
        for (const [permission, dependency] of Object.entries(requires.value)) {
            if (dependency === key) selectedKeys.delete(permission)
        }
    }
    chosen.value = [...selectedKeys]
    message.value = ''
}

async function save() {
    saving.value = true
    error.value = ''
    message.value = ''
    try {
        const saved = await adminApi.updateStaffPermissions(selected.value.id, chosen.value)
        chosen.value = [...saved.permissions]
        selected.value.permissions = saved.permissions
        const listed = users.value?.data.find((user) => user.id === selected.value.id)
        if (listed) listed.permissions = saved.permissions
        message.value = 'Изменения сохранены.'
    } catch (e) {
        error.value = e.message
    } finally {
        saving.value = false
    }
}

onMounted(() => list())
</script>

<template>
    <section class="staff-permissions">
        <aside class="staff-list" aria-label="Аккаунты">
            <form class="staff-search" @submit.prevent="list()">
                <label for="staff-name">Найти аккаунт</label>
                <div>
                    <input id="staff-name" v-model="search" maxlength="32" placeholder="Ник игрока" />
                    <button class="staff-button" :disabled="loading || saving">Найти</button>
                </div>
            </form>

            <p v-if="loading" class="staff-empty" role="status">Загружаем аккаунты…</p>
            <p v-else-if="users && !users.data.length" class="staff-empty">Аккаунты не найдены.</p>
            <ul v-else-if="users" class="staff-users">
                <li v-for="user in users.data" :key="user.id">
                    <button type="button" class="staff-person" :disabled="saving" :aria-pressed="selected?.id === user.id" @click="edit(user)">
                        <span class="staff-avatar">{{ user.username.slice(0, 1).toUpperCase() }}</span>
                        <span class="staff-person__name">
                            <strong>{{ user.username }}</strong>
                            <small>{{ user.role_label }}</small>
                        </span>
                        <span class="staff-person__count" :title="'Выдано прав: ' + user.permissions.length">{{ user.permissions.length }}</span>
                    </button>
                </li>
            </ul>
            <div v-if="users?.last_page > 1" class="staff-pages">
                <button class="staff-button" type="button" :disabled="loading || saving || users.current_page === 1" @click="list(users.current_page - 1)">Назад</button>
                <span>{{ users.current_page }} / {{ users.last_page }}</span>
                <button class="staff-button" type="button" :disabled="loading || saving || users.current_page >= users.last_page" @click="list(users.current_page + 1)">Дальше</button>
            </div>
        </aside>

        <div class="staff-editor">
            <p v-if="error" class="staff-notice staff-notice--error" role="alert">{{ error }}</p>
            <div v-if="!selected" class="staff-placeholder">
                <AppIcon icon="shield" :size="24" />
                <h3>Выберите аккаунт</h3>
                <p>Права настраиваются отдельно для каждого сотрудника.</p>
            </div>
            <form v-else class="staff-form" @submit.prevent="save">
                <header class="staff-editor__head">
                    <div><h3>{{ selected.username }}</h3><span>{{ selected.role_label }}</span></div>
                    <span class="staff-total">Выбрано прав: {{ chosen.length }}</span>
                </header>
                <nav class="staff-groups" aria-label="Группы прав">
                    <button v-for="(section, id) in groups" :key="id" type="button" :aria-pressed="group === id" @click="group = id">
                        {{ section.title }}
                        <small>{{ section.keys.filter((key) => chosen.includes(key)).length }}</small>
                    </button>
                </nav>
                <fieldset class="staff-permission-grid" :disabled="saving" :aria-label="groups[group]?.title">
                    <label v-for="key in groups[group]?.keys" :key="key" class="staff-permission">
                        <input type="checkbox" :checked="chosen.includes(key)" @change="toggle(key, $event.target.checked)" />
                        <span>{{ options[key] }}<small v-if="requires[key]">Нужно право «{{ options[requires[key]] }}»</small></span>
                    </label>
                </fieldset>
                <footer class="staff-save">
                    <span v-if="message" role="status">{{ message }}</span>
                    <span v-else-if="dirty">Есть несохранённые изменения</span>
                    <button v-if="dirty" type="button" class="staff-button" :disabled="saving" @click="chosen = [...selected.permissions]">Сбросить</button>
                    <button type="submit" class="staff-button staff-button--primary" :disabled="!dirty || saving">{{ saving ? 'Сохраняем…' : 'Сохранить права' }}</button>
                </footer>
            </form>
        </div>
    </section>
</template>

<style scoped>
@import './AdminStaffPermissions.css';
</style>
