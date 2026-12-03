<script setup>
import { computed, onMounted, ref } from 'vue'
import { adminApi } from '@/services/core/admin.js'
import { confirm as confirmDialog } from '@/utils/dialog.js'

const tab = ref('roles')
const roles = ref([])
const users = ref(null)
const options = ref({})
const groups = ref({})
const requires = ref({})
const group = ref('admin')
const search = ref('')
const roleFilter = ref(null)
const role = ref(null)
const draft = ref(null)
const user = ref(null)
const assigned = ref([])
const rolesOnly = ref(false)
const rankingOptions = {
    inherit: 'По основной роли аккаунта',
    include: 'Участвует в рейтинге',
    exclude: 'Исключена из рейтинга',
}
const busy = ref(false)
const error = ref('')
const message = ref('')

const sameSet = (left, right) => left.length === right.length && left.every((item) => right.includes(item))
const roleDirty = computed(() => draft.value && (!role.value || draft.value.name !== role.value.name ||
    draft.value.description !== role.value.description || draft.value.ranking !== (role.value.ranking ?? 'inherit') || !sameSet(draft.value.permissions, role.value.permissions)))
const userDirty = computed(() => user.value && (!sameSet(assigned.value, user.value.role_ids) || rolesOnly.value !== user.value.roles_only))
const userPermissions = computed(() => new Set([
    ...(rolesOnly.value ? [] : user.value?.base_permissions ?? []),
    ...roles.value.filter((item) => assigned.value.includes(item.id)).flatMap((item) => item.permissions),
]))

const userRanking = computed(() => {
    const policies = roles.value.filter((item) => assigned.value.includes(item.id)).map((item) => item.ranking)
    return !policies.includes('exclude') && (policies.includes('include') || user.value?.ranking_default)
})

async function run(action) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    message.value = ''
    try {
        await action()
    } catch (e) {
        error.value = e.message
    } finally {
        busy.value = false
    }
}

async function loadRoles() {
    roles.value = (await adminApi.staffRoles()).roles
}

async function loadUsers(page = 1) {
    const data = await adminApi.staffPermissions({ page, search: search.value.trim(), role_id: roleFilter.value })
    users.value = data.users
    groups.value = data.groups
    options.value = data.options
    requires.value = data.requires
}

function loadRole(item) {
    role.value = item
    draft.value = item
        ? { name: item.name, description: item.description, ranking: item.ranking ?? 'inherit', permissions: [...item.permissions] }
        : { name: '', description: '', ranking: 'inherit', permissions: [] }
}

function loadUser(item) {
    user.value = item
    assigned.value = [...(item?.role_ids ?? [])]
    rolesOnly.value = item?.roles_only ?? false
}

async function discardChanges() {
    if (!(tab.value === 'roles' ? roleDirty.value : userDirty.value)) return true
    return confirmDialog('Сбросить несохранённые изменения?')
}

async function chooseRole(item) {
    if (!await discardChanges()) return
    error.value = ''
    message.value = ''
    loadRole(item)
}

async function chooseUser(item) {
    if (user.value?.id === item.id || !await discardChanges()) return
    error.value = ''
    message.value = ''
    loadUser(item)
}

async function show(nextTab, filter = null) {
    if (!await discardChanges()) return
    if (tab.value === 'roles' && roleDirty.value) {
        if (role.value) loadRole(role.value)
        else draft.value = null
    }
    if (tab.value === 'users' && userDirty.value) loadUser(user.value)
    tab.value = nextTab
    error.value = ''
    message.value = ''
    if (nextTab === 'users' && filter !== roleFilter.value) {
        roleFilter.value = filter
        search.value = ''
        loadUser(null)
        await run(() => loadUsers())
    }
}

function togglePermission(key, checked) {
    const keys = new Set(draft.value.permissions)
    if (checked) {
        keys.add(key)
        for (let dependency = requires.value[key]; dependency; dependency = requires.value[dependency]) keys.add(dependency)
    } else {
        keys.delete(key)
        for (const permission of keys) {
            for (let dependency = requires.value[permission]; dependency; dependency = requires.value[dependency]) {
                if (dependency === key) keys.delete(permission)
            }
        }
    }
    draft.value.permissions = [...keys]
    message.value = ''
}

async function saveRole() {
    await run(async () => {
        const { id } = await adminApi.saveStaffRole(role.value?.id, { ...draft.value, name: draft.value.name.trim() })
        await loadRoles()
        loadRole(roles.value.find((item) => item.id === id))
        message.value = 'Роль сохранена.'
    })
}

