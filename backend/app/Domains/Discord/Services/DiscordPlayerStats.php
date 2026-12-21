<?php

namespace App\Domains\Discord\Services;

use App\Domains\Clan\Services\ClanElo;
use App\Domains\Minecraft\Services\MinecraftPlayerStats;
use App\Domains\Minecraft\Services\MinecraftSkinService;
use App\Domains\Minecraft\Services\ServerRankService;
use App\Domains\Users\Models\User;
use Illuminate\Support\Facades\Cache;

final class DiscordPlayerStats
{
    public function __construct(
        private readonly DiscordProfile $profiles,
        private readonly MinecraftPlayerStats $stats,
        private readonly MinecraftSkinService $skins,
        private readonly ServerRankService $ranks,
    ) {}

    public function forUser(User $user): array
    {
        // Apply current visibility before reading a cached response.
        if (($user->profile_visibility ?? 'public') !== 'public') {
            return ['found' => true, 'visible' => false, 'player' => ['username' => $user->username]];
        }

        $key = 'discord:player-stats:v13:'.$user->id.':'.hash('sha256', $user->minecraft_username.'|'.$user->updated_at);

        return Cache::remember($key, 60, function () use ($user): array {
            $profile = $this->profiles->user($user);
            $donate = collect($this->ranks->state($user)['ranks'])
                ->filter(fn (array $rank): bool => $rank['active'] && $rank['kind'] === 'donate')
                ->sortByDesc(fn (array $rank): int => ServerRankService::RANKS[$rank['key']]['weight'])
                ->first();
            $clan = $profile['clan'];
            if ($clan !== null) {
                $clan += app(ClanElo::class)->forClan($user->clanMember->clan);
            }

            return [
                'found' => true,
                'player' => [
                    'id' => $user->id,
                    'username' => $user->username,
                    'minecraft_username' => $user->minecraft_username,
                    'role' => $user->role,
                    'custom_roles' => $profile['custom_roles'],
                    'donate' => $donate ? ['name' => $donate['name']] : null,
                    'skin_url' => $this->skins->skinFor($user)
                        ? $this->profiles->siteUrl('/api/players/'.rawurlencode($user->username).'/skin') : null,
                    'mode_tiers' => array_map(fn (array $aspect): array => [
                        'mode' => $aspect['mode'], 'tier' => $aspect['tier'],
                    ], $profile['aspects']),
                    'clan' => $clan,
                    'bridge_rank' => $profile['bridge_rank'],
                ],
                // Nickname identity automatically associates pre-registration snapshots.
                'stats' => $this->stats->forNickname($user->minecraft_username),
            ];
        });
    }
}
