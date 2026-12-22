<?php

namespace App\Domains\Games\Winter;

use App\Domains\Users\Models\User;
use App\Domains\Wallet\Models\CoinTransaction;
use App\Domains\Wallet\Services\CoinService;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Symfony\Component\Process\Process;

class WinterClimb
{
    public function endsAt(): CarbonImmutable
    {
        return CarbonImmutable::parse(config('winter.ends_at'), 'Europe/Moscow');
    }

    public function enabled(): bool
    {
        return (bool) config('winter.enabled');
    }

    public function open(): bool
    {
        return $this->enabled() && now()->lt($this->endsAt());
    }

    private function simulate(?array $state = null, array $inputs = [], array $upgrades = []): array
    {
        $process = new Process([config('winter.node'), __DIR__.'/engine.mjs']);
        $process->setInput(json_encode(['state' => $state, 'inputs' => $inputs, 'upgrades' => $upgrades], JSON_THROW_ON_ERROR));
        $process->setTimeout(3);

        return $this->decodeState($process->mustRun()->getOutput());
    }

    private function decodeState(string $json): array
    {
        $state = json_decode($json, true, flags: JSON_THROW_ON_ERROR);
        // Empty PHP arrays encode as [], but this collection is always an object map.
        $state['fragile'] = (object) array_filter($state['fragile'] ?? [], fn ($entry) => is_array($entry) && isset($entry['since'], $entry['until']));
        $state['buffs'] = (object) ($state['buffs'] ?? []);
        $state['upgrades'] = (object) ($state['upgrades'] ?? []);

        return $state;
    }

    public function start(User $user): array
    {
        abort_unless($this->open(), 409, 'Восхождение завершено. Итоговый топ зафиксирован.');

        return DB::transaction(function () use ($user) {
            // Serialize simultaneous tabs, including the first start before a row exists.
            User::query()->whereKey($user->id)->lockForUpdate()->firstOrFail();
            $row = DB::table('winter_climbers')->where('user_id', $user->id)->first();
            $state = $this->simulate(upgrades: $row?->upgrades ? json_decode($row->upgrades, true) : []);
            $state['flakes'] = $row?->snowflakes ?? 0;
            $state['collected'] = $row?->gifts ?? 0;
            $run = (string) Str::uuid();
            DB::table('winter_climbers')->updateOrInsert(['user_id' => $user->id], [
                'life_purchases' => 0, 'run_id' => $run, 'sequence' => 0, 'base_tick' => $state['tick'],
                'run_started_at' => now(), 'state' => json_encode($state, JSON_THROW_ON_ERROR),
                'created_at' => $row?->created_at ?? now(), 'updated_at' => now(),
            ]);

            return ['run_id' => $run, 'sequence' => 0, 'state' => $state, 'life_price' => $this->lifePrice(0)];
        });
    }

    public function sync(User $user, array $data): array
    {
        abort_unless($this->open(), 409, 'Восхождение завершено. Итоговый топ зафиксирован.');
        $frames = array_sum(array_column($data['inputs'], 1));
        abort_if($frames > 240, 422, 'Слишком большой фрагмент прохождения.');

        return DB::transaction(function () use ($user, $data, $frames) {
            $row = DB::table('winter_climbers')->where('user_id', $user->id)->lockForUpdate()->first();
            abort_unless($row && hash_equals($row->run_id, $data['run_id']), 409, 'Забег открыт в другой вкладке.');
            $state = $this->decodeState($row->state);
            // Retrying the same chunk is safe: never credit gifts twice.
            if ($data['sequence'] === $row->sequence && $row->sequence > 0) {
                return ['sequence' => $row->sequence, 'state' => $state];
            }
            abort_unless($data['sequence'] === $row->sequence + 1, 409, 'Нарушена последовательность прохождения.');
            $seconds = max(0, CarbonImmutable::parse($row->run_started_at)->diffInMilliseconds(now(), false) / 1000);
            abort_if($state['tick'] + $frames - $row->base_tick > ($seconds + 2) * 60, 422, 'Прохождение идёт быстрее игрового времени.');
            $next = $this->simulate($state, $data['inputs']);
            $best = (int) floor($next['best'] * 0.25);
            DB::table('winter_climbers')->where('id', $row->id)->update([
                'state' => json_encode($next, JSON_THROW_ON_ERROR), 'sequence' => $data['sequence'],
                'best_height' => max($row->best_height, $best),
                'best_at' => $best > $row->best_height ? now() : $row->best_at,
                'snowflakes' => $next['flakes'], 'gifts' => $next['collected'], 'updated_at' => now(),
            ]);

            return ['sequence' => $data['sequence'], 'state' => $next];
        });
    }

