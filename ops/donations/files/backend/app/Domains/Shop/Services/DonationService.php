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

    public function catalog(): array
    {
        $s = $this->settings->get();
        $items = [];
        $perks = [
            'vip' => ['Префикс VIP в чате и TAB', 'Цвета и эмодзи в чате', 'Полёт в лобби', 'Оформление сообщений об убийствах'],
            'mvp' => ['Все возможности VIP', 'Эффекты убийства: кровь и сердца', 'Выбор арены для дуэли', 'Объявления для пати'],
            'mvp_plus' => ['Все возможности MVP', 'Все эффекты убийств', 'Следы снарядов и звуки', 'Выбор арены для пати'],
            'apex' => ['Все возможности MVP+', 'Косметические костюмы', 'Префикс APEX в чате и TAB', 'Поддержка развития проекта'],
            'legend' => ['Все возможности APEX', 'Старший донат-префикс LEGEND', 'Поддержка развития проекта'],
        ];

        foreach (DonationSettings::PRICES as $rank => $default) {
            $items[] = ['rank' => $rank, 'title' => ServerRankService::RANKS[$rank]['name'], 'amount' => (int) ($s['prices'][$rank] ?? $default), 'days' => 30, 'perks' => $perks[$rank]];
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
        $item = collect($this->catalog())->firstWhere('rank', $input['rank']);
        abort_unless($item, 422);
        abort_if(DB::table('server_rank_grants')->where('user_id', $user->id)->where('rank', $item['rank'])->whereNull('expires_at')->exists(), 422, 'Этот статус уже выдан вам навсегда.');
        $order = DonationOrder::create(['public_id' => (string) Str::uuid(), 'user_id' => $user->id, 'rank' => $item['rank'], 'title' => $item['title'], 'amount' => $item['amount'], 'days' => $item['days'], 'nickname' => $user->minecraft_username, 'email' => $input['email'], 'is_test' => $test, 'payment_secret' => $password2, 'accepted_at' => now(), 'legal_snapshot' => ['documents' => $this->documents->all($s), 'product' => $item]]);
        $sum = number_format($order->amount / 100, 2, '.', '');
        $mode = $test ? 'test' : 'live';
        $receipt = rawurlencode(json_encode(['items' => [['name' => 'Статус '.$item['title'].' APEX на 30 дней', 'quantity' => 1, 'sum' => $order->amount / 100, 'tax' => 'none']]], JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR));
        $fields = ['MerchantLogin' => $s['merchant_login'], 'OutSum' => $sum, 'InvId' => (string) $order->id, 'Description' => 'APEX '.$item['title'].' 30 days', 'Receipt' => $receipt, 'Email' => $order->email, 'Culture' => 'ru', 'Encoding' => 'UTF-8', 'Shp_mode' => $mode, 'Shp_order' => $order->public_id, 'SignatureValue' => hash('sha256', implode(':', [$s['merchant_login'], $sum, $order->id, $receipt, $password1, 'Shp_mode='.$mode, 'Shp_order='.$order->public_id]))];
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
            $end = $previous && Carbon::parse($previous)->isFuture() ? Carbon::parse($previous)->addDays($order->days) : now()->addDays($order->days);
            $permanent = DB::table('server_rank_grants')->where('user_id', $user->id)->where('rank', $order->rank)->whereNull('expires_at')->exists();
            if (! $permanent) {
                $days = max(1, (int) ceil(now()->diffInSeconds($end, false) / 86400));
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
