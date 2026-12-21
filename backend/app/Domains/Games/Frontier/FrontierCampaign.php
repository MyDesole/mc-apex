<?php

namespace App\Domains\Games\Frontier;

use App\Domains\Shop\Models\ShopItem;
use App\Domains\Shop\Models\UserInventory;
use App\Domains\Users\Models\User;
use App\Domains\Wallet\Models\CoinTransaction;
use App\Domains\Wallet\Services\CoinService;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Symfony\Component\Process\Process;

final class FrontierCampaign
{
    private const LOOT = [
        [
            ['frontier-commander-frame', 'Рамка «Командир»', ShopItem::TYPE_AVATAR_FRAME, 'frontier_commander'],
            ['frontier-commander-banner', 'Знамя «Командир»', ShopItem::TYPE_PROFILE_LAYOUT, 'frontier_commander'],
            ['frontier-commander-title', 'Командир', ShopItem::TYPE_PROFILE_TITLE, 'frontier_commander'],
        ],
        [
            ['frontier-tank', 'Танк', ShopItem::TYPE_PROFILE_PET, 'frontier_tank'],
        ],
    ];

    public function run(?User $viewer = null, ?array $action = null): array
    {
        if (! config('frontier.enabled')) {
            return [];
        }

        $now = CarbonImmutable::now('Europe/Moscow');
        $start = CarbonImmutable::parse(config('frontier.start_date'), 'Europe/Moscow')->startOfDay();
        $days = max(0, (int) $start->diffInDays($now->startOfDay(), false));
        $elapsed = min(14, $days + (int) ($now->hour >= 21));
        $upcoming = $now->isBefore($start);

        return DB::transaction(function () use ($viewer, $action, $now, $start, $days, $elapsed, $upcoming) {
            $campaign = DB::table('frontier_campaigns')->where('id', 1)->lockForUpdate()->first();
            $previous = $campaign->state ? json_decode($campaign->state, true, flags: JSON_THROW_ON_ERROR) : null;
            if (! $viewer && ($upcoming || ($previous && $elapsed <= $previous['week'] * 7 + $previous['day'] + (int) $previous['finished']
                && ($previous['week'] === 1 || $days < 7)))) {
                return [];
            }

            $locked = $action ? User::query()->lockForUpdate()->findOrFail($viewer->id) : $viewer;
            $payload = [
                'state' => $previous,
                'actor' => $locked ? ['id' => $locked->id, 'name' => $locked->username] : null,
                'command' => $action,
                'funds' => (int) ($locked?->apex_coins ?? 0),
                'upcoming' => $upcoming,
                'elapsed' => $upcoming ? 0 : $elapsed,
                'week' => min(1, intdiv($days, 7)),
            ];

            $runner = new Process([config('frontier.node'), __DIR__.'/engine.mjs']);
            $runner->setInput(json_encode($payload, JSON_THROW_ON_ERROR));
            $runner->setTimeout(8);
            $result = json_decode($runner->mustRun()->getOutput(), true, flags: JSON_THROW_ON_ERROR);
            if ($result['charge'] > 0) {
                CoinService::debit($locked, $result['charge'], CoinTransaction::SOURCE_PURCHASE, 'Война за хребет: спонсорство');
            }

            foreach ($result['state']['results'] as $week => $winner) {
                if (! isset($previous['results'][$week])) {
                    $this->grantPrizes($week, $winner['awarded']);
                }
            }

            if ($previous !== $result['state']) {
                DB::table('frontier_campaigns')->where('id', 1)->update([
                    'state' => json_encode($result['state'], JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE),
                ]);
            }

            if ($viewer) {
                $result['view']['opensAt'] = $start->toIso8601String();
                $result['view']['now'] = $now->toIso8601String();
            }

            return ['view' => $result['view'], 'error' => $result['error']];
        }, 3);
    }

    private function grantPrizes(int $week, array $winners): void
    {
        if (! $winners) {
            return;
        }

        $items = collect(self::LOOT[$week])->map(fn (array $def) => ShopItem::firstOrCreate(['slug' => $def[0]], [
            'name' => $def[1],
            'type' => $def[2],
            'effect_value' => $def[3],
            'description' => 'Награда за победу в кампании «Война за хребет».',
            'rarity' => 'legendary',
            'price' => 0,
            'is_active' => false,
            'metadata' => ['frontier_only' => true, 'color' => '#cbb68b', 'icon' => 'shield'],
        ]));

        foreach (User::query()->whereIn('id', $winners)->orderBy('id')->lockForUpdate()->pluck('id') as $id) {
            if (! DB::table('frontier_awards')->insertOrIgnore(['week' => $week, 'user_id' => $id])) {
                continue;
            }

            foreach ($items as $item) {
                UserInventory::firstOrCreate(['user_id' => $id, 'shop_item_id' => $item->id], [
                    'quantity' => 1,
                    'acquired_at' => now(),
                ]);
            }
        }
    }
}
