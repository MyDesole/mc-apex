<?php

use App\Domains\Achievements\Controllers\Api\AchievementController;
use App\Domains\Achievements\Controllers\Api\Admin\AchievementController as AdminAchievementController;
use App\Domains\Activity\Controllers\Api\ActivityController;
use App\Domains\Auth\Controllers\Api\AuthController;
use App\Domains\Auth\Controllers\Api\PasswordResetController;
use App\Domains\Bridge\Controllers\Api\Admin\BridgeAdminController;
use App\Domains\Bridge\Controllers\Api\BridgeController;
use App\Domains\Bridge\Controllers\Api\BridgeVideoController;
use App\Domains\Bridge\Controllers\Api\Curator\BridgeTechniqueController as CuratorBridgeTechniqueController;
// === Публичные контроллеры ===
use App\Domains\Bridge\Controllers\Api\Tester\BridgeReviewController;
use App\Domains\Chat\Controllers\Api\ChatController;
use App\Domains\Chat\Controllers\Api\PresenceController;
use App\Domains\Clan\Controllers\Api\Admin\ClanController as AdminClanController;
use App\Domains\Clan\Controllers\Api\Admin\ClanStatsController as AdminClanStatsController;
use App\Domains\Clan\Controllers\Api\Admin\CommentController as AdminCommentController;
use App\Domains\Clan\Controllers\Api\ClanEventCommentController;
use App\Domains\Clan\Controllers\Api\ClanForumController;
use App\Domains\Clan\Controllers\Api\ClanResourceController;
use App\Domains\Clan\Controllers\Api\ClanRoleController;
// === Tester ===
use App\Domains\Clan\Controllers\Api\MyClanController;
use App\Domains\Clan\Controllers\ClanController;
use App\Domains\Clan\Controllers\ClanEventController;
use App\Domains\Clan\Controllers\ClanInvitationController;
use App\Domains\Clan\Controllers\ClanWarController;
use App\Domains\Control\Controllers\ControlController;
use App\Domains\Core\Controllers\Api\Admin\SiteSettingsController;
use App\Domains\Core\Controllers\Api\GuidesController;
use App\Domains\Core\Controllers\Api\LaunchAnnouncementsController;
use App\Domains\Core\Controllers\Api\SiteController;
// === Admin ===
use App\Domains\Discord\Middleware\DiscordIdempotency;
use App\Domains\DotInbox\Controllers\DotInboxController;
use App\Domains\Feed\Controllers\FeedController;
use App\Domains\Feed\Controllers\FeedPreferencesController;
use App\Domains\Forum\Controllers\Api\Admin\ForumController as AdminForumController;
use App\Domains\Forum\Controllers\Api\ForumController;
use App\Domains\Friends\Controllers\FriendController;
use App\Domains\Games\Controllers\MinerController;
use App\Domains\Games\Frontier\FrontierController;
// === Магазин и ApexCoin ===
use App\Domains\Games\Frontier\FrontierLaunchController;
use App\Domains\Games\Winter\WinterController;
use App\Domains\Games\Winter\WinterLaunchController;
use App\Domains\Minecraft\Controllers\Api\Admin\ServerRankController;
// === Форум ===
use App\Domains\Minecraft\Controllers\Api\ClientCosmeticController;
use App\Domains\Minecraft\Controllers\Api\FastBridgeShopController;
use App\Domains\Minecraft\Controllers\Api\LauncherAccountController;
/*
|--------------------------------------------------------------------------
| ПУБЛИЧНЫЕ РОУТЫ (без авторизации)
|--------------------------------------------------------------------------
*/
use App\Domains\Minecraft\Controllers\Api\LauncherController;
use App\Domains\Minecraft\Controllers\Api\LauncherDiagnosticController;
use App\Domains\Minecraft\Controllers\Api\LauncherDownloadController;
use App\Domains\Minecraft\Controllers\Api\MinecraftBrowserLoginController;
use App\Domains\Minecraft\Controllers\Api\MinecraftClanWarController;
use App\Domains\Minecraft\Controllers\Api\MinecraftIntegrationController;
use App\Domains\Minecraft\Controllers\Api\MinecraftLinkController;
use App\Domains\Minecraft\Controllers\Api\MinecraftModesController;
use App\Domains\Minecraft\Controllers\Api\MinecraftReportController;
use App\Domains\Minecraft\Controllers\Api\MinecraftServerController;
use App\Domains\Minecraft\Controllers\Api\MinecraftSkinController;
use App\Domains\Minecraft\Controllers\Api\MinecraftStatsController;
use App\Domains\Minecraft\Controllers\Api\ModController;
use App\Domains\Minecraft\Controllers\Api\WorkshopController;
use App\Domains\Moderation\Controllers\DashboardController;
use App\Domains\Moderation\Controllers\PlayerAdminController;
use App\Domains\Moderation\Controllers\ProjectReportController;
use App\Domains\Moderation\Controllers\PunishmentController;
use App\Domains\Moderation\Controllers\ReportController;
use App\Domains\Moderation\Controllers\ScreenshareController;
use App\Domains\News\Controllers\Api\Admin\NewsController as AdminNewsController;
use App\Domains\News\Controllers\Api\NewsController;
use App\Domains\Notifications\Controllers\NotificationController;
use App\Domains\Players\Controllers\Api\DonorShowcaseController;
use App\Domains\Players\Controllers\Api\DungeonController;
use App\Domains\Players\Controllers\Api\EchoAdventureController;
use App\Domains\Players\Controllers\Api\EchoCampaignController;
use App\Domains\Players\Controllers\Api\EchoExpeditionController;
use App\Domains\Players\Controllers\Api\EchoQuarterController;
use App\Domains\Players\Controllers\Api\GuideController;
use App\Domains\Players\Controllers\Api\LuckWheelController;
use App\Domains\Players\Controllers\Api\MarketController;
use App\Domains\Players\Controllers\Api\PetController;
use App\Domains\Players\Controllers\Api\PetFarmController;
use App\Domains\Players\Controllers\Api\PetHubController;
use App\Domains\Players\Controllers\Api\ProfileBuilderController;
use App\Domains\Players\Controllers\Api\ProfileRecommendationController;
use App\Domains\Players\Controllers\Api\QuestController;
use App\Domains\Players\Controllers\Api\RaidController;
use App\Domains\Players\Controllers\Api\RankingController;
use App\Domains\Players\Controllers\Api\RespectController;
use App\Domains\Players\Controllers\Api\StatsController;
use App\Domains\Players\Controllers\Api\TalentController;
use App\Domains\Players\Controllers\Api\WorldController;
use App\Domains\Players\Controllers\HomeController;
use App\Domains\Players\Controllers\PlayerController;
use App\Domains\Players\Controllers\TopController;
use App\Domains\Project\Controllers\AdminProjectController;
use App\Domains\Project\Controllers\ProjectController;
use App\Domains\Search\Controllers\Api\SearchController;
use App\Domains\Seasons\Controllers\SeasonController;
use App\Domains\Server\Controllers\Api\Admin\ServerController;
use App\Domains\Server\Controllers\Api\Admin\ServerFilesController;
use App\Domains\Shop\Controllers\Api\Admin\ShopController as AdminShopController;
use App\Domains\Shop\Controllers\Api\AdminInventoryController;
use App\Domains\Shop\Controllers\Api\DonationController;
use App\Domains\Shop\Controllers\Api\InventoryTradeController;
use App\Domains\Shop\Controllers\Api\LootCaseController;
use App\Domains\Shop\Controllers\Api\PetAuctionController;
use App\Domains\Shop\Controllers\Api\ShopController;
use App\Domains\Support\Controllers\AdminSupportController;
use App\Domains\Support\Controllers\SupportController;
use App\Domains\Testers\Controllers\Api\Admin\TesterController;
use App\Domains\Testers\Controllers\Api\Player\TesterSlotController;
use App\Domains\Testers\Controllers\Api\Tester\PayoutController;
use App\Domains\Testers\Controllers\Api\Tester\SlotController;
use App\Domains\Tiers\Controllers\Api\Admin\AspectController as AdminAspectController;
use App\Domains\Tiers\Controllers\Api\Tester\TierTestController as TesterTierTestController;
use App\Domains\Tiers\Controllers\TierTestAppealController;
use App\Domains\Tiers\Controllers\TierTestChatController;
use App\Domains\Tiers\Controllers\TierTestController;
use App\Domains\Tiers\Controllers\TierTestFeedbackController;
use App\Domains\Tournaments\Controllers\Api\Admin\TournamentController as AdminTournamentController;
use App\Domains\Tournaments\Controllers\Api\TournamentController;
use App\Domains\Users\Controllers\Api\Admin\RoleController as AdminRoleController;
use App\Domains\Users\Controllers\Api\Admin\StaffMembershipController;
use App\Domains\Users\Controllers\Api\Admin\StaffPermissionController;
use App\Domains\Users\Controllers\Api\Admin\StaffRoleController;
use App\Domains\Users\Controllers\Api\Admin\UserController as AdminUserController;
use App\Domains\Wallet\Controllers\Api\GiftController;
use App\Domains\Wallet\Controllers\Api\WalletController;
use App\Http\Middleware\EnsureFrontierEnabled;
use App\Http\Middleware\EnsureUserIsNotBanned;
use App\Http\Middleware\TouchLastSeen;
use Illuminate\Foundation\Auth\EmailVerificationRequest;
use Illuminate\Support\Facades\Route;
use Laravel\Sanctum\Http\Middleware\EnsureFrontendRequestsAreStateful;

Route::prefix('auth')->group(function () {
    Route::post('/forgot-password', [PasswordResetController::class, 'forgot'])
        ->middleware('throttle:3,1');
    Route::post('/reset-password', [PasswordResetController::class, 'reset'])
        ->middleware('throttle:5,1');
});
Route::prefix('auth')->group(function () {
    // Регистрация (3 шага)
    Route::post('/login', [AuthController::class, 'login']);

    // Выключенная регистрация останавливает уже на первом шаге — до письма с кодом
    Route::post('/register/send-code', [AuthController::class, 'sendVerificationCode'])
        ->middleware(['throttle:3,1', 'feature:registration']);

    Route::post('/register/verify-code', [AuthController::class, 'verifyCode'])
        ->middleware('throttle:10,1');

    Route::post('/register', [AuthController::class, 'register'])->middleware('feature:registration');
});

Route::get('/email/verify/{id}/{hash}', function (EmailVerificationRequest $request) {
    $request->fulfill();

    return redirect(config('app.frontend_url').'/profile?verified=1');
})->middleware(['signed', 'throttle:6,1'])->name('verification.verify');

/*
|--------------------------------------------------------------------------
| МАГАЗИН (публично) — apex:shop-public
|--------------------------------------------------------------------------
| Точные пути объявлены раньше параметрического: Laravel берёт первый
| совпавший роут, поэтому '{shopItem}' ушёл бы в конец блока.
*/
Route::get('/shop', [ShopController::class, 'index']);
Route::get('/shop/priority-candidates', [ShopController::class, 'priorityCandidates'])
    ->middleware('auth:sanctum');
Route::get('/shop/inventory', [ShopController::class, 'inventory'])
    ->middleware('auth:sanctum');
Route::get('/shop/{shopItem}', [ShopController::class, 'show'])->whereNumber('shopItem');

// Личная витрина донатера: опубликованное оформление видно всем
Route::get('/players/{user}/showcase', [DonorShowcaseController::class, 'show'])->whereNumber('user')->middleware('throttle:60,1');

// Гостевая книга профиля: читать могут все
Route::get('/players/{user}/guestbook', [ProfileBuilderController::class, 'guestbook'])
    ->whereNumber('user');