    public function lifePrice(int $purchases): int
    {
        $prices = config('winter.life_prices');
        if (isset($prices[$purchases])) {
            return $prices[$purchases];
        }

        // Saturate safely at the largest supported integer; prices never wrap to zero.
        $price = end($prices);
        for ($i = count($prices) - 1; $i < $purchases; $i++) {
            if ($price > intdiv(PHP_INT_MAX, 2)) {
                return PHP_INT_MAX;
            }
            $price *= 2;
        }

        return $price;
    }

    public function buyLife(User $user, array $data): array
    {
        abort_unless($this->open(), 409, 'Восхождение завершено. Покупки закрыты.');

        return DB::transaction(function () use ($user, $data) {
            $locked = User::query()->whereKey($user->id)->lockForUpdate()->firstOrFail();
            $row = DB::table('winter_climbers')->where('user_id', $user->id)->lockForUpdate()->first();
            abort_unless($row, 409, 'Сначала начните восхождение.');
            $key = 'winter-life:'.$user->id.':'.$data['purchase_id'];
            if (CoinTransaction::where('idempotency_key', $key)->exists()) {
                return ['purchased' => false, 'balance' => (int) $locked->apex_coins, 'life_price' => $this->lifePrice($row->life_purchases), 'run_id' => $row->run_id, 'sequence' => $row->sequence, 'state' => $this->decodeState($row->state)];
            }
            $state = $this->simulate(json_decode($row->state, true, flags: JSON_THROW_ON_ERROR));
            abort_unless($state['lives'] === 0, 409, 'Дополнительная жизнь доступна после потери всех жизней.');
            $price = $this->lifePrice($row->life_purchases);
            abort_unless($data['expected_price'] === $price, 409, 'Цена изменилась. Обновите страницу покупки.');
            abort_if((int) $locked->apex_coins < $price, 422, 'Недостаточно ApexCoin для покупки жизни.');
            CoinService::credit($locked, -$price, CoinTransaction::SOURCE_PURCHASE, 'Новогоднее восхождение: дополнительная жизнь', $key, [
                'meta' => ['winter_life' => $row->life_purchases + 1],
            ]);
            $state['lives'] = 1;
            $state['immune'] = 120;
            $state['keys'] = 0;
            $continuedRun = (string) Str::uuid();
            DB::table('winter_climbers')->where('id', $row->id)->update([
                'state' => json_encode($state, JSON_THROW_ON_ERROR), 'life_purchases' => $row->life_purchases + 1,
                // Invalidate all old clients so pending frames cannot erase a bought life.
                'run_id' => $continuedRun, 'sequence' => 0, 'base_tick' => $state['tick'], 'run_started_at' => now(), 'updated_at' => now(),
            ]);

            return ['purchased' => true, 'balance' => (int) $locked->apex_coins, 'life_price' => $this->lifePrice($row->life_purchases + 1), 'run_id' => $continuedRun, 'sequence' => 0, 'state' => $state];
        });
    }

