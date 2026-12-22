<?php

use App\Domains\Discord\Middleware\EnsureDiscordBot;
use App\Domains\Discord\Services\DiscordResponse;
use App\Domains\Moderation\Services\PunishmentException;
use App\Http\Middleware\EnsureCitadelUnlocked;
use App\Http\Middleware\EnsureClanMember;
use App\Http\Middleware\EnsureFeatureEnabled;
use App\Http\Middleware\EnsureFrontierEnabled;
use App\Http\Middleware\EnsureMinecraftServer;
use App\Http\Middleware\EnsureUserHasRole;
use App\Http\Middleware\EnsureUserIsNotBanned;
use App\Http\Middleware\ThrottlePerRoute;
use App\Http\Middleware\TouchLastSeen;
use App\Http\Responses\ApiErrorRenderer;
use Illuminate\Contracts\Auth\Middleware\AuthenticatesRequests;
use Illuminate\Foundation\Application;
use Illuminate\Foundation\Configuration\Exceptions;
use Illuminate\Foundation\Configuration\Middleware;
use Illuminate\Http\Request;
use Illuminate\Routing\Middleware\ThrottleRequests;
use Laravel\Sanctum\Http\Middleware\EnsureFrontendRequestsAreStateful;
use Sentry\Laravel\Integration;

return Application::configure(basePath: dirname(__DIR__))
    ->withRouting(
        web: __DIR__.'/../routes/web.php',
        api: __DIR__.'/../routes/api.php',
        commands: __DIR__.'/../routes/console.php',
        channels: __DIR__.'/../routes/channels.php',
        health: '/up',
    )
    ->withMiddleware(function (Middleware $middleware): void {
        $middleware->statefulApi();
        $middleware->prependToPriorityList(ThrottleRequests::class, EnsureDiscordBot::class);
        $middleware->prependToPriorityList(
            AuthenticatesRequests::class,
            EnsureFrontierEnabled::class,
        );

        $middleware->alias([
            'role' => EnsureUserHasRole::class,
            'not.banned' => EnsureUserIsNotBanned::class,
            'clan.member' => EnsureClanMember::class,
            // Бои, Академия и Кузница — только после покупки входа в Цитадель
            'citadel' => EnsureCitadelUnlocked::class,
            'minecraft.server' => EnsureMinecraftServer::class,
            // Переключатели функций с «Пульта» админки
            'feature' => EnsureFeatureEnabled::class,
            // Свой счётчик у каждого маршрута, а не один на все throttle:N,M
            'throttle' => ThrottlePerRoute::class,
        ]);
        // API-приложение без веб-роутов входа: гость должен получать 401 JSON,
        // а не попытку редиректа на несуществующий маршрут login (это давало 500).
        $middleware->redirectGuestsTo(fn () => null);

        $middleware->api(prepend: [
            EnsureFrontendRequestsAreStateful::class,
        ]);
        $middleware->validateCsrfTokens(except: [
            'broadcasting/auth',
            'api/donate/robokassa/result',
        ]);
        // Проверка бана во всей группе api: для гостей middleware ничего
        // не делает, а на защищённых роутах выполняется после аутентификации.
        // Раньше здесь создавалась группа-тень с именем алиаса, из-за неё
        // аутентификация не работала ни на одном роуте, а гость получал 500
        // вместо 401.
        $middleware->appendToGroup('api', [
            EnsureUserIsNotBanned::class,
            // Отмечает время последней активности: по нему определяется
            // онлайн, если presence-канал недоступен
            TouchLastSeen::class,
        ]);
    })
    ->withExceptions(function (Exceptions $exceptions): void {
        // Ошибки уходят в Sentry, если задан SENTRY_LARAVEL_DSN; без него — ничего не делает
        Integration::handles($exceptions);

        $exceptions->shouldRenderJsonWhen(function ($request, $e) {
            return $request->is('api/*') || $request->expectsJson();
        });

        // Ошибки API — по-русски и без внутренностей (имён классов, «Server Error»)
        $exceptions->render(fn (Throwable $e, Request $request) => ($request->is('api/discord', 'api/discord/*') || $request->routeIs('game.punishments.*', 'game.screenshares.*') || ($request->routeIs('site.punishments.*') && $e instanceof PunishmentException))
            ? DiscordResponse::exception($e)
            : ApiErrorRenderer::render($e, $request));
    })
    ->create();
