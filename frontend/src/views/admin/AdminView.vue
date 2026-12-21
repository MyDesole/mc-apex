<script setup>
/**
 * Админ-панель: боковое меню с разделами вместо дюжины вкладок в строку.
 *
 * Счётчики (жалобы, апелляции, очередь тестов) обновляются раз в минуту.
 * Досье игрока открывается выезжающей панелью из любого раздела —
 * через provide('openDossier').
 */
import { computed, onMounted, onUnmounted, provide, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/core/auth.js'
import { adminApi } from '@/services/core/admin.js'

import AppIcon from '@/components/core/AppIcon.vue'
import TabTransition from '@/components/core/TabTransition.vue'
import AdminDashboard from '@/components/admin/AdminDashboard.vue'
import AdminPunishments from '@/components/admin/AdminPunishments.vue'
import AdminReports from '@/components/admin/AdminReports.vue'
import AdminModerationLog from '@/components/admin/AdminModerationLog.vue'
import AdminDossier from '@/components/admin/AdminDossier.vue'
import AdminPlayerSearch from '@/components/admin/AdminPlayerSearch.vue'
import AdminUsers from '@/components/admin/AdminUsers.vue'
import AdminComments from '@/components/admin/AdminComments.vue'
import AdminEvents from '@/components/admin/AdminEvents.vue'
import AdminClans from '@/components/admin/AdminClans.vue'
import AdminTournaments from '@/components/admin/AdminTournaments.vue'
import AdminAchievements from '@/components/admin/AdminAchievements.vue'
import AdminHome from '@/components/admin/AdminHome.vue'
import AdminNews from '@/components/admin/AdminNews.vue'
import AdminDonations from '@/components/admin/AdminDonations.vue'
import AdminShop from '@/components/admin/AdminShop.vue'
import AdminForum from '@/components/admin/AdminForum.vue'
import AdminVerification from '@/components/admin/AdminVerification.vue'
import AdminAppeals from '@/components/admin/AdminAppeals.vue'
import AdminReferrals from '@/components/admin/AdminReferrals.vue'
import AdminControl from '@/components/admin/AdminControl.vue'
import AdminSupport from '@/components/admin/AdminSupport.vue'
import AdminScreenshares from '@/components/admin/AdminScreenshares.vue'
import AdminProject from '@/components/admin/AdminProject.vue'
import AdminServer from '@/components/admin/AdminServer.vue'
import AdminServerFiles from '@/components/admin/AdminServerFiles.vue'
import AdminTesters from '@/components/admin/AdminTesters.vue'
import AdminProjectAnalytics from '@/components/admin/AdminProjectAnalytics.vue'
import AdminStaffPermissions from '@/components/admin/AdminStaffPermissions.vue'
import { hasStaffPermission, canAccessStaff } from '@/utils/routeAccess.js'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const role = computed(() => auth.user?.role)
const access = computed(() => auth.user?.staff_access)
const can = (permission) => hasStaffPermission(auth.user, permission)
const isAdmin = computed(() => ['admin', 'curator'].includes(role.value))

const ROLE_LABELS = {
  moderator: 'Модератор',
  helper: 'Хелпер',
  screensharer: 'Проверяющий',
  admin: 'Администратор',
  curator: 'Куратор',
}

/*
 * Разделы меню. adminOnly — только для администратора,
 * badge — ключ из /admin/counters.
 */
const SECTIONS = [
  {
    title: 'Обзор',
    items: [
      { key: 'dashboard', label: 'Дашборд', icon: 'chart', component: AdminDashboard },
      { key: 'project-analytics', label: 'Отчёты проекта', icon: 'chart', component: AdminProjectAnalytics, adminOnly: true },
      { key: 'control', label: 'Пульт', icon: 'bolt', component: AdminControl, adminOnly: true },
      { key: 'project', label: 'Чейнджлог и роадмап', icon: 'rocket', component: AdminProject, adminOnly: true },
    ],
  },
  {
    title: 'Сервер',
    items: [
      {
        key: 'server',
        label: 'Игровой сервер',
        icon: 'globe',
        component: AdminServer,
        roles: ['admin', 'server_admin'],
      },
      {
        key: 'server-files',
        label: 'Файлы сервера',
        icon: 'globe',
        component: AdminServerFiles,
        roles: ['admin', 'server_admin'],
      },
    ],
  },
  {
    title: 'Модерация',
    items: [
      { key: 'support', label: 'Поддержка', icon: 'send', component: AdminSupport, badge: 'support' },
      { key: 'punishments', label: 'Наказания', icon: 'shield', component: AdminPunishments, roles: ['admin', 'moderator', 'helper'] },
      { key: 'screenshares', label: 'Проверки на читы', icon: 'shield', component: AdminScreenshares, roles: ['admin', 'screensharer'] },
      { key: 'reports', label: 'Жалобы', icon: 'alert', component: AdminReports, badge: 'reports' },
      { key: 'appeals', label: 'Апелляции', icon: 'shield', component: AdminAppeals, badge: 'appeals' },
      { key: 'log', label: 'Журнал действий', icon: 'doc', component: AdminModerationLog },
    ],
  },
  {
    title: 'Игроки',
    items: [
      { key: 'dossier', label: 'Досье игрока', icon: 'doc', component: AdminPlayerSearch, adminOnly: true },
      { key: 'users', label: 'Пользователи', icon: 'handshake', component: AdminUsers, adminOnly: true },
      { key: 'verification', label: 'Верификация', icon: 'check', component: AdminVerification, adminOnly: true },
      { key: 'referrals', label: 'Рефералы', icon: 'gift', component: AdminReferrals, adminOnly: true },
    ],
  },
  {
    title: 'Контент',
    items: [
      { key: 'forum', label: 'Форум', icon: 'doc', component: AdminForum },
      { key: 'comments', label: 'Комментарии', icon: 'send', component: AdminComments },
      { key: 'events', label: 'Клан-посты', icon: 'bolt', component: AdminEvents },
      { key: 'news', label: 'Новости', icon: 'rocket', component: AdminNews, adminOnly: true },
    ],
  },
  {
    title: 'Соревнования',
    items: [
      { key: 'tournaments', label: 'Турниры', icon: 'trophy', component: AdminTournaments },
      { key: 'clans', label: 'Кланы', icon: 'shield', component: AdminClans },
      { key: 'testers', label: 'Тестеры и тесты', icon: 'target', component: AdminTesters, adminOnly: true },
    ],
  },
  {
    title: 'Экономика',
    items: [
      { key: 'donate', label: 'Продажа статусов', icon: 'coin', component: AdminDonations, adminOnly: true },
      { key: 'shop', label: 'Магазин', icon: 'coin', component: AdminShop },
      { key: 'achievements', label: 'Ачивки', icon: 'medal', component: AdminAchievements, adminOnly: true },
    ],
  },
  {
    title: 'Сайт',
    items: [
      { key: 'staff-permissions', label: 'Роли и доступ', icon: 'shield', component: AdminStaffPermissions },
      { key: 'home', label: 'Главная и настройки', icon: 'globe', component: AdminHome, adminOnly: true },
    ],
  },
]

const canSee = (item) => {
  if (role.value === 'helper') return ['support', 'punishments'].includes(item.key)
  if (item.key === 'screenshares') return item.roles.includes(role.value)
  if (item.key === 'punishments') return item.roles.includes(role.value)
  if (access.value) {
    if (access.value.owner) return true
    if (item.key === 'testers') {
      return ['testers', 'tester-roster', 'tester-calendar', 'tester-rates', 'tester-payouts'].some((key) => access.value.permissions.includes(key))
    }
    if (item.key === 'server') return access.value.permissions.includes('server-status')
    return access.value.permissions.includes(item.key)
  }
  if (['staff-permissions', 'project-analytics'].includes(item.key)) return false

  // Раздел с явным списком ролей виден только им
  if (item.roles) return item.roles.includes(role.value)

  // Администратору сайта — только разделы с явными ролями
  if (role.value === 'server_admin') return false

  return isAdmin.value || !item.adminOnly
}

const sections = computed(() =>
    SECTIONS
        .map((section) => ({ ...section, items: section.items.filter(canSee) }))
        .filter((section) => section.items.length),
)

const items = computed(() => sections.value.flatMap((section) => section.items))

// Раздел живёт в адресе (?tab=reports): ссылкой можно поделиться, F5 его не сбрасывает
const tab = computed({
  get: () => (items.value.some((i) => i.key === route.query.tab) ? route.query.tab : (items.value[0]?.key ?? 'dashboard')),
  set: (key) => router.replace({ query: { ...route.query, tab: key } }),
})

const current = computed(() => items.value.find((i) => i.key === tab.value))

/* ---------- Счётчики ---------- */

const counters = ref({ reports: 0, appeals: 0, tests: 0, support: 0 })
let countersTimer = null

async function loadCounters() {
  try {
    counters.value = await adminApi.counters()
  } catch {
    /* счётчики — подсказка, без них панель работает */
  }
}

/* ---------- Досье ---------- */

const dossierId = ref(null)

function openDossier(userId) {
  if (!can('dossier')) return
  dossierId.value = userId
}

provide('openDossier', openDossier)
// Разделы зовут это после решения, чтобы бейджи сразу обновились
provide('refreshCounters', loadCounters)

/* ---------- Мобильное меню ---------- */

const menuOpen = ref(false)

watch(tab, () => {
  menuOpen.value = false
})

onMounted(() => {
  if (!canAccessStaff(auth.user, ['moderator', 'admin', 'curator', 'server_admin'], true)) {
    router.push('/')
    return
  }

  if (!access.value || access.value.owner) {
    loadCounters()
    countersTimer = setInterval(loadCounters, 60_000)
  }
})

onUnmounted(() => clearInterval(countersTimer))
</script>

<template>
  <div class="admin">
    <!-- ============ БОКОВОЕ МЕНЮ ============ -->
    <aside class="admin-nav" :class="{ 'admin-nav--open': menuOpen }">
      <div class="admin-nav__head">
        <strong>Админ-панель</strong>
        <span class="admin-nav__role" :class="`admin-nav__role--${role}`">{{ access?.owner ? 'Владелец' : (ROLE_LABELS[role] ?? 'Сотрудник') }}</span>
      </div>

      <nav>
        <div v-for="section in sections" :key="section.title" class="admin-nav__section">
          <span class="admin-nav__title">{{ section.title }}</span>

          <button
              v-for="item in section.items"
              :key="item.key"
              type="button"
              class="admin-nav__item"
              :class="{ active: tab === item.key }"
              @click="tab = item.key"
          >
            <AppIcon :icon="item.icon" :size="16" />
            <span>{{ item.label }}</span>
            <b v-if="item.badge && counters[item.badge]" class="admin-nav__badge">
              {{ counters[item.badge] }}
            </b>
          </button>
        </div>
      </nav>
    </aside>

    <!-- ============ СОДЕРЖИМОЕ ============ -->
    <main class="admin-main">
      <header class="admin-main__head">
        <button type="button" class="admin-main__menu" @click="menuOpen = !menuOpen">
          <span /><span /><span />
          <span class="sr-only">Меню разделов</span>
        </button>

        <h1>{{ current?.label }}</h1>

        <AdminPlayerSearch v-if="can('dossier')" class="admin-main__search" @select="openDossier" />
      </header>

      <TabTransition :active="tab">
        <component :is="current.component" v-if="current" :key="tab" @select="openDossier" />
      </TabTransition>
    </main>

    <AdminDossier
        v-if="dossierId"
        :user-id="dossierId"
        @close="dossierId = null"
        @changed="loadCounters"
        @open="openDossier"
    />
  </div>
</template>

<style scoped>
@import "@/views/admin/AdminView.css";
</style>
