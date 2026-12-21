<?php

namespace App\Domains\Clan\Services;

use App\Domains\Clan\Models\ClanWar;
use App\Domains\Minecraft\Services\MinecraftPlayerStats;
use Illuminate\Support\Facades\DB;

final class ClanWarPlayerStats
{
    public function __construct(private readonly MinecraftPlayerStats $stats) {}

    public function syncWar(ClanWar $war): void
    {
        $this->syncUsers($war->participants()->pluck('user_id')->all());
    }

    public function backfill(): int
    {
        $ids = DB::table('clan_war_participants')->distinct()->pluck('user_id')->all();
        foreach (array_chunk($ids, 200) as $chunk) {
            $this->syncUsers($chunk);
        }

        return count($ids);
    }

    public function syncUsers(array $ids): void
    {
        if ($ids === []) {
            return;
        }
        // Only recorded participants receive a result; current clan membership is irrelevant.
        $rows = DB::table('clan_war_participants as p')
            ->join('clan_wars as w', 'w.id', '=', 'p.clan_war_id')
            ->join('users as u', 'u.id', '=', 'p.user_id')
            ->whereIn('p.user_id', $ids)->where('w.status', 'completed')
            ->whereNotNull('u.minecraft_username')->where('u.minecraft_username', '!=', '')
            ->groupBy('u.minecraft_username')
            ->select('u.minecraft_username')
            ->selectRaw('SUM(CASE WHEN w.winner_clan_id = p.clan_id THEN 1 ELSE 0 END) AS wins')
            ->selectRaw('SUM(CASE WHEN w.winner_clan_id IS NOT NULL AND w.winner_clan_id <> p.clan_id THEN 1 ELSE 0 END) AS losses')
            ->get();
        $personal = [];
        $nicks = $rows->pluck('minecraft_username')->map(fn ($nick): string => strtolower($nick))->all();
        $reports = DB::table('clan_wars')->where('status', 'completed')->whereNotNull('player_stats')->pluck('player_stats');
        foreach ($reports as $report) {
            foreach (json_decode($report, true, flags: JSON_THROW_ON_ERROR) as $player) {
                $nick = strtolower($player['minecraft_username']);
                if (! in_array($nick, $nicks, true)) {
                    continue;
                }
                $personal[$nick] ??= ['kills' => 0, 'mvps' => 0];
                $personal[$nick]['kills'] += $player['kills'];
                $personal[$nick]['mvps'] += $player['mvps'];
            }
        }
        $players = $rows->filter(fn ($row): bool => preg_match('/\A[A-Za-z0-9_]{3,16}\z/', $row->minecraft_username) === 1)
            ->map(fn ($row): array => [
                'minecraft_username' => $row->minecraft_username,
                'stats' => ['wins' => (int) $row->wins, 'losses' => (int) $row->losses,
                    ...($personal[strtolower($row->minecraft_username)] ?? ['kills' => 0, 'mvps' => 0])],
            ])->all();
        foreach (array_chunk($players, 200) as $batch) {
            $this->stats->store('clanwars', $batch);
        }
    }
}
