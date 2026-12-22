<?php

use App\Domains\Discord\Controllers\DiscordBotController;
use App\Domains\Discord\Controllers\DiscordSettingsController;
use App\Domains\Discord\Controllers\DiscordStaffController;
use App\Domains\Discord\Controllers\DiscordTicketsController;
use App\Domains\Discord\Middleware\DiscordIdempotency;
use App\Domains\Discord\Middleware\EnsureDiscordBot;
use App\Domains\Moderation\Controllers\PunishmentController;
use App\Domains\Moderation\Controllers\ScreenshareController;
use App\Domains\Support\Controllers\SupportAttachmentController;
use App\Http\Middleware\EnsureUserIsNotBanned;
use App\Http\Middleware\TouchLastSeen;
use Illuminate\Support\Facades\Route;
use Laravel\Sanctum\Http\Middleware\EnsureFrontendRequestsAreStateful;

Route::prefix('discord')->controller(DiscordBotController::class)
    ->withoutMiddleware([EnsureFrontendRequestsAreStateful::class, EnsureUserIsNotBanned::class, TouchLastSeen::class])
    ->middleware([EnsureDiscordBot::class, 'throttle:discord-bot', DiscordIdempotency::class])
    ->group(function (): void {
        Route::get('/meta', 'meta');
        Route::get('/events', 'events');
        Route::get('/users', 'users');
        Route::get('/users/{discordId}', 'user');
        Route::get('/players/lookup', 'lookup');
        Route::get('/players/stats', 'stats');
        Route::post('/link/codes', 'issue');
        Route::delete('/users/{discordId}/link', 'unlink');

        Route::controller(PunishmentController::class)->group(function (): void {
            Route::get('/punishments', 'index');
            Route::post('/punishments', 'issue');
            Route::post('/punishments/batch', 'batch');
            Route::post('/punishments/lift-batch', 'liftBatch');
            Route::get('/punishments/{punishment}', 'show')->whereNumber('punishment');
            Route::post('/punishments/{punishment}/lift', 'lift')->whereNumber('punishment');
            Route::get('/players/linked-accounts', 'linkedAccounts');
            Route::get('/staff/warns', 'warns');
            Route::post('/staff/warns', 'warn');
            Route::post('/staff/warns/{warn}/revoke', 'revokeWarn')->whereNumber('warn');
        });

        Route::prefix('staff/members')->controller(DiscordStaffController::class)->group(function (): void {
            Route::get('/', 'index');
            Route::post('/', 'store');
            Route::post('/remove', 'remove');
        });

        Route::prefix('screenshares')->controller(ScreenshareController::class)->group(function (): void {
            Route::get('/', 'index');
            Route::get('/{check}', 'show')->whereNumber('check');
            Route::post('/{check}/claim', 'claim')->whereNumber('check');
            Route::post('/{check}/messages', 'message')->whereNumber('check');
            Route::post('/{check}/release', 'release')->whereNumber('check');
            Route::post('/{check}/result', 'result')->whereNumber('check');
        });

        Route::prefix('tickets')->controller(DiscordTicketsController::class)->group(function (): void {
            Route::get('/categories', 'categories');
            Route::get('/', 'index');
            Route::post('/', 'store');
            Route::get('/{ticket}', 'show')->whereNumber('ticket');
            Route::post('/{ticket}/messages', 'reply')->whereNumber('ticket');
            Route::post('/{ticket}/claim', 'claim')->whereNumber('ticket');
            Route::post('/{ticket}/close', 'close')->whereNumber('ticket');
            Route::post('/{ticket}/rating', 'rate')->whereNumber('ticket');
        });
    });

Route::prefix('settings/discord')->controller(DiscordSettingsController::class)
    ->middleware('auth:web')->group(function (): void {
        Route::get('/', 'show');
        Route::post('/link', 'redeem')->middleware('throttle:8,1');
        Route::delete('/link', 'unlink')->middleware('throttle:8,1');
    });

Route::delete('/admin/users/{user}/discord/relink-cooldown', [DiscordSettingsController::class, 'resetCooldown'])
    ->middleware(['auth:web', 'throttle:12,1']);

Route::get('/support/attachments/{message}/{index}', SupportAttachmentController::class)
    ->whereNumber(['message', 'index'])
    ->middleware(['signed', 'throttle:60,1'])
    ->name('support.attachment');