// Респекты профиля видны всем; топ недели доступен вошедшим игрокам.
Route::get('/players/{user}/respects', [RespectController::class, 'show'])
    ->whereNumber('user');
Route::get('/respects/top', [RespectController::class, 'top'])->middleware('auth:sanctum');

// Опрос в профиле: результаты видны всем
Route::get('/players/{user}/polls/{block}', [ProfileBuilderController::class, 'poll'])
    ->whereNumber('user')
    ->where('block', '[a-z0-9]{1,16}');

// Питомец профиля: состояние видно всем (до /players/{user}, иначе перехватит)
Route::get('/players/{user}/pet', [PetController::class, 'show'])
    ->whereNumber('user');

// Карточки тиммейтов для блока профиля (до /players/{user}, иначе перехватит)
Route::get('/players/teammates', [ProfileBuilderController::class, 'teammates'])
    ->middleware('throttle:60,1');

// Аукцион питомцев: лоты видны и гостям
Route::get('/auctions', [PetAuctionController::class, 'index']);
Route::get('/auctions/{auction}', [PetAuctionController::class, 'show'])->whereNumber('auction');
Route::get('/auctions/{auction}/messages', [PetAuctionController::class, 'messages'])->whereNumber('auction');

// Топ питомцев сервера — открыт и гостям
Route::get('/pets/top', [PetHubController::class, 'top']);

// Кейсы с косметикой: витрина видна и гостям
Route::get('/cases', [LootCaseController::class, 'index']);
Route::get('/cases/status', [LootCaseController::class, 'status']);
Route::get('/players/{user}/recommendations', [ProfileRecommendationController::class, 'index'])
    ->whereNumber('user');

// Home (главная)
Route::get('/home', [HomeController::class, 'index']);
Route::get('/top', [TopController::class, 'index']);

// Новости
Route::get('/news', [NewsController::class, 'index']);
Route::get('/news/{news}', [NewsController::class, 'show'])->whereNumber('news');

// Турниры (просмотр)
Route::get('/tournaments', [TournamentController::class, 'index']);
Route::get('/tournaments/{tournament}', [TournamentController::class, 'show'])->whereNumber('tournament');

// Кланы (просмотр)
Route::get('/clans', [ClanController::class, 'index']);
Route::get('/clans/top', [ClanController::class, 'top'])->middleware(['auth:sanctum', 'role:admin']);

// Просмотр клана доступен и гостям: /api/clans/Имя_клана или /api/clans/7
// apex:public-clan-show
Route::get('/clans/{clan}', [ClanController::class, 'show']);

// Список игроков отдаёт рейтинг: /api/ranking (RankingController)

// Рейтинг с курсорной пагинацией — apex:ranking
Route::get('/ranking', [RankingController::class, 'index']);

// Профиль открывается и по id, и по нику: /api/users/Ник
Route::get('/players/{user}', [PlayerController::class, 'show']);

// Скин из Minecraft по привязанному нику — для 3D-модели и карточки игрока
Route::get('/players/{user}/skin', [MinecraftSkinController::class, 'show'])
    ->middleware('throttle:60,1');

// Командная палитра (Ctrl+K): поиск по игрокам, кланам, форуму и новостям
Route::get('/search', [SearchController::class, 'index'])
    ->middleware('throttle:90,1');

// Лента «Сейчас на APEX»: новые события приходят по публичному каналу activity
Route::get('/activity', [ActivityController::class, 'index']);

// Публичная статистика проекта
Route::get('/stats', [StatsController::class, 'index']);

// Чейнджлог и роадмап — публичные страницы
Route::get('/changelog', [ProjectController::class, 'changelog']);
Route::get('/changelog/{slug}', [ProjectController::class, 'entry'])->where('slug', '[a-z0-9-]+');
Route::get('/roadmap', [ProjectController::class, 'roadmap']);

// Сезоны рейтинга
Route::get('/seasons', [SeasonController::class, 'index']);
Route::get('/seasons/{season}', [SeasonController::class, 'show'])->whereNumber('season');
Route::get('/players/{user}/seasons', [SeasonController::class, 'player'])->whereNumber('user');

// Подвал, статус Minecraft-сервера и команда проекта
Route::get('/site', [SiteController::class, 'index']);
Route::get('/site/server-status', [SiteController::class, 'serverStatus'])
    ->middleware('throttle:60,1');
Route::get('/site/team', [SiteController::class, 'team']);

/*
|--------------------------------------------------------------------------
| МАЙНКРАФТ-СЕРВЕР
|--------------------------------------------------------------------------
|
| Сюда ходит плагин, а не браузер. Доступ по общему секрету в заголовке
| X-Minecraft-Server-Key, поэтому группа вынесена из-под сессий.
*/
require __DIR__.'/discord.php';

Route::middleware('minecraft.server')->prefix('minecraft')->group(function () {
    Route::prefix('screenshares')->name('game.screenshares.')
        ->withoutMiddleware([EnsureFrontendRequestsAreStateful::class, EnsureUserIsNotBanned::class, TouchLastSeen::class])
        ->middleware(DiscordIdempotency::class)
        ->controller(ScreenshareController::class)->group(function (): void {
            Route::get('/', 'index')->name('index');
            Route::post('/', 'store')->name('store');
            Route::post('/direct', 'direct')->name('direct');
            Route::post('/{check}/claim', 'claim')->whereNumber('check')->name('claim');
            Route::post('/{check}/status', 'status')->whereNumber('check')->name('status');
            Route::post('/{check}/messages', 'message')->whereNumber('check')->name('message');
            Route::post('/{check}/result', 'result')->whereNumber('check')->name('result');
        });

    Route::controller(PunishmentController::class)->group(function (): void {
        Route::get('/commands', 'commands')->name('game.punishments.commands');
        Route::post('/commands/{command}/result', 'commandResult')->whereNumber('command')->name('game.punishments.result');
        Route::get('/punishments', 'index')->name('game.punishments.index');
        Route::get('/punishments/active', 'active')->name('game.punishments.active');
        Route::post('/punishments', 'issue')->middleware(DiscordIdempotency::class)->name('game.punishments.issue');
        Route::post('/punishments/{punishment}/lift', 'lift')->whereNumber('punishment')->middleware(DiscordIdempotency::class)->name('game.punishments.lift');
        Route::post('/logins', 'login')->name('game.punishments.login');
    });

    // Заявлен ли ник и на какой аккаунт — по этому плагин решает, что делать
    Route::post('/nickname/resolve', [MinecraftServerController::class, 'resolve']);

    Route::post('/auth/login', [MinecraftServerController::class, 'login']);
    Route::post('/auth/browser/start', [MinecraftBrowserLoginController::class, 'start'])->middleware('throttle:120,1');
    Route::post('/auth/browser/poll', [MinecraftBrowserLoginController::class, 'poll']);
    Route::post('/auth/browser/cancel', [MinecraftBrowserLoginController::class, 'poll'])->name('minecraft.browser.cancel');
    Route::post('/profile', [MinecraftServerController::class, 'profile']);

    // Инструменты админа: на какой аккаунт заявлен ник и как его освободить
    // Плагин тир-тестов: меню тестера и тиры для чата/таблисты
    Route::get('/tier-tests', [MinecraftServerController::class, 'tierTests']);
    Route::post('/tier-tests/{test}/invite', [MinecraftServerController::class, 'tierTestInvite'])->whereNumber('test');
    Route::post('/tier-tests/{test}/finish', [MinecraftServerController::class, 'tierTestFinish'])->whereNumber('test');
    Route::get('/tiers', [MinecraftServerController::class, 'tiers']);
    Route::post('/reports', [MinecraftReportController::class, 'store'])->middleware('throttle:120,1');
    Route::get('/clan-wars', [MinecraftClanWarController::class, 'index']);
    Route::post('/clan-wars/{war}/result', [MinecraftClanWarController::class, 'result'])->whereNumber('war');
    Route::post('/clan-wars/{war}/admissions', [MinecraftClanWarController::class, 'admissions'])->whereNumber('war');
    Route::get('/skin', [MinecraftServerController::class, 'skin']);

    Route::post('/admin/lookup', [MinecraftServerController::class, 'lookup']);
    Route::post('/admin/unlink', [MinecraftServerController::class, 'unlink']);

    Route::post('/fastbridge/shop', [FastBridgeShopController::class, 'show']);
    Route::post('/fastbridge/shop/purchase', [FastBridgeShopController::class, 'purchase']);

    Route::post('/stats', [App\Domains\Minecraft\Controllers\MinecraftStatsController::class, 'store']);

    Route::post('/modes/snapshot', [MinecraftModesController::class, 'store'])->middleware('throttle:10,1');

    // Итоги дуэлей Alley, очередь выдач лобби-покупок и список онлайна
    Route::post('/duels', [MinecraftIntegrationController::class, 'storeDuel']);
    Route::get('/grants', [MinecraftIntegrationController::class, 'grants']);
    Route::post('/grants/{grant}/ack', [MinecraftIntegrationController::class, 'ackGrant'])->whereNumber('grant');
    Route::post('/presence', [MinecraftIntegrationController::class, 'presence']);
});

// Клиентский мод APEX: публичные данные игрока без авторизации, с лимитами
Route::prefix('mod')->group(function () {
    Route::get('/player/{query}', [ModController::class, 'player'])
        ->middleware('throttle:30,1');
    Route::post('/tiers', [ModController::class, 'tiers'])
        ->middleware('throttle:60,1');
});

// Данные сервера для сайта: дуэли игрока, топ кланов по дуэлям, кто в игре
Route::get('/minecraft/modes/{mode}', [MinecraftModesController::class, 'show'])->whereIn('mode', ['bedwars', 'fastbridge', 'buildffa', 'gemrush'])->middleware('throttle:60,1');
Route::get('/players/{user}/duels', [MinecraftStatsController::class, 'playerDuels'])
    ->middleware('throttle:60,1');
Route::get('/minecraft/duels/recent', [MinecraftStatsController::class, 'recent'])->middleware('throttle:60,1');
Route::get('/minecraft/clan-duels', [MinecraftStatsController::class, 'clanBoard'])
    ->middleware('throttle:60,1');
Route::get('/minecraft/online', [MinecraftStatsController::class, 'online'])
    ->middleware('throttle:60,1');

/*
 * Видео бридж-заявки. Лежит в закрытом хранилище, поэтому доступ только по
 * подписанной ссылке с ограниченным сроком — прямого адреса к файлу нет.
 */
Route::get('/bridge/videos/{submission}', [BridgeVideoController::class, 'show'])
    ->middleware('signed')
    ->name('bridge.video')
    ->whereNumber('submission');
Route::get('/users/{user}', [PlayerController::class, 'show']);

/*
|--------------------------------------------------------------------------
| АВТОРИЗОВАННЫЕ РОУТЫ
|--------------------------------------------------------------------------
*/

/*
|--------------------------------------------------------------------------
| ФОРУМ (публично) — apex:forum-public
|--------------------------------------------------------------------------
*/
Route::prefix('forum')->group(function () {
    Route::get('/', [ForumController::class, 'index']);
    Route::get('/topics', [ForumController::class, 'topics']);
    Route::get('/search', [ForumController::class, 'search']);
    Route::get('/topics/{topic}', [ForumController::class, 'show'])->whereNumber('topic');
    Route::get('/attachments/{attachment}/download', [ForumController::class, 'download'])->whereNumber('attachment');
});
Route::get('/winter', [WinterController::class, 'show'])->middleware('throttle:60,1');
Route::middleware('auth:sanctum')->prefix('winter')->group(function () {
    Route::post('/launch-dismiss', [WinterLaunchController::class, 'dismiss'])->middleware('throttle:10,1');
    Route::post('/launch-impression', [WinterLaunchController::class, 'claim'])->middleware('throttle:10,1');
    Route::post('/upgrades', [WinterController::class, 'buyUpgrade'])->middleware('throttle:20,1');
    Route::post('/life', [WinterController::class, 'buyLife'])->middleware('throttle:10,1');
    Route::post('/start', [WinterController::class, 'start'])->middleware('throttle:15,1');
    Route::post('/sync', [WinterController::class, 'sync'])->middleware('throttle:90,1');
});

