<?php

namespace App\Domains\Discord\Services;

use App\Domains\Users\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;

final class DiscordEvents
{
    public function __construct(private readonly DiscordProfile $profiles) {}

    public function user(string $event, User $user, ?string $previousId = null): void
    {
        $id = $previousId ?? $user->discord_id;
        if ($id === null) {
            return;
        }

        $payload = $event === 'user.unlinked'
            ? ['discord_id' => $id, 'user_id' => $user->id]
            : ['discord_id' => $id, 'user' => $this->profiles->user($user)];

        $this->record($event, $payload);
    }

    public function customRolesChanged(array $userIds): void
    {
        User::query()->whereKey($userIds)->whereNotNull('discord_id')->with('customStaffRoles')
            ->eachById(fn (User $user) => $this->user('user.updated', $user));
    }

    public function record(string $event, array $payload): void
    {
        DB::transaction(function () use ($event, $payload): void {
            // Следующий номер становится видимым только после фиксации предыдущего.
            DB::table('discord_event_stream')->where('id', 1)->lockForUpdate()->first();
            DB::table('discord_events')->insert([
                'type' => $event,
                'payload' => json_encode($payload, JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE),
                'created_at' => now(),
            ]);
        });
    }

    public function after(int $after, int $limit): array
    {
        $events = DB::table('discord_events')->where('id', '>', $after)->orderBy('id')->limit($limit)
            ->get()->map(fn (object $event): array => [
                'id' => (int) $event->id,
                'type' => $event->type,
                'created_at' => CarbonImmutable::parse($event->created_at, config('app.timezone'))->toIso8601ZuluString(),
                'data' => json_decode($event->payload, true, flags: JSON_THROW_ON_ERROR),
            ]);

        return ['events' => $events->all(), 'last_id' => $events->last()['id'] ?? $after];
    }

    public function prune(): void
    {
        DB::table('discord_events')->where('created_at', '<', now()->subDays(7))->delete();
        DB::table('discord_idempotency')->where('expires_at', '<=', now())->delete();
        DB::table('discord_link_codes')->where('expires_at', '<=', now())->delete();
    }
}
