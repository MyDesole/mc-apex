<?php

use App\Domains\Players\Controllers\Api\DonorShowcaseController;
use App\Domains\Players\Controllers\Api\ProfileRecommendationController;
use App\Domains\Players\Controllers\HomeController;
use App\Domains\Players\Controllers\PlayerController;
use App\Domains\Tiers\Controllers\TierTestController;
use Illuminate\Foundation\Auth\EmailVerificationRequest;
use Illuminate\Support\Facades\Route;

// === Публичные контроллеры ===
use App\Domains\Auth\Controllers\Api\AuthController;
use App\Domains\Achievements\Controllers\Api\AchievementController;
use App\Domains\Tournaments\Controllers\Api\TournamentController;
use App\Domains\News\Controllers\Api\NewsController;
use App\Domains\Clan\Controllers\Api\ClanEventCommentController;
use App\Domains\Clan\Controllers\ClanController;
use App\Domains\Clan\Controllers\ClanEventController;
use App\Domains\Clan\Controllers\ClanWarController;
use App\Domains\Friends\Controllers\FriendController;
use App\Domains\Notifications\Controllers\NotificationController;

// === Tester ===
use App\Domains\Tiers\Controllers\Api\Tester\TierTestController as TesterTierTestController;
use App\Domains\Bridge\Controllers\Api\BridgeController;
use App\Domains\Bridge\Controllers\Api\Tester\BridgeReviewController;
use App\Domains\Bridge\Controllers\Api\Curator\BridgeTechniqueController as CuratorBridgeTechniqueController;
use App\Domains\Bridge\Controllers\Api\BridgeVideoController;
use App\Domains\Minecraft\Controllers\Api\MinecraftServerController;
use App\Domains\Minecraft\Controllers\Api\MinecraftLinkController;
use App\Domains\Minecraft\Controllers\Api\MinecraftSkinController;
use App\Domains\Search\Controllers\Api\SearchController;
use App\Domains\Activity\Controllers\Api\ActivityController;

// === Admin ===
use App\Domains\Users\Controllers\Api\Admin\UserController as AdminUserController;
use App\Domains\Users\Controllers\Api\Admin\RoleController as AdminRoleController;
use App\Domains\Achievements\Controllers\Api\Admin\AchievementController as AdminAchievementController;
use App\Domains\Tiers\Controllers\Api\Admin\AspectController as AdminAspectController;
use App\Domains\Clan\Controllers\Api\Admin\ClanController as AdminClanController;
use App\Domains\Clan\Controllers\Api\Admin\ClanStatsController as AdminClanStatsController;
use App\Domains\Clan\Controllers\Api\Admin\CommentController as AdminCommentController;
use App\Domains\Tournaments\Controllers\Api\Admin\TournamentController as AdminTournamentController;
use App\Domains\Core\Controllers\Api\Admin\SiteSettingsController;

// === Магазин и ApexCoin ===
use App\Domains\Shop\Controllers\Api\ShopController;
use App\Domains\Wallet\Controllers\Api\WalletController;
use App\Domains\Wallet\Controllers\Api\GiftController;
use App\Domains\Shop\Controllers\Api\Admin\ShopController as AdminShopController;

// === Форум ===
use App\Domains\Forum\Controllers\Api\ForumController;
use App\Domains\Forum\Controllers\Api\Admin\ForumController as AdminForumController;
use App\Domains\News\Controllers\Api\Admin\NewsController as AdminNewsController;

/*
|--------------------------------------------------------------------------
| ПУБЛИЧНЫЕ РОУТЫ (без авторизации)
|--------------------------------------------------------------------------
*/
use App\Domains\Auth\Controllers\Api\PasswordResetController;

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

    return redirect(config('app.frontend_url') . '/profile?verified=1');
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
Route::get('/players/{user}/guestbook', [\App\Domains\Players\Controllers\Api\ProfileBuilderController::class, 'guestbook'])
    ->whereNumber('user');

// Респекты профиля видны всем; топ недели доступен вошедшим игрокам.
Route::get('/players/{user}/respects', [\App\Domains\Players\Controllers\Api\RespectController::class, 'show'])
    ->whereNumber('user');
Route::get('/respects/top', [\App\Domains\Players\Controllers\Api\RespectController::class, 'top'])->middleware('auth:sanctum');

// Опрос в профиле: результаты видны всем
Route::get('/players/{user}/polls/{block}', [\App\Domains\Players\Controllers\Api\ProfileBuilderController::class, 'poll'])
    ->whereNumber('user')
    ->where('block', '[a-z0-9]{1,16}');

// Питомец профиля: состояние видно всем (до /players/{user}, иначе перехватит)
Route::get('/players/{user}/pet', [\App\Domains\Players\Controllers\Api\PetController::class, 'show'])
    ->whereNumber('user');

// Карточки тиммейтов для блока профиля (до /players/{user}, иначе перехватит)
Route::get('/players/teammates', [\App\Domains\Players\Controllers\Api\ProfileBuilderController::class, 'teammates'])
    ->middleware('throttle:60,1');

// Аукцион питомцев: лоты видны и гостям
Route::get('/auctions', [\App\Domains\Shop\Controllers\Api\PetAuctionController::class, 'index']);
Route::get('/auctions/{auction}', [\App\Domains\Shop\Controllers\Api\PetAuctionController::class, 'show'])->whereNumber('auction');
Route::get('/auctions/{auction}/messages', [\App\Domains\Shop\Controllers\Api\PetAuctionController::class, 'messages'])->whereNumber('auction');

// Топ питомцев сервера — открыт и гостям
Route::get('/pets/top', [\App\Domains\Players\Controllers\Api\PetHubController::class, 'top']);

