<script setup>
import { notifyError } from '@/utils/toast.js'
import { rankLabel } from '@/utils/playerStyling.js'
import PageLoader from '@/components/core/PageLoader.vue'
import { confirm as confirmDialog } from '@/utils/dialog.js'
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { clansApi } from '@/services/clan/clans.js'
import { myClanApi } from '@/services/clan/myClan.js'
import AppIcon from '@/components/core/AppIcon.vue'
import PlayerHead from '@/components/players/PlayerHead.vue'
import { userLink } from '@/utils/links.js'

const props = defineProps({
  clan: { type: Object, required: true },
  myRole: { type: String, default: 'member' },
})

const members = ref([])
const search = ref('')
const shownMembers = computed(() => {
  const order = { leader: 0, officer: 1, member: 2 }
  return members.value.filter(m => m.user?.username?.toLowerCase().includes(search.value.trim().toLowerCase()))
    .slice().sort((a, b) => (order[a.role] ?? 3) - (order[b.role] ?? 3) || (b.contribution ?? 0) - (a.contribution ?? 0))
})
function permissionsLabel(member) {
  return (member.permissions ?? []).map(key => PERMISSIONS.find(p => p.value === key)?.label ?? key).join(', ')
}
const loading = ref(true)

const showRoleModal = ref(false)
const selectedMember = ref(null)
const roleForm = ref({ role: 'member', permissions: [], title: '' })
const processing = ref(false)

const ROLES = [
  { value: 'member', label: 'Участник' },
  { value: 'officer', label: 'Офицер' },
]

const PERMISSIONS = [
  { value: 'news', label: 'Новости и посты от имени клана' },
  { value: 'forum', label: 'Форум' },
  { value: 'applications', label: 'Заявки' },
  { value: 'wars', label: 'Войны' },
  { value: 'resources', label: 'Ресурсы' },
]

async function load() {
  loading.value = true

  try {
    /*
     * Через сервис, а не сырым fetch: сервис сам добавляет заголовки и
     * куки сессии и разбирает ответ. Прошлый вариант ходил без
     * credentials, поэтому запрос уходил неавторизованным.
     */
    const data = await clansApi.show(props.clan.id)

    members.value = Array.isArray(data?.clan?.members) ? data.clan.members : []
  } catch (e) {
    console.error('Не удалось загрузить участников клана:', e)
    notifyError(e, 'Не удалось загрузить участников клана. Обновите страницу.')
    members.value = []
  } finally {
    loading.value = false
  }
}

function openRoleModal(member) {
  selectedMember.value = member
  roleForm.value = {
    role: member.role === 'leader' ? 'officer' : member.role,
    permissions: member.permissions ?? [],
    title: member.title ?? '',
  }
  showRoleModal.value = true
}

async function saveRole() {
  processing.value = true
  try {
    await myClanApi.updateRole(selectedMember.value.user_id, roleForm.value)
    showRoleModal.value = false
    await load()
  } finally {
    processing.value = false
  }
}

async function kick(member) {
  if (!await confirmDialog(`Кикнуть ${member.user.username}?`)) return
  await myClanApi.kickMember(member.user_id)
  await load()
}

async function transfer(member) {
  if (!await confirmDialog(`Передать лидерство ${member.user.username}?`)) return
  if (!await confirmDialog('Вы станете офицером. Продолжить?')) return
  await myClanApi.transferLeadership(member.user_id)
  await load()
}

const roleLabels = {
  leader: 'Лидер',
  officer: 'Офицер',
  member: 'Участник',
}

const roleColors = {
  leader: '#facc15',
  officer: '#60a5fa',
  member: '#9ca3af',
}

onMounted(load)
</script>

