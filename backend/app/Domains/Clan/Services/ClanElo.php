<?php

namespace App\Domains\Clan\Services;

use App\Domains\Clan\Models\Clan;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;

/** Reproducible CW rating: initial 1000, K=32, one result per completed series. */
final class ClanElo
{
    public function forClan(Clan $clan): array
    {
        $ranking = Cache::remember('discord:clans:elo:v1', 180, function (): array {
            $ratings = [];
            $wars = DB::table('clan_wars')->where('status', 'completed')
                ->orderBy('id')
                ->get(['challenger_clan_id', 'opponent_clan_id', 'winner_clan_id']);
            foreach ($wars as $war) {
                $a = $war->challenger_clan_id;
                $b = $war->opponent_clan_id;
                $ratings[$a] ??= 1000;
                $ratings[$b] ??= 1000;
                $expected = 1 / (1 + 10 ** (($ratings[$b] - $ratings[$a]) / 400));
                $score = $war->winner_clan_id === null ? 0.5 : ($war->winner_clan_id === $a ? 1 : 0);
                $delta = (int) round(32 * ($score - $expected));
                $ratings[$a] += $delta;
                $ratings[$b] -= $delta;
            }
            $eligible = Clan::query()->where('is_banned', false)->whereNull('frozen_at')->pluck('id');
            $out = [];
            foreach ($eligible as $id) {
                $out[$id] = ['elo' => $ratings[$id] ?? 1000];
            }
            foreach ($out as $id => $row) {
                $out[$id]['top'] = 1 + count(array_filter($out, fn (array $other): bool => $other['elo'] > $row['elo']));
            }

            return $out;
        });

        return $ranking[$clan->id] ?? ['elo' => 1000, 'top' => null];
    }
}
