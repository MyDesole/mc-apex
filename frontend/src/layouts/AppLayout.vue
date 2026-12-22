<script setup>
import LauncherDownload from '@/components/minecraft/LauncherDownload.vue'
import { winterEnabled } from '@/game/winter/availability.js'
import { liteMode } from '@/composables/core/useLiteMode.js'
import { openQuickActionsSettings } from '@/composables/core/useQuickActionsPreferences.js'
import LiteModeSwitch from '@/components/core/LiteModeSwitch.vue'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'

import { useAuthStore } from '@/stores/core/auth.js'
import { notificationsApi } from '@/services/notifications/notification.js'
import { chatApi } from '@/services/chat/chat.js'
import { casesApi } from '@/services/shop/cases.js'

import UserName from '@/components/players/UserName.vue'
import VerifyEmailBanner from '@/components/notifications/VerifyEmailBanner.vue'
import { canAccessStaff } from '@/utils/routeAccess.js'
import CoinBadge from '@/components/shop/CoinBadge.vue'
import TierTestBanner from '@/components/tiers/TierTestBanner.vue'
import GuideCoach from '@/components/guide/GuideCoach.vue'
import { useGuideStore } from '@/stores/core/guide.js'
import NotificationToast from '@/components/notifications/NotificationToast.vue'
import CommandPalette from '@/components/core/CommandPalette.vue'
import ReportDialog from '@/components/core/ReportDialog.vue'
import SiteFooter from '@/components/core/SiteFooter.vue'
import MountainBackdrop from '@/components/core/MountainBackdrop.vue'
import SectionBackdrop from '@/components/core/SectionBackdrop.vue'
import SiteAnnouncement from '@/components/core/SiteAnnouncement.vue'
import { useCommandPalette, paletteShortcut } from '@/composables/core/useCommandPalette.js'
import { startSitePresence, stopSitePresence } from '@/composables/chat/presence.js'

import { useRealtimeNotifications } from '@/composables/notifications/useRealtimeNotifications.js'
import { useRealtimeMessages } from '@/composables/chat/useRealtimeMessages.js'
import { useTitleBlink } from '@/composables/core/useTitleBlink.js'
import { useClanPulse, refreshClanPulse, clearClanPulse } from '@/composables/clan/useClanPulse.js'

const clientPublic = import.meta.env.VITE_APEX_CLIENT_PUBLIC === 'true'
const { startBlink, stopBlink } = useTitleBlink()

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const desktopMessenger = /\bAPEXMessenger\/1\b/.test(navigator.userAgent)
const embeddedChat = computed(() => desktopMessenger && route.name === 'messages')
const sectionBackdrop = computed(() => route.path.replace(/\/$/, '') === '/duels' ? 'duels' : null)

const summitFlight = ref(false)
watch(liteMode, (enabled) => {
  if (enabled) summitFlight.value = false
})
const pageTransition = computed(() => summitFlight.value ? 'summit-page' : 'page')
const menuOpen = ref(false)
const accountMenuRoot = ref(null)
const accountMenuPanel = ref(null)
const accountMenuPosition = ref({})
function positionAccountMenu() {
  if (!menuOpen.value || !accountMenuRoot.value) return
  const trigger = accountMenuRoot.value.getBoundingClientRect()
  const viewport = window.visualViewport
  const viewLeft = viewport?.offsetLeft ?? 0
  const viewTop = viewport?.offsetTop ?? 0
  const width = viewport?.width ?? window.innerWidth
  const height = viewport?.height ?? window.innerHeight
  const menuWidth = Math.min(320, width - 20)
  const left = width <= 600 ? viewLeft + 10 : Math.max(viewLeft + 10, Math.min(trigger.right - menuWidth, viewLeft + width - menuWidth - 10))
  const top = Math.max(viewTop + 10, trigger.bottom + 10)
  accountMenuPosition.value = { position: 'fixed', top: `${top}px`, left: `${left}px`, right: 'auto', width: `${menuWidth}px`, maxHeight: `${Math.max(0, viewTop + height - top - 10)}px` }
}
function toggleAccountMenu() {
  mobileMenuOpen.value = false
  menuOpen.value = !menuOpen.value
}
watch(menuOpen, open => { if (open) positionAccountMenu() })
const guide = useGuideStore()

/** Открыть путеводитель из меню — даже если его скрывали. */
function openGuide() {
  menuOpen.value = false
  mobileMenuOpen.value = false
  if (guide.hidden) guide.setHidden(false)
  else guide.panelOpen = true
}
const mobileMenuOpen = ref(false)

