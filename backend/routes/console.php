<?php

use App\Domains\Clan\Services\ClanFreezeService;
use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Games\Frontier\FrontierCampaign;
use App\Domains\Games\Services\MinerProgress;
use App\Domains\Minecraft\Services\ServerPrefixService;
use App\Domains\Moderation\Services\PunishmentService;
use App\Domains\Moderation\Services\ScreenshareService;
use App\Domains\Players\Services\MarketService;
use App\Domains\Players\Services\PetArenaService;
use App\Domains\Players\Services\PetFarmService;
use App\Domains\Players\Services\RaidService;
use App\Domains\Shop\Services\PetAuctionService;
use Illuminate\Foundation\Inspiring;
use Illuminate\Support\Facades\Artisan;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schedule;

Artisan::command('inspire', function () {
    $this->comment(Inspiring::quote());
})->purpose('Display an inspiring quote');

/*
 * Планировщик. На сервере его запускает cron раз в минуту (deploy/cron).
 * Только уборка: упавшие задачи очереди и протухшие токены не копятся вечно.
 */
Schedule::command('queue:prune-failed --hours=168')->daily()->at('03:30');
Schedule::command('sanctum:prune-expired --hours=24')->daily()->at('03:40');

Schedule::call(fn () => app(DiscordEvents::class)->prune())
    ->dailyAt('03:50')->name('discord:prune')->withoutOverlapping();

// Аукцион питомцев: закрыть закончившиеся торги
Schedule::call(fn () => app(PetAuctionService::class)->closeExpired())
    ->everyMinute()
    ->name('pet-auctions:close')
    ->withoutOverlapping();

// Общая ферма питомцев: спавн, снятие просроченных броней
Schedule::call(fn () => app(PetFarmService::class)->tick())
    ->everyMinute()
    ->name('pet-farm:tick')
    ->withoutOverlapping();

// Рынок игроков: просроченные лоты возвращаются продавцам
Schedule::call(fn () => app(MarketService::class)->expireDue())
    ->everyFiveMinutes()
    ->name('market:expire')
    ->withoutOverlapping();

// Префикс игрока на сервере (донат, тир): отправляем только изменившееся
Schedule::call(fn () => app(ServerPrefixService::class)->sync())
    ->everyTwoMinutes()
    ->name('minecraft:sync-prefix')
    ->withoutOverlapping();

// Рейд «Разлом»: закрыть просроченные раунды и неначатые группы
Schedule::call(fn () => app(RaidService::class)->tick())
    ->everyMinute()
    ->name('raid:tick')
    ->withoutOverlapping();

// Карта сайта для поисковиков — свежие новости и кланы
Schedule::command('sitemap:generate')->dailyAt('04:10');

// Награды тройке самых уважаемых за прошедшую неделю
Schedule::command('respects:weekly-rewards')->weeklyOn(1, '00:05');

// Шахтёр: призы тройке лучших забегов прошедшей недели
Schedule::call(fn () => app(MinerProgress::class)->awardWeek())
    ->weeklyOn(1, '00:15')
    ->name('miner:weekly-prizes')
    ->withoutOverlapping();

// Арена питомцев: призы тройке лучших и мягкий сброс рейтинга — новый сезон
Schedule::call(fn () => app(PetArenaService::class)->closeSeason())
    ->weeklyOn(1, '00:10')
    ->name('pets:arena-season')
    ->withoutOverlapping();

Artisan::command('clans:freeze-inactive', function () {
    $this->info('Frozen clans: '.app(ClanFreezeService::class)->freezeDue());
});
Schedule::command('clans:freeze-inactive')->everyMinute()->withoutOverlapping();

Schedule::call(fn () => app(FrontierCampaign::class)->run())
    ->everyMinute()
    ->name('frontier:resolve')
    ->when(fn () => (bool) config('frontier.enabled'))
    ->withoutOverlapping();

Artisan::command('punishments:expire', function (): void {
    app(PunishmentService::class)->expire();
});
Schedule::command('punishments:expire')->everyMinute()->withoutOverlapping();

Schedule::call(fn () => DB::table('minecraft_login_addresses')
    ->where('last_seen_at', '<', now()->subDays(90))->delete())
    ->daily()->name('minecraft:prune-login-addresses')->withoutOverlapping();

Schedule::call(fn () => DB::table('minecraft_commands')
    ->where('completed_at', '<', now()->subDays(7))->delete())
    ->daily()->name('minecraft:prune-command-results')->withoutOverlapping();

Schedule::call(function (): void {
    $checks = app(ScreenshareService::class);
    $checks->expire();
    $checks->purge();
})->everyMinute()->name('screenshares:maintain')->withoutOverlapping();