Route::middleware([EnsureFrontierEnabled::class, 'auth:sanctum'])->group(function () {
    Route::get('/frontier', [FrontierController::class, 'show'])->middleware('throttle:30,1');
    Route::post('/frontier/launch-impression', FrontierLaunchController::class.'@claim')->middleware('throttle:10,1');
    Route::post('/frontier', [FrontierController::class, 'act'])->middleware('throttle:25,1');
});

Route::middleware('auth:sanctum')->group(function () {

    Route::post('/email/verification-notification', function (Request $request) {
        if ($request->user()->hasVerifiedEmail()) {
            return response()->json(['message' => 'Email уже подтверждён.']);
        }

        $request->user()->sendEmailVerificationNotification();

        return response()->json(['message' => 'Письмо отправлено повторно.']);
    })->middleware('throttle:6,1');

    /*
    |----------------------------------------------------------------------
    | AUTH
    |----------------------------------------------------------------------
    */
    Route::prefix('auth')->group(function () {
        Route::post('/logout', [AuthController::class, 'logout']);
        Route::get('/me', [AuthController::class, 'me']);
    });

    /*
    |----------------------------------------------------------------------
    | ПРОФИЛЬ (я)
    |----------------------------------------------------------------------
    */
    Route::post('/minecraft/browser-login', [MinecraftBrowserLoginController::class, 'inspect'])->middleware('throttle:30,1');
    Route::post('/minecraft/browser-login/approve', [MinecraftBrowserLoginController::class, 'approve'])->middleware('throttle:10,1');

    Route::prefix('players/me')->group(function () {
        Route::put('/showcase', [DonorShowcaseController::class, 'update'])->middleware('throttle:30,1');
        Route::delete('/showcase', [DonorShowcaseController::class, 'destroy'])->middleware('throttle:30,1');
        Route::match(['put', 'post'], '/', [PlayerController::class, 'updateMe']);
        Route::match(['put', 'post'], '/profile', [PlayerController::class, 'updateProfile']);

        // Конструктор профиля: порядок, ширина и настройки блоков
        Route::put('/blocks', [ProfileBuilderController::class, 'update'])
            ->middleware('throttle:30,1');

        /*
        |------------------------------------------------------------------
        | Привязка майнкрафта: игрок вводит код, полученный в игре
        |------------------------------------------------------------------
        */
        Route::get('/minecraft/link', [MinecraftLinkController::class, 'show']);
        Route::post('/minecraft/link', [MinecraftLinkController::class, 'store']);
        Route::delete('/minecraft/link', [MinecraftLinkController::class, 'destroy']);
        // Свой скин вместо скина из Minecraft
        Route::post('/skin', [MinecraftSkinController::class, 'upload'])->middleware('throttle:10,1');
        Route::delete('/skin', [MinecraftSkinController::class, 'destroy'])->middleware('throttle:10,1');
        Route::put('/aspects', [PlayerController::class, 'updateAspects']);

        Route::post('/avatar/remove', [PlayerController::class, 'removeAvatar']);
        Route::post('/cover/remove', [PlayerController::class, 'removeCover']);
        Route::post('/card-background/remove', [PlayerController::class, 'removeCardBackground']);
    });

    Route::prefix('chat')->group(function () {
        Route::get('/conversations/{conversation}/attachments', [ChatController::class, 'attachments']);
        Route::get('/conversations', [ChatController::class, 'index']);
        Route::get('/conversations/{conversation}', [ChatController::class, 'show'])
            ->whereNumber('conversation');
        Route::get('/search', [ChatController::class, 'search']);
        Route::post('/start-direct', [ChatController::class, 'startDirect']);
        Route::post('/start-clan', [ChatController::class, 'startClan']);
        Route::post('/messages/{message}/read', [ChatController::class, 'markRead'])
            ->whereNumber('message');

        Route::post('/messages/{message}/forward', [ChatController::class, 'forward'])
            ->whereNumber('message');
        Route::post('/conversations/{conversation}/messages', [ChatController::class, 'send'])
            ->whereNumber('conversation');

        Route::get('/unread-count', [ChatController::class, 'unreadCount']);

        // --- ПРИСУТСТВИЕ: кто онлайн — apex:presence ---
        Route::get('/presence', [PresenceController::class, 'index']);
        Route::post('/presence/online', [PresenceController::class, 'online']);
        Route::post('/presence/offline', [PresenceController::class, 'offline']);

        // --- ПОИСК ПО СООБЩЕНИЯМ ДИАЛОГА — apex:chat-search ---
        Route::get('/conversations/{conversation}/search', [ChatController::class, 'searchMessages'])
            ->whereNumber('conversation');

        // --- ВЛОЖЕНИЯ В ЧАТЕ — apex:chat-attachments ---
        Route::post('/attachments', [ChatController::class, 'uploadAttachment'])
            ->middleware('throttle:40,1');
        Route::get('/attachments/{attachment}/download', [ChatController::class, 'downloadAttachment'])
            ->whereNumber('attachment');
        Route::post('/conversations/{conversation}/read', [ChatController::class, 'markConversationRead'])
            ->whereNumber('conversation');
        // Реакции и закреп
        Route::post('/messages/{message}/reactions', [ChatController::class, 'react'])
            ->whereNumber('message')
            ->middleware('throttle:60,1');
        Route::post('/conversations/{conversation}/pin', [ChatController::class, 'pin'])
            ->whereNumber('conversation');

        Route::post('/conversations/{conversation}/typing', [ChatController::class, 'typing'])
            ->whereNumber('conversation');
        Route::put('/messages/{message}', [ChatController::class, 'update'])
            ->whereNumber('message');
        Route::delete('/messages/{message}', [ChatController::class, 'destroy'])
            ->whereNumber('message');

        // --- ПОДАРОК МОНЕТ И ГОЛОСОВЫЕ — apex:chat-gift-voice ---
        Route::post('/conversations/{conversation}/gift', [ChatController::class, 'gift'])
            ->whereNumber('conversation')
            ->middleware('throttle:10,1');
        Route::post('/voice', [ChatController::class, 'uploadVoice'])
            ->middleware('throttle:30,1');

        // --- ГРУППОВЫЕ БЕСЕДЫ — apex:chat-groups ---
        Route::post('/groups', [ChatController::class, 'createGroup'])
            ->middleware('throttle:10,1');
        Route::post('/groups/{conversation}/members', [ChatController::class, 'addMembers'])
            ->whereNumber('conversation')
            ->middleware('throttle:30,1');
        Route::delete('/groups/{conversation}/members/{user}', [ChatController::class, 'removeMember'])
            ->whereNumber(['conversation', 'user']);
        Route::put('/groups/{conversation}', [ChatController::class, 'renameGroup'])
            ->whereNumber('conversation')
            ->middleware('throttle:20,1');
    });

    /*
    |----------------------------------------------------------------------
    | ФОРУМ: ДЕЙСТВИЯ — apex:forum-actions
    |----------------------------------------------------------------------
    */
    Route::prefix('forum')->group(function () {
        Route::post('/topics', [ForumController::class, 'store'])->middleware('feature:forum_posting');
        Route::put('/topics/{topic}', [ForumController::class, 'update'])->whereNumber('topic');
        Route::delete('/topics/{topic}', [ForumController::class, 'destroy'])->whereNumber('topic');
        Route::post('/topics/{topic}/reply', [ForumController::class, 'reply'])->whereNumber('topic')->middleware('feature:forum_posting');

        Route::put('/replies/{reply}', [ForumController::class, 'updateReply'])->whereNumber('reply');
        Route::delete('/replies/{reply}', [ForumController::class, 'destroyReply'])->whereNumber('reply');

        Route::post('/like/{type}/{id}', [ForumController::class, 'like'])
            ->whereIn('type', ['topic', 'reply'])
            ->whereNumber('id');

        Route::post('/upload', [ForumController::class, 'upload'])
            ->middleware('throttle:30,1');
    });
    Route::post('/players/{user}/recommendations', [ProfileRecommendationController::class, 'store'])
        ->whereNumber('user');

    Route::delete('/players/{user}/recommendations', [ProfileRecommendationController::class, 'destroy'])
        ->whereNumber('user');

    Route::post('/recommendations/{recommendation}/hide', [ProfileRecommendationController::class, 'hide'])
        ->whereNumber('recommendation');

    /*
    |----------------------------------------------------------------------
    | ИГРОКИ
    |----------------------------------------------------------------------
    */

    /*
    |----------------------------------------------------------------------
    | APEXCOIN: КОШЕЛЁК — apex:shop-wallet
    |----------------------------------------------------------------------
    */
    Route::prefix('wallet')->group(function () {
        Route::get('/', [WalletController::class, 'index']);
        Route::get('/transactions', [WalletController::class, 'transactions']);
        Route::post('/daily-bonus', [WalletController::class, 'claimDaily']);
    });

    /*
    |----------------------------------------------------------------------
    | МАГАЗИН: ПОКУПКА И НАДЕВАНИЕ — apex:shop-buy
    |----------------------------------------------------------------------
    */
    // Мои питомцы: экспедиции, арена, трюки, питомцедекс
    Route::prefix('pets')->controller(PetHubController::class)->group(function () {
        Route::get('/', 'index');
        // Всё разом за монеты и дополнительный бой на арене
        Route::post('/bulk/{action}', 'bulk')->whereIn('action', ['feed', 'send', 'claim'])->middleware('throttle:20,1');
        Route::post('/arena/buy-fight', 'buyFight')->middleware(['citadel', 'throttle:20,1']);
        Route::post('/{row}/trick', 'trick')->whereNumber('row')->middleware('throttle:30,1');
        Route::post('/{row}/expedition', 'expedition')->whereNumber('row')->middleware('throttle:30,1');
        Route::post('/expeditions/{expedition}/claim', 'claimExpedition')->whereNumber('expedition')->middleware('throttle:30,1');
        Route::post('/expeditions/{expedition}/recall', 'recallExpedition')->whereNumber('expedition')->middleware('throttle:30,1');
        Route::get('/{row}/opponents', 'opponents')->whereNumber('row')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/{row}/battle', 'battle')->whereNumber('row')->middleware(['citadel', 'throttle:20,1']);
        Route::get('/battles/{battle}', 'showBattle')->whereNumber('battle');
        Route::post('/battles/{battle}/move', 'move')->whereNumber('battle')->middleware('throttle:120,1');
        Route::post('/battles/{battle}/forfeit', 'forfeit')->whereNumber('battle')->middleware('throttle:20,1');
        Route::get('/dex', 'dex');
        Route::post('/dex/{milestone}/claim', 'claimDex')->middleware('throttle:20,1');
    });

    // Рейд «Разлом»: группы по 3 игрока, раунды по 30 секунд
    Route::prefix('raids')->controller(RaidController::class)->group(function () {
        Route::get('/', 'index');
        Route::post('/', 'create')->middleware(['citadel', 'throttle:20,1']);
        Route::get('/{raid}', 'show')->whereNumber('raid');
        Route::post('/{raid}/join', 'join')->whereNumber('raid')->middleware(['citadel', 'throttle:20,1']);
        Route::post('/{raid}/leave', 'leave')->whereNumber('raid')->middleware('throttle:20,1');
        Route::post('/{raid}/start', 'start')->whereNumber('raid')->middleware('throttle:20,1');
        Route::post('/{raid}/moves', 'moves')->whereNumber('raid')->middleware('throttle:120,1');
    });

    // Академия: таланты питомцев
    Route::prefix('talents')->controller(TalentController::class)->group(function () {
        Route::get('/', 'roster');
        Route::get('/{pet}', 'show')->whereNumber('pet');
        Route::post('/{pet}/learn', 'learn')->whereNumber('pet')->middleware(['citadel', 'throttle:120,1']);
        Route::post('/{pet}/respec', 'respec')->whereNumber('pet')->middleware(['citadel', 'throttle:10,1']);
    });

    // Доска заданий: ежедневные и недельные задания, Жетоны удачи
    Route::prefix('quests')->controller(QuestController::class)->group(function () {
        Route::get('/', 'index');
        Route::post('/bonus', 'bonus')->middleware('throttle:20,1');
        Route::post('/{key}/claim', 'claim')->middleware('throttle:30,1');
    });

    Route::prefix('world/luck')->controller(LuckWheelController::class)->group(function () {
        Route::get('/', 'show');
        Route::post('/spin', 'spin')->middleware('throttle:20,1');
    });

    // Лавка: привилегии сервера за Рубли и уникальные вещи за Осколки Разлома
    Route::prefix('lavka')->controller(RaidController::class)->group(function () {
        Route::get('/', 'lavka');
        Route::post('/privileges/{key}', 'buyPrivilege')->middleware('throttle:10,1');
        Route::post('/shards/{key}', 'buyShards')->middleware('throttle:20,1');
    });

    // Рынок игроков: материалы и снаряжение подземелий
    Route::prefix('market')->controller(MarketController::class)->group(function () {
        Route::get('/', 'index');
        Route::post('/sell-material', 'sellMaterial')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/sell-gear', 'sellGear')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/{listing}/buy', 'buy')->whereNumber('listing')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/{listing}/cancel', 'cancel')->whereNumber('listing')->middleware(['citadel', 'throttle:30,1']);
    });

    Route::prefix('world/echo/quarter')->middleware('throttle:120,1')->group(function () {
        Route::get('/', [EchoQuarterController::class, 'show']);
        Route::post('/act', [EchoQuarterController::class, 'act']);
    });

    Route::prefix('world/echo/expeditions')->middleware('throttle:300,1')->group(function () {
        $controller = EchoExpeditionController::class;
        Route::get('/', [$controller, 'index']);
        Route::post('/open', [$controller, 'open']);
        Route::post('/command', [$controller, 'command']);
    });

    // Карта-мир: единая сцена со всеми игровыми механиками
    Route::prefix('world/echo/season')->middleware('throttle:60,1')->group(function () {
        $controller = EchoAdventureController::class;
        Route::get('/', [$controller, 'show']);
        Route::get('/scene', [$controller, 'scene']);
        Route::post('/start', [$controller, 'start']);
        Route::post('/visit', [$controller, 'visit']);
        Route::post('/act', [$controller, 'act']);
        Route::post('/side', [$controller, 'side']);
        Route::post('/activity', [$controller, 'activity']);
        Route::post('/conversation', [$controller, 'conversation']);
        Route::post('/release', [$controller, 'release']);
    });

    Route::prefix('world/echo')->middleware('throttle:60,1')->group(function () {
        $controller = EchoCampaignController::class;
        Route::get('/', [$controller, 'show']);
        Route::get('/scene', [$controller, 'scene']);
        Route::post('/start', [$controller, 'start']);
        Route::post('/visit', [$controller, 'visit']);
        Route::post('/act', [$controller, 'act']);
    });

    Route::get('/world', [WorldController::class, 'show']);
    Route::post('/world/citadel', [WorldController::class, 'unlockCitadel'])->middleware('throttle:10,1');

    // Фермы питомцев: Общая (бронь и выкуп) и Личная (грядки, Кладовка, скрещивание)
    Route::prefix('farm')->controller(PetFarmController::class)->group(function () {
        Route::get('/', 'index');
        Route::post('/{pet}/reserve', 'reserve')->whereNumber('pet')->middleware('throttle:30,1');
        Route::post('/{pet}/buy', 'buy')->whereNumber('pet')->middleware('throttle:30,1');
        Route::get('/personal', 'personal');
        Route::post('/personal/unlock', 'unlock')->middleware('throttle:10,1');
        Route::post('/personal/plant', 'plant')->middleware('throttle:30,1');
        Route::post('/personal/plots/{plot}/harvest', 'harvest')->whereNumber('plot')->middleware('throttle:30,1');
        Route::post('/personal/plots/{plot}/speedup', 'speedUpPlot')->whereNumber('plot')->middleware('throttle:30,1');
        Route::post('/personal/mating/{mating}/speedup', 'speedUpMating')->whereNumber('mating')->middleware('throttle:30,1');
        Route::post('/personal/mating', 'mate')->middleware('throttle:20,1');
        Route::post('/personal/mating/{mating}/claim', 'claimMating')->whereNumber('mating')->middleware('throttle:30,1');
        Route::post('/personal/cross', 'cross')->middleware('throttle:20,1');
    });

    /*
     * Подземелья: поход отрядом 2–3 питомцев, добыча экипировки.
     * Экипировка надевается на питомца и усиливает его на арене.
     */
    Route::prefix('dungeons')->controller(DungeonController::class)->group(function () {
        Route::get('/', 'index');
        Route::get('/reference', 'reference');
        Route::post('/start', 'start')->middleware(['citadel', 'throttle:20,1']);
        Route::post('/buy-run', 'buyRun')->middleware(['citadel', 'throttle:20,1']);
        Route::get('/craft', 'craftIndex')->middleware('throttle:30,1');
        Route::post('/craft', 'craft')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/craft/forge', 'forge')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/craft/upgrade', 'upgrade')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/craft/dismantle', 'dismantle')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/{run}/advance', 'advance')->whereNumber('run')->middleware('throttle:120,1');
        Route::post('/{run}/move', 'move')->whereNumber('run')->middleware('throttle:120,1');
        Route::post('/{run}/retreat', 'retreat')->whereNumber('run')->middleware('throttle:20,1');
        Route::get('/gear', 'gear');
        Route::post('/gear/{pet}/equip', 'equip')->whereNumber('pet')->middleware('throttle:60,1');
        Route::post('/gear/{pet}/unequip/{slot}', 'unequip')->whereNumber('pet')->middleware('throttle:60,1');
    });

    // Панель игрока на главной: кулдауны и быстрые действия
    Route::get('/home/me', [HomeController::class, 'dashboard']);

    // Путеводитель по сайту
    Route::get('/guide', [GuideController::class, 'show']);
    Route::post('/guide/start', [GuideController::class, 'start'])->middleware('throttle:10,1');
    Route::post('/guide/steps/{step}/complete', [GuideController::class, 'complete'])->middleware('throttle:60,1');
    Route::post('/guide/steps/{step}/skip', [GuideController::class, 'skip'])->middleware('throttle:60,1');
    Route::post('/guide/hide', [GuideController::class, 'hide'])->middleware('throttle:60,1');

    // Мини-игра «Шахтёр»
    Route::get('/games/miner', [MinerController::class, 'show']);
    Route::post('/games/miner/start', [MinerController::class, 'start'])->middleware('throttle:20,1');
    Route::post('/games/miner/dig', [MinerController::class, 'dig'])->middleware('throttle:120,1');
    Route::post('/games/miner/cash-out', [MinerController::class, 'cashOut'])->middleware('throttle:20,1');
    Route::post('/games/miner/blast', [MinerController::class, 'blast'])->middleware('throttle:60,1');
    Route::post('/games/miner/chest', [MinerController::class, 'chest'])->middleware('throttle:60,1');
    Route::post('/games/miner/trade', [MinerController::class, 'trade'])->middleware('throttle:60,1');
    Route::post('/games/miner/descend', [MinerController::class, 'descend'])->middleware('throttle:30,1');
    Route::post('/games/miner/upgrade', [MinerController::class, 'upgrade'])->middleware('throttle:30,1');
    Route::post('/games/miner/quests/{quest}/claim', [MinerController::class, 'claimQuest'])->middleware('throttle:30,1');

    Route::prefix('shop')->group(function () {
        Route::post('/{shopItem}/purchase', [ShopController::class, 'purchase'])->whereNumber('shopItem')->middleware('feature:shop');
        Route::post('/cases/{slug}/open', [LootCaseController::class, 'open'])
            ->where('slug', '[a-z_]+')
            ->middleware(['feature:shop', 'throttle:20,1']);
        Route::post('/{shopItem}/equip', [ShopController::class, 'equip'])->whereNumber('shopItem');
        Route::post('/{shopItem}/equip-bundle', [ShopController::class, 'equipBundle'])->whereNumber('shopItem');
        Route::post('/randomize', [ShopController::class, 'randomize'])->middleware('throttle:30,1');
        // Конкретный экземпляр питомца: надеть (до трёх) или снять
        Route::post('/pets/{row}/{action}', [ShopController::class, 'togglePet'])
            ->whereNumber('row')
            ->whereIn('action', ['equip', 'unequip']);
        Route::get('/stickers', [ShopController::class, 'stickers']);
        Route::post('/{shopItem}/unequip', [ShopController::class, 'unequip'])->whereNumber('shopItem');
        // Аукцион питомцев: выставить, ставка, снять лот (со ставками — с неустойкой), чат лота
        Route::post('/auctions', [PetAuctionController::class, 'store'])
            ->middleware(['feature:shop', 'throttle:10,1']);
        Route::post('/auctions/{auction}/messages', [PetAuctionController::class, 'postMessage'])
            ->whereNumber('auction')->middleware('throttle:12,1');
        Route::delete('/auctions/{auction}/messages/{message}', [PetAuctionController::class, 'deleteMessage'])
            ->whereNumber(['auction', 'message'])->middleware('throttle:30,1');
        Route::post('/auctions/{auction}/bid', [PetAuctionController::class, 'bid'])
            ->whereNumber('auction')->middleware(['feature:shop', 'throttle:30,1']);
        Route::post('/auctions/{auction}/cancel', [PetAuctionController::class, 'cancel'])
            ->whereNumber('auction')->middleware(['feature:shop', 'throttle:10,1']);
        // Продать магазину или подарить другу (по строке инвентаря)
        Route::post('/inventory/{row}/sell', [InventoryTradeController::class, 'sell'])
            ->whereNumber('row')->middleware(['feature:shop', 'throttle:30,1']);
        Route::post('/inventory/{row}/gift', [InventoryTradeController::class, 'gift'])
            ->whereNumber('row')->middleware(['feature:shop', 'throttle:20,1']);
    });

    /*
    |----------------------------------------------------------------------
    | ПРИМЕНЕНИЕ КУПЛЕННОГО ПРИОРИТЕТА — apex:shop-priority
    |----------------------------------------------------------------------
    */
    Route::post('/tier-tests/{tierTest}/priority', [ShopController::class, 'applyPriority'])
        ->whereNumber('tierTest');

    /*
    |----------------------------------------------------------------------
    | ПОДАРКИ ВАЛЮТЫ ДРУЗЬЯМ — apex:shop-gifts
    |----------------------------------------------------------------------
    */
    Route::prefix('gifts')->group(function () {
        Route::get('/limits', [GiftController::class, 'limits']);
        Route::post('/{user}', [GiftController::class, 'store'])->whereNumber('user');
    });
    Route::get('/players/{user}/achievements', [AchievementController::class, 'user'])->whereNumber('user');
    Route::get('/players/{user}/tier-history', [TierTestController::class, 'history'])->whereNumber('user');

    // Гостевая книга профиля: писать — только авторизованным
    // Респект (раз в день) и отметка «заходил в профиль»
    Route::post('/players/{user}/respects', [RespectController::class, 'give'])
        ->whereNumber('user')
        ->middleware('throttle:20,1');
    // Забрать свой сегодняшний респект
    Route::delete('/players/{user}/respects', [RespectController::class, 'revoke'])
        ->whereNumber('user')
        ->middleware('throttle:20,1');
    Route::post('/players/{user}/visit', [RespectController::class, 'visit'])
        ->whereNumber('user')
        ->middleware('throttle:60,1');
    Route::get('/players/me/guests', [RespectController::class, 'guests']);

    Route::post('/players/{user}/polls/{block}', [ProfileBuilderController::class, 'votePoll'])
        ->whereNumber('user')
        ->where('block', '[a-z0-9]{1,16}')
        ->middleware('throttle:30,1');

    // Погладить, покормить, поиграть — раз в день каждое
    Route::post('/players/{user}/pet/{action}', [PetController::class, 'interact'])
        ->whereNumber('user')
        ->whereIn('action', ['pet', 'feed', 'play'])
        ->middleware('throttle:30,1');
    Route::put('/players/me/pet-name', [PetController::class, 'rename'])
        ->middleware('throttle:10,1');

    Route::post('/players/{user}/guestbook', [ProfileBuilderController::class, 'writeGuestbook'])
        ->whereNumber('user')
        ->middleware('throttle:6,1');
    Route::delete('/guestbook/{entry}', [ProfileBuilderController::class, 'deleteGuestbook'])
        ->whereNumber('entry');

    /*
    |----------------------------------------------------------------------
    | АЧИВКИ (мои)
    |----------------------------------------------------------------------
    */
    Route::get('/achievements', [AchievementController::class, 'index']);

    /*
    |----------------------------------------------------------------------
    | ТИР-ТЕСТЫ
    |----------------------------------------------------------------------
    */
    Route::prefix('tier-tests')->group(function () {
        Route::get('/feedback/pending', [TierTestFeedbackController::class, 'pending']);
        Route::post('/{tierTest}/feedback', [TierTestFeedbackController::class, 'store'])
            ->whereNumber('tierTest')->middleware('throttle:10,1');
        Route::post('/{tierTest}/feedback/dismiss', [TierTestFeedbackController::class, 'dismiss'])
            ->whereNumber('tierTest')->middleware('throttle:20,1');
        Route::get('/', [TierTestController::class, 'index']);
        Route::post('/', [TierTestController::class, 'store'])->middleware('feature:tier_tests');
        Route::get('/{tierTest}', [TierTestController::class, 'show'])->whereNumber('tierTest');
        Route::post('/{tierTest}/cancel', [TierTestController::class, 'cancel'])->whereNumber('tierTest');
        Route::post('/{tierTest}/appeal', [TierTestAppealController::class, 'store'])
            ->whereNumber('tierTest')
            ->middleware('throttle:5,1');
        Route::put('/{tierTest}', [TierTestController::class, 'update'])->whereNumber('tierTest');
    });

    // Чат заявки: тестируемый ↔ тестер (первым пишет тестер)
    Route::get('/tier-chat', [TierTestChatController::class, 'active']);
    Route::get('/tier-tests/{tierTest}/chat', [TierTestChatController::class, 'show'])
        ->whereNumber('tierTest');
    Route::post('/tier-tests/{tierTest}/chat', [TierTestChatController::class, 'send'])
        ->whereNumber('tierTest')
        ->middleware('throttle:30,1');

    /*
    |----------------------------------------------------------------------
    | РАСПИСАНИЕ ТЕСТЕРОВ (для записи игроком)
    |----------------------------------------------------------------------
    */
    Route::get('/tester-slots', [TesterSlotController::class, 'index']);
    Route::post('/tier-tests/{tierTest}/book', [TesterSlotController::class, 'book'])
        ->whereNumber('tierTest');

    /*
    |----------------------------------------------------------------------
    | ДРУЗЬЯ
    |----------------------------------------------------------------------
    */
    Route::prefix('friends')->group(function () {
        Route::get('/', [FriendController::class, 'index']);
        Route::post('/{user}', [FriendController::class, 'store'])->whereNumber('user');
        Route::post('/{user}/accept', [FriendController::class, 'accept'])->whereNumber('user');
        Route::delete('/{user}', [FriendController::class, 'destroy'])->whereNumber('user');
    });

    /*
    |----------------------------------------------------------------------
    | УВЕДОМЛЕНИЯ
    |----------------------------------------------------------------------
    */
    Route::prefix('notifications')->group(function () {
        Route::get('/', [NotificationController::class, 'index']);
        Route::post('/read-all', [NotificationController::class, 'markAllAsRead']);
        Route::post('/{id}/read', [NotificationController::class, 'markAsRead']);
    });

    /*
    |----------------------------------------------------------------------
    | КЛАНЫ (авторизованные действия)
    |----------------------------------------------------------------------
    */
    Route::prefix('clans')->group(function () {
        // Создание
        Route::post('/', [ClanController::class, 'store'])->middleware('feature:clan_creation');

        // Просмотр клана вынесен в публичные маршруты (доступен гостям)
        Route::match(['put', 'post'], '/{clan}', [ClanController::class, 'update'])->whereNumber('clan');

        // Заявки
        Route::post('/{clan}/apply', [ClanController::class, 'apply'])->whereNumber('clan');
        Route::get('/{clan}/applications', [ClanController::class, 'applications'])->whereNumber('clan');
        // Приглашения: руководство зовёт игрока по нику
        Route::get('/{clan}/invitations', [ClanInvitationController::class, 'index'])->whereNumber('clan');
        Route::post('/{clan}/invitations', [ClanInvitationController::class, 'store'])
            ->whereNumber('clan')->middleware('throttle:20,1');
        Route::delete('/{clan}/invitations/{invitation}', [ClanInvitationController::class, 'cancel'])
            ->whereNumber('clan')->whereNumber('invitation');
        Route::post('/{clan}/applications/{application}/accept', [ClanController::class, 'acceptApplication']);
        Route::post('/{clan}/applications/{application}/decline', [ClanController::class, 'declineApplication']);

        // Участники
        Route::post('/{clan}/leave', [ClanController::class, 'leave'])->whereNumber('clan');
        Route::delete('/{clan}/members/{user}', [ClanController::class, 'kick'])->whereNumber('clan');

        // Медиа
        Route::post('/{clan}/cover/remove', [ClanController::class, 'removeCover'])->whereNumber('clan');
        Route::post('/{clan}/avatar/remove', [ClanController::class, 'removeAvatar'])->whereNumber('clan');

        // Мероприятия
        Route::get('/{clan}/events', [ClanEventController::class, 'index'])->whereNumber('clan');
        Route::post('/{clan}/events', [ClanEventController::class, 'store'])->whereNumber('clan');
        Route::delete('/{clan}/events/{event}', [ClanEventController::class, 'destroy']);

        // Войны
        Route::post('/{clan}/wars', [ClanWarController::class, 'store'])->whereNumber('clan');
    });

    /*
    |----------------------------------------------------------------------
    | ВОЙНЫ (действия)
    |----------------------------------------------------------------------
    */
    Route::prefix('wars')->group(function () {
        Route::get('/{war}', [ClanWarController::class, 'show'])->whereNumber('war');
        Route::post('/{war}/join', [ClanWarController::class, 'join'])->whereNumber('war');
        Route::post('/{war}/leave', [ClanWarController::class, 'leave'])->whereNumber('war');
        // Лидер/офицер зовёт участников клана на войну (уведомления)
        Route::post('/{war}/call', [ClanWarController::class, 'call'])->whereNumber('war')->middleware('throttle:10,1');
        Route::post('/{war}/accept', [ClanWarController::class, 'accept'])->whereNumber('war');
        Route::post('/{war}/decline', [ClanWarController::class, 'decline'])->whereNumber('war');
        Route::post('/{war}/complete', [ClanWarController::class, 'complete'])->whereNumber('war');
    });

    /*
    |----------------------------------------------------------------------
    | КОММЕНТАРИИ К КЛАН-ПОСТАМ
    |----------------------------------------------------------------------
    */
    // Мои приглашения в кланы
    Route::get('/clan-invitations', [ClanInvitationController::class, 'mine']);
    Route::post('/clan-invitations/{invitation}/accept', [ClanInvitationController::class, 'accept'])
        ->whereNumber('invitation');
    Route::post('/clan-invitations/{invitation}/decline', [ClanInvitationController::class, 'decline'])
        ->whereNumber('invitation');

    Route::prefix('clans/{clan}/events/{event}/comments')->group(function () {
        Route::get('/', [ClanEventCommentController::class, 'index']);
        Route::post('/', [ClanEventCommentController::class, 'store']);
        Route::delete('/{comment}', [ClanEventCommentController::class, 'destroy']);
    });

    /*
    |----------------------------------------------------------------------
    | ТУРНИРЫ (действия)
    |----------------------------------------------------------------------
    */
    Route::prefix('tournaments')->group(function () {
        Route::post('/{tournament}/register', [TournamentController::class, 'register'])->whereNumber('tournament');
        Route::post('/{tournament}/withdraw', [TournamentController::class, 'withdraw'])->whereNumber('tournament');
    });

    /*
    |----------------------------------------------------------------------
    | БРИДЖ — заявки игрока на виды бриджа
    |----------------------------------------------------------------------
    |
    | Записи в очередь нет: игрок отмечает вид и прикладывает видео,
    | проверяет его бридж-тестер.
    */
    // Техподдержка: обращения игрока и переписка с персоналом
    Route::prefix('support')->group(function () {
        $support = SupportController::class;
        Route::get('/tickets', [$support, 'index']);
        Route::post('/tickets', [$support, 'store'])->middleware('throttle:5,10');
        Route::get('/tickets/{ticket}', [$support, 'show'])->whereNumber('ticket');
        Route::post('/tickets/{ticket}/messages', [$support, 'reply'])->whereNumber('ticket')->middleware('throttle:20,1');
        Route::post('/tickets/{ticket}/close', [$support, 'close'])->whereNumber('ticket');
        Route::post('/tickets/{ticket}/rating', [$support, 'rate'])->whereNumber('ticket');
    });

    Route::prefix('bridge')->group(function () {
        Route::get('/techniques', [BridgeController::class, 'index']);
        Route::post('/techniques', [BridgeController::class, 'store']);
        Route::delete('/submissions/{submission}', [BridgeController::class, 'destroy'])
            ->whereNumber('submission');

        // Игрок включает и выключает подвиды своей заявки
        Route::put('/submissions/{submission}/variants', [BridgeController::class, 'updateVariants'])
            ->whereNumber('submission');

        /*
         * Видео грузится частями: ролик на две минуты может весить сотни
         * мегабайт, одним запросом он не пройдёт.
         */
        Route::post('/uploads', [BridgeVideoController::class, 'init']);
        Route::post('/uploads/{upload:uuid}/chunks', [BridgeVideoController::class, 'chunk']);
        Route::post('/uploads/{upload:uuid}/complete', [BridgeVideoController::class, 'complete']);
    });

    /*
    |----------------------------------------------------------------------
    | БРИДЖ-ТЕСТЕР (role: bridge_tester, admin)
    |----------------------------------------------------------------------
    |
    | Раздел видят только эти роли, поэтому остальные игроки его не видят.
    */
    Route::middleware('role:bridge_tester,bridge_curator,admin')->prefix('bridge-review')->group(function () {
        Route::get('/submissions', [BridgeReviewController::class, 'index']);
        Route::post('/submissions/{submission}', [BridgeReviewController::class, 'review'])
            ->whereNumber('submission');

        /*
         * История всех проверок: куратор видит и то, что проводили
         * остальные тестеры, а не только свою очередь.
         */
        Route::get('/history', [BridgeReviewController::class, 'history']);

        // Звания бриджера: тестер выдаёт их вручную
        Route::get('/ranks', [BridgeReviewController::class, 'ranks']);
        Route::get('/players', [BridgeReviewController::class, 'players']);
        Route::post('/players/{user}/rank', [BridgeReviewController::class, 'assignRank'])
            ->whereNumber('user');
    });

    /*
    |----------------------------------------------------------------------
    | КУРАТОР БРИДЖ-ТЕСТА (role: bridge_curator, admin)
    |----------------------------------------------------------------------
    |
    | Куратор ведёт каталог: добавляет виды бриджа и подвиды к ним.
    */
    Route::middleware('role:bridge_curator,admin')->prefix('bridge-curator')->group(function () {
        Route::get('/techniques', [CuratorBridgeTechniqueController::class, 'index']);
        Route::post('/techniques', [CuratorBridgeTechniqueController::class, 'store']);
        Route::put('/techniques/{technique}', [CuratorBridgeTechniqueController::class, 'update'])
            ->whereNumber('technique');
        Route::delete('/techniques/{technique}', [CuratorBridgeTechniqueController::class, 'destroy'])
            ->whereNumber('technique');

        Route::post('/techniques/{technique}/variants', [CuratorBridgeTechniqueController::class, 'storeVariant'])
            ->whereNumber('technique');
        Route::put('/variants/{variant}', [CuratorBridgeTechniqueController::class, 'updateVariant'])
            ->whereNumber('variant');
        Route::delete('/variants/{variant}', [CuratorBridgeTechniqueController::class, 'destroyVariant'])
            ->whereNumber('variant');
    });

    /*
    |----------------------------------------------------------------------
    | ТЕСТЕР (role: tester, admin)
    |----------------------------------------------------------------------
    */
    Route::middleware('role:tester,admin')->prefix('tester')->group(function () {
        Route::get('/tier-tests', [TesterTierTestController::class, 'index']);
        Route::get('/tier-tests/stats', [TesterTierTestController::class, 'stats']);
        Route::get('/tier-tests/{tierTest}', [TesterTierTestController::class, 'show'])->whereNumber('tierTest');
        Route::post('/tier-tests/{tierTest}/claim', [TesterTierTestController::class, 'claim'])->whereNumber('tierTest');
        Route::post('/tier-tests/{tierTest}/unclaim', [TesterTierTestController::class, 'unclaim'])->whereNumber('tierTest');
        Route::post('/tier-tests/{tierTest}/complete', [TesterTierTestController::class, 'complete'])->whereNumber('tierTest');
        Route::post('/tier-tests/{tierTest}/cancel', [TesterTierTestController::class, 'cancel'])->whereNumber('tierTest');

        // Кабинет: сводка, календарь слотов и заработок
        Route::get('/dashboard', [App\Domains\Testers\Controllers\Api\Tester\DashboardController::class, 'index']);
        Route::get('/slots', [SlotController::class, 'index']);
        Route::post('/slots', [SlotController::class, 'store']);
        Route::delete('/slots/{slot}', [SlotController::class, 'destroy'])->whereNumber('slot');
        Route::get('/payouts', [PayoutController::class, 'index']);
        Route::post('/payouts', [PayoutController::class, 'store']);
    });

    /*
    |----------------------------------------------------------------------
    | АДМИНКА — МОДЕРАТОР + АДМИН (role: moderator, admin)
    |----------------------------------------------------------------------
    */
    Route::get('/tier-test-appeals', [TierTestAppealController::class, 'mine']);

    // Промокоды от администрации — в кошельке
    Route::post('/promo/redeem', [ControlController::class, 'redeem'])->middleware('throttle:10,1');

    // Жалобы игроков
    Route::get('/reports/reasons', [ReportController::class, 'reasons']);
    Route::post('/reports', [ReportController::class, 'store'])->middleware('throttle:10,1');

    Route::prefix('admin/screenshares')->name('site.screenshares.')
        ->controller(ScreenshareController::class)->group(function (): void {
            Route::get('/', 'index')->name('index');
            Route::get('/{check}', 'show')->whereNumber('check')->name('show');
        });

    Route::prefix('admin/punishments')->name('site.punishments.')->controller(PunishmentController::class)->group(function (): void {
        Route::get('/', 'index')->name('index');
        Route::post('/', 'issue')->middleware(DiscordIdempotency::class)->name('issue');
        Route::post('/{punishment}/lift', 'lift')->whereNumber('punishment')->middleware(DiscordIdempotency::class)->name('lift');
    });

    Route::middleware('role:moderator,admin')->prefix('admin')->group(function () {
        // Дашборд, счётчики меню, досье игрока
        Route::get('/dashboard', [DashboardController::class, 'index']);
        Route::get('/dashboard/live', [DashboardController::class, 'live']);
        Route::get('/counters', [DashboardController::class, 'counters']);
        Route::get('/users/{user}/dossier', [DashboardController::class, 'dossier'])->whereNumber('user');

        // Жалобы и журнал модерации
        Route::get('/reports', [ReportController::class, 'index']);
        Route::post('/reports/{report}/resolve', [ReportController::class, 'resolve'])->whereNumber('report');
        Route::get('/moderation-log', [ReportController::class, 'log']);

        // Техподдержка: очередь обращений и ответы
        Route::get('/support', [AdminSupportController::class, 'index']);
        Route::get('/support/{ticket}', [AdminSupportController::class, 'show'])->whereNumber('ticket');
        Route::post('/support/{ticket}/messages', [AdminSupportController::class, 'reply'])->whereNumber('ticket');
        Route::post('/support/{ticket}/close', [AdminSupportController::class, 'close'])->whereNumber('ticket');
        // Поиск игрока для досье — модератору тоже (без почты в выдаче)
        Route::get('/players/search', [ReportController::class, 'searchPlayers']);

        // Чистка профиля и заметки — модератору и админу
        Route::prefix('users/{user}')->whereNumber('user')->group(function () {
            $player = PlayerAdminController::class;
            Route::post('/remove-avatar', [$player, 'removeAvatar']);
            Route::post('/remove-cover', [$player, 'removeCover']);
            Route::post('/clear-profile', [$player, 'clearProfile']);
            Route::post('/note', [$player, 'note']);
        });

        // Апелляции на результаты тир-тестов
        Route::get('/tier-test-appeals', [TierTestAppealController::class, 'index']);
        Route::post('/tier-test-appeals/{appeal}/resolve', [TierTestAppealController::class, 'resolve'])
            ->whereNumber('appeal');

        // --- КЛАНЫ ---

        // --- МАГАЗИН: КАТАЛОГ И НАГРАДЫ — apex:shop-admin ---
        Route::get('/shop-items', [AdminShopController::class, 'index']);
        Route::post('/shop-items', [AdminShopController::class, 'store']);
        Route::put('/shop-items/{shopItem}', [AdminShopController::class, 'update'])->whereNumber('shopItem');
        Route::delete('/shop-items/{shopItem}', [AdminShopController::class, 'destroy'])->whereNumber('shopItem');
        Route::post('/shop-items/{shopItem}/toggle', [AdminShopController::class, 'toggle'])->whereNumber('shopItem');
        Route::get('/shop-rewards', [AdminShopController::class, 'rewards']);
        Route::put('/shop-rewards', [AdminShopController::class, 'updateRewards']);
        Route::get('/clans', [AdminClanController::class, 'index']);
        Route::post('/clans/{clan}/stats', [AdminClanStatsController::class, 'update'])->whereNumber('clan');
        Route::put('/clans/{clan}/stats', [AdminClanStatsController::class, 'set'])->whereNumber('clan');
        Route::get('/clans/{clan}/stats/logs', [AdminClanStatsController::class, 'logs'])->whereNumber('clan');
        Route::post('/clans/{clan}/avatar/remove', [AdminClanController::class, 'removeAvatar'])->whereNumber('clan');
        Route::post('/clans/{clan}/cover/remove', [AdminClanController::class, 'removeCover'])->whereNumber('clan');

        // --- ФОРУМ: МОДЕРАЦИЯ — apex:forum-admin ---
        Route::get('/forum/stats', [AdminForumController::class, 'stats']);
        Route::get('/forum/categories', [AdminForumController::class, 'categories']);
        Route::post('/forum/categories', [AdminForumController::class, 'storeCategory']);
        Route::put('/forum/categories/{category}', [AdminForumController::class, 'updateCategory'])->whereNumber('category');
        Route::delete('/forum/categories/{category}', [AdminForumController::class, 'destroyCategory'])->whereNumber('category');

        Route::get('/forum/topics', [AdminForumController::class, 'topics']);
        Route::post('/forum/topics/{topic}/pin', [AdminForumController::class, 'pin'])->whereNumber('topic');
        Route::post('/forum/topics/{topic}/lock', [AdminForumController::class, 'lock'])->whereNumber('topic');
        Route::delete('/forum/topics/{topic}', [AdminForumController::class, 'destroyTopic'])->whereNumber('topic');
        Route::post('/forum/topics/{topic}/restore', [AdminForumController::class, 'restoreTopic'])->whereNumber('topic');
        Route::delete('/forum/replies/{reply}', [AdminForumController::class, 'destroyReply'])->whereNumber('reply');
        // --- КОММЕНТАРИИ ---
        Route::get('/comments', [AdminCommentController::class, 'index']);
        Route::delete('/comments/{comment}', [AdminCommentController::class, 'destroy'])->whereNumber('comment');

        // --- КЛАН-ПОСТЫ ---
        Route::get('/clan-events', [AdminCommentController::class, 'events']);
        Route::delete('/clan-events/{event}', [AdminCommentController::class, 'destroyEvent'])->whereNumber('event');

        // --- ТУРНИРЫ ---
        Route::get('/tournaments', [AdminTournamentController::class, 'index']);
        Route::post('/tournaments', [AdminTournamentController::class, 'store']);
        Route::match(['put', 'post'], '/tournaments/{tournament}', [AdminTournamentController::class, 'update'])->whereNumber('tournament');
        Route::delete('/tournaments/{tournament}', [AdminTournamentController::class, 'destroy'])->whereNumber('tournament');

        Route::get('/tournaments/{tournament}/participants', [AdminTournamentController::class, 'participants'])->whereNumber('tournament');
        Route::post('/tournaments/{tournament}/participants/{participant}/approve', [AdminTournamentController::class, 'approveParticipant']);
        Route::post('/tournaments/{tournament}/participants/{participant}/reject', [AdminTournamentController::class, 'rejectParticipant']);
        Route::delete('/tournaments/{tournament}/participants/{participant}', [AdminTournamentController::class, 'removeParticipant']);
        Route::post('/tournaments/{tournament}/seeds', [AdminTournamentController::class, 'setSeeds'])->whereNumber('tournament');

        Route::get('/tournaments/{tournament}/matches', [AdminTournamentController::class, 'matches'])->whereNumber('tournament');
        Route::post('/tournaments/{tournament}/bracket/generate', [AdminTournamentController::class, 'generateBracket'])->whereNumber('tournament');
        Route::put('/tournaments/{tournament}/matches/{match}', [AdminTournamentController::class, 'updateMatch']);

        // --- АЧИВКИ (просмотр модератором) ---
        Route::get('/achievements', [AdminAchievementController::class, 'index']);
        Route::post('/achievements', [AdminAchievementController::class, 'store']);
        Route::put('/achievements/{achievement}', [AdminAchievementController::class, 'update'])->whereNumber('achievement');
        Route::delete('/achievements/{achievement}', [AdminAchievementController::class, 'destroy'])->whereNumber('achievement');
    });

    /*
    |----------------------------------------------------------------------
    | АДМИНКА — ТОЛЬКО АДМИН (role: admin)
    |----------------------------------------------------------------------
    */
    /*
    |----------------------------------------------------------------------
    | ИГРОВОЙ СЕРВЕР (role: server_admin, admin)
    |----------------------------------------------------------------------
    */
    Route::middleware('role:server_admin,admin')->prefix('admin/server')->group(function () {
        Route::get('/status', [ServerController::class, 'status']);
        Route::get('/console', [ServerController::class, 'console']);
        Route::get('/players', [ServerController::class, 'players']);
        Route::get('/plugins', [ServerController::class, 'plugins']);
        $fm = ServerFilesController::class;
        Route::get('/metrics', [$fm, 'metrics'])->middleware('throttle:30,1');
        Route::get('/plugins-state', [$fm, 'pluginsState'])->middleware('throttle:20,1');
        Route::get('/fm/tree', [$fm, 'tree']);
        Route::get('/fm/read', [$fm, 'read']);
        Route::put('/fm/write', [$fm, 'write'])->middleware('throttle:30,1');
        Route::post('/fm/create', [$fm, 'create'])->middleware('throttle:30,1');
        Route::post('/fm/rename', [$fm, 'rename'])->middleware('throttle:30,1');
        Route::post('/fm/trash', [$fm, 'trash'])->middleware('throttle:30,1');
        Route::get('/fm/trash', [$fm, 'trashList']);
        Route::post('/fm/upload', [$fm, 'upload'])->middleware('throttle:10,1');
        Route::get('/fm/download', [$fm, 'download'])->middleware('throttle:20,1');
        Route::get('/start-command', [ServerController::class, 'startCommand']);
        Route::put('/start-command', [ServerController::class, 'saveStartCommand']);
        Route::post('/command', [ServerController::class, 'command'])->middleware('throttle:30,1');
        Route::post('/upload', [ServerController::class, 'upload'])->middleware('throttle:10,1');
        Route::get('/files', [ServerController::class, 'files']);
        Route::get('/file', [ServerController::class, 'readFile']);
        Route::put('/file', [ServerController::class, 'saveFile']);
        Route::get('/archives', [ServerController::class, 'archives']);
        Route::post('/archives', [ServerController::class, 'uploadArchive'])->middleware('throttle:10,1');
        Route::post('/archives/{name}/apply', [ServerController::class, 'applyArchive'])->middleware('throttle:5,1');
        Route::delete('/archives/{name}', [ServerController::class, 'deleteArchive']);
        Route::post('/backups/{name}/restore', [ServerController::class, 'restoreBackup'])->middleware('throttle:5,1');
        Route::post('/{action}', [ServerController::class, 'power'])
            ->whereIn('action', ['start', 'stop', 'restart'])
            ->middleware('throttle:10,1');
    });

    Route::middleware('role:admin')->prefix('admin')->group(function () {
        $projectReport = ProjectReportController::class;
        Route::get('/project-analytics', [$projectReport, 'index'])->middleware('throttle:20,1');
        Route::get('/project-analytics/pdf', [$projectReport, 'pdf'])->middleware('throttle:4,1');

        $staffRoles = StaffRoleController::class;
        Route::get('/staff-roles', [$staffRoles, 'index']);
        Route::post('/staff-roles', [$staffRoles, 'save']);
        Route::put('/staff-roles/{role}', [$staffRoles, 'save'])->whereNumber('role');
        Route::delete('/staff-roles/{role}', [$staffRoles, 'delete'])->whereNumber('role');
        Route::put('/staff-roles/users/{user}', [$staffRoles, 'assign'])->whereNumber('user');

        Route::get('/staff-permissions', [StaffPermissionController::class, 'index']);
        Route::put('/staff-permissions/{user}', [StaffPermissionController::class, 'update'])->whereNumber('user');

        // --- ТЕСТЕРЫ: календарь, экономика, выплаты ---
        Route::prefix('testers')->group(function () {
            Route::get('/feedback', [TesterController::class, 'feedback']);
            Route::get('/', [TesterController::class, 'index']);
            Route::get('/calendar', [TesterController::class, 'calendar']);
            Route::get('/tests', [TesterController::class, 'tests']);
            Route::get('/tests/{tierTest}/events', [TesterController::class, 'events'])->whereNumber('tierTest');
            Route::put('/tests/{tierTest}/assignment', [TesterController::class, 'assign'])->whereNumber('tierTest');
            Route::get('/tests/{tierTest}/messages', [TesterController::class, 'messages'])->whereNumber('tierTest');

            Route::get('/settings', [TesterController::class, 'settings']);
            Route::put('/settings', [TesterController::class, 'updateSettings']);
            Route::get('/payouts', [TesterController::class, 'payouts']);
            Route::post('/payouts/{payout}/pay', [TesterController::class, 'pay'])->whereNumber('payout');
            Route::post('/payouts/{payout}/reject', [TesterController::class, 'reject'])->whereNumber('payout');
            Route::post('/{user}/block', [TesterController::class, 'block'])->whereNumber('user');
            Route::post('/{user}/unblock', [TesterController::class, 'unblock'])->whereNumber('user');
        });

        // --- ЮЗЕРЫ ---
        // СНАЧАЛА статические!

        // --- APEXCOIN: НАЧИСЛЕНИЯ И ЛЕДЖЕР — apex:shop-coins ---
        Route::post('/users/{user}/coins', [AdminShopController::class, 'grantCoins'])->whereNumber('user');
        Route::get('/coin-transactions', [AdminShopController::class, 'transactions']);
        Route::get('/users', [AdminUserController::class, 'index']);
        Route::get('/users/verified', [AdminUserController::class, 'verified']);

        // ПОТОМ динамические
        Route::get('/users/{user}', [AdminUserController::class, 'show'])->whereNumber('user');
        Route::post('/users/{user}/ban', [AdminUserController::class, 'ban'])->whereNumber('user');
        Route::post('/users/{user}/unban', [AdminUserController::class, 'unban'])->whereNumber('user');
        Route::post('/users/{user}/verify', [AdminUserController::class, 'verify'])->whereNumber('user');
        Route::post('/users/{user}/unverify', [AdminUserController::class, 'unverify'])->whereNumber('user');
        Route::post('/users/{user}/role', [AdminRoleController::class, 'update'])->whereNumber('user');
        Route::post('/users/{user}/staff', [StaffMembershipController::class, 'store'])->whereNumber('user');
        Route::post('/users/{user}/staff/remove', [StaffMembershipController::class, 'remove'])->whereNumber('user');

        // Аккаунт игрока из досье: ник, пароль, почта, сессии, Minecraft
        Route::prefix('users/{user}')->whereNumber('user')->group(function () {
            $player = PlayerAdminController::class;
            Route::post('/rename', [$player, 'rename']);
            Route::post('/send-password-reset', [$player, 'sendPasswordReset'])->middleware('throttle:5,1');
            Route::post('/temporary-password', [$player, 'temporaryPassword']);
            Route::post('/verify-email', [$player, 'verifyEmail']);
            Route::post('/logout-everywhere', [$player, 'logoutEverywhere']);
            Route::post('/unlink-minecraft', [$player, 'unlinkMinecraft']);

            // Ранги сервера (группы LuckPerms)
            $ranks = ServerRankController::class;
            Route::get('/ranks', [$ranks, 'show']);
            Route::post('/ranks', [$ranks, 'grant']);
            Route::delete('/ranks/{rank}', [$ranks, 'revoke']);
            Route::get('/bridge', [BridgeAdminController::class, 'show']);

            // Инвентарь игрока: посмотреть, надеть/снять, количество, забрать, питомец
            $inventory = AdminInventoryController::class;
            Route::get('/inventory', [$inventory, 'index']);
            Route::post('/inventory/items/{shopItem}/equip', [$inventory, 'equip'])->whereNumber('shopItem');
            Route::post('/inventory/items/{shopItem}/unequip', [$inventory, 'unequip'])->whereNumber('shopItem');
            Route::put('/inventory/{row}', [$inventory, 'quantity'])->whereNumber('row');
            Route::delete('/inventory/{row}', [$inventory, 'destroy'])->whereNumber('row');
            Route::post('/inventory/{row}/reroll-pet', [$inventory, 'rerollPet'])->whereNumber('row');
        });

        // Бридж игрока: исправить оценки тестера, статус или удалить заявку
        Route::put('/bridge/submissions/{submission}', [BridgeAdminController::class, 'update'])->whereNumber('submission');
        Route::delete('/bridge/submissions/{submission}', [BridgeAdminController::class, 'destroy'])->whereNumber('submission');

        Route::get('/server-ranks/setup', [ServerRankController::class, 'setup']);

        // Рефералы: кто кого привёл
        Route::get('/referrals', [PlayerAdminController::class, 'referrals']);

        // «Пульт»: объявление, переключатели, событие xN, раздачи, промокоды
        // Чейнджлог и роадмап
        Route::prefix('project')->group(function () {
            $project = AdminProjectController::class;
            Route::get('/changelog', [$project, 'changelog']);
            Route::post('/changelog', [$project, 'storeEntry']);
            Route::put('/changelog/{entry}', [$project, 'updateEntry'])->whereNumber('entry');
            Route::delete('/changelog/{entry}', [$project, 'destroyEntry'])->whereNumber('entry');
            Route::get('/roadmap', [$project, 'roadmap']);
            Route::post('/roadmap', [$project, 'storeItem']);
            Route::put('/roadmap/{item}', [$project, 'updateItem'])->whereNumber('item');
            Route::delete('/roadmap/{item}', [$project, 'destroyItem'])->whereNumber('item');
        });

        Route::prefix('control')->group(function () {
            $control = ControlController::class;
            Route::get('/', [$control, 'show']);
            Route::put('/', [$control, 'update']);
            Route::post('/giveaway', [$control, 'giveaway']);
            Route::get('/online', [$control, 'online']);
            Route::get('/promo-codes', [$control, 'promoIndex']);
            Route::post('/promo-codes', [$control, 'promoStore']);
            Route::post('/promo-codes/{promo}/toggle', [$control, 'promoToggle'])->whereNumber('promo');
            Route::delete('/promo-codes/{promo}', [$control, 'promoDestroy'])->whereNumber('promo');
        });
        Route::post('/users/{user}/give-item', [ControlController::class, 'giveItem'])->whereNumber('user');

        // --- АЧИВКИ ---
        Route::post('/users/{user}/achievements/{achievement}', [AdminAchievementController::class, 'grant']);
        Route::delete('/users/{user}/achievements/{achievement}', [AdminAchievementController::class, 'revoke']);

        // --- АСПЕКТЫ ---
        Route::put('/users/{user}/aspects', [AdminAspectController::class, 'update'])->whereNumber('user');
        Route::post('/users/{user}/tier-test', [AdminAspectController::class, 'conductTierTest'])->whereNumber('user');

        // --- КЛАНЫ (бан/удаление) ---
        Route::post('/clans/{clan}/ban', [AdminClanController::class, 'ban'])->whereNumber('clan');
        Route::post('/clans/{clan}/unban', [AdminClanController::class, 'unban'])->whereNumber('clan');
        Route::delete('/clans/{clan}', [AdminClanController::class, 'destroy'])->whereNumber('clan');

        // --- ГЛАВНАЯ ---
        Route::get('/site-settings/launcher-downloads', [LauncherDownloadController::class, 'admin']);
        Route::get('/site-settings', [SiteSettingsController::class, 'index']);
        Route::put('/site-settings', [SiteSettingsController::class, 'update']);

        // --- НОВОСТИ ---
        Route::get('/news', [AdminNewsController::class, 'index']);
        Route::post('/news', [AdminNewsController::class, 'store']);
        Route::match(['put', 'post'], '/news/{news}', [AdminNewsController::class, 'update'])->whereNumber('news');
        Route::delete('/news/{news}', [AdminNewsController::class, 'destroy'])->whereNumber('news');
    });
});