const { open: openPalette, isOpen: paletteOpen } = useCommandPalette()
watch(paletteOpen, (open) => { if (open) { menuOpen.value=false; mobileMenuOpen.value=false } })

/*
 * Присутствие на всём сайте, а не только в чате: собеседник видит
 * зелёную точку, где бы игрок ни находился.
 */
watch(
    () => auth.user?.id,
    (id) => (id ? startSitePresence(id) : stopSitePresence({ silent: true })),
    { immediate: true },
)

const {
  unreadCount,
  latestNotification,
  newNotificationArrived,
} = useRealtimeNotifications()

const { latestMessage, chatUnread, setChatUnread } = useRealtimeMessages()

const { pulse: clanPulse, attention: clanAttention } = useClanPulse()

// Сводку клана грузим, когда игрок в клане; вышел — убираем
watch(
    () => auth.user?.clan_member?.clan_id ?? auth.user?.clan_member?.id ?? null,
    (inClan) => (inClan ? refreshClanPulse() : clearClanPulse()),
    { immediate: true },
)

// Бесплатный сундук ждёт — подсвечиваем «Кейсы» в меню
const dailyCaseAvailable = ref(false)

async function loadCaseStatus() {
  if (!auth.isAuthenticated) return

  try {
    dailyCaseAvailable.value = (await casesApi.status()).daily_available
  } catch {
    dailyCaseAvailable.value = false
  }
}

watch(menuOpen, (open) => open && loadCaseStatus())
watch(mobileMenuOpen, (open) => open && loadCaseStatus())

/** Мобильное меню: разделы сайта плитками. */
const MOBILE_SECTIONS = [
  { to: '/feed', label: 'Лента', icon: 'M4 4h16v16H4zM8 8h8M8 12h8M8 16h5' },
  ...(winterEnabled ? [{ to: '/winter', label: 'Новогоднее восхождение', icon: 'M3 20 9 8l4 7 3-10 5 15H3ZM16 5V2m0 0h5l-2 2h-3' }] : []),
  { to: '/duels', label: 'Режимы', icon: 'M4 4l16 16M20 4L4 20M3 16l5 5M16 3l5 5' },
  { to: '/', label: 'Главная', icon: 'M3 11 12 3l9 8M5 9.5V21h5v-6h4v6h5V9.5' },
  { to: '/players', label: 'Рейтинг', icon: 'M8 21h8M12 17v4M7 4h10v5a5 5 0 0 1-10 0V4zM17 5h3a2 2 0 0 1 0 4h-3M7 5H4a2 2 0 0 0 0 4h3' },
  { to: '/clans', label: 'Кланы', icon: 'M12 2 3 6v6c0 5 3.8 9.3 9 10 5.2-.7 9-5 9-10V6l-9-4Z' },
  { to: '/forum', label: 'Форум', icon: 'M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z' },
  { to: '/tournaments', label: 'Турниры', icon: 'M14.5 17.5 3 6V3h3l11.5 11.5M13 19l6-6M16 16l4 4M19 21l2-2' },
  { to: '/news', label: 'Новости', icon: 'M4 4h16v16H4zM8 8h8M8 12h8M8 16h5' },
]

