import { winterEnabled } from '@/game/winter/availability.js'
import { createRouter, createWebHistory } from 'vue-router'
import { useTitleBlink } from '@/composables/core/useTitleBlink.js'
import { applySeo } from '@/utils/seo.js'

// Сразу грузится только главная — остальные страницы своими чанками,
// иначе профиль, магазин, кланы и форум попадали в стартовый бандл
import HomeView from '@/views/players/HomeView.vue'
const LoginView = () => import('@/views/auth/LoginView.vue')
const RegisterView = () => import('@/views/auth/RegisterView.vue')
const ProfileView = () => import('@/views/players/ProfileView.vue')
const PlayerView = () => import('@/views/players/PlayerView.vue')
const PlayersView = () => import('@/views/players/PlayersView.vue')
const FriendsView = () => import('@/views/friends/FriendsView.vue')
const NotificationsView = () => import('@/views/notifications/NotificationsView.vue')
const ClansView = () => import('@/views/clan/ClansView.vue')
const ClanCreateView = () => import('@/views/clan/ClanCreateView.vue')
const ShopView = () => import('@/views/shop/ShopView.vue')
const InventoryView = () => import('@/views/shop/InventoryView.vue')
const CasesView = () => import('@/views/shop/CasesView.vue')
const ClanView = () => import('@/views/clan/ClanView.vue')
const ForumView = () => import('@/views/forum/ForumView.vue')

// Старые вкладки «Моих питомцев» — теперь здания карты-мира
const PET_TABS = { expeditions: 'expeditions', arena: 'arena', gear: 'gear', dex: 'museum', top: 'hall' }