Route::middleware(['auth:sanctum', 'clan.member'])->prefix('my-clan')->group(function () {
    // Дашборд
    Route::get('/', [MyClanController::class, 'index']);

    // Обзор: объявление, отметки, уровень, цели недели, лента
    Route::get('/overview', [MyClanController::class, 'overview']);
    Route::get('/pulse', [MyClanController::class, 'pulse']);
    Route::post('/thaw', [MyClanController::class, 'thaw'])->middleware('throttle:5,1');
    Route::post('/checkin', [MyClanController::class, 'checkIn'])->middleware('throttle:10,1');
    Route::put('/motd', [MyClanController::class, 'updateMotd'])
        ->middleware(['clan.member:news', 'throttle:20,1']);

    // Оформление клана (эмблема, тема, девиз, набор), бусты за казну, награды за цели недели
    Route::post('/style/purchase', [MyClanController::class, 'buyCosmetic'])->middleware('throttle:10,1');
    Route::put('/style/equipment', [MyClanController::class, 'equipCosmetics'])->middleware('throttle:20,1');
    Route::get('/style', [MyClanController::class, 'style']);
    Route::put('/style', [MyClanController::class, 'updateStyle'])->middleware('throttle:20,1');
    Route::get('/boosts', [MyClanController::class, 'boosts']);
    Route::post('/boosts/{boost}', [MyClanController::class, 'buyBoost'])->middleware('throttle:10,1');
    Route::post('/goals/{goal}/claim', [MyClanController::class, 'claimGoal'])->middleware('throttle:10,1');

    // Казна: участники скидываются, лидер тратит на клановые предметы
    Route::get('/treasury', [MyClanController::class, 'treasury']);
    Route::post('/treasury/donate', [MyClanController::class, 'donate'])->middleware('throttle:20,1');

    // Форум
    Route::get('/forum', [ClanForumController::class, 'index']);
    Route::post('/forum', [ClanForumController::class, 'store'])
        ->middleware('clan.member:forum');
    Route::get('/forum/{topic}', [ClanForumController::class, 'show']);
    Route::post('/forum/{topic}/reply', [ClanForumController::class, 'reply']);
    Route::post('/forum/{topic}/pin', [ClanForumController::class, 'pin'])
        ->middleware('clan.member:forum');
    Route::post('/forum/{topic}/lock', [ClanForumController::class, 'lock'])
        ->middleware('clan.member:forum');
    Route::delete('/forum/{topic}', [ClanForumController::class, 'destroy']);

    // Ресурсы клана.
    // Всем действиям нужен контекст клана, иначе контроллер не знал,
    // к какому клану относится ресурс, и отдавал 404 вместо 403.
    // Ресурсы клана (группа уже под clan.member — контекст клана доступен)
    Route::get('/resources', [ClanResourceController::class, 'index']);
    Route::post('/resources', [ClanResourceController::class, 'store'])
        ->middleware('clan.member:resources');
    Route::post('/resources/{resource}/download', [ClanResourceController::class, 'download']);
    Route::delete('/resources/{resource}', [ClanResourceController::class, 'destroy']);
    Route::post('/clans/{clan}/wars', [ClanWarController::class, 'store']);
    Route::post('/wars/{war}/accept', [ClanWarController::class, 'accept']);
    Route::post('/wars/{war}/decline', [ClanWarController::class, 'decline']);
    Route::post('/wars/{war}/complete', [ClanWarController::class, 'complete']);
    // Роли
    Route::post('/roles/{user}', [ClanRoleController::class, 'update']);
    Route::delete('/members/{user}', [ClanRoleController::class, 'kick']);
    Route::post('/transfer/{user}', [ClanRoleController::class, 'transferLeadership']);

});