/** Мобильное меню: аккаунт. count — счётчик непрочитанного. */
const MOBILE_ACCOUNT = [
  { to: '/inventory', label: 'Инвентарь', icon: 'M21 8 12 3 3 8v8l9 5 9-5V8ZM3 8l9 5 9-5M12 13v8' },
  { to: '/messages', label: 'Сообщения', icon: 'M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z', count: () => chatUnread.value },
  { to: '/notifications', label: 'Уведомления', icon: 'M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.94 1.94 0 0 0 3.4 0', count: () => unreadCount.value },
  { to: '/friends', label: 'Друзья', icon: 'M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 3a4 4 0 1 0 0 8 4 4 0 0 0 0-8M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75' },
  { to: '/support', label: 'Техподдержка', icon: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M9.1 9a3 3 0 0 1 5.8 1c0 2-3 2.5-3 4M12 17h.01' },
  // Открывает путеводитель (его ловит GuideCoach по ?guide=1)
  { to: '/?guide=1', label: 'Путеводитель', icon: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18M15.5 8.5l-2 5-5 2 2-5 5-2Z' },
]

/** Служебные разделы: показываем только ролям с доступом. */
const STAFF_LINKS = [
  { to: '/tester', label: 'Панель тестера', roles: ['tester', 'admin'], permissions: ['tier-conduct'], icon: 'M20 6 9 17l-5-5' },
  { to: '/bridge-review', label: 'Проверка бриджа', roles: ['bridge_tester', 'bridge_curator', 'admin'], permissions: ['bridge-queue', 'bridge-history', 'bridge-ranks'], icon: 'M9 11l3 3L22 4M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11' },
  { to: '/bridge-curator', label: 'Виды бриджа', roles: ['bridge_curator', 'admin'], permissions: ['bridge-catalog'], icon: 'M3 3h7v7H3zM14 3h7v7h-7zM14 14h7v7h-7zM3 14h7v7H3z' },
  { to: '/admin', label: 'Админка', roles: ['moderator', 'admin', 'curator', 'server_admin'], icon: 'M12 2 3 6v6c0 5 3.8 9.3 9 10 5.2-.7 9-5 9-10V6l-9-4Z' },
]

const staffLinks = computed(() => STAFF_LINKS.filter((link) => canAccessStaff(auth.user, link.roles, link.to === '/admin', link.permissions)))

async function logout() {
  menuOpen.value = false
  mobileMenuOpen.value = false

  // Пока сессия жива: после выхода сервер не примет отметку
  stopSitePresence()

  await auth.logout()
  router.push('/')
}

async function loadUnreadNotifications() {
  if (!auth.isAuthenticated) return

  try {
    const data = await notificationsApi.list()
    unreadCount.value = data.unread_count || 0
  } catch (e) {
    // ignore
  }
}

async function loadChatUnread() {
  if (!auth.isAuthenticated) return

  try {
    const data = await chatApi.unreadCount()
    setChatUnread(data.unread_count)
  } catch (e) {
    // ignore
  }
}

watch(() => route.fullPath, () => {
  mobileMenuOpen.value = false
  menuOpen.value = false
})

function onResize() {
  positionAccountMenu()
  if (window.innerWidth > (auth.isAuthenticated ? 1280 : 960)) {
    mobileMenuOpen.value = false
  }
}

function onClickOutside(e) {
  const path = e.composedPath?.() ?? []
  const inside = element => element && (path.includes(element) || (e.target instanceof Node && element.contains(e.target)))
  if (!inside(accountMenuRoot.value) && !inside(accountMenuPanel.value)) menuOpen.value = false
}

watch(latestMessage, (message) => {
  if (!message) return

  /*
   * На странице диалогов счётчик ведёт она сама: открытый диалог тут же
   * помечается прочитанным. Запрос отсюда успевал вернуть старое число,
   * и в шапке висело «1» у уже прочитанного сообщения.
   */
  if (route.path.startsWith('/messages')) return

  loadChatUnread()
  startBlink()
})

watch(() => route.path, (path, previous) => {
  if (path.startsWith('/messages')) {
    stopBlink()
  } else if (previous?.startsWith('/messages')) {
    // Ушли из диалогов — сверяемся с сервером
    loadChatUnread()
  }
})

watch(() => auth.user?.id, (id) => {
  if (id && !desktopMessenger) { loadUnreadNotifications(); loadChatUnread() }
  else { unreadCount.value = 0; setChatUnread(0) }
}, { immediate:true })

let notifInterval = null
let chatInterval = null

onMounted(() => {
  if (!desktopMessenger) {
    notifInterval = setInterval(loadUnreadNotifications, 60000)
    chatInterval = setInterval(loadChatUnread, 60000)
  }

  window.addEventListener('resize', onResize)
  document.addEventListener('pointerdown', onClickOutside, true)
  document.addEventListener('click', onClickOutside, true)
  window.visualViewport?.addEventListener('resize', positionAccountMenu)
  window.visualViewport?.addEventListener('scroll', positionAccountMenu)
  document.addEventListener('keydown', closeMenusOnEscape)
})

onUnmounted(() => {
  if (notifInterval) clearInterval(notifInterval)
  if (chatInterval) clearInterval(chatInterval)

  window.removeEventListener('resize', onResize)
  document.removeEventListener('pointerdown', onClickOutside, true)
  document.removeEventListener('click', onClickOutside, true)
  window.visualViewport?.removeEventListener('resize', positionAccountMenu)
  window.visualViewport?.removeEventListener('scroll', positionAccountMenu)
  document.removeEventListener('keydown', closeMenusOnEscape)

  document.body.style.overflow = ''
})

function closeMenusOnEscape(event) {
  if (event.key !== 'Escape' || (!menuOpen.value && !mobileMenuOpen.value)) return
  const accountWasOpen = menuOpen.value
  menuOpen.value = false
  mobileMenuOpen.value = false
  document.querySelector(accountWasOpen ? '.user-button' : '.burger')?.focus()
}

function toggleMobile() {
  menuOpen.value = false
  mobileMenuOpen.value = !mobileMenuOpen.value
}

watch(mobileMenuOpen, (open) => {
  document.body.style.overflow = open ? 'hidden' : ''
})
</script>

<template>
  <main v-if="embeddedChat" class="client-messenger">
    <RouterView />
  </main>
  <div v-else class="app" :class="{ 'app--home': route.name === 'home', 'app--section-art': !liteMode && Boolean(sectionBackdrop), 'app--ranking': route.name === 'players', 'app--clans': route.name === 'clans', 'app--summit-flight': summitFlight }">

    <MountainBackdrop v-if="!liteMode" @flight="summitFlight = $event" />
    <SectionBackdrop v-if="!liteMode && sectionBackdrop" :scene="sectionBackdrop" />

    <VerifyEmailBanner v-if="auth.isAuthenticated" />

    <!-- =========================
         ШАПКА
    ========================== -->
    <header class="site-header" :class="{ 'site-header--signed-in': auth.isAuthenticated }">
      <div class="header-inner">

        <!-- Мобильная кнопка -->
        <button
            class="burger"
            :class="{ open: mobileMenuOpen }"
            @click="toggleMobile"
            :aria-expanded="mobileMenuOpen" aria-controls="site-mobile-menu" aria-label="Меню"
        >
          <span></span>
          <span></span>
          <span></span>
        </button>

        <!-- ЛОГО -->
        <RouterLink to="/" class="brand" aria-label="APEX TIERS — главная">
          <img class="brand-logo" :src="'/favicon-round.svg?v=2'" alt="" width="36" height="36" />

          <span class="brand-text">
            <span class="brand-main">APEX</span>
            <span class="brand-sub">TIERS</span>
          </span>
        </RouterLink>

        <!-- НАВИГАЦИЯ -->
        <nav class="main-nav" aria-label="Основные разделы">

          <RouterLink to="/" class="nav-link">
            <span>Главная</span>
          </RouterLink>

          <RouterLink to="/feed" class="nav-link"><span>Лента</span></RouterLink>
          <RouterLink to="/players" class="nav-link">
            <span>Рейтинг</span>
          </RouterLink>

          <RouterLink to="/clans" class="nav-link">
            <span>Кланы</span>
          </RouterLink>

          <RouterLink to="/forum" class="nav-link">
            <span>Форум</span>
          </RouterLink>

          <RouterLink to="/duels" class="nav-link"><span>Режимы</span></RouterLink>
          <RouterLink v-if="winterEnabled" to="/winter" class="nav-link"><span>Восхождение</span></RouterLink>

          <RouterLink to="/tournaments" class="nav-link">
            <span>Турниры</span>
          </RouterLink>

          <RouterLink to="/news" class="nav-link">
            <span>Новости</span>
          </RouterLink>


        </nav>

        <!-- ДЕЙСТВИЯ СПРАВА -->
        <div class="header-actions">
          <LauncherDownload v-if="clientPublic" compact />

          <!-- ПОИСК (Ctrl+K) -->
          <button
              type="button"
              class="search-trigger"
              aria-label="Поиск по сайту"
              @click="openPalette"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
              <circle cx="11" cy="11" r="7" />
              <path d="m20 20-3.5-3.5" stroke-linecap="round" />
            </svg>
            <span class="search-trigger__label">Поиск</span>
            <kbd class="search-trigger__kbd">{{ paletteShortcut }}</kbd>
          </button>

          <template v-if="!auth.initialized"><span class="header-auth-loading" role="status" aria-label="Загружается аккаунт"></span></template>
          <template v-else-if="!auth.isAuthenticated">

            <RouterLink to="/login" class="auth-link">
              Войти
            </RouterLink>

            <RouterLink to="/register" class="register-button">
              <span>Регистрация</span>
              <span class="button-arrow">→</span>
            </RouterLink>

          </template>

          <template v-else>

            <!-- APEXCOIN -->
            <CoinBadge />

            <!-- МОЙ КЛАН: тег на виду, точка — есть что сделать -->
            <RouterLink
                v-if="clanPulse"
                to="/my-clan"
                class="header-clan"
                :style="{ '--clan-color': clanPulse.clan.banner_color || '#8b5cf6' }"
                :title="clanPulse.checked_in ? 'Мой клан' : 'Мой клан — отметьтесь сегодня'"
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round">
                <path d="M12 2 3 6v6c0 5 3.8 9.3 9 10 5.2-.7 9-5 9-10V6l-9-4Z" />
              </svg>
              <span>{{ clanPulse.clan.tag }}</span>
              <i v-if="clanAttention > 0" class="header-clan__dot" />
            </RouterLink>

            <!-- ЧАТ -->
            <RouterLink
                to="/messages"
                class="header-action"
                title="Сообщения" aria-label="Сообщения"
            >
              <svg
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
              >
                <path
                    d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"
                />
              </svg>

              <span
                  v-if="chatUnread > 0"
                  class="notification-count"
              >
                {{ chatUnread > 99 ? '99+' : chatUnread }}
              </span>
            </RouterLink>

            <!-- УВЕДОМЛЕНИЯ -->
            <RouterLink
                to="/notifications"
                class="header-action"
                title="Уведомления" aria-label="Уведомления"
            >
              <svg
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
              >
                <path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9" />
                <path d="M10.3 21a1.94 1.94 0 0 0 3.4 0" />
              </svg>

              <span
                  v-if="unreadCount > 0"
                  class="notification-count"
              >
                {{ unreadCount > 99 ? '99+' : unreadCount }}
              </span>
            </RouterLink>

            <!-- ПРОФИЛЬ -->
            <div ref="accountMenuRoot" class="user-menu">

              <button
                  type="button"
                  class="user-button"
                  :aria-expanded="menuOpen" aria-controls="site-user-menu" aria-label="Меню аккаунта"
                  @click.stop="toggleAccountMenu"
              >

                <!-- На телефоне кнопки клана нет — «есть дела в клане» точкой здесь -->
                <i v-if="clanAttention > 0" class="user-button__dot"></i>

                <span class="user-avatar">
                  <img
                      v-if="auth.user?.avatar_url"
                      :src="auth.user.avatar_url"
                      :alt="auth.user.username"
                      class="avatar-img"
                  />

                  <template v-else>
                    {{ (auth.user?.username || 'И').charAt(0).toUpperCase() }}
                  </template>

                  <span class="online-dot"></span>
                </span>

                <span class="user-info">
                  <span class="user-name">
                    <UserName :user="auth.user" compact />
                  </span>

                  <span class="user-role">
                    {{ auth.user?.role === 'curator'
                      ? 'Куратор'
                      : auth.user?.role === 'admin'
                      ? 'Администратор'
                      : auth.user?.role === 'moderator'
                          ? 'Модератор'
                          : 'Игрок'
                    }}
                  </span>
                </span>

                <svg
                    class="chevron"
                    :class="{ open: menuOpen }"
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2"
                >
                  <path
                      d="m6 9 6 6 6-6"
                      stroke-linecap="round"
                      stroke-linejoin="round"
                  />
                </svg>

              </button>

              <!-- ВЫПАДАЮЩЕЕ МЕНЮ -->
              <Teleport to="body">
              <Transition name="dropdown">
                <div v-if="menuOpen" ref="accountMenuPanel" id="site-user-menu" class="dropdown account-dropdown" :style="accountMenuPosition">

                  <RouterLink to="/profile" class="dropdown-head" @click="menuOpen = false">
                    <span class="dropdown-avatar">
                      <img
                          v-if="auth.user?.avatar_url"
                          :src="auth.user.avatar_url"
                          :alt="auth.user.username"
                      />
                      <template v-else>
                        {{ (auth.user?.username || 'И').charAt(0).toUpperCase() }}
                      </template>
                    </span>

                    <div>
                      <strong>
                        <UserName :user="auth.user" compact />
                      </strong>
                      <span>Открыть профиль →</span>
                    </div>
                  </RouterLink>

                  <!-- Главное — плитками -->
                  <div class="dropdown-tiles">
                    <RouterLink to="/inventory" class="dropdown-tile" @click="menuOpen = false">
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M21 8 12 3 3 8v8l9 5 9-5V8Z" />
                        <path d="m3 8 9 5 9-5M12 13v8" />
                      </svg>
                      <span>Инвентарь</span>
                    </RouterLink>

                    <RouterLink to="/messages" class="dropdown-tile" @click="menuOpen = false">
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z" />
                      </svg>
                      <span>Сообщения</span>
                      <b v-if="chatUnread > 0" class="dropdown-tile__count">{{ chatUnread > 99 ? '99+' : chatUnread }}</b>
                    </RouterLink>

                    <RouterLink to="/notifications" class="dropdown-tile" @click="menuOpen = false">
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9" />
                        <path d="M10.3 21a1.94 1.94 0 0 0 3.4 0" />
                      </svg>
                      <span>Уведомления</span>
                      <b v-if="unreadCount > 0" class="dropdown-tile__count">{{ unreadCount > 99 ? '99+' : unreadCount }}</b>
                    </RouterLink>

                    <RouterLink to="/friends" class="dropdown-tile" @click="menuOpen = false">
                      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                        <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
                        <circle cx="9" cy="7" r="4" />
                        <path d="M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75" />
                      </svg>
                      <span>Друзья</span>
                    </RouterLink>
                  </div>

                  <!-- Клан: заметная карточка, чтобы о «Моём клане» знали -->
                  <RouterLink
                      v-if="auth.user?.clan_member && clanPulse"
                      to="/my-clan"
                      class="dropdown-clan"
                      :style="{ '--clan-color': clanPulse.clan.banner_color || '#8b5cf6' }"
                      @click="menuOpen = false"
                  >
                    <span class="dropdown-clan__avatar">
                      <img v-if="clanPulse.clan.avatar_url" :src="clanPulse.clan.avatar_url" :alt="clanPulse.clan.name" />
                      <template v-else>{{ clanPulse.clan.tag?.charAt(0) }}</template>
                    </span>

                    <span class="dropdown-clan__info">
                      <strong>[{{ clanPulse.clan.tag }}] {{ clanPulse.clan.name }}</strong>
                      <span>Мой клан · {{ clanPulse.level }} ур.</span>
                    </span>

                    <span v-if="!clanPulse.checked_in" class="dropdown-clan__chip dropdown-clan__chip--pulse">
                      Отметься
                    </span>
                    <span v-else-if="clanPulse.wars_active" class="dropdown-clan__chip">
                      КВ: {{ clanPulse.wars_active }}
                    </span>
                    <span v-else class="dropdown-clan__arrow">→</span>
                  </RouterLink>

                  <RouterLink
                      v-else-if="auth.user?.clan_member"
                      to="/my-clan"
                      class="dropdown-clan"
                      @click="menuOpen = false"
                  >
                    <span class="dropdown-clan__avatar">◆</span>
                    <span class="dropdown-clan__info">
                      <strong>Мой клан</strong>
                      <span>Отметки, войны, казна</span>
                    </span>
                    <span class="dropdown-clan__arrow">→</span>
                  </RouterLink>

                  <RouterLink
                      v-else
                      to="/clans"
                      class="dropdown-clan dropdown-clan--join"
                      @click="menuOpen = false"
                  >
                    <span class="dropdown-clan__avatar">＋</span>
                    <span class="dropdown-clan__info">
                      <strong>Найти клан</strong>
                      <span>Клановые войны, казна и уровень</span>
                    </span>
                    <span class="dropdown-clan__arrow">→</span>
                  </RouterLink>

                  <RouterLink to="/cases" class="dropdown-item" @click="menuOpen = false">
                    <svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                      <rect x="3" y="8" width="18" height="13" rx="2" />
                      <path d="M3 12h18M12 8v13M7.5 8a2.5 2.5 0 1 1 4.5-1.5A2.5 2.5 0 1 1 16.5 8" />
                    </svg>
                    <span>Кейсы</span>
                    <span v-if="dailyCaseAvailable" class="dropdown-free">Бесплатно</span>
                  </RouterLink>

                  <RouterLink to="/world" class="dropdown-item" @click="menuOpen = false">
                    <svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                      <path d="M3 20l5-9 4 6 3-4 6 7zM16 6a2 2 0 1 0 0-.1" />
                    </svg>
                    <span>Мир APEX</span>
                  </RouterLink>

                  

                  <LiteModeSwitch />
                  <button type="button" class="dropdown-item" @click="menuOpen = false; openQuickActionsSettings()"><svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/></svg><span>Быстрые действия</span></button>

                  <button type="button" class="dropdown-item" @click="openGuide">
                    <svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                      <circle cx="12" cy="12" r="9" />
                      <path d="m15.5 8.5-2 5-5 2 2-5 5-2Z" />
                    </svg>
                    <span>Путеводитель</span>
                  </button>

                  <RouterLink to="/support" class="dropdown-item" @click="menuOpen = false">
                    <svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                      <circle cx="12" cy="12" r="9" />
                      <path d="M9.1 9a3 3 0 0 1 5.8 1c0 2-3 2.5-3 4M12 17h.01" />
                    </svg>
                    <span>Техподдержка</span>
                  </RouterLink>

                  <!-- Служебное: только для ролей с доступом -->
                  <template v-if="staffLinks.length">
                    <div class="dropdown-label">Служебное</div>

                    <RouterLink
                        v-for="link in staffLinks"
                        :key="link.to"
                        :to="link.to"
                        class="dropdown-item"
                        @click="menuOpen = false"
                    >
                      <svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                        <path :d="link.icon" />
                      </svg>
                      <span>{{ link.label }}</span>
                    </RouterLink>
                  </template>

                  <div class="dropdown-divider"></div>

                  <button
                      class="dropdown-item danger"
                      @click="logout"
                  >
                    <svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                      <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9" />
                    </svg>
                    <span>Выйти</span>
                  </button>

                </div>
              </Transition>
              </Teleport>

            </div>

          </template>

        </div>
      </div>
    </header>

    <!-- =========================
         МОБИЛЬНОЕ МЕНЮ
    ========================== -->

    <Transition name="mobile-menu">
      <div
          v-if="mobileMenuOpen"
          id="site-mobile-menu" class="mobile-menu"
      >
        <!-- Игрок: аватар, ник, баланс — ведёт в профиль -->
        <RouterLink v-if="auth.isAuthenticated" to="/profile" class="mobile-user">
          <span class="dropdown-avatar">
            <img v-if="auth.user?.avatar_url" :src="auth.user.avatar_url" :alt="auth.user.username" />
            <template v-else>{{ (auth.user?.username || 'И').charAt(0).toUpperCase() }}</template>
          </span>
          <span class="mobile-user__info">
            <strong><UserName :user="auth.user" compact /></strong>
            <span>₳ {{ (auth.user?.apex_coins ?? 0).toLocaleString('ru-RU') }} · открыть профиль</span>
          </span>
          <span class="mobile-user__arrow">→</span>
        </RouterLink>

        <div v-else class="mobile-auth">
          <RouterLink to="/login" class="mobile-login">Войти</RouterLink>
          <RouterLink to="/register" class="mobile-register">
            Создать аккаунт
            <span>→</span>
          </RouterLink>
        </div>

        <button class="mobile-search" type="button" @click="openPalette">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>
          <span>Поиск по сайту</span>
        </button>
        <!-- Разделы сайта плитками -->
        <div class="mobile-label">Разделы</div>
        <LauncherDownload v-if="clientPublic" @click="mobileMenuOpen = false" />
        <nav class="mobile-tiles">
          <RouterLink v-for="link in MOBILE_SECTIONS" :key="link.to" :to="link.to" class="dropdown-tile mobile-tile">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <path :d="link.icon" />
            </svg>
            <span>{{ link.label }}</span>
          </RouterLink>
        </nav>

        <!-- Клан и кейсы — заметными карточками -->
        <RouterLink
            v-if="clanPulse"
            to="/my-clan"
            class="dropdown-clan"
            :style="{ '--clan-color': clanPulse.clan.banner_color || '#8b5cf6' }"
        >
          <span class="dropdown-clan__avatar">
            <img v-if="clanPulse.clan.avatar_url" :src="clanPulse.clan.avatar_url" :alt="clanPulse.clan.name" />
            <template v-else>{{ clanPulse.clan.tag?.charAt(0) }}</template>
          </span>
          <span class="dropdown-clan__info">
            <strong>[{{ clanPulse.clan.tag }}] {{ clanPulse.clan.name }}</strong>
            <span>Мой клан · {{ clanPulse.level }} ур.</span>
          </span>
          <span v-if="!clanPulse.checked_in" class="dropdown-clan__chip dropdown-clan__chip--pulse">Отметься</span>
          <span v-else class="dropdown-clan__arrow">→</span>
        </RouterLink>

        <RouterLink v-else-if="auth.isAuthenticated" to="/clans" class="dropdown-clan dropdown-clan--join">
          <span class="dropdown-clan__avatar">＋</span>
          <span class="dropdown-clan__info">
            <strong>Найти клан</strong>
            <span>Клановые войны, казна и уровень</span>
          </span>
          <span class="dropdown-clan__arrow">→</span>
        </RouterLink>

        <div class="mobile-shop-row">
          <RouterLink to="/cases" class="mobile-shop-card mobile-shop-card--cases">
            <strong>Кейсы</strong>
            <span>{{ dailyCaseAvailable ? 'Бесплатный ждёт!' : 'Сундуки с косметикой' }}</span>
            <i v-if="dailyCaseAvailable" class="mobile-shop-card__dot"></i>
          </RouterLink>
          <RouterLink to="/shop" class="mobile-shop-card mobile-shop-card--shop">
            <strong>Магазин</strong>
            <span>Наборы и косметика</span>
          </RouterLink>
        </div>

        <LiteModeSwitch />

        <template v-if="auth.isAuthenticated">
          <div class="mobile-label">Аккаунт</div>

          <button type="button" class="dropdown-item" @click="mobileMenuOpen = false; openQuickActionsSettings()"><svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/></svg><span>Быстрые действия</span></button>
          <nav class="mobile-list">
            <RouterLink v-for="link in MOBILE_ACCOUNT" :key="link.to" :to="link.to" class="dropdown-item">
              <svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                <path :d="link.icon" />
              </svg>
              <span>{{ link.label }}</span>
              <span v-if="link.count && link.count() > 0" class="dropdown-count">{{ link.count() > 99 ? '99+' : link.count() }}</span>
            </RouterLink>
          </nav>

          <template v-if="staffLinks.length">
            <div class="mobile-label">Служебное</div>
            <nav class="mobile-list">
              <RouterLink v-for="link in staffLinks" :key="link.to" :to="link.to" class="dropdown-item">
                <svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                  <path :d="link.icon" />
                </svg>
                <span>{{ link.label }}</span>
              </RouterLink>
            </nav>
          </template>

          <button class="dropdown-item danger mobile-logout" @click="logout">
            <svg class="dropdown-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9" />
            </svg>
            <span>Выйти</span>
          </button>
        </template>
      </div>
    </Transition>

    <Transition name="backdrop">
      <div
          v-if="mobileMenuOpen"
          class="mobile-backdrop"
          @click="mobileMenuOpen = false"
      />
    </Transition>

    <!-- =========================
         КОНТЕНТ
    ========================== -->

    <!-- Объявление и событие xN с «Пульта» админки -->
    <SiteAnnouncement />

    <main class="page">
      <!--
        Смена страницы с проявлением и лёгким подъёмом.
        mode="out-in" обязателен: без него уходящая и приходящая
        страницы накладываются друг на друга.
      -->
      <!--
        Ключ — имя маршрута, а не полный путь: смена параметров внутри
        одной страницы (например, диалога в сообщениях) не должна
        перезапускать переход всей страницы.
      -->
      <RouterView v-slot="{ Component, route }">
        <Transition :css="!liteMode" :name="pageTransition" :mode="liteMode || summitFlight ? undefined : 'out-in'">
          <component :is="Component" :key="route.name" />
        </Transition>
      </RouterView>
    </main>

    <!-- В сообщениях окно чата занимает всю высоту — подвал там лишний -->
    <SiteFooter v-if="!route.path.startsWith('/messages')" />

  </div>

  <TierTestBanner v-if="!embeddedChat && !['forum-topic','forum-new'].includes(route.name)" />
  <!-- Путеводитель для новичков: гид-питомец, первые шаги и подсветка -->
  <GuideCoach v-if="!embeddedChat && (!['forum-topic','forum-new'].includes(route.name) || route.query.guide==='1')" />

  <CommandPalette v-if="!embeddedChat" />
  <!-- Окно жалобы: открывается из профиля, чата и форума через openReport() -->
  <ReportDialog v-if="auth.isAuthenticated" />

  <NotificationToast
      v-if="!embeddedChat"
      :notification="latestNotification"
      :trigger="newNotificationArrived"
  />
</template>

<style scoped>
@import "@/layouts/AppLayout.css";
@import "@/layouts/HeaderPolish.css";

.client-messenger {
  height: 100dvh;
  overflow: hidden;
  color-scheme: dark;
  background: #100f16;
}

</style>