// Кейсы с косметикой: витрина видна и гостям
Route::get('/cases', [\App\Domains\Shop\Controllers\Api\LootCaseController::class, 'index']);
Route::get('/cases/status', [\App\Domains\Shop\Controllers\Api\LootCaseController::class, 'status']);
Route::get('/players/{user}/recommendations', [ProfileRecommendationController::class, 'index'])
    ->whereNumber('user');

// Home (главная)
Route::get('/home', [HomeController::class, 'index']);
Route::get('/top', [\App\Domains\Players\Controllers\TopController::class, 'index']);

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
Route::get('/ranking', [\App\Domains\Players\Controllers\Api\RankingController::class, 'index']);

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
Route::get('/stats', [\App\Domains\Players\Controllers\Api\StatsController::class, 'index']);

// Чейнджлог и роадмап — публичные страницы
Route::get('/changelog', [\App\Domains\Project\Controllers\ProjectController::class, 'changelog']);
Route::get('/changelog/{slug}', [\App\Domains\Project\Controllers\ProjectController::class, 'entry'])->where('slug', '[a-z0-9-]+');
Route::get('/roadmap', [\App\Domains\Project\Controllers\ProjectController::class, 'roadmap']);

// Сезоны рейтинга
Route::get('/seasons', [\App\Domains\Seasons\Controllers\SeasonController::class, 'index']);
Route::get('/seasons/{season}', [\App\Domains\Seasons\Controllers\SeasonController::class, 'show'])->whereNumber('season');
Route::get('/players/{user}/seasons', [\App\Domains\Seasons\Controllers\SeasonController::class, 'player'])->whereNumber('user');

// Подвал, статус Minecraft-сервера и команда проекта
Route::get('/site', [\App\Domains\Core\Controllers\Api\SiteController::class, 'index']);
Route::get('/site/server-status', [\App\Domains\Core\Controllers\Api\SiteController::class, 'serverStatus'])
    ->middleware('throttle:60,1');
Route::get('/site/team', [\App\Domains\Core\Controllers\Api\SiteController::class, 'team']);

/*
|--------------------------------------------------------------------------
| МАЙНКРАФТ-СЕРВЕР
|--------------------------------------------------------------------------
|
| Сюда ходит плагин, а не браузер. Доступ по общему секрету в заголовке
| X-Minecraft-Server-Key, поэтому группа вынесена из-под сессий.
*/
Route::middleware('minecraft.server')->prefix('minecraft')->group(function () {
    // Заявлен ли ник и на какой аккаунт — по этому плагин решает, что делать
    Route::post('/nickname/resolve', [MinecraftServerController::class, 'resolve']);

    Route::post('/auth/login', [MinecraftServerController::class, 'login']);
    Route::post('/profile', [MinecraftServerController::class, 'profile']);

    // Инструменты админа: на какой аккаунт заявлен ник и как его освободить
    // Плагин тир-тестов: меню тестера и тиры для чата/таблисты
    Route::get('/tier-tests', [MinecraftServerController::class, 'tierTests']);
    Route::post('/tier-tests/{test}/invite', [MinecraftServerController::class, 'tierTestInvite'])->whereNumber('test');
    Route::post('/tier-tests/{test}/finish', [MinecraftServerController::class, 'tierTestFinish'])->whereNumber('test');
    Route::get('/tiers', [MinecraftServerController::class, 'tiers']);
    Route::get('/clan-wars', [\App\Domains\Minecraft\Controllers\Api\MinecraftClanWarController::class, 'index']);
    Route::post('/clan-wars/{war}/result', [\App\Domains\Minecraft\Controllers\Api\MinecraftClanWarController::class, 'result'])->whereNumber('war');
    Route::get('/skin', [MinecraftServerController::class, 'skin']);

    Route::post('/admin/lookup', [MinecraftServerController::class, 'lookup']);
    Route::post('/admin/unlink', [MinecraftServerController::class, 'unlink']);

    Route::post('/modes/snapshot', [\App\Domains\Minecraft\Controllers\Api\MinecraftModesController::class, 'store'])->middleware('throttle:10,1');

    // Итоги дуэлей Alley, очередь выдач лобби-покупок и список онлайна
    Route::post('/duels', [\App\Domains\Minecraft\Controllers\Api\MinecraftIntegrationController::class, 'storeDuel']);
    Route::get('/grants', [\App\Domains\Minecraft\Controllers\Api\MinecraftIntegrationController::class, 'grants']);
    Route::post('/grants/{grant}/ack', [\App\Domains\Minecraft\Controllers\Api\MinecraftIntegrationController::class, 'ackGrant'])->whereNumber('grant');
    Route::post('/presence', [\App\Domains\Minecraft\Controllers\Api\MinecraftIntegrationController::class, 'presence']);
});

// Клиентский мод APEX: публичные данные игрока без авторизации, с лимитами
Route::prefix('mod')->group(function () {
    Route::get('/player/{query}', [\App\Domains\Minecraft\Controllers\Api\ModController::class, 'player'])
        ->middleware('throttle:30,1');
    Route::post('/tiers', [\App\Domains\Minecraft\Controllers\Api\ModController::class, 'tiers'])
        ->middleware('throttle:60,1');
});

// Данные сервера для сайта: дуэли игрока, топ кланов по дуэлям, кто в игре
Route::get('/minecraft/modes/{mode}', [\App\Domains\Minecraft\Controllers\Api\MinecraftModesController::class, 'show'])->whereIn('mode', ['bedwars', 'fastbridge'])->middleware('throttle:60,1');
Route::get('/players/{user}/duels', [\App\Domains\Minecraft\Controllers\Api\MinecraftStatsController::class, 'playerDuels'])
    ->middleware('throttle:60,1');
Route::get('/minecraft/duels/recent', [\App\Domains\Minecraft\Controllers\Api\MinecraftStatsController::class, 'recent'])->middleware('throttle:60,1');
Route::get('/minecraft/clan-duels', [\App\Domains\Minecraft\Controllers\Api\MinecraftStatsController::class, 'clanBoard'])
    ->middleware('throttle:60,1');
