<?php

use Illuminate\Foundation\Inspiring;
use Illuminate\Support\Facades\Artisan;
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

// Аукцион питомцев: закрыть закончившиеся торги
Schedule::call(fn () => app(\App\Domains\Shop\Services\PetAuctionService::class)->closeExpired())
    ->everyMinute()
    ->name('pet-auctions:close')
    ->withoutOverlapping();

// Общая ферма питомцев: спавн, снятие просроченных броней
Schedule::call(fn () => app(\App\Domains\Players\Services\PetFarmService::class)->tick())
    ->everyMinute()
    ->name('pet-farm:tick')
    ->withoutOverlapping();

// Рынок игроков: просроченные лоты возвращаются продавцам
Schedule::call(fn () => app(\App\Domains\Players\Services\MarketService::class)->expireDue())
    ->everyFiveMinutes()
    ->name('market:expire')
    ->withoutOverlapping();

// Префикс игрока на сервере (донат, тир): отправляем только изменившееся
Schedule::call(fn () => app(\App\Domains\Minecraft\Services\ServerPrefixService::class)->sync())
    ->everyTwoMinutes()
    ->name('minecraft:sync-prefix')
    ->withoutOverlapping();

// Рейд «Разлом»: закрыть просроченные раунды и неначатые группы
Schedule::call(fn () => app(\App\Domains\Players\Services\RaidService::class)->tick())
    ->everyMinute()
    ->name('raid:tick')
    ->withoutOverlapping();

// Карта сайта для поисковиков — свежие новости и кланы
Schedule::command('sitemap:generate')->dailyAt('04:10');

// Награды тройке самых уважаемых за прошедшую неделю
Schedule::command('respects:weekly-rewards')->weeklyOn(1, '00:05');

// Шахтёр: призы тройке лучших забегов прошедшей недели
Schedule::call(fn () => app(\App\Domains\Games\Services\MinerProgress::class)->awardWeek())
    ->weeklyOn(1, '00:15')
    ->name('miner:weekly-prizes')
    ->withoutOverlapping();

// Арена питомцев: призы тройке лучших и мягкий сброс рейтинга — новый сезон
Schedule::call(fn () => app(\App\Domains\Players\Services\PetArenaService::class)->closeSeason())
    ->weeklyOn(1, '00:10')
    ->name('pets:arena-season')
    ->withoutOverlapping();

Artisan::command('clans:freeze-inactive', function () {
    $this->info('Frozen clans: '.app(\App\Domains\Clan\Services\ClanFreezeService::class)->freezeDue());
});
Schedule::command('clans:freeze-inactive')->everyMinute()->withoutOverlapping();

Schedule::call(fn () => app(\App\Domains\Games\Frontier\FrontierCampaign::class)->run())
    ->everyMinute()
    ->name('frontier:resolve')
    ->withoutOverlapping();
