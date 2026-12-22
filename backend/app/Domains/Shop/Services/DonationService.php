<?php

namespace App\Domains\Shop\Services;

use App\Domains\Minecraft\Services\ServerRankService;
use App\Domains\Shop\Models\DonationOrder;
use App\Domains\Users\Models\User;
use Illuminate\Support\Carbon;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

class DonationService
{
    public function __construct(private DonationSettings $settings, private DonationDocuments $documents) {}

    private static function roundedPrice(int $kopecks, int $discount = 0): int
    {
        // Round once after applying the discount, in increments of five rubles.
        return max(1, intdiv($kopecks * (100 - $discount) + 25000, 50000)) * 500;
    }

    public function catalog(?array $settings = null): array
    {
        $s = $settings ?? $this->settings->get();
        $items = [];
        foreach (DonationSettings::PRICES as $rank => $default) {
            $amount = (int) ($s['prices'][$rank] ?? $default);
            $items[] = [
                'rank' => $rank,
                'title' => ServerRankService::RANKS[$rank]['name'],
                'amount' => self::roundedPrice($amount),
                'days' => 30,
                'terms' => array_map(function (int $days) use ($amount, $s, $rank) {
                    if ($days === DonationSettings::FOREVER) {
                        return ['days' => $days, 'amount' => self::roundedPrice((int) $s['permanent_prices'][$rank]), 'discount' => 0];
                    }
                    $original = $amount * intdiv($days, 30);
                    $discount = (int) ($s['discounts'][$days] ?? 0);

                    $price = self::roundedPrice($original, $discount);
                    $original = self::roundedPrice($original);

                    return ['days' => $days, 'amount' => $price, 'original' => $original, 'discount' => $price < $original ? $discount : 0];
                }, DonationSettings::TERMS),
                'perks' => array_values(array_filter(array_map('trim', explode("\n", $s['descriptions'][$rank])), 'strlen')),
            ];
        }

        return $items;
    }

    public function checkout(User $user, array $input): array
    {
        $s = $this->settings->get();
        $test = (bool) ($input['test'] ?? false);
        abort_unless($s['enabled'] || in_array($user->role, ['admin', 'curator'], true), 404);
        abort_if(! $s['enabled'] && ! $test, 422, 'Продажи ещё не открыты. Администратор может выполнить тестовый платёж.');
        abort_if($test && ! in_array($user->role, ['admin', 'curator'], true), 403);
        abort_unless($this->settings->documentsReady($s), 422, 'Заполните реквизиты и подтвердите документы.');
        abort_unless(preg_match('/^[a-zA-Z0-9_]{3,16}$/D', $user->minecraft_username ?? ''), 422, 'Сначала привяжите Minecraft-ник в профиле.');
        $password1 = $s[$test ? 'test_password1' : 'password1'];
        $password2 = $s[$test ? 'test_password2' : 'password2'];
        abort_unless($s['merchant_login'] && $password1 && $password2, 422, 'Настройте платёжный сервис.');
        $item = collect($this->catalog($s))->firstWhere('rank', $input['rank']);
        abort_unless($item, 422);
        $term = collect($item['terms'])->firstWhere('days', $input['days'] ?? 30);
        abort_unless($term, 422, 'Выберите доступный срок.');
        $item = array_replace($item, $term);
        unset($item['terms']);
        abort_if(isset($input['expected_amount']) && (int) $input['expected_amount'] !== $item['amount'], 409, 'Цена изменилась. Обновите страницу и проверьте сумму.');
        abort_if(DB::table('server_rank_grants')->where('user_id', $user->id)->where('rank', $item['rank'])->whereNull('expires_at')->exists(), 422, 'Этот статус уже выдан вам навсегда.');
        $order = DonationOrder::create(['public_id' => (string) Str::uuid(), 'user_id' => $user->id, 'rank' => $item['rank'], 'title' => $item['title'], 'amount' => $item['amount'], 'days' => $item['days'], 'nickname' => $user->minecraft_username, 'email' => $input['email'], 'is_test' => $test, 'payment_secret' => $password2, 'accepted_at' => now(), 'legal_snapshot' => ['documents' => $this->documents->all($s), 'product' => $item]]);
        $sum = number_format($order->amount / 100, 2, '.', '');
        $mode = $test ? 'test' : 'live';
        $forever = (int) $order->days === DonationSettings::FOREVER;
        $receipt = rawurlencode(json_encode(['items' => [['name' => 'Статус '.$item['title'].' APEX '.($forever ? 'навсегда' : 'на '.$order->days.' дней'), 'quantity' => 1, 'sum' => $order->amount / 100, 'tax' => 'none']]], JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR));
        $fields = ['MerchantLogin' => $s['merchant_login'], 'OutSum' => $sum, 'InvId' => (string) $order->id, 'Description' => 'APEX '.$item['title'].' '.($forever ? 'permanent' : $order->days.' days'), 'Receipt' => $receipt, 'Email' => $order->email, 'Culture' => 'ru', 'Encoding' => 'UTF-8', 'Shp_mode' => $mode, 'Shp_order' => $order->public_id, 'SignatureValue' => hash('sha256', implode(':', [$s['merchant_login'], $sum, $order->id, $receipt, $password1, 'Shp_mode='.$mode, 'Shp_order='.$order->public_id]))];
        if ($test) {
            $fields['IsTest'] = '1';
        }

        return ['order' => $this->present($order), 'action' => 'https://auth.robokassa.ru/Merchant/Index.aspx', 'fields' => $fields];
    }

