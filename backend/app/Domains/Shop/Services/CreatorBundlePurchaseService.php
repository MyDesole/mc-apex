<?php
namespace App\Domains\Shop\Services;

use App\Domains\Shop\Models\ShopItem;
use App\Domains\Shop\Models\UserInventory;
use App\Domains\Users\Models\User;
use App\Domains\Wallet\Services\CoinService;
use App\Domains\Wallet\Models\CoinTransaction;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use RuntimeException;

final class CreatorBundlePurchaseService
{
    public static function purchase(User $user, ShopItem $bundle): array
    {
        if (ShopService::ownsAllCosmetics($user)) {
            throw new RuntimeException('Вам вся косметика доступна бесплатно — просто наденьте её в инвентаре.');
        }
        return DB::transaction(function () use ($user, $bundle) {
            $lockedBundle = ShopItem::query()->lockForUpdate()->findOrFail($bundle->id);
            if (! $lockedBundle->is_active || ! $lockedBundle->isBundle()) throw new RuntimeException('Набор больше не продаётся.');
            $royalty = $lockedBundle->metadata['royalty'] ?? [];
            $recipientId = (int) ($royalty['user_id'] ?? 0);
            $bps = (int) ($royalty['basis_points'] ?? 0);
            if ($recipientId < 1 || $bps < 1 || $bps > 10000 || empty($lockedBundle->metadata['fixed_price'])) {
                throw new RuntimeException('Выплата автору пока не настроена. Покупка недоступна.');
            }
            // Stable lock order also covers the author buying their own collection.
            $users = User::whereIn('id', array_unique([$user->id, $recipientId]))->orderBy('id')->lockForUpdate()->get()->keyBy('id');
            $buyer = $users->get($user->id);
            $creator = $users->get($recipientId);
            if (! $buyer || ! $creator) throw new RuntimeException('Получатель авторской доли недоступен. Монеты не списаны.');
            $items = BundleService::items($lockedBundle);
            $expected = array_unique($lockedBundle->metadata['items'] ?? []);
            if ($items->isEmpty() || $items->count() !== count($expected) || $items->contains(fn ($item) => ! $item->isPersonalCosmetic())) {
                throw new RuntimeException('Состав набора неполный. Покупка недоступна.');
            }
            $ownedIds = UserInventory::where('user_id', $buyer->id)->whereIn('shop_item_id', $items->pluck('id'))->pluck('shop_item_id')->map(fn ($id) => (int) $id)->all();
            $granted = $items->reject(fn ($item) => in_array($item->id, $ownedIds, true))->values();
            if ($granted->isEmpty()) throw new RuntimeException('У вас уже есть всё из этого набора.');
            $paid = (int) $lockedBundle->price;
            if ($paid < 1) throw new RuntimeException('Цена набора не настроена.');
            $share = intdiv($paid * $bps, 10000);
            $receipt = 'creator-bundle:'.Str::uuid();
            $options = ['reference_type' => ShopItem::class, 'reference_id' => $lockedBundle->id, 'actor_id' => $buyer->id,
                'meta' => ['bundle' => $lockedBundle->slug, 'paid' => $paid, 'royalty' => $share, 'creator_id' => $creator->id]];
            CoinService::credit($buyer, -$paid, CoinTransaction::SOURCE_PURCHASE, 'Покупка: '.$lockedBundle->name, $receipt.':purchase', $options);
            foreach ($granted as $item) {
                UserInventory::create(['user_id' => $buyer->id, 'shop_item_id' => $item->id, 'quantity' => 1, 'acquired_at' => now()]);
            }
            CoinService::credit($creator, $share, 'bundle_royalty', 'Авторская доля: '.$lockedBundle->name, $receipt.':royalty', $options);
            $user->refresh();
            return ['item' => ShopService::presentItem($lockedBundle, BundleService::present($lockedBundle, $items->pluck('id')->all())),
                'granted' => $granted->map(fn ($item) => ShopService::presentItem($item))->values(), 'paid' => $paid,
                'balance' => (int) $user->apex_coins, 'tier_test' => null, 'clan_highlight' => null];
        }, 3);
    }
}
