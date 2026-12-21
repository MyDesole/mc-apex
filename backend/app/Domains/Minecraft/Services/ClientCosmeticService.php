<?php

namespace App\Domains\Minecraft\Services;

use App\Domains\Users\Models\User;
use App\Domains\Wallet\Models\CoinTransaction;
use App\Domains\Wallet\Services\CoinService;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;

class ClientCosmeticService
{
    private function items(array $ownedSlugs = []): array
    {
        $community = DB::table('cosmetic_submissions')
            ->where(function ($query) use ($ownedSlugs): void {
                $query->where('status', 'approved')->orWhere(function ($archived) use ($ownedSlugs): void {
                    $archived->where('status', 'archived')->whereIn('slug', $ownedSlugs);
                });
            })
            ->orderBy('created_at')
            ->get(['id', 'slug', 'title', 'category', 'price', 'user_id', 'status']);

        return array_merge(config('client_cosmetics'), $community->map(fn ($row): array => ['slug' => $row->slug, 'title' => $row->title, 'category' => $row->category, 'price' => (int) $row->price, 'author_id' => $row->user_id, 'submission_id' => $row->id, 'style' => 'workshop', 'archived' => $row->status === 'archived', 'color' => '#bba0ed'])->all());
    }

    public function catalog(User $user): array
    {
        $owned = DB::table('client_cosmetics')->where('user_id', $user->id)->get()->keyBy('slug');

        return ['skin_url' => url('/api/players/'.$user->id.'/skin').'?v='.($user->skin_version ?? 0), 'skin_model' => $user->custom_skin_model ?? 'classic', 'balance' => (int) $user->fresh()->apex_coins, 'items' => array_map(fn (array $item): array => $item + [
            'owned' => $owned->has($item['slug']),
            'equipped' => (bool) ($owned->get($item['slug'])?->equipped ?? false),
        ], $this->items($owned->keys()->all()))];
    }

    public function purchase(User $user, string $slug, int $expectedPrice): array
    {
        $item = collect($this->items())->firstWhere('slug', $slug);
        abort_unless($item, 404, 'Предмет не найден');

        DB::transaction(function () use ($user, $slug, $item, $expectedPrice): void {
            $ids = [$user->id];
            if (isset($item['author_id'])) {
                $ids[] = $item['author_id'];
            }
            $accounts = User::whereIn('id', $ids)->orderBy('id')->lockForUpdate()->get()->keyBy('id');
            $locked = $accounts->get($user->id);
            abort_unless($locked, 404);
            if (isset($item['submission_id'])) {
                $submission = DB::table('cosmetic_submissions')->where('id', $item['submission_id'])->lockForUpdate()->first();
                abort_unless($submission?->status === 'approved', 404, 'Предмет снят с продажи.');
            }

            if (DB::table('client_cosmetics')->where('user_id', $user->id)->where('slug', $slug)->exists()) {
                return;
            }
            abort_unless($item['price'] === $expectedPrice, 422, 'Цена изменилась. Откройте магазин заново.');
            abort_if((int) $locked->apex_coins < $item['price'], 422, 'Недостаточно ApexCoin');
            CoinService::debit($locked, $item['price'], CoinTransaction::SOURCE_PURCHASE, 'Косметика клиента: '.$item['title'], ['meta' => ['client_cosmetic' => $slug]]);
            if (isset($item['author_id']) && $item['author_id'] !== $user->id) {
                $author = $accounts->get($item['author_id']);
                abort_unless($author, 422, 'Автор недоступен');
                $royalty = intdiv($item['price'] * 30, 100);
                DB::table('cosmetic_sales')->insert(['submission_id' => $item['submission_id'], 'buyer_id' => $user->id, 'author_id' => $author->id, 'price' => $item['price'], 'royalty' => $royalty, 'created_at' => now()]);
                CoinService::credit($author, $royalty, 'workshop_sale', 'Продажа косметики: '.$item['title'], 'workshop:'.$slug.':'.$user->id, ['meta' => ['client_cosmetic' => $slug, 'buyer_id' => $user->id, 'author_percent' => 30]]);
            }
            DB::table('client_cosmetics')->insert(['user_id' => $user->id, 'slug' => $slug, 'category' => $item['category'], 'equipped' => false, 'created_at' => now(), 'updated_at' => now()]);
        });

        return $this->catalog($user);
    }

    public function equip(User $user, string $category, ?string $slug): array
    {
        DB::transaction(function () use ($user, $category, $slug): void {
            User::whereKey($user->id)->lockForUpdate()->firstOrFail();
            if ($slug !== null) {
                abort_unless(DB::table('client_cosmetics')->where('user_id', $user->id)->where('category', $category)->where('slug', $slug)->exists(), 422, 'Сначала купите этот предмет');
            }
            DB::table('client_cosmetics')->where('user_id', $user->id)->where('category', $category)->update(['equipped' => false, 'updated_at' => now()]);
            if ($slug !== null) {
                DB::table('client_cosmetics')->where('user_id', $user->id)->where('slug', $slug)->update(['equipped' => true, 'updated_at' => now()]);
            }
        });

        return $this->catalog($user);
    }

    public function players(array $nicks): array
    {
        $users = User::where('is_banned', false)->whereIn(DB::raw('LOWER(minecraft_username)'), array_map('strtolower', $nicks))->get(['id', 'minecraft_username']);
        $equipped = DB::table('client_cosmetics')->whereIn('user_id', $users->modelKeys())->where('equipped', true)->get()->groupBy('user_id');
        $presence = Cache::many($users->map(fn (User $user): string => 'client:active:'.$user->id)->all());

        return $users->map(fn (User $user): array => [
            'nick' => $user->minecraft_username,
            'client' => (bool) ($presence['client:active:'.$user->id] ?? false),
            'cosmetics' => ($equipped->get($user->id) ?? collect())->pluck('slug')->values()->all(),
        ])->all();
    }
}
