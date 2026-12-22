<?php

namespace App\Domains\Discord\Services;

use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Users\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Database\UniqueConstraintViolationException;
use Illuminate\Http\JsonResponse;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

final class DiscordLinks
{
    public const ID_PATTERN = 'regex:/\A[0-9]{17,20}\z/';

    public const CODE_PATTERN = 'regex:/\A[A-Z0-9]{8}\z/';

    public function __construct(private readonly DiscordProfile $profiles) {}

    public function issue(string $discordId, string $username): JsonResponse
    {
        if (User::query()->where('discord_id', $discordId)->exists()) {
            return DiscordResponse::error(409, 'conflict', 'Этот Discord уже привязан.');
        }

        $code = Str::upper(Str::random(8));
        $expires = now()->addMinutes(10);
        $values = ['discord_username' => $username, 'digest' => $this->digest($code), 'expires_at' => $expires];

        DB::table('discord_link_codes')->insertOrIgnore(['discord_id' => $discordId] + $values);
        if (! DB::table('discord_link_codes')->where('discord_id', $discordId)->lockForUpdate()->first()) {
            return DiscordResponse::error(503, 'unavailable', 'Не удалось создать код. Попробуйте ещё раз.');
        }
        DB::table('discord_link_codes')->where('discord_id', $discordId)->update($values);

        return response()->json([
            'code' => $code,
            'expires_at' => $expires->toIso8601ZuluString(),
            'url' => $this->profiles->siteUrl('/settings/discord'),
        ]);
    }

    public function redeem(User $account, string $code): JsonResponse
    {
        try {
            return DB::transaction(function () use ($account, $code): JsonResponse {
                $user = User::query()->lockForUpdate()->findOrFail($account->id);
                if ($user->discord_id !== null) {
                    return DiscordResponse::error(409, 'conflict', 'Сначала отвяжите текущий Discord.');
                }

                $link = DB::table('discord_link_codes')->where('digest', $this->digest($code))->lockForUpdate()->first();
                if (! $link || CarbonImmutable::parse($link->expires_at, config('app.timezone'))->isPast()) {
                    return DiscordResponse::error(400, 'validation', 'Код неверный или истёк. Запросите новый через /link.');
                }

                if ($user->discord_relink_at?->isFuture() && $user->discord_previous_id !== $link->discord_id) {
                    return DiscordResponse::error(409, 'conflict', 'Другой Discord можно привязать через 7 дней после отвязки.');
                }

                $user->forceFill([
                    'discord_id' => $link->discord_id,
                    'discord_username' => $link->discord_username,
                    'discord_linked_at' => now(),
                    'discord_previous_id' => null,
                    'discord_relink_at' => null,
                ])->save();
                DB::table('discord_link_codes')->where('discord_id', $link->discord_id)->delete();

                return response()->json(['ok' => true]);
            }, attempts: 3);
        } catch (UniqueConstraintViolationException) {
            return DiscordResponse::error(409, 'conflict', 'Этот Discord уже привязан.');
        }
    }

    public function unlink(User $user, User $actor, string $source): void
    {
        $id = $user->discord_id;
        $user->forceFill([
            'discord_id' => null,
            'discord_username' => null,
            'discord_linked_at' => null,
            'discord_previous_id' => $id,
            'discord_relink_at' => now()->addDays(7),
        ])->save();

        if (! $user->is($actor)) {
            ModerationLog::record($actor, 'user.discord_unlinked', $user->id, ['source' => $source, 'discord_id' => $id]);
        }
    }

    private function digest(string $code): string
    {
        return hash_hmac('sha256', $code, (string) config('app.key'));
    }
}
