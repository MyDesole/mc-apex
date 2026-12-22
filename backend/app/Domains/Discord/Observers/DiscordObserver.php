<?php

namespace App\Domains\Discord\Observers;

use App\Domains\Clan\Models\Clan;
use App\Domains\Clan\Models\ClanMember;
use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Players\Models\PlayerAspectBedwars;
use App\Domains\Players\Models\PlayerAspectPvp;
use App\Domains\Users\Models\User;
use WeakMap;

final class DiscordObserver
{
    private WeakMap $deletedClanMembers;

    public function __construct(private readonly DiscordEvents $events)
    {
        $this->deletedClanMembers = new WeakMap;
    }

    public function userUpdated(User $user): void
    {
        if ($user->wasChanged('discord_id')) {
            $previous = $user->getRawOriginal('discord_id');
            if ($previous !== null) {
                $this->events->user('user.unlinked', $user, $previous);
            }
            if ($user->discord_id !== null) {
                $this->events->user('user.linked', $user->fresh());
            }

            return;
        }

        if ($user->discord_id !== null && $user->wasChanged([
            'role', 'staff_since', 'tier', 'tier_score', 'bridge_rank_id', 'username', 'minecraft_username', 'is_banned', 'banned_until',
        ])) {
            $this->events->user('user.updated', $user->fresh());
        }
    }

    public function userDeleted(User $user): void
    {
        $this->events->user('user.unlinked', $user);
    }

    public function aspectChanged(PlayerAspectPvp|PlayerAspectBedwars $aspect): void
    {
        $user = User::query()->whereKey($aspect->user_id)->whereNotNull('discord_id')->first();
        if ($user) {
            $this->events->user('user.updated', $user);
        }
    }

    public function membershipChanged(ClanMember $member): void
    {
        $user = User::query()->whereKey($member->user_id)->whereNotNull('discord_id')->first();
        if ($user) {
            $this->events->user('user.updated', $user);
        }
    }

    public function clanUpdated(Clan $clan): void
    {
        if ($clan->wasChanged(['name', 'tag', 'is_banned', 'frozen_at'])) {
            $this->clanMembersChanged($clan);
        }
    }

    public function clanDeleting(Clan $clan): void
    {
        $this->deletedClanMembers[$clan] = User::query()->whereNotNull('discord_id')
            ->whereHas('clanMember', fn ($query) => $query->where('clan_id', $clan->id))
            ->pluck('id')->all();
    }

    public function clanDeleted(Clan $clan): void
    {
        $ids = $this->deletedClanMembers[$clan] ?? [];
        unset($this->deletedClanMembers[$clan]);
        User::query()->whereKey($ids)->whereNotNull('discord_id')
            ->eachById(fn (User $user) => $this->events->user('user.updated', $user));
    }

    private function clanMembersChanged(Clan $clan): void
    {
        User::query()->whereNotNull('discord_id')
            ->whereHas('clanMember', fn ($query) => $query->where('clan_id', $clan->id))
            ->eachById(fn (User $user) => $this->events->user('user.updated', $user));
    }
}