    public function settle(array $payload): DonationOrder
    {
        return DB::transaction(function () use ($payload): DonationOrder {
            $order = DonationOrder::whereKey($payload['InvId'])->lockForUpdate()->firstOrFail();
            $mode = $order->is_test ? 'test' : 'live';
            $extra = array_filter(array_keys($payload), fn ($k) => str_starts_with($k, 'Shp_'));
            sort($extra);
            abort_unless($extra === ['Shp_mode', 'Shp_order'] && ($payload['Shp_mode'] ?? null) === $mode && ($payload['Shp_order'] ?? null) === $order->public_id, 400);
            $signature = hash('sha256', implode(':', [$payload['OutSum'], $payload['InvId'], $order->payment_secret, 'Shp_mode='.$mode, 'Shp_order='.$order->public_id]));
            abort_unless(hash_equals($signature, strtolower($payload['SignatureValue'])), 400, 'Неверная подпись.');
            abort_unless(preg_match('/^(\d{1,8})(?:\.(\d{1,6}))?$/D', $payload['OutSum'], $parts), 400);
            $fraction = str_pad($parts[2] ?? '', 6, '0');
            $amount = (int) $parts[1] * 100 + (int) substr($fraction, 0, 2);
            abort_unless(substr($fraction, 2) === '0000' && $amount === $order->amount, 400, 'Неверная сумма.');
            if ($order->status !== 'pending') {
                return $order;
            }
            $order->paid_at = now();
            if ($order->is_test) {
                $order->status = 'test_paid';
                $order->save();

                return $order;
            }
            $user = User::whereKey($order->user_id)->lockForUpdate()->firstOrFail();
            $previous = DB::table('server_rank_grants')->where('user_id', $user->id)->where('rank', $order->rank)->value('expires_at');
            $permanent = DB::table('server_rank_grants')->where('user_id', $user->id)->where('rank', $order->rank)->whereNull('expires_at')->exists();
            if (! $permanent) {
                $days = null;
                if ((int) $order->days !== DonationSettings::FOREVER) {
                    $end = $previous && Carbon::parse($previous)->isFuture() ? Carbon::parse($previous)->addDays($order->days) : now()->addDays($order->days);
                    $days = max(1, (int) ceil(now()->diffInSeconds($end, false) / 86400));
                }
                app(ServerRankService::class)->grant($user, $order->rank, $days, null, 'donation');
            }
            $order->status = 'fulfilled';
            $order->fulfilled_at = now();
            $order->save();

            return $order;
        }, 3);
    }

    public function present(DonationOrder $order): array
    {
        return ['id' => $order->public_id, 'title' => $order->title, 'amount' => $order->amount, 'nickname' => $order->nickname, 'days' => $order->days, 'test' => $order->is_test, 'status' => $order->status, 'created_at' => $order->created_at->toIso8601String()];
    }
}