    public function buyUpgrade(User $user, array $data): array
    {
        abort_unless($this->open(), 409, 'Ивент завершён. Покупки закрыты.');

        return DB::transaction(function () use ($user, $data) {
            User::query()->whereKey($user->id)->lockForUpdate()->firstOrFail();
            $row = DB::table('winter_climbers')->where('user_id', $user->id)->lockForUpdate()->first();
            abort_unless($row, 422, 'Сначала сыграйте забег и соберите снежинки.');
            $previous = DB::table('winter_upgrade_orders')->where('id', $data['purchase_id'])->where('user_id', $user->id)->first();
            if ($previous) {
                return ['purchased' => false, 'snowflakes' => $row->snowflakes, 'upgrades' => json_decode($row->upgrades ?? '{}', true)];
            }
            $owned = json_decode($row->upgrades ?? '{}', true);
            $level = $owned[$data['upgrade']] ?? 0;
            $definition = config('winter.upgrades.'.$data['upgrade']);
            abort_unless($definition && isset($definition['prices'][$level]), 422, 'Достигнут максимальный уровень.');
            abort_unless($data['expected_level'] === $level, 409, 'Уровень изменился. Обновите магазин.');
            $price = $definition['prices'][$level];
            abort_if($row->snowflakes < $price, 422, 'Недостаточно снежинок.');
            $owned[$data['upgrade']] = $level + 1;
            $state = $this->decodeState($row->state);
            $state['flakes'] = $row->snowflakes - $price;
            DB::table('winter_climbers')->where('id', $row->id)->update([
                'snowflakes' => $state['flakes'], 'state' => json_encode($state, JSON_THROW_ON_ERROR),
                'upgrades' => json_encode($owned, JSON_THROW_ON_ERROR), 'updated_at' => now(),
            ]);
            DB::table('winter_upgrade_orders')->insert([
                'id' => $data['purchase_id'], 'user_id' => $user->id, 'upgrade' => $data['upgrade'],
                'level' => $level + 1, 'price' => $price, 'created_at' => now(),
            ]);

            return ['purchased' => true, 'snowflakes' => $state['flakes'], 'upgrades' => $owned];
        }, 3);
    }

    public function board(?User $viewer): array
    {
        abort_unless($this->enabled(), 404);
        $query = DB::table('winter_climbers as c')->join('users as u', 'u.id', '=', 'c.user_id')
            ->where('u.is_banned', false)->where('c.best_height', '>', 0);
        $leaders = (clone $query)->orderByDesc('c.best_height')->orderBy('c.best_at')->orderBy('c.id')
            ->limit(20)->get(['c.user_id', 'u.username', 'c.best_height as height', 'c.gifts']);
        $mine = $viewer ? DB::table('winter_climbers')->where('user_id', $viewer->id)->first() : null;
        $rank = null;
        if ($mine && $mine->best_height > 0) {
            $rank = 1 + (clone $query)->where(function ($q) use ($mine) {
                $q->where('c.best_height', '>', $mine->best_height)->orWhere(function ($q) use ($mine) {
                    $q->where('c.best_height', $mine->best_height)->where(function ($q) use ($mine) {
                        $q->where('c.best_at', '<', $mine->best_at)->orWhere(function ($q) use ($mine) {
                            $q->where('c.best_at', $mine->best_at)->where('c.id', '<', $mine->id);
                        });
                    });
                });
            })->count();
        }

        return [
            'ends_at' => $this->endsAt()->toIso8601String(), 'open' => $this->open(),
            'shop' => config('winter.upgrades'), 'leaders' => $leaders, 'participants' => (clone $query)->count(),
            'me' => ['upgrades' => $mine?->upgrades ? json_decode($mine->upgrades, true) : (object) [], 'lives' => $mine ? (json_decode($mine->state, true)['lives'] ?? 5) : 5, 'life_purchases' => $mine?->life_purchases ?? 0, 'life_price' => $this->lifePrice($mine?->life_purchases ?? 0), 'balance' => (int) ($viewer?->apex_coins ?? 0), 'height' => $mine?->best_height ?? 0, 'rank' => $rank, 'gifts' => $mine?->gifts ?? 0, 'snowflakes' => $mine?->snowflakes ?? 0],
        ];
    }
}