// Private standalone inbox. The service credential never authenticates as an APEX user.
Route::prefix('dot-inbox')->middleware(['auth:sanctum', 'throttle:30,1'])->group(function () {
    Route::get('/', [DotInboxController::class, 'ownerIndex']);
    Route::post('/', [DotInboxController::class, 'ownerStore']);
});

Route::prefix('dot-inbox/service')->middleware('throttle:30,1')->group(function () {
    Route::get('/', [DotInboxController::class, 'serviceIndex']);
    Route::post('/', [DotInboxController::class, 'serviceStore']);
});

// Общая лента: чтение публичное, публикации и реакции — после входа.
Route::prefix('feed')->group(function () {
    Route::get('/sync', [FeedController::class, 'sync'])->middleware('throttle:90,1');
    Route::get('/posts/{post}/likes', [FeedController::class, 'likes'])->whereNumber('post')->middleware('throttle:90,1');
    Route::post('/posts/{post}/view', [FeedController::class, 'view'])->whereNumber('post')->middleware('throttle:120,1');
    Route::get('/posts', [FeedController::class, 'index'])->middleware('throttle:90,1');
    Route::get('/posts/{post}', [FeedController::class, 'show'])->whereNumber('post');
    Route::get('/posts/{post}/comments', [FeedController::class, 'comments'])->whereNumber('post');
    Route::get('/posts/{post}/attachment', [FeedController::class, 'attachment'])->whereNumber('post');
    Route::middleware(['auth:sanctum', 'not.banned'])->group(function () {
        Route::get('/publishers', [FeedController::class, 'publishers']);
        Route::get('/preferences', [FeedPreferencesController::class, 'index']);
        Route::match(['put', 'delete'], '/preferences', [FeedPreferencesController::class, 'update'])->middleware('throttle:60,1');
        Route::put('/posts/{post}', [FeedController::class, 'update'])->whereNumber('post')->middleware('throttle:20,1');
        Route::put('/comments/{comment}', [FeedController::class, 'updateComment'])->whereNumber('comment')->middleware('throttle:30,1');
        Route::post('/posts', [FeedController::class, 'store'])->middleware('throttle:5,1');
        Route::delete('/posts/{post}', [FeedController::class, 'destroy'])->whereNumber('post');
        Route::put('/posts/{post}/like', [FeedController::class, 'like'])->whereNumber('post')->middleware('throttle:60,1');
        Route::delete('/posts/{post}/like', [FeedController::class, 'like'])->whereNumber('post')->middleware('throttle:60,1');
        Route::post('/posts/{post}/comments', [FeedController::class, 'storeComment'])->whereNumber('post')->middleware('throttle:20,1');
        Route::delete('/comments/{comment}', [FeedController::class, 'deleteComment'])->whereNumber('comment');
    });
});