<template>
  <div class="tab">
    <PageLoader v-if="loading" compact />

    <section v-else class="roster-list">
      <div class="roster-toolbar">
        <span>Состав клана <b>{{ members.length }}</b></span>
        <label class="roster-search"><svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5" /><path d="m16 16 4 4" /></svg><input v-model="search" type="search" placeholder="Найти участника" aria-label="Найти участника" /></label>
      </div>
      <div class="roster-columns" aria-hidden="true"><span>Игрок</span><span>Тир</span><span>Вклад</span><span>Стаж в клане</span><span>Роль</span></div>
      <div v-for="m in shownMembers" :key="m.id" class="member" :class="`member--${m.role}`">
        <RouterLink :to="userLink(m.user)" class="member__main">
          <PlayerHead :user="m.user" :size="42" />
          <div class="info"><span class="name">{{ m.user.username }}</span><span v-if="m.title" class="custom-title">{{ m.title }}</span></div>
        </RouterLink>
        <div class="member-stat member-rank"><small>{{ m.user.display_rank?.type === 'bridge' ? 'Звание' : 'Тир' }}</small><strong>{{ rankLabel(m.user) }}</strong></div>
        <div class="member-stat"><small>Вклад</small><strong>{{ m.contribution ?? 0 }}</strong></div>
        <div class="member-stat member-tenure" :title="m.war_eligibility?.reason || 'Допущен к КВ'">
          <span v-if="m.seniority" class="seniority"><i>{{ m.seniority.level }}</i>{{ m.seniority.title }}</span>
          <span v-if="m.seniority" class="tenure-days">{{ m.seniority.days }} дн. в клане</span>
        </div>
        <span class="role-badge" :style="{ color: roleColors[m.role] }" :title="permissionsLabel(m) ? `Права: ${permissionsLabel(m)}` : roleLabels[m.role]">{{ roleLabels[m.role] }}</span>
        <div v-if="myRole === 'leader' && m.role !== 'leader'" class="actions">
          <button class="btn-action" @click="transfer(m)" :aria-label="`Передать лидерство ${m.user.username}`" title="Передать лидерство"><AppIcon icon="crown" :size="15" /></button>
          <button class="btn-action" @click="openRoleModal(m)" :aria-label="`Изменить роль ${m.user.username}`" title="Изменить роль"><svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" aria-hidden="true"><path d="m15 4 5 5-11 11H4v-5Z M12 7l5 5" /></svg></button>
          <button class="btn-action danger" @click="kick(m)" :aria-label="`Удалить ${m.user.username} из клана`" title="Удалить из клана"><AppIcon icon="close" :size="15" /></button>
        </div>
      </div>
      <p v-if="!shownMembers.length" class="empty">Участник не найден.</p>
    </section>

    <!-- Модалка роли -->
    <div v-if="showRoleModal" class="modal-bg" @click.self="showRoleModal = false">
      <div class="modal">
        <header class="modal-head">
          <h3>Роль: {{ selectedMember?.user.username }}</h3>
          <button class="close" aria-label="Закрыть" @click="showRoleModal = false"><AppIcon icon="close" :size="16" /></button>
        </header>

        <div class="modal-body">
          <div class="field">
            <label>Роль</label>
            <select v-model="roleForm.role">
              <option v-for="r in ROLES" :key="r.value" :value="r.value">
                {{ r.label }}
              </option>
            </select>
          </div>

          <div class="field">
            <label>Кастомный титул</label>
            <input v-model="roleForm.title" maxlength="32" placeholder="Например: Глава PvP" />
          </div>

          <div class="field">
            <label>Доп. права</label>
            <div class="perms">
              <label v-for="p in PERMISSIONS" :key="p.value" class="perm">
                <input
                    type="checkbox"
                    :value="p.value"
                    v-model="roleForm.permissions"
                />
                <span>{{ p.label }}</span>
              </label>
            </div>
          </div>
        </div>

        <footer class="modal-foot">
          <button class="btn-cancel" @click="showRoleModal = false">Отмена</button>
          <button class="btn-save" :disabled="processing" @click="saveRole">
            {{ processing ? '...' : 'Сохранить' }}
          </button>
        </footer>
      </div>
    </div>
  </div>
</template>

<style scoped>
@import "@/components/clan/tabs/ClanMembersTab.css";
</style>
