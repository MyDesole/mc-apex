<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Users\Models\User;
use App\Domains\Wallet\Models\CoinTransaction;
use App\Domains\Wallet\Services\CoinService;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

class FastBridgeShopController
{
    public function show(Request $request): JsonResponse
    {
        return response()->json($this->catalog($this->player($request)));
    }

    public function purchase(Request $request): JsonResponse
    {
        $data = $request->validate([
            'item' => ['required', 'string', 'max:32', 'regex:/^[a-z0-9-]+$/'],
            'price' => ['required', 'integer', 'min:1'],
        ]);
        $item = $data['item'];
        $price = config('fastbridge.shop.'.$item);
        abort_unless(is_int($price) && $price === (int) $data['price'], 422, 'Цена изменилась. Открой магазин заново.');

        return response()->json(DB::transaction(function () use ($request, $item, $price): array {
            $user = $this->player($request, lock: true);
            $key = $this->receipt($user, $item);
            if (! CoinTransaction::query()->where('user_id', $user->id)->where('idempotency_key', $key)->exists()) {
                abort_if((int) $user->apex_coins < $price, 422, 'Недостаточно ApexCoin.');
                CoinService::credit($user, -$price, CoinTransaction::SOURCE_PURCHASE, 'FastBridge · '.$item, $key);
            }

            return $this->catalog($user);
        }, 3));
    }

    private function player(Request $request, bool $lock = false): User
    {
        $data = $request->validate([
            'nickname' => ['required', 'regex:/^[A-Za-z0-9_]{3,16}$/'],
            'account' => ['required', 'string', 'max:64'],
        ]);
        $query = User::query()->where('minecraft_username', $data['nickname'])->where('username', $data['account']);
        if ($lock) {
            $query->lockForUpdate();
        }
        $user = $query->first();
        abort_if(! $user || $user->isBanned(), 403, 'Войди в привязанный аккаунт APEX.');

        return $user;
    }

    private function catalog(User $user): array
    {
        $prices = config('fastbridge.shop');
        $items = array_keys($prices);
        $owned = CoinTransaction::query()->where('user_id', $user->id)
            ->whereIn('idempotency_key', array_map(fn (string $item): string => $this->receipt($user, $item), $items))
            ->pluck('idempotency_key')->flip();

        return [
            'balance' => (int) $user->apex_coins,
            'prices' => $prices,
            'owned' => array_values(array_filter($items, fn (string $item): bool => $owned->has($this->receipt($user, $item)))),
        ];
    }

    private function receipt(User $user, string $item): string
    {
        return 'fastbridge:'.$user->id.':'.$item;
    }
}