// Public help catalog; no account or inventory data.
Route::get('/guides', GuidesController::class);

Route::middleware(['auth:sanctum', 'not.banned'])->prefix('launch-announcements')->group(function () {
    Route::get('/', [LaunchAnnouncementsController::class, 'index'])->middleware('throttle:60,1');
    Route::post('/acknowledge', [LaunchAnnouncementsController::class, 'acknowledge'])->middleware('throttle:30,1');
});

Route::middleware(['auth:sanctum', 'not.banned'])->prefix('launcher')->controller(LauncherController::class)->group(function () {
    Route::get('/preferences', 'preferences');
    Route::put('/preferences', 'savePreferences')->middleware('throttle:10,1');
    Route::get('/invites', 'invites');
    Route::post('/invites', 'invite')->middleware('throttle:6,1');
    Route::post('/invites/{invite}/accept', 'accept')->whereUuid('invite')->middleware('throttle:10,1');
    Route::get('/matches', 'matches');
});

Route::get('/launcher/download', [LauncherDownloadController::class, 'download'])->name('launcher.download')->middleware('throttle:30,1');
Route::get('/launcher/downloads', [LauncherDownloadController::class, 'index'])->middleware('throttle:120,1');

Route::middleware(['auth:sanctum', 'not.banned'])->prefix('launcher/cosmetics')->controller(ClientCosmeticController::class)->group(function () {
    Route::get('/', 'index');
    Route::post('/purchase', 'purchase')->middleware('throttle:10,1');
    Route::put('/equip', 'equip')->middleware('throttle:30,1');
    Route::post('/heartbeat', 'heartbeat')->middleware('throttle:10,1');
});
Route::post('/mod/client-players', [ClientCosmeticController::class, 'players'])->middleware('throttle:120,1');

