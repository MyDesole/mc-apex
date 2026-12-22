<?php

namespace App\Domains\Moderation\Services;

use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Discord\Services\DiscordProfile;
use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Moderation\Models\Punishment;
use App\Domains\Users\Models\User;
use Carbon\CarbonInterface;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Support\Facades\DB;

final class PunishmentService
{
    public function __construct(private readonly DiscordEvents $events, private readonly DiscordProfile $profiles) {}

    public function findPlayer(string $name): User
    {
        $player = User::where('minecraft_username', $name)->first() ?? User::where('username', $name)->first();

        return $player ?? throw new PunishmentException(404, 'not_found', 'Игрок не найден.');
    }

    public function moderator(?User $actor, bool $adminOnly = false, bool $allowHelper = false): void
    {
        if ($actor === null || ! in_array($actor->role, $adminOnly ? ['admin'] : ($allowHelper ? ['admin', 'moderator', 'helper'] : ['admin', 'moderator']), true) || $actor->isBanned()) {
            throw new PunishmentException(403, 'forbidden', 'У вас нет права на это действие.');
        }
    }

    public function page(Builder $query, int $limit = 50): array
    {
        $rows = $query->with(['target', 'issuer', 'lifter'])->orderBy('id')->limit($limit + 1)->get();
        $page = $rows->take($limit);

        return [
            'punishments' => $page->map($this->present(...))->all(),
            'next_after_id' => $rows->count() > $limit ? $page->last()->id : null,
        ];
    }

    public function issue(?User $actor, User $target, string $source, array $fields): Punishment
    {
        $this->authorize($actor, $source, $fields['type']);

        $result = DB::transaction(function () use ($actor, $target, $source, $fields): Punishment|PunishmentException {
            $locked = User::query()->whereKey(array_filter([$actor?->id, $target->id]))->orderBy('id')->lockForUpdate()->get()->keyBy('id');
            if ($actor !== null && ! $locked->has($actor->id)) {
                throw new PunishmentException(403, 'forbidden', 'Аккаунт сотрудника недоступен.');
            }
            $actor = $actor ? $locked->get($actor->id) : null;
            $this->authorize($actor, $source, $fields['type']);
            $target = User::query()->lockForUpdate()->findOrFail($target->id);
            if (in_array($target->role, ['admin', 'curator'], true) || $actor?->is($target)) {
                throw new PunishmentException(403, 'forbidden', 'Нельзя наказать администратора или самого себя.');
            }

            $type = $fields['type'];
            $current = Punishment::query()->active()->where('target_id', $target->id)->where('type', $type)->first();
            if ($current) {
                $until = $current->expires_at?->toIso8601ZuluString() ?? 'бессрочно';
                throw new PunishmentException(409, 'conflict', "Наказание {$type} уже действует ({$until}).");
            }

            if ($actor?->role === 'helper') {
                $limit = max(1, (int) config('moderation.helper_mute_limit'));
                $window = max(1, (int) config('moderation.helper_mute_window_seconds'));
                $recent = Punishment::where('issued_by_id', $actor->id)->where('type', 'mute')
                    ->where('created_at', '>', now()->subSeconds($window))->orderBy('created_at')->get(['created_at']);
                if ($recent->count() >= $limit) {
                    $retry = max(1, (int) ceil(now()->diffInSeconds($recent[$recent->count() - $limit]->created_at->copy()->addSeconds($window), false)));
                    $this->events->record('punishment.limit_reached', [
                        'actor' => $this->identity($actor), 'type' => 'mute', 'limit' => $limit,
                        'window_seconds' => $window, 'target' => ['user_id' => $target->id, 'username' => $target->username],
                        'source' => $source,
                    ]);

                    return new PunishmentException(429, 'mute_limit',
                        "Лимит: {$limit} мута за ".(int) ceil($window / 60).' мин. Следующий мут можно выдать через '.(int) ceil($retry / 60).' мин. Если нужно срочно, позовите модератора.',
                        ['Retry-After' => (string) $retry]);
                }
            }

            $now = now();
            $duration = $fields['duration_seconds'] ?? null;
            $kick = $type === 'kick';
            $punishment = new Punishment([
                'target_id' => $target->id, 'issued_by_id' => $actor?->id, 'issued_by_console' => $actor === null,
                'type' => $type, 'status' => $kick ? 'expired' : 'active', 'source' => $source,
                'reason' => $fields['reason'], 'evidence_url' => $fields['evidence_url'] ?? null,
                'group_id' => $fields['group_id'] ?? null,
                'expires_at' => $kick ? $now : ($duration === null ? null : $now->copy()->addSeconds((int) $duration)),
            ]);
            $punishment->created_at = $now;
            $punishment->save();
            if (isset($fields['screenshare_id'])) {
                app(ScreenshareService::class)->attachPunishment((int) $fields['screenshare_id'], $punishment);
            }

            $this->changed($punishment, $target, $actor, $source, 'issued');

            return $punishment;
        }, attempts: 3);

        if ($result instanceof PunishmentException) {
            throw $result;
        }

        return $result;
    }

