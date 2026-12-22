<?php

namespace App\Domains\Players\Services;

use App\Domains\Players\Support\Dungeons;
use App\Domains\Users\Models\User;
use App\Domains\Wallet\Models\CoinTransaction;
use App\Domains\Wallet\Services\CoinService;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;

final class LuckWheelService
{
    private const COST = 3;

    private const POOL = [
        ['code' => 'coins_500', 'amount' => 500, 'chance' => 36, 'sprite' => 'gi-medal-bronze'],
        ['code' => 'claws', 'material' => 'claw', 'amount' => 4, 'chance' => 16],
        ['code' => 'coins_1000', 'amount' => 1000, 'chance' => 25, 'sprite' => 'gi-medal-steel'],
        ['code' => 'scales', 'material' => 'scale', 'amount' => 3, 'chance' => 12],
        ['code' => 'coins_2500', 'amount' => 2500, 'chance' => 9, 'sprite' => 'gi-medal-gold'],
        ['code' => 'coins_6000', 'amount' => 6000, 'chance' => 2, 'sprite' => 'gi-crown-gold'],
    ];

    public function state(User $user): array
    {
        return [
            ...$this->wallet($user),
            'cost' => self::COST,
            'prizes' => array_map($this->presentPrize(...), self::POOL),
            'history' => DB::table('pet_luck_spins')->where('user_id', $user->id)
                ->orderByDesc('id')->limit(5)->get()->map($this->presentSpin(...))->all(),
        ];
    }

    public function spin(User $user, string $requestId): array
    {
        return DB::transaction(function () use ($user, $requestId) {
            $player = User::whereKey($user->id)->lockForUpdate()->firstOrFail();
            $spin = DB::table('pet_luck_spins')->where('user_id', $player->id)
                ->where('request_id', $requestId)->first();

            if ($spin) {
                return [...$this->wallet($player), 'spin' => $this->presentSpin($spin)];
            }

            if ((int) $player->pet_tokens < self::COST) {
                throw ValidationException::withMessages([
                    'tokens' => ['Не хватает жетонов удачи. Их можно заработать на доске заданий.'],
                ]);
            }

            $prize = $this->drawPrize();
            $id = DB::table('pet_luck_spins')->insertGetId([
                'user_id' => $player->id,
                'request_id' => $requestId,
                'cost' => self::COST,
                'prize' => json_encode($prize, JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE),
                'created_at' => now(),
            ]);

            $player->decrement('pet_tokens', self::COST);
            if (isset($prize['material'])) {
                $this->grantMaterial($player, $prize['material'], $prize['amount']);
            } else {
                CoinService::credit($player, $prize['amount'], CoinTransaction::SOURCE_OTHER, 'Колесо удачи', "pet-luck:{$id}");
            }

            return [
                ...$this->wallet($player),
                'spin' => ['id' => $id, 'cost' => self::COST, 'prize' => $prize],
            ];
        }, 3);
    }

    private function drawPrize(): array
    {
        $roll = random_int(1, array_sum(array_column(self::POOL, 'chance')));
        foreach (self::POOL as $prize) {
            $roll -= $prize['chance'];
            if ($roll <= 0) {
                return $this->presentPrize($prize);
            }
        }

        throw new \LogicException('Luck wheel prize pool is empty.');
    }

    private function presentPrize(array $prize): array
    {
        $material = isset($prize['material']) ? Dungeons::MATERIALS[$prize['material']] : null;

        return [
            ...$prize,
            'name' => $material['name'] ?? 'ApexCoin',
            'sprite' => $material['sprite'] ?? $prize['sprite'],
        ];
    }

    private function presentSpin(object $spin): array
    {
        return [
            'id' => (int) $spin->id,
            'cost' => (int) $spin->cost,
            'prize' => json_decode($spin->prize, true, flags: JSON_THROW_ON_ERROR),
        ];
    }

    private function wallet(User $user): array
    {
        return ['tokens' => (int) $user->pet_tokens, 'coins' => (int) $user->apex_coins];
    }

    private function grantMaterial(User $user, string $material, int $amount): void
    {
        DB::table('dungeon_materials')->upsert(
            ['user_id' => $user->id, 'material' => $material, 'quantity' => $amount, 'created_at' => now(), 'updated_at' => now()],
            ['user_id', 'material'],
            ['quantity' => DB::raw('quantity + ' . $amount), 'updated_at'],
        );
    }
}
