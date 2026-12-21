<?php

namespace App\Domains\Discord\Services;

use App\Domains\Bridge\Models\BridgeRank;
use App\Domains\Minecraft\Services\ModPlayerService;
use App\Domains\Players\Services\PlayerProfileService;
use App\Domains\Users\Models\User;

final class DiscordProfile
{
    public function __construct(
        private readonly ModPlayerService $modPlayers,
        private readonly PlayerProfileService $playerProfiles,
    ) {}

    public function user(User $user): array
    {
        $tier = $user->publicTier();
        $rank = $user->bridge_rank_id ? BridgeRank::cachedById((int) $user->bridge_rank_id) : null;
        $member = $user->clanMember;
        $clan = $member?->clan;
        $banned = $user->isBanned();

        return [
            'id' => $user->id,
            'username' => $user->username,
            'minecraft_username' => $user->minecraft_username,
            'role' => $user->role,
            'custom_roles' => $this->customRoles($user),
            'staff' => $user->isStaffMember(),
            'profile_url' => $this->siteUrl('/players/'.rawurlencode($user->username)),
            'avatar_url' => $user->avatar_url,
            'tier' => $tier,
            'aspects' => $this->aspects($user),
            'tier_color' => $tier === null ? null : (ModPlayerService::TIER_COLORS[$tier] ?? ModPlayerService::DEFAULT_COLOR),
            'bridge_rank' => $rank ? ['label' => $rank['label'], 'color' => $rank['color']] : null,
            'clan' => $clan && ! $clan->is_banned && ! $clan->frozen_at ? [
                'name' => $clan->name,
                'tag' => $clan->tag,
                'role' => $member->role,
            ] : null,
            'discord_linked_at' => $user->discord_linked_at?->toIso8601ZuluString(),
            'banned' => $banned,
            'banned_until' => $banned ? $user->banned_until?->toIso8601ZuluString() : null,
        ];
    }

    public function lookup(User $user): array
    {
        if (($user->profile_visibility ?? 'public') !== 'public') {
            return ['found' => true, 'visible' => false, 'player' => ['username' => $user->username]];
        }

        $profile = $this->user($user);
        $card = $this->modPlayers->full($user);
        $bridgeRank = $profile['bridge_rank'];
        $bridgeScore = $card['bridge']['aspects_total'] ?? null;
        unset($profile['bridge_rank'], $profile['discord_linked_at'], $profile['banned'], $profile['banned_until']);

        return ['found' => true, 'player' => $profile + [
            'discord_id' => $user->discord_id,
            'tier_score' => $card['tier_score'],
            'rank_position' => $this->playerProfiles->rankOf($user)[0],
            'bridge' => $bridgeRank || $bridgeScore !== null ? ['rank' => $bridgeRank, 'score' => $bridgeScore] : null,
            'friends_count' => $card['friends_count'],
            'achievements_count' => $card['achievements_count'],
            'registered_at' => $user->created_at?->toIso8601ZuluString(),
        ]];
    }

    public function customRoles(User $user): array
    {
        return $user->customStaffRoles->map(fn ($role): array => [
            'id' => (int) $role->id, 'name' => $role->name,
        ])->all();
    }

    private function aspects(User $user): array
    {
        $aspects = [];

        foreach (['pvp' => $user->aspectPvp, 'bedwars' => $user->aspectBedwars] as $mode => $aspect) {
            if ($aspect !== null) {
                $aspects[] = ['mode' => $mode, 'tier' => $aspect->tier(), 'score' => $aspect->percent()];
            }
        }

        return $aspects;
    }

    public function siteUrl(string $path): string
    {
        return rtrim((string) config('app.frontend_url'), '/').$path;
    }
}