async function removeRole() {
    const current = role.value
    if (!await confirmDialog('Удалить роль «' + current.name + '»? Она будет снята со всех участников.', { danger: true, confirmText: 'Удалить' })) return
    await run(async () => {
        await adminApi.deleteStaffRole(current.id)
        if (roleFilter.value === current.id) roleFilter.value = null
        loadUser(null)
        await Promise.all([loadRoles(), loadUsers()])
        if (roles.value.length) loadRole(roles.value[0])
        else {
            role.value = null
            draft.value = null
        }
        message.value = 'Роль удалена.'
    })
}

async function saveUser() {
    await run(async () => {
        const payload = { role_ids: assigned.value, roles_only: rolesOnly.value }
        await adminApi.assignStaffRoles(user.value.id, payload)
        loadUser({ ...user.value, ...payload })
        await Promise.all([loadRoles(), loadUsers(users.value?.current_page ?? 1)])
        message.value = 'Назначения сохранены.'
    })
}

onMounted(() => run(async () => {
    await Promise.all([loadRoles(), loadUsers()])
    if (roles.value.length) loadRole(roles.value[0])
}))
</script>

<template>
    <div class="staff-access">
        <nav class="staff-tabs" aria-label="Роли и сотрудники">
            <button type="button" :disabled="busy" :aria-pressed="tab === 'roles'" @click="show('roles')">Роли</button>
            <button type="button" :disabled="busy" :aria-pressed="tab === 'users'" @click="show('users')">Сотрудники</button>
        </nav>
        <section class="staff-permissions">
            <aside v-if="tab === 'roles'" class="staff-list" aria-label="Роли">
                <div class="staff-search">
                    <button class="staff-button staff-button--primary" :disabled="busy" type="button" @click="chooseRole(null)">Создать роль</button>
                </div>
                <p v-if="!roles.length && !busy" class="staff-empty">Ролей пока нет.</p>
                <ul v-else class="staff-users">
                    <li v-for="item in roles" :key="item.id">
                        <button class="staff-person" type="button" :disabled="busy" :aria-pressed="role?.id === item.id" @click="chooseRole(item)">
                            <span class="staff-person__name">
                                <strong>{{ item.name }}</strong>
                                <small>Участников: {{ item.members_count }}<template v-if="item.ranking && item.ranking !== 'inherit'"> · {{ rankingOptions[item.ranking] }}</template></small>
                            </span>
                        </button>
                    </li>
                </ul>
            </aside>

            <aside v-else class="staff-list" aria-label="Аккаунты">
                <form class="staff-search" @submit.prevent="run(() => loadUsers())">
                    <label for="staff-name">Найти аккаунт</label>
                    <div>
                        <input id="staff-name" v-model="search" maxlength="32" placeholder="Ник игрока" />
                        <button class="staff-button" :disabled="busy">Найти</button>
                    </div>
                    <select v-if="roles.length" v-model="roleFilter" aria-label="Фильтр по роли" :disabled="busy" @change="run(() => loadUsers())">
                        <option :value="null">Все аккаунты</option>
                        <option v-for="item in roles" :key="item.id" :value="item.id">{{ item.name }}</option>
                    </select>
                </form>
                <p v-if="users && !users.data.length" class="staff-empty">Аккаунты не найдены.</p>
                <ul v-else class="staff-users">
                    <li v-for="item in users?.data" :key="item.id">
                        <button class="staff-person" type="button" :disabled="busy" :aria-pressed="user?.id === item.id" @click="chooseUser(item)">
                            <span class="staff-person__name"><strong>{{ item.username }}</strong><small>Ролей: {{ item.role_ids.length }}</small></span>
                        </button>
                    </li>
                </ul>
                <div v-if="users?.last_page > 1" class="staff-pages">
                    <button class="staff-button" type="button" :disabled="busy || users.current_page === 1" @click="run(() => loadUsers(users.current_page - 1))">Назад</button>
                    <span>{{ users.current_page }} / {{ users.last_page }}</span>
                    <button class="staff-button" type="button" :disabled="busy || users.current_page >= users.last_page" @click="run(() => loadUsers(users.current_page + 1))">Дальше</button>
                </div>
            </aside>

            <div class="staff-editor" :aria-busy="busy">
                <p v-if="error" class="staff-notice staff-notice--error" role="alert">{{ error }}</p>
                <template v-if="tab === 'roles'">
                    <div v-if="!draft" class="staff-placeholder">
                        <h3>{{ busy ? 'Загрузка ролей…' : 'Создайте роль' }}</h3>
                        <p v-if="!busy">Укажите права роли, затем назначьте её сотрудникам.</p>
                        <span v-if="message" role="status">{{ message }}</span>
                    </div>
                    <form v-else @submit.prevent="saveRole">
                        <header class="staff-editor__head">
                            <h3>{{ role?.name ?? 'Новая роль' }}</h3>
                            <button v-if="role" class="staff-button" type="button" :disabled="busy" @click="show('users', role.id)">Участники · {{ role.members_count }}</button>
                        </header>
                        <fieldset class="staff-fields" :disabled="busy">
                            <label>Название<input v-model="draft.name" maxlength="64" required /></label>
                            <label>Описание <span>(необязательно)</span><input v-model="draft.description" maxlength="240" /></label>
                        </fieldset>
                        <div class="staff-ranking">
                            <label for="staff-ranking">Участие в рейтинге</label>
                            <select id="staff-ranking" v-model="draft.ranking" :disabled="busy" aria-describedby="staff-ranking-help">
                                <option v-for="(label, value) in rankingOptions" :key="value" :value="value">{{ label }}</option>
                            </select>
                            <small id="staff-ranking-help">Если назначено несколько ролей, исключение из рейтинга имеет приоритет.</small>
                        </div>
                        <nav class="staff-groups" aria-label="Группы прав">
                            <button v-for="(section, id) in groups" :key="id" type="button" :aria-pressed="group === id" @click="group = id">
                                {{ section.title }} <small>{{ section.keys.filter((key) => draft.permissions.includes(key)).length }}</small>
                            </button>
                        </nav>
                        <fieldset class="staff-permission-grid" :disabled="busy" :aria-label="groups[group]?.title">
                            <label v-for="key in groups[group]?.keys" :key="key" class="staff-permission">
                                <input type="checkbox" :checked="draft.permissions.includes(key)" @change="togglePermission(key, $event.target.checked)" />
                                <span>{{ options[key] }}<small v-if="requires[key]">Также включает «{{ options[requires[key]] }}»</small></span>
                            </label>
                        </fieldset>
                        <footer class="staff-save">
                            <span v-if="message" role="status">{{ message }}</span>
                            <span v-else-if="roleDirty">Есть несохранённые изменения</span>
                            <button v-if="role" type="button" class="staff-button staff-button--danger" :disabled="busy" @click="removeRole">Удалить роль</button>
                            <button type="submit" class="staff-button staff-button--primary" :disabled="busy || !roleDirty || !draft.name.trim()">Сохранить роль</button>
                        </footer>
                    </form>
                </template>
                <template v-else>
                    <div v-if="!user" class="staff-placeholder">
                        <h3>Выберите аккаунт</h3>
                        <p>Одному сотруднику можно назначить несколько ролей.</p>
                    </div>
                    <form v-else @submit.prevent="saveUser">
                        <header class="staff-editor__head">
                            <div><h3>{{ user.username }}</h3><span>{{ user.role_label }}</span></div>
                            <span>{{ userPermissions.size }} прав · {{ userRanking ? 'В рейтинге при наличии очков' : 'Вне рейтинга' }}</span>
                        </header>
                        <fieldset class="staff-permission-grid staff-permission-grid--roles" :disabled="busy" aria-label="Назначенные роли">
                            <p v-if="!roles.length" class="staff-empty">Сначала создайте роль во вкладке «Роли».</p>
                            <label v-for="item in roles" :key="item.id" class="staff-permission">
                                <input v-model="assigned" type="checkbox" :value="item.id" />
                                <span>{{ item.name }}<small v-if="item.description">{{ item.description }}</small></span>
                            </label>
                        </fieldset>
                        <label class="staff-permission staff-mode">
                            <input v-model="rolesOnly" :disabled="busy" type="checkbox" />
                            <span>Использовать только назначенные роли
                                <small>При выключении учитываются прежние права аккаунта ({{ user.base_permissions.length }}).</small>
                            </span>
                        </label>
                        <details class="staff-effective">
                            <summary>Итоговые права</summary>
                            <ul v-if="userPermissions.size">
                                <li v-for="key in userPermissions" :key="key">{{ options[key] }}</li>
                            </ul>
                            <p v-else>Прав доступа нет.</p>
                        </details>
                        <footer class="staff-save">
                            <span v-if="message" role="status">{{ message }}</span>
                            <span v-else-if="userDirty">Есть несохранённые изменения</span>
                            <button type="submit" class="staff-button staff-button--primary" :disabled="busy || !userDirty">Сохранить назначения</button>
                        </footer>
                    </form>
                </template>
            </div>
        </section>
    </div>
</template>

<style scoped>
@import './AdminStaffPermissions.css';
</style>