Route::get('/minecraft/online', [\App\Domains\Minecraft\Controllers\Api\MinecraftStatsController::class, 'online'])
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
Route::middleware('auth:sanctum')->group(function () {
    Route::get('/frontier', [\App\Domains\Games\Frontier\FrontierController::class, 'show'])->middleware('throttle:30,1');
    Route::post('/frontier/launch-impression', \App\Domains\Games\Frontier\FrontierLaunchController::class.'@claim')->middleware('throttle:10,1');
    Route::post('/frontier', [\App\Domains\Games\Frontier\FrontierController::class, 'act'])->middleware('throttle:25,1');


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
    Route::prefix('players/me')->group(function () {
        Route::put('/showcase', [DonorShowcaseController::class, 'update'])->middleware('throttle:30,1');
        Route::delete('/showcase', [DonorShowcaseController::class, 'destroy'])->middleware('throttle:30,1');
        Route::match(['put', 'post'], '/', [PlayerController::class, 'updateMe']);
        Route::match(['put', 'post'], '/profile', [PlayerController::class, 'updateProfile']);

        // Конструктор профиля: порядок, ширина и настройки блоков
        Route::put('/blocks', [\App\Domains\Players\Controllers\Api\ProfileBuilderController::class, 'update'])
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
        Route::get('/conversations/{conversation}/attachments', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'attachments']);
        Route::get('/conversations', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'index']);
        Route::get('/conversations/{conversation}', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'show'])
            ->whereNumber('conversation');
        Route::get('/search', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'search']);
        Route::post('/start-direct', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'startDirect']);
        Route::post('/start-clan', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'startClan']);
        Route::post('/messages/{message}/read', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'markRead'])
            ->whereNumber('message');

        Route::post('/messages/{message}/forward', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'forward'])
            ->whereNumber('message');
        Route::post('/conversations/{conversation}/messages', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'send'])
            ->whereNumber('conversation');

        Route::get('/unread-count', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'unreadCount']);

        // --- ПРИСУТСТВИЕ: кто онлайн — apex:presence ---
        Route::get('/presence', [\App\Domains\Chat\Controllers\Api\PresenceController::class, 'index']);
        Route::post('/presence/online', [\App\Domains\Chat\Controllers\Api\PresenceController::class, 'online']);
        Route::post('/presence/offline', [\App\Domains\Chat\Controllers\Api\PresenceController::class, 'offline']);

        // --- ПОИСК ПО СООБЩЕНИЯМ ДИАЛОГА — apex:chat-search ---
        Route::get('/conversations/{conversation}/search', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'searchMessages'])
            ->whereNumber('conversation');

        // --- ВЛОЖЕНИЯ В ЧАТЕ — apex:chat-attachments ---
        Route::post('/attachments', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'uploadAttachment'])
            ->middleware('throttle:40,1');
        Route::get('/attachments/{attachment}/download', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'downloadAttachment'])
            ->whereNumber('attachment');
        Route::post('/conversations/{conversation}/read', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'markConversationRead'])
            ->whereNumber('conversation');
        // Реакции и закреп
        Route::post('/messages/{message}/reactions', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'react'])
            ->whereNumber('message')
            ->middleware('throttle:60,1');
        Route::post('/conversations/{conversation}/pin', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'pin'])
            ->whereNumber('conversation');

        Route::post('/conversations/{conversation}/typing', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'typing'])
            ->whereNumber('conversation');
        Route::put('/messages/{message}', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'update'])
            ->whereNumber('message');
        Route::delete('/messages/{message}', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'destroy'])
            ->whereNumber('message');

        // --- ПОДАРОК МОНЕТ И ГОЛОСОВЫЕ — apex:chat-gift-voice ---
        Route::post('/conversations/{conversation}/gift', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'gift'])
            ->whereNumber('conversation')
            ->middleware('throttle:10,1');
        Route::post('/voice', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'uploadVoice'])
            ->middleware('throttle:30,1');

        // --- ГРУППОВЫЕ БЕСЕДЫ — apex:chat-groups ---
        Route::post('/groups', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'createGroup'])
            ->middleware('throttle:10,1');
        Route::post('/groups/{conversation}/members', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'addMembers'])
            ->whereNumber('conversation')
            ->middleware('throttle:30,1');
        Route::delete('/groups/{conversation}/members/{user}', [\App\Domains\Chat\Controllers\Api\ChatController::class, 'removeMember'])
            ->whereNumber(['conversation', 'user']);
        Route::put('/groups/{conversation}',[\App\Domains\Chat\Controllers\Api\ChatController::class, 'renameGroup'])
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
    Route::prefix('pets')->controller(\App\Domains\Players\Controllers\Api\PetHubController::class)->group(function () {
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
    Route::prefix('raids')->controller(\App\Domains\Players\Controllers\Api\RaidController::class)->group(function () {
        Route::get('/', 'index');
        Route::post('/', 'create')->middleware(['citadel', 'throttle:20,1']);
        Route::get('/{raid}', 'show')->whereNumber('raid');
        Route::post('/{raid}/join', 'join')->whereNumber('raid')->middleware(['citadel', 'throttle:20,1']);
        Route::post('/{raid}/leave', 'leave')->whereNumber('raid')->middleware('throttle:20,1');
        Route::post('/{raid}/start', 'start')->whereNumber('raid')->middleware('throttle:20,1');
        Route::post('/{raid}/moves', 'moves')->whereNumber('raid')->middleware('throttle:120,1');
    });

    // Академия: таланты питомцев
    Route::prefix('talents')->controller(\App\Domains\Players\Controllers\Api\TalentController::class)->group(function () {
        Route::get('/', 'roster');
        Route::get('/{pet}', 'show')->whereNumber('pet');
        Route::post('/{pet}/learn', 'learn')->whereNumber('pet')->middleware(['citadel', 'throttle:120,1']);
        Route::post('/{pet}/respec', 'respec')->whereNumber('pet')->middleware(['citadel', 'throttle:10,1']);
    });

    // Доска заданий: ежедневные и недельные задания, Жетоны удачи
    Route::prefix('quests')->controller(\App\Domains\Players\Controllers\Api\QuestController::class)->group(function () {
        Route::get('/', 'index');
        Route::post('/bonus', 'bonus')->middleware('throttle:20,1');
        Route::post('/{key}/claim', 'claim')->middleware('throttle:30,1');
    });

    Route::prefix('world/luck')->controller(\App\Domains\Players\Controllers\Api\LuckWheelController::class)->group(function () {
        Route::get('/', 'show');
        Route::post('/spin', 'spin')->middleware('throttle:20,1');
    });

    // Лавка: привилегии сервера за Рубли и уникальные вещи за Осколки Разлома
    Route::prefix('lavka')->controller(\App\Domains\Players\Controllers\Api\RaidController::class)->group(function () {
        Route::get('/', 'lavka');
        Route::post('/privileges/{key}', 'buyPrivilege')->middleware('throttle:10,1');
        Route::post('/shards/{key}', 'buyShards')->middleware('throttle:20,1');    });

    // Рынок игроков: материалы и снаряжение подземелий
    Route::prefix('market')->controller(\App\Domains\Players\Controllers\Api\MarketController::class)->group(function () {
        Route::get('/', 'index');
        Route::post('/sell-material', 'sellMaterial')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/sell-gear', 'sellGear')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/{listing}/buy', 'buy')->whereNumber('listing')->middleware(['citadel', 'throttle:30,1']);
        Route::post('/{listing}/cancel', 'cancel')->whereNumber('listing')->middleware(['citadel', 'throttle:30,1']);
    });

    Route::prefix('world/echo/quarter')->middleware('throttle:120,1')->group(function () {
        Route::get('/', [\App\Domains\Players\Controllers\Api\EchoQuarterController::class, 'show']);
        Route::post('/act', [\App\Domains\Players\Controllers\Api\EchoQuarterController::class, 'act']);
    });

    Route::prefix('world/echo/expeditions')->middleware('throttle:300,1')->group(function () {
        $controller = \App\Domains\Players\Controllers\Api\EchoExpeditionController::class;
        Route::get('/', [$controller, 'index']);
        Route::post('/open', [$controller, 'open']);
        Route::post('/command', [$controller, 'command']);
    });

    // Карта-мир: единая сцена со всеми игровыми механиками
    Route::prefix('world/echo/season')->middleware('throttle:60,1')->group(function () {
        $controller = \App\Domains\Players\Controllers\Api\EchoAdventureController::class;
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
        $controller = \App\Domains\Players\Controllers\Api\EchoCampaignController::class;
        Route::get('/', [$controller, 'show']);
        Route::get('/scene', [$controller, 'scene']);
        Route::post('/start', [$controller, 'start']);
        Route::post('/visit', [$controller, 'visit']);
        Route::post('/act', [$controller, 'act']);
    });

    Route::get('/world', [\App\Domains\Players\Controllers\Api\WorldController::class, 'show']);
    Route::post('/world/citadel', [\App\Domains\Players\Controllers\Api\WorldController::class, 'unlockCitadel'])->middleware('throttle:10,1');

    // Фермы питомцев: Общая (бронь и выкуп) и Личная (грядки, Кладовка, скрещивание)
    Route::prefix('farm')->controller(\App\Domains\Players\Controllers\Api\PetFarmController::class)->group(function () {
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
    Route::prefix('dungeons')->controller(\App\Domains\Players\Controllers\Api\DungeonController::class)->group(function () {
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
    Route::get('/guide', [\App\Domains\Players\Controllers\Api\GuideController::class, 'show']);
    Route::post('/guide/start', [\App\Domains\Players\Controllers\Api\GuideController::class, 'start'])->middleware('throttle:10,1');
    Route::post('/guide/steps/{step}/complete', [\App\Domains\Players\Controllers\Api\GuideController::class, 'complete'])->middleware('throttle:60,1');
    Route::post('/guide/steps/{step}/skip', [\App\Domains\Players\Controllers\Api\GuideController::class, 'skip'])->middleware('throttle:60,1');
    Route::post('/guide/hide', [\App\Domains\Players\Controllers\Api\GuideController::class, 'hide'])->middleware('throttle:60,1');

    // Мини-игра «Шахтёр»
    Route::get('/games/miner', [\App\Domains\Games\Controllers\MinerController::class, 'show']);
    Route::post('/games/miner/start', [\App\Domains\Games\Controllers\MinerController::class, 'start'])->middleware('throttle:20,1');
    Route::post('/games/miner/dig', [\App\Domains\Games\Controllers\MinerController::class, 'dig'])->middleware('throttle:120,1');
    Route::post('/games/miner/cash-out', [\App\Domains\Games\Controllers\MinerController::class, 'cashOut'])->middleware('throttle:20,1');
    Route::post('/games/miner/blast', [\App\Domains\Games\Controllers\MinerController::class, 'blast'])->middleware('throttle:60,1');
    Route::post('/games/miner/chest', [\App\Domains\Games\Controllers\MinerController::class, 'chest'])->middleware('throttle:60,1');
    Route::post('/games/miner/trade', [\App\Domains\Games\Controllers\MinerController::class, 'trade'])->middleware('throttle:60,1');
    Route::post('/games/miner/descend', [\App\Domains\Games\Controllers\MinerController::class, 'descend'])->middleware('throttle:30,1');
    Route::post('/games/miner/upgrade', [\App\Domains\Games\Controllers\MinerController::class, 'upgrade'])->middleware('throttle:30,1');
    Route::post('/games/miner/quests/{quest}/claim', [\App\Domains\Games\Controllers\MinerController::class, 'claimQuest'])->middleware('throttle:30,1');

    Route::prefix('shop')->group(function () {
        Route::post('/{shopItem}/purchase', [ShopController::class, 'purchase'])->whereNumber('shopItem')->middleware('feature:shop');
        Route::post('/cases/{slug}/open', [\App\Domains\Shop\Controllers\Api\LootCaseController::class, 'open'])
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
        Route::post('/auctions', [\App\Domains\Shop\Controllers\Api\PetAuctionController::class, 'store'])
            ->middleware(['feature:shop', 'throttle:10,1']);
        Route::post('/auctions/{auction}/messages', [\App\Domains\Shop\Controllers\Api\PetAuctionController::class, 'postMessage'])
            ->whereNumber('auction')->middleware('throttle:12,1');
        Route::delete('/auctions/{auction}/messages/{message}', [\App\Domains\Shop\Controllers\Api\PetAuctionController::class, 'deleteMessage'])
            ->whereNumber(['auction', 'message'])->middleware('throttle:30,1');
        Route::post('/auctions/{auction}/bid', [\App\Domains\Shop\Controllers\Api\PetAuctionController::class, 'bid'])
            ->whereNumber('auction')->middleware(['feature:shop', 'throttle:30,1']);
        Route::post('/auctions/{auction}/cancel', [\App\Domains\Shop\Controllers\Api\PetAuctionController::class, 'cancel'])
            ->whereNumber('auction')->middleware(['feature:shop', 'throttle:10,1']);
        // Продать магазину или подарить другу (по строке инвентаря)
        Route::post('/inventory/{row}/sell', [\App\Domains\Shop\Controllers\Api\InventoryTradeController::class, 'sell'])
            ->whereNumber('row')->middleware(['feature:shop', 'throttle:30,1']);
        Route::post('/inventory/{row}/gift', [\App\Domains\Shop\Controllers\Api\InventoryTradeController::class, 'gift'])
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
    Route::post('/players/{user}/respects', [\App\Domains\Players\Controllers\Api\RespectController::class, 'give'])
        ->whereNumber('user')
        ->middleware('throttle:20,1');
    // Забрать свой сегодняшний респект
    Route::delete('/players/{user}/respects', [\App\Domains\Players\Controllers\Api\RespectController::class, 'revoke'])
        ->whereNumber('user')
        ->middleware('throttle:20,1');
    Route::post('/players/{user}/visit', [\App\Domains\Players\Controllers\Api\RespectController::class, 'visit'])
        ->whereNumber('user')
        ->middleware('throttle:60,1');
    Route::get('/players/me/guests', [\App\Domains\Players\Controllers\Api\RespectController::class, 'guests']);

    Route::post('/players/{user}/polls/{block}', [\App\Domains\Players\Controllers\Api\ProfileBuilderController::class, 'votePoll'])
        ->whereNumber('user')
        ->where('block', '[a-z0-9]{1,16}')
        ->middleware('throttle:30,1');

    // Погладить, покормить, поиграть — раз в день каждое
    Route::post('/players/{user}/pet/{action}', [\App\Domains\Players\Controllers\Api\PetController::class, 'interact'])
        ->whereNumber('user')
        ->whereIn('action', ['pet', 'feed', 'play'])
        ->middleware('throttle:30,1');
    Route::put('/players/me/pet-name', [\App\Domains\Players\Controllers\Api\PetController::class, 'rename'])
        ->middleware('throttle:10,1');

    Route::post('/players/{user}/guestbook', [\App\Domains\Players\Controllers\Api\ProfileBuilderController::class, 'writeGuestbook'])
        ->whereNumber('user')
        ->middleware('throttle:6,1');
    Route::delete('/guestbook/{entry}', [\App\Domains\Players\Controllers\Api\ProfileBuilderController::class, 'deleteGuestbook'])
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
        Route::get('/', [TierTestController::class, 'index']);
        Route::post('/', [TierTestController::class, 'store'])->middleware('feature:tier_tests');
        Route::get('/{tierTest}', [TierTestController::class, 'show'])->whereNumber('tierTest');
        Route::post('/{tierTest}/cancel', [TierTestController::class, 'cancel'])->whereNumber('tierTest');
        Route::post('/{tierTest}/appeal', [\App\Domains\Tiers\Controllers\TierTestAppealController::class, 'store'])
            ->whereNumber('tierTest')
            ->middleware('throttle:5,1');
        Route::put('/{tierTest}', [TierTestController::class, 'update'])->whereNumber('tierTest');
    });

    // Чат заявки: тестируемый ↔ тестер (первым пишет тестер)
    Route::get('/tier-chat', [\App\Domains\Tiers\Controllers\TierTestChatController::class, 'active']);
    Route::get('/tier-tests/{tierTest}/chat', [\App\Domains\Tiers\Controllers\TierTestChatController::class, 'show'])
        ->whereNumber('tierTest');
    Route::post('/tier-tests/{tierTest}/chat', [\App\Domains\Tiers\Controllers\TierTestChatController::class, 'send'])
        ->whereNumber('tierTest')
        ->middleware('throttle:30,1');

    /*
    |----------------------------------------------------------------------
    | РАСПИСАНИЕ ТЕСТЕРОВ (для записи игроком)
    |----------------------------------------------------------------------
    */
    Route::get('/tester-slots', [\App\Domains\Testers\Controllers\Api\Player\TesterSlotController::class, 'index']);
    Route::post('/tier-tests/{tierTest}/book', [\App\Domains\Testers\Controllers\Api\Player\TesterSlotController::class, 'book'])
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
        Route::get('/{clan}/invitations', [\App\Domains\Clan\Controllers\ClanInvitationController::class, 'index'])->whereNumber('clan');
        Route::post('/{clan}/invitations', [\App\Domains\Clan\Controllers\ClanInvitationController::class, 'store'])
            ->whereNumber('clan')->middleware('throttle:20,1');
        Route::delete('/{clan}/invitations/{invitation}', [\App\Domains\Clan\Controllers\ClanInvitationController::class, 'cancel'])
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
    Route::get('/clan-invitations', [\App\Domains\Clan\Controllers\ClanInvitationController::class, 'mine']);
    Route::post('/clan-invitations/{invitation}/accept', [\App\Domains\Clan\Controllers\ClanInvitationController::class, 'accept'])
        ->whereNumber('invitation');
    Route::post('/clan-invitations/{invitation}/decline', [\App\Domains\Clan\Controllers\ClanInvitationController::class, 'decline'])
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
        $support = \App\Domains\Support\Controllers\SupportController::class;
        Route::get('/tickets', [$support, 'index']);
        Route::post('/tickets', [$support, 'store'])->middleware('throttle:5,10');
        Route::get('/tickets/{ticket}', [$support, 'show'])->whereNumber('ticket');
        Route::post('/tickets/{ticket}/messages', [$support, 'reply'])->whereNumber('ticket')->middleware('throttle:20,1');
        Route::post('/tickets/{ticket}/close', [$support, 'close'])->whereNumber('ticket');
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
        Route::get('/dashboard', [\App\Domains\Testers\Controllers\Api\Tester\DashboardController::class, 'index']);
        Route::get('/slots', [\App\Domains\Testers\Controllers\Api\Tester\SlotController::class, 'index']);
        Route::post('/slots', [\App\Domains\Testers\Controllers\Api\Tester\SlotController::class, 'store']);
        Route::delete('/slots/{slot}', [\App\Domains\Testers\Controllers\Api\Tester\SlotController::class, 'destroy'])->whereNumber('slot');
        Route::get('/payouts', [\App\Domains\Testers\Controllers\Api\Tester\PayoutController::class, 'index']);
        Route::post('/payouts', [\App\Domains\Testers\Controllers\Api\Tester\PayoutController::class, 'store']);
    });

    /*
    |----------------------------------------------------------------------
    | АДМИНКА — МОДЕРАТОР + АДМИН (role: moderator, admin)
    |----------------------------------------------------------------------
    */
    Route::get('/tier-test-appeals', [\App\Domains\Tiers\Controllers\TierTestAppealController::class, 'mine']);

    // Промокоды от администрации — в кошельке
    Route::post('/promo/redeem', [\App\Domains\Control\Controllers\ControlController::class, 'redeem'])->middleware('throttle:10,1');

    // Жалобы игроков
    Route::get('/reports/reasons', [\App\Domains\Moderation\Controllers\ReportController::class, 'reasons']);
    Route::post('/reports', [\App\Domains\Moderation\Controllers\ReportController::class, 'store'])->middleware('throttle:10,1');

    Route::middleware('role:moderator,admin')->prefix('admin')->group(function () {
        // Дашборд, счётчики меню, досье игрока
        Route::get('/dashboard', [\App\Domains\Moderation\Controllers\DashboardController::class, 'index']);
        Route::get('/dashboard/live', [\App\Domains\Moderation\Controllers\DashboardController::class, 'live']);
        Route::get('/counters', [\App\Domains\Moderation\Controllers\DashboardController::class, 'counters']);
        Route::get('/users/{user}/dossier', [\App\Domains\Moderation\Controllers\DashboardController::class, 'dossier'])->whereNumber('user');

        // Жалобы и журнал модерации
        Route::get('/reports', [\App\Domains\Moderation\Controllers\ReportController::class, 'index']);
        Route::post('/reports/{report}/resolve', [\App\Domains\Moderation\Controllers\ReportController::class, 'resolve'])->whereNumber('report');
        Route::get('/moderation-log', [\App\Domains\Moderation\Controllers\ReportController::class, 'log']);

        // Техподдержка: очередь обращений и ответы
        Route::get('/support', [\App\Domains\Support\Controllers\AdminSupportController::class, 'index']);
        Route::get('/support/{ticket}', [\App\Domains\Support\Controllers\AdminSupportController::class, 'show'])->whereNumber('ticket');
        Route::post('/support/{ticket}/messages', [\App\Domains\Support\Controllers\AdminSupportController::class, 'reply'])->whereNumber('ticket');
        Route::post('/support/{ticket}/close', [\App\Domains\Support\Controllers\AdminSupportController::class, 'close'])->whereNumber('ticket');
        // Поиск игрока для досье — модератору тоже (без почты в выдаче)
        Route::get('/players/search', [\App\Domains\Moderation\Controllers\ReportController::class, 'searchPlayers']);

        // Чистка профиля и заметки — модератору и админу
        Route::prefix('users/{user}')->whereNumber('user')->group(function () {
            $player = \App\Domains\Moderation\Controllers\PlayerAdminController::class;
            Route::post('/remove-avatar', [$player, 'removeAvatar']);
            Route::post('/remove-cover', [$player, 'removeCover']);
            Route::post('/clear-profile', [$player, 'clearProfile']);
            Route::post('/note', [$player, 'note']);
        });

        // Апелляции на результаты тир-тестов
        Route::get('/tier-test-appeals', [\App\Domains\Tiers\Controllers\TierTestAppealController::class, 'index']);
        Route::post('/tier-test-appeals/{appeal}/resolve', [\App\Domains\Tiers\Controllers\TierTestAppealController::class, 'resolve'])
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
        Route::get('/status', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'status']);
        Route::get('/console', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'console']);
        Route::get('/players', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'players']);
        Route::get('/plugins', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'plugins']);
        $fm = \App\Domains\Server\Controllers\Api\Admin\ServerFilesController::class;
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
        Route::get('/start-command', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'startCommand']);
        Route::put('/start-command', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'saveStartCommand']);
        Route::post('/command', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'command'])->middleware('throttle:30,1');
        Route::post('/upload', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'upload'])->middleware('throttle:10,1');
        Route::get('/files', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'files']);
        Route::get('/file', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'readFile']);
        Route::put('/file', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'saveFile']);
        Route::get('/archives', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'archives']);
        Route::post('/archives', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'uploadArchive'])->middleware('throttle:10,1');
        Route::post('/archives/{name}/apply', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'applyArchive'])->middleware('throttle:5,1');
        Route::delete('/archives/{name}', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'deleteArchive']);
        Route::post('/backups/{name}/restore', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'restoreBackup'])->middleware('throttle:5,1');
        Route::post('/{action}', [\App\Domains\Server\Controllers\Api\Admin\ServerController::class, 'power'])
            ->whereIn('action', ['start', 'stop', 'restart'])
            ->middleware('throttle:10,1');
    });

    Route::middleware('role:admin')->prefix('admin')->group(function () {
        $projectReport = \App\Domains\Moderation\Controllers\ProjectReportController::class;
        Route::get('/project-analytics', [$projectReport, 'index'])->middleware('throttle:20,1');
        Route::get('/project-analytics/pdf', [$projectReport, 'pdf'])->middleware('throttle:4,1');

        $staffRoles = \App\Domains\Users\Controllers\Api\Admin\StaffRoleController::class;
        Route::get('/staff-roles', [$staffRoles, 'index']);
        Route::post('/staff-roles', [$staffRoles, 'save']);
        Route::put('/staff-roles/{role}', [$staffRoles, 'save'])->whereNumber('role');
        Route::delete('/staff-roles/{role}', [$staffRoles, 'delete'])->whereNumber('role');
        Route::put('/staff-roles/users/{user}', [$staffRoles, 'assign'])->whereNumber('user');

        Route::get('/staff-permissions', [\App\Domains\Users\Controllers\Api\Admin\StaffPermissionController::class, 'index']);
        Route::put('/staff-permissions/{user}', [\App\Domains\Users\Controllers\Api\Admin\StaffPermissionController::class, 'update'])->whereNumber('user');


        // --- ТЕСТЕРЫ: календарь, экономика, выплаты ---
        Route::prefix('testers')->group(function () {
            Route::get('/', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'index']);
            Route::get('/calendar', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'calendar']);
            Route::get('/tests', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'tests']);
            Route::get('/tests/{tierTest}/events', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'events'])->whereNumber('tierTest');
            Route::put('/tests/{tierTest}/assignment', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'assign'])->whereNumber('tierTest');
            Route::get('/tests/{tierTest}/messages', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'messages'])->whereNumber('tierTest');

            Route::get('/settings', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'settings']);
            Route::put('/settings', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'updateSettings']);
            Route::get('/payouts', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'payouts']);
            Route::post('/payouts/{payout}/pay', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'pay'])->whereNumber('payout');
            Route::post('/payouts/{payout}/reject', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'reject'])->whereNumber('payout');
            Route::post('/{user}/block', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'block'])->whereNumber('user');
            Route::post('/{user}/unblock', [\App\Domains\Testers\Controllers\Api\Admin\TesterController::class, 'unblock'])->whereNumber('user');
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

        // Аккаунт игрока из досье: ник, пароль, почта, сессии, Minecraft
        Route::prefix('users/{user}')->whereNumber('user')->group(function () {
            $player = \App\Domains\Moderation\Controllers\PlayerAdminController::class;
            Route::post('/rename', [$player, 'rename']);
            Route::post('/send-password-reset', [$player, 'sendPasswordReset'])->middleware('throttle:5,1');
            Route::post('/temporary-password', [$player, 'temporaryPassword']);
            Route::post('/verify-email', [$player, 'verifyEmail']);
            Route::post('/logout-everywhere', [$player, 'logoutEverywhere']);
            Route::post('/unlink-minecraft', [$player, 'unlinkMinecraft']);

            // Ранги сервера (группы LuckPerms)
            $ranks = \App\Domains\Minecraft\Controllers\Api\Admin\ServerRankController::class;
            Route::get('/ranks', [$ranks, 'show']);
            Route::post('/ranks', [$ranks, 'grant']);
            Route::delete('/ranks/{rank}', [$ranks, 'revoke']);
            Route::get('/bridge', [\App\Domains\Bridge\Controllers\Api\Admin\BridgeAdminController::class, 'show']);

            // Инвентарь игрока: посмотреть, надеть/снять, количество, забрать, питомец
            $inventory = \App\Domains\Shop\Controllers\Api\AdminInventoryController::class;
            Route::get('/inventory', [$inventory, 'index']);
            Route::post('/inventory/items/{shopItem}/equip', [$inventory, 'equip'])->whereNumber('shopItem');
            Route::post('/inventory/items/{shopItem}/unequip', [$inventory, 'unequip'])->whereNumber('shopItem');
            Route::put('/inventory/{row}', [$inventory, 'quantity'])->whereNumber('row');
            Route::delete('/inventory/{row}', [$inventory, 'destroy'])->whereNumber('row');
            Route::post('/inventory/{row}/reroll-pet', [$inventory, 'rerollPet'])->whereNumber('row');
        });

        // Бридж игрока: исправить оценки тестера, статус или удалить заявку
        Route::put('/bridge/submissions/{submission}', [\App\Domains\Bridge\Controllers\Api\Admin\BridgeAdminController::class, 'update'])->whereNumber('submission');
        Route::delete('/bridge/submissions/{submission}', [\App\Domains\Bridge\Controllers\Api\Admin\BridgeAdminController::class, 'destroy'])->whereNumber('submission');

        Route::get('/server-ranks/setup', [\App\Domains\Minecraft\Controllers\Api\Admin\ServerRankController::class, 'setup']);

        // Рефералы: кто кого привёл
        Route::get('/referrals', [\App\Domains\Moderation\Controllers\PlayerAdminController::class, 'referrals']);

        // «Пульт»: объявление, переключатели, событие xN, раздачи, промокоды
        // Чейнджлог и роадмап
        Route::prefix('project')->group(function () {
            $project = \App\Domains\Project\Controllers\AdminProjectController::class;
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
            $control = \App\Domains\Control\Controllers\ControlController::class;
            Route::get('/', [$control, 'show']);
            Route::put('/', [$control, 'update']);
            Route::post('/giveaway', [$control, 'giveaway']);
            Route::get('/online', [$control, 'online']);
            Route::get('/promo-codes', [$control, 'promoIndex']);
            Route::post('/promo-codes', [$control, 'promoStore']);
            Route::post('/promo-codes/{promo}/toggle', [$control, 'promoToggle'])->whereNumber('promo');
            Route::delete('/promo-codes/{promo}', [$control, 'promoDestroy'])->whereNumber('promo');
        });
        Route::post('/users/{user}/give-item', [\App\Domains\Control\Controllers\ControlController::class, 'giveItem'])->whereNumber('user');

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
    Route::get('/', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'index']);

    // Обзор: объявление, отметки, уровень, цели недели, лента
    Route::get('/overview', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'overview']);
    Route::get('/pulse', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'pulse']);
    Route::post('/thaw', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'thaw'])->middleware('throttle:5,1');
    Route::post('/checkin', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'checkIn'])->middleware('throttle:10,1');
    Route::put('/motd', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'updateMotd'])
        ->middleware(['clan.member:news', 'throttle:20,1']);

    // Оформление клана (эмблема, тема, девиз, набор), бусты за казну, награды за цели недели
    Route::post('/style/purchase', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'buyCosmetic'])->middleware('throttle:10,1');
    Route::put('/style/equipment', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'equipCosmetics'])->middleware('throttle:20,1');
    Route::get('/style', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'style']);
    Route::put('/style', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'updateStyle'])->middleware('throttle:20,1');
    Route::get('/boosts', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'boosts']);
    Route::post('/boosts/{boost}', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'buyBoost'])->middleware('throttle:10,1');
    Route::post('/goals/{goal}/claim', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'claimGoal'])->middleware('throttle:10,1');

    // Казна: участники скидываются, лидер тратит на клановые предметы
    Route::get('/treasury', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'treasury']);
    Route::post('/treasury/donate', [\App\Domains\Clan\Controllers\Api\MyClanController::class, 'donate'])->middleware('throttle:20,1');

    // Форум
    Route::get('/forum', [\App\Domains\Clan\Controllers\Api\ClanForumController::class, 'index']);
    Route::post('/forum', [\App\Domains\Clan\Controllers\Api\ClanForumController::class, 'store'])
        ->middleware('clan.member:forum');
    Route::get('/forum/{topic}', [\App\Domains\Clan\Controllers\Api\ClanForumController::class, 'show']);
    Route::post('/forum/{topic}/reply', [\App\Domains\Clan\Controllers\Api\ClanForumController::class, 'reply']);
    Route::post('/forum/{topic}/pin', [\App\Domains\Clan\Controllers\Api\ClanForumController::class, 'pin'])
        ->middleware('clan.member:forum');
    Route::post('/forum/{topic}/lock', [\App\Domains\Clan\Controllers\Api\ClanForumController::class, 'lock'])
        ->middleware('clan.member:forum');
    Route::delete('/forum/{topic}', [\App\Domains\Clan\Controllers\Api\ClanForumController::class, 'destroy']);

    // Ресурсы клана.
    // Всем действиям нужен контекст клана, иначе контроллер не знал,
    // к какому клану относится ресурс, и отдавал 404 вместо 403.
    // Ресурсы клана (группа уже под clan.member — контекст клана доступен)
    Route::get('/resources', [\App\Domains\Clan\Controllers\Api\ClanResourceController::class, 'index']);
    Route::post('/resources', [\App\Domains\Clan\Controllers\Api\ClanResourceController::class, 'store'])
        ->middleware('clan.member:resources');
    Route::post('/resources/{resource}/download', [\App\Domains\Clan\Controllers\Api\ClanResourceController::class, 'download']);
    Route::delete('/resources/{resource}', [\App\Domains\Clan\Controllers\Api\ClanResourceController::class, 'destroy']);
    Route::post('/clans/{clan}/wars', [ClanWarController::class, 'store']);
    Route::post('/wars/{war}/accept', [ClanWarController::class, 'accept']);
    Route::post('/wars/{war}/decline', [ClanWarController::class, 'decline']);
    Route::post('/wars/{war}/complete', [ClanWarController::class, 'complete']);
    // Роли
    Route::post('/roles/{user}', [\App\Domains\Clan\Controllers\Api\ClanRoleController::class, 'update']);
    Route::delete('/members/{user}', [\App\Domains\Clan\Controllers\Api\ClanRoleController::class, 'kick']);
    Route::post('/transfer/{user}', [\App\Domains\Clan\Controllers\Api\ClanRoleController::class, 'transferLeadership']);

});

// Private standalone inbox. The service credential never authenticates as an APEX user.
Route::prefix('dot-inbox')->middleware(['auth:sanctum', 'throttle:30,1'])->group(function () {
    Route::get('/', [\App\Domains\DotInbox\Controllers\DotInboxController::class, 'ownerIndex']);
    Route::post('/', [\App\Domains\DotInbox\Controllers\DotInboxController::class, 'ownerStore']);
});

Route::prefix('dot-inbox/service')->middleware('throttle:30,1')->group(function () {
    Route::get('/', [\App\Domains\DotInbox\Controllers\DotInboxController::class, 'serviceIndex']);
    Route::post('/', [\App\Domains\DotInbox\Controllers\DotInboxController::class, 'serviceStore']);
});
