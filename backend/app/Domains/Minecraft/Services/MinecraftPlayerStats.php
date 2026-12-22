<?php

namespace App\Domains\Minecraft\Services;

use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;

final class MinecraftPlayerStats
{
    public const MODES = [
        'duels' => ['wins', 'losses', 'winstreak', 'best_streak'],
        'buildffa' => ['kills', 'deaths', 'assists', 'killstreak', 'best_streak'],
        'speedbridge' => ['record_ms', 'average_ms', 'attempts', 'completed', 'fails'],
        'clanwars' => ['wins', 'losses', 'kills', 'mvps'],
        'ranked' => ['wins', 'losses', 'mvps', 'elo', 'max_elo'],
    ];

    private const ORDER = [
        'duels' => 'wins', 'buildffa' => 'kills', 'speedbridge' => 'record_ms',
        'clanwars' => 'wins', 'ranked' => 'elo',
    ];

    public function store(string $mode, array $players): int
    {
        $rows = [];
        $names = [];
        foreach ($players as $player) {
            $name = strtolower($player['minecraft_username']);
            $names[$name] = true;
            foreach ($player['stats'] as $key => $value) {
                $rows[$name.':'.$key] = [
                    'minecraft_username' => $name, 'mode' => $mode, 'key' => $key,
                    'value' => $value, 'created_at' => now(), 'updated_at' => now(),
                ];
            }
        }
        // Stable ordering prevents overlapping batches from taking locks in opposite order.
        ksort($rows);
        DB::table('minecraft_player_stats')->upsert(
            array_values($rows), ['minecraft_username', 'mode', 'key'], ['value', 'updated_at'],
        );

        return count($names);
    }

    public function forNickname(?string $nickname): array
    {
        $result = array_fill_keys(array_keys(self::MODES), null);
        if (! $nickname) {
            return $result;
        }
        $name = strtolower($nickname);
        $rows = DB::table('minecraft_player_stats')->where('minecraft_username', $name)->get();
        foreach ($rows->groupBy('mode') as $mode => $values) {
            $stats = array_fill_keys(self::MODES[$mode], null);
            foreach ($values as $row) {
                $stats[$row->key] = (int) $row->value;
            }
            $metric = self::ORDER[$mode];
            $stats['top'] = $stats[$metric] === null ? null : $this->position($mode, $metric, $stats[$metric]);
            $result[$mode] = $stats;
        }

        return $result;
    }

    private function position(string $mode, string $key, int $value): int
    {
        // A histogram is shared by every player, including players without a website account.
        $counts = Cache::remember('minecraft:stats:ranking:v2:'.$mode, 180, fn () => DB::table('minecraft_player_stats')
            ->where('mode', $mode)->where('key', $key)
            ->select('value')->selectRaw('COUNT(*) AS total')->groupBy('value')->get()
            ->map(fn ($row): array => ['value' => (int) $row->value, 'total' => (int) $row->total])->all());
        $place = 1;
        foreach ($counts as $row) {
            if ($mode === 'speedbridge' ? $row['value'] < $value : $row['value'] > $value) {
                $place += $row['total'];
            }
        }

        return $place;
    }
}