    public function lift(?User $actor, Punishment $punishment, string $source, string $reason): Punishment
    {
        $this->authorize($actor, $source, $punishment->type);

        return DB::transaction(function () use ($actor, $punishment, $source, $reason): Punishment {
            $locked = User::query()->whereKey(array_filter([$actor?->id, $punishment->target_id]))->orderBy('id')->lockForUpdate()->get()->keyBy('id');
            if ($actor !== null && ! $locked->has($actor->id)) {
                throw new PunishmentException(403, 'forbidden', 'Аккаунт сотрудника недоступен.');
            }
            $actor = $actor ? $locked->get($actor->id) : null;
            $this->authorize($actor, $source, $punishment->type);
            $target = $locked->get($punishment->target_id);
            if ($actor?->role === 'helper' && (in_array($target->role, ['admin', 'curator'], true) || $actor->is($target))) {
                throw new PunishmentException(403, 'forbidden', 'Нельзя менять наказание администратора или самого себя.');
            }
            $current = Punishment::query()->active()->lockForUpdate()->find($punishment->id);
            if (! $current) {
                throw new PunishmentException(409, 'conflict', 'Наказание уже снято или истекло.');
            }

            $current->update([
                'status' => 'lifted', 'lifted_by_id' => $actor?->id, 'lifted_by_console' => $actor === null,
                'lifted_at' => now(), 'lift_reason' => $reason,
            ]);
            $this->changed($current, $target, $actor, $source, 'lifted');

            return $current;
        }, attempts: 3);
    }

    public function liftSiteBan(User $actor, User $target): void
    {
        $this->moderator($actor);
        DB::transaction(function () use ($actor, $target): void {
            $target = User::query()->lockForUpdate()->findOrFail($target->id);
            $current = Punishment::query()->active()->where('target_id', $target->id)->where('type', 'ban')->first();
            if ($current) {
                $this->lift($actor, $current, 'site', 'Снято в панели модерации');
            } elseif ($target->is_banned && ! $target->isBanned()) {
                $target->update(['is_banned' => false, 'ban_reason' => null, 'banned_until' => null, 'banned_by' => null]);
            } elseif ($target->isBanned()) {
                $legacy = Punishment::create([
                    'target_id' => $target->id, 'issued_by_id' => $target->banned_by, 'type' => 'ban',
                    'source' => 'site', 'status' => 'active', 'expires_at' => $target->banned_until,
                    'reason' => $target->ban_reason ?: 'Перенесено из прежней системы',
                ]);
                $this->lift($actor, $legacy, 'site', 'Снято в панели модерации');
            }
        }, attempts: 3);
    }

    public function expire(): void
    {
        Punishment::where('status', 'active')->where('expires_at', '<=', now())->eachById(function (Punishment $item): void {
            DB::transaction(function () use ($item): void {
                $target = User::query()->lockForUpdate()->find($item->target_id);
                $current = Punishment::query()->where('status', 'active')->where('expires_at', '<=', now())
                    ->lockForUpdate()->find($item->id);
                if ($target && $current) {
                    $current->update(['status' => 'expired']);
                    $this->changed($current, $target, null, $current->source, 'expired');
                }
            }, attempts: 3);
        });
    }

    public function present(Punishment $item): array
    {
        $item->loadMissing(['target', 'issuer', 'lifter']);
        $target = $this->identity($item->target);

        return [
            'id' => $item->id, 'type' => $item->type, 'status' => $item->status,
            'reason' => $item->reason, 'evidence_url' => $item->evidence_url, 'source' => $item->source, 'group_id' => $item->group_id,
            'created_at' => $this->date($item->created_at), 'expires_at' => $this->date($item->expires_at),
            'target' => $target + ['profile_url' => $this->profiles->siteUrl('/players/'.rawurlencode($target['username']))],
            'issued_by' => $this->identity($item->issuer, $item->issued_by_console),
            'lifted_at' => $this->date($item->lifted_at), 'lifted_by' => $item->lifted_at ? $this->identity($item->lifter, $item->lifted_by_console) : null,
            'lift_reason' => $item->lift_reason,
        ];
    }

    public function identity(?User $user, bool $console = false): array
    {
        return [
            'user_id' => $user?->id,
            'username' => $user?->username ?? ($console ? 'Консоль' : 'Удалённый аккаунт'),
            'minecraft_username' => $user?->minecraft_username,
            'discord_id' => $user?->discord_id,
        ];
    }

    private function date(?CarbonInterface $value): ?string
    {
        return $value?->toIso8601ZuluString();
    }

    private function authorize(?User $actor, string $source, string $type): void
    {
        if ($actor !== null || $source !== 'game') {
            $this->moderator($actor, allowHelper: $type === 'mute');
        }
    }

    private function changed(Punishment $item, User $target, ?User $actor, string $source, string $action): void
    {
        $data = ['punishment' => $this->present($item)];
        $this->events->record('punishment.'.$action, $data);

        if ($item->type === 'ban') {
            $active = Punishment::query()->active()->where('target_id', $target->id)->where('type', 'ban')->first();
            $target->update([
                'is_banned' => $active !== null,
                'ban_reason' => $active ? mb_substr($active->reason, 0, 255) : null,
                'banned_until' => $active?->expires_at,
                'banned_by' => $active?->issued_by_id,
            ]);
        }

        if ($item->type === 'ticketban' && $action === 'lifted' && $target->support_banned) {
            $target->forceFill(['support_banned' => false])->save();
        }

        if ($action === 'expired') {
            return;
        }

        ModerationLog::record($actor, $item->type === 'ban' ? ($action === 'issued' ? 'user.ban' : 'user.unban') : 'punishment.'.$action, $target->id, [
            'source' => $source, 'type' => $item->type, 'reason' => $item->lift_reason ?? $item->reason,
        ], 'punishment', $item->id);

        if ($source !== 'game') {
            DB::table('minecraft_commands')->insert([
                'type' => $action === 'issued' ? 'punishment.apply' : 'punishment.lift',
                'data' => json_encode($data, JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE),
                'created_at' => now(),
            ]);
        }
    }
}