Route::get('/launcher/auth-config', [LauncherAccountController::class, 'config'])->middleware('throttle:120,1');
Route::post('/launcher/accounts/microsoft-link', [LauncherAccountController::class, 'linkMicrosoft'])->middleware(['auth:sanctum', 'not.banned', 'throttle:10,1']);

Route::post('/launcher/accounts/nickname', [LauncherAccountController::class, 'linkNickname'])->middleware(['auth:sanctum', 'not.banned', 'throttle:10,1']);

Route::middleware(['auth:sanctum', 'not.banned'])->prefix('launcher/workshop')->controller(WorkshopController::class)->group(function () {
    Route::get('/', 'index')->middleware('throttle:60,1');
    Route::get('/{project}', 'show')->whereUuid('project');
    Route::put('/{project}', 'save')->whereUuid('project')->middleware('throttle:30,1');
    Route::delete('/{project}', 'destroy')->whereUuid('project')->middleware('throttle:30,1');
    Route::post('/{project}/submit', 'submit')->whereUuid('project')->middleware('throttle:5,1');
});
Route::post('/mod/workshop-models', [WorkshopController::class, 'models'])->middleware('throttle:120,1');
Route::middleware(['auth:sanctum', 'not.banned', 'role:admin'])->prefix('admin/workshop')->controller(WorkshopController::class)->group(function () {
    Route::get('/', 'queue');
    Route::put('/{submission}', 'review')->whereUuid('submission')->middleware('throttle:30,1');
    Route::delete('/{submission}', 'archive')->whereUuid('submission')->middleware('throttle:30,1');
});

Route::post('/launcher/diagnostics', LauncherDiagnosticController::class)->middleware(['auth:sanctum', 'not.banned', 'throttle:5,60']);

// Paid statuses are separate from the existing ApexCoin shop.
Route::get('/donate', [DonationController::class, 'index']);
Route::get('/donate/documents/{slug}', [DonationController::class, 'document']);
Route::post('/donate/robokassa/result', [DonationController::class, 'result'])->middleware('throttle:600,1');
Route::middleware(['auth:sanctum', 'not.banned'])->group(function () {
    Route::post('/donate/checkout', [DonationController::class, 'checkout'])->middleware('throttle:6,1');
    Route::get('/donate/orders', [DonationController::class, 'orders']);
    Route::middleware('role:admin')->prefix('admin/donate')->group(function () {
        Route::get('/', [DonationController::class, 'admin']);
        Route::put('/', [DonationController::class, 'save']);
    });
});