const router = createRouter({
  history: createWebHistory(),
  /*
   * Прокрутка при переходах:
   * - «Назад/вперёд» — туда, где был пользователь;
   * - якорь (/rules#rating) — к блоку, когда ленивая страница отрисуется;
   * - смена только query/hash той же страницы (фильтры, вкладки) — не дёргаем;
   * - любой другой переход — в начало страницы. Раньше позиция сохранялась,
   *   и, открыв клан из середины списка, человек оказывался внизу.
   */
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition

    if (to.hash) {
      return new Promise((resolve) => {
        setTimeout(() => resolve({ el: to.hash, top: 80, behavior: 'smooth' }), 350)
      })
    }

    if (to.path === from.path) return false

    return { top: 0 }
  },
  routes: [
    { path: '/guides/:topic?', name: 'guides', component: () => import('@/views/info/GuidesView.vue'), meta: { title: 'Гайды APEX' } },
    { path: '/feed', name: 'feed', component: () => import('@/views/feed/FeedView.vue'), meta: { title: 'Лента игроков и кланов' } },
    { path: '/feed/posts/:id', name: 'feed-post', component: () => import('@/views/feed/FeedPostView.vue'), meta: { title: 'Публикация' } },
    { path: '/dot-inbox', name: 'dot-inbox', component: () => import('@/views/DotInboxView.vue'), meta: { title: 'Связь с Оксаной' } },
    { path: '/', name: 'home', component: HomeView, meta: { title: 'Главная' } },
    { path: '/minecraft-login', name: 'minecraft-login', component: () => import('@/views/auth/MinecraftLoginView.vue'), meta: { title: 'Вход на сервер' } },
    { path: '/login', name: 'login', component: LoginView, meta: { title: 'Вход', guest: true } },
    {
      path: '/messages/:id?',
      name: 'messages',
      component: () => import('@/views/chat/Messages.vue'),
      meta: { title: 'Сообщения', requiresAuth: true },
    },
    { path: '/register', name: 'register', component: RegisterView, meta: { title: 'Регистрация', guest: true } },
    { path: '/profile', name: 'profile', component: ProfileView, meta: { title: 'Мой профиль', auth: true } },
    { path: '/settings/discord', name: 'discord-settings', component: () => import('@/views/players/DiscordSettingsView.vue'), meta: { title: 'Привязка Discord', auth: true } },
    // Короткая ссылка для плагина на сервере: сразу окно привязки ника
    {
      path: '/link-minecraft',
      redirect: (to) => ({ name: 'profile', query: to.query.nick ? { nick: to.query.nick } : {} }),
    },
    { path: '/players', name: 'players', component: PlayersView, meta: { title: 'Рейтинг' } },
    { path: '/players/:id', name: 'player', component: PlayerView, meta: { title: 'Профиль игрока' } },
    // Каноничная красивая ссылка на профиль: /user/Ник (или /user/3)
    { path: '/user/:id', name: 'user', component: PlayerView, meta: { title: 'Профиль игрока' } },
    // История дуэлей с Minecraft-сервера: своя и чужая
    { path: '/duels/:id?', name: 'duels', component: () => import('@/views/minecraft/DuelsView.vue'), meta: { title: 'Дуэли, BedWars и FastBridge' } },
    { path: '/achievements', name: 'achievements', component: () => import('@/views/achievements/AchievementsView.vue'), meta: { title: 'Ачивки', auth: true } },
    // Сравнение двух игроков: /compare?a=Ник&b=Ник
    { path: '/compare', name: 'compare', component: () => import('@/views/players/CompareView.vue'), meta: { title: 'Сравнение игроков', auth: true } },
    { path: '/friends', name: 'friends', component: FriendsView, meta: { title: 'Друзья', auth: true } },
    { path: '/notifications', name: 'notifications', component: NotificationsView, meta: { title: 'Уведомления', auth: true } },
    { path: '/clans', name: 'clans', component: ClansView, meta: { title: 'Кланы' } },
    { path: '/news', name: 'news', component: () => import('@/views/news/NewsView.vue'), meta: { title: 'Новости' } },
    { path: '/my-clan', name: 'my-clan', component: () => import('@/views/clan/MyClanView.vue'), meta: { title: 'Мой клан', auth: true } },
    { path: '/forgot-password', name: 'forgot-password', component: () => import('@/views/auth/ForgotPasswordView.vue'), meta: { title: 'Восстановление пароля' } },
    { path: '/reset-password', name: 'reset-password', component: () => import('@/views/auth/ResetPasswordView.vue'), meta: { title: 'Сброс пароля' } },
    { path: '/verify-email', name: 'verify-email', component: () => import('@/views/auth/VerifyEmailView.vue'), meta: { title: 'Подтверждение почты', guest: true } },
    { path: '/news/:id', name: 'news-item', component: () => import('@/views/news/NewsItemView.vue'), meta: { title: 'Новость' } },
    ...(import.meta.env.VITE_APEX_CLIENT_PUBLIC === 'true' ? [{ path: '/client', name: 'apex-client', component: () => import('@/views/client/ClientView.vue'), meta: { title: 'APEX Client' } }] : []),
    { path: '/donate', name: 'donate', component: () => import('@/views/shop/DonateView.vue'), meta: { title: 'Поддержать APEX' } },
    { path: '/donate/documents/:slug', name: 'donation-document', component: () => import('@/views/shop/DonationDocumentView.vue'), meta: { title: 'Условия покупки' } },
    { path: '/shop', name: 'shop', component: ShopView, meta: { title: 'Магазин' } },
    { path: '/inventory', name: 'inventory', component: InventoryView, meta: { title: 'Инвентарь', auth: true } },
    { path: '/cases', name: 'cases', component: CasesView, meta: { title: 'Кейсы' } },
    { path: '/world', name: 'world', component: () => import('@/views/pets/WorldAccessView.vue'), meta: { title: 'Мир APEX' } },
    { path: '/farm', name: 'farm', redirect: (to) => ({ name: 'world', query: { at: to.query.tab === 'personal' ? 'personal' : 'farm' } }) },
    { path: '/pets', name: 'pets', redirect: (to) => ({ name: 'world', query: { at: PET_TABS[to.query.tab] ?? 'pets' } }) },
    { path: '/pets/dungeon', name: 'dungeons', redirect: { name: 'world', query: { at: 'dungeon' } } },
    ...(winterEnabled ? [{ path: '/winter', name: 'winter', component: () => import('@/views/games/WinterClimbView.vue'), meta: { title: 'Новогоднее восхождение' } }] : []),
    { path: '/miner', name: 'miner', component: () => import('@/views/games/MinerView.vue'), meta: { title: 'Шахтёр', auth: true } },
    { path: '/auction', name: 'auction', component: () => import('@/views/shop/AuctionView.vue'), meta: { title: 'Аукцион питомцев' } },
    { path: '/wallet', name: 'wallet', component: () => import('@/views/shop/WalletView.vue'), meta: { title: 'Кошелёк', auth: true } },
    { path: '/forum', name: 'forum', component: ForumView, meta: { title: 'Форум' } },
    { path: '/changelog/:slug?', name: 'changelog', component: () => import('@/views/info/ChangelogView.vue'), meta: { title: 'Что нового' } },
    { path: '/roadmap', name: 'roadmap', component: () => import('@/views/info/RoadmapView.vue'), meta: { title: 'Роадмап' } },
    { path: '/support/:id(\\d+)?', name: 'support', component: () => import('@/views/support/SupportView.vue'), meta: { title: 'Техподдержка', auth: true } },
    { path: '/forum/new', name: 'forum-new', component: () => import('@/views/forum/ForumNewView.vue'), meta: { title: 'Новая тема', auth: true } },
    // Без whereNumber: при обновлении страницы маршрут должен совпасть.
    // Регулярка в строке JS требует двойного экранирования (\\d), иначе это литерал «d».
    { path: '/forum/:id', name: 'forum-topic', component: () => import('@/views/forum/ForumTopicView.vue'), meta: { title: 'Тема форума' } },
    { path: '/clans/create', name: 'clan-create', component: ClanCreateView, meta: { title: 'Создать клан', auth: true } },
    { path: '/admin', name: 'admin', component: () => import('@/views/admin/AdminView.vue'), meta: { title: 'Админ-панель', auth: true, role: ['moderator', 'admin', 'curator', 'server_admin', 'helper', 'screensharer'] } },
    { path: '/clans/:id', name: 'clan', component: ClanView, meta: { title: 'Клан' } },
    // Каноничная красивая ссылка на клан: /clan/Имя_клана (или /clan/7)
    { path: '/clan/:id', name: 'clan-slug', component: ClanView, meta: { title: 'Клан' } },
    { path: '/tournaments', name: 'tournaments', component: () => import('@/views/tournaments/TournamentsView.vue'), meta: { title: 'Турниры' } },
    { path: '/respects', name: 'respects', component: () => import('@/views/players/RespectsTopView.vue'), meta: { title: 'Самые уважаемые' } },
    { path: '/tester', name: 'tester', component: () => import('@/views/tiers/TesterView.vue'), meta: { title: 'Тестер', auth: true, role: ['tester', 'admin'], permissions: ['tier-conduct'] } },
    { path: '/tester-dashboard', name: 'tester-dashboard', component: () => import('@/views/tiers/TesterDashboardView.vue'), meta: { title: 'Кабинет тестера', auth: true, role: ['tester', 'admin'], permissions: ['tier-conduct'] } },
    { path: '/bridge-review', name: 'bridge-review', component: () => import('@/views/bridge/BridgeReviewView.vue'), meta: { title: 'Проверка бриджа', auth: true, role: ['bridge_tester', 'bridge_curator', 'admin'], permissions: ['bridge-queue', 'bridge-history', 'bridge-ranks'] } },
    { path: '/bridge-curator', name: 'bridge-curator', component: () => import('@/views/bridge/BridgeCuratorView.vue'), meta: { title: 'Виды бриджа', auth: true, role: ['bridge_curator', 'admin'], permissions: ['bridge-catalog'] } },
    { path: '/tournaments/:id', name: 'tournament', component: () => import('@/views/tournaments/TournamentView.vue'), meta: { title: 'Турнир', auth: true } },
    { path: '/rules', name: 'rules', component: () => import('@/views/info/RulesView.vue'), meta: { title: 'Правила тир-тестов' } },
    { path: '/about', name: 'about', component: () => import('@/views/info/AboutView.vue'), meta: { title: 'О проекте' } },
    { path: '/stats', name: 'stats', component: () => import('@/views/info/StatsView.vue'), meta: { title: 'Статистика' } },
    { path: '/status', name: 'status', component: () => import('@/views/info/StatusView.vue'), meta: { title: 'Статус сервера' } },
    // Последним: всё, что не совпало с маршрутами выше
    { path: '/:pathMatch(.*)*', name: 'not-found', component: () => import('@/views/NotFoundView.vue'), meta: { title: 'Страница не найдена' } },
  ],
})

const APP_NAME = 'APEX TIERS'
const { setBaseTitle } = useTitleBlink()

router.afterEach((to) => {
  const title = to.meta?.title
  const full = title ? `${title} · ${APP_NAME}` : APP_NAME
  // Описание, canonical и og-теги — для поисковиков и превью ссылок
  setBaseTitle(applySeo(to, full))
})

export default router
