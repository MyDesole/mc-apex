<?php

namespace App\Domains\Minecraft\Services;

use App\Domains\Users\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\DB;

class MinecraftModesService
{
    public const FASTBRIDGE_MAPS = [
        '16x1' => '16 блоков · подъём 1', '16' => '16 блоков',
        '21x2' => '21 блок · подъём 2', '21' => '21 блок',
        '24' => '24 блока', '38x3' => '38 блоков · подъём 3',
        '38' => '38 блоков', '32' => '32 блока',
        '51x5' => '51 блок · подъём 5', '51' => '51 блок',
        '64x6' => '64 блока · подъём 6', '64' => '64 блока',
        '83x7' => '83 блока · подъём 7', '83' => '83 блока',
        'inclined-short-up' => 'Короткая диагональ · подъём 1',
        'inclined-normal-up' => 'Длинная диагональ · подъём 3',
        'inclined-short' => 'Короткая диагональ', 'inclined-normal' => 'Длинная диагональ',
        'parkour-1' => 'Movement-паркур I', 'parkour-2' => 'Movement-паркур II',
        'parkour-3' => 'Movement-паркур III', 'parkour-4' => 'Movement-паркур IV',
        'parkour-5' => 'Movement-паркур V', 'parkour-6' => 'Movement-паркур VI',
        'winter' => 'Зимний остров', 'desert' => 'Пустынный остров', 'inf' => 'Бесконечно',
    ];

    public function store(array $payload): void
    {
        DB::transaction(function () use ($payload): void {
            foreach (['bedwars', 'fastbridge', 'duels', 'gemrush'] as $mode) {
                if (! ($payload[$mode]['configured'] ?? false)) {
                    continue;
                }
                $table = DB::table('minecraft_mode_snapshots');
                $old = $table->where('mode', $mode)->lockForUpdate()->first();
                if ($old) {
                    $previous = json_decode($old->data, true, flags: JSON_THROW_ON_ERROR);
                    if (CarbonImmutable::parse($previous['captured_at'])->greaterThan(CarbonImmutable::parse($payload['captured_at']))) {
                        continue;
                    }
                }
                $data = $payload[$mode];
                $data['captured_at'] = $payload['captured_at'];
                DB::table('minecraft_mode_snapshots')->updateOrInsert(['mode' => $mode], ['data' => json_encode($data, JSON_THROW_ON_ERROR), 'updated_at' => now()]);
            }
        });
    }

    public function read(string $mode, array $filters, ?User $viewer): array
    {
        if ($mode === 'buildffa') {
            return $this->buildffa($filters);
        }
        $row = DB::table('minecraft_mode_snapshots')->where('mode', $mode)->first();
        $empty = ['configured' => false, 'updated_at' => null, 'stale' => false, 'summary' => [], 'players' => [], 'arenas' => [], 'personal' => null, 'history' => [], 'meta' => ['current_page' => 1, 'last_page' => 1, 'total' => 0], 'tables' => []];
        if (! $row) {
            return $empty;
        }
        $data = json_decode($row->data, true, flags: JSON_THROW_ON_ERROR);
        $time = CarbonImmutable::parse($data['captured_at']);
        $out = array_replace($empty, ['configured' => true, 'updated_at' => $time->toIso8601String(), 'stale' => $time->lessThan(now()->subMinutes(3))]);
        $target = isset($filters['user']) ? User::query()->find($filters['user']) : null;
        $own = $target && $viewer && $target->id === $viewer->id;
        if (in_array($mode, ['bedwars', 'gemrush'], true)) {
            $all = collect($data['players'] ?? []);
            $out['summary'] = $mode === 'gemrush' ? ['players' => $all->count(), 'wins' => $all->sum('wins'), 'kills' => $all->sum('kills'), 'online' => $data['online'] ?? 0] : ['players' => $all->count(), 'beds' => $all->sum('beds'), 'final_kills' => $all->sum('final_kills'), 'arenas' => count($data['arenas'] ?? []), 'online' => $data['online'] ?? 0];
            $metric = $filters['metric'] ?? 'wins';
            $players = $all->sort(fn ($a, $b) => ($b[$metric] <=> $a[$metric]) ?: strcasecmp($a['name'], $b['name']))->values();
            $out['arenas'] = $data['arenas'] ?? [];
            $personal = $target ? $all->first(fn ($p) => $this->belongs($p, $target)) : null;
        } else {
            $table = $filters['table'] ?? 'current';
            $isRanked = fn ($player) => $player['best'] >= 0 && strcasecmp($player['name'], 'KingDewier') !== 0;
            $entries = collect($data['tables'][$table] ?? []);
            $present = $entries->pluck('map')->unique()->all();
            $playable = ['16x1', '21x2', '38x3', '51x5', '64x6', '83x7', 'inclined-short-up', 'inclined-normal-up', 'parkour-1', 'parkour-2', 'parkour-3', 'parkour-4', 'parkour-5', 'parkour-6', 'inf'];
            $keys = $table === 'current' ? array_unique(array_merge($playable, $present)) : $present;
            $catalog = array_replace(self::FASTBRIDGE_MAPS, array_combine($keys, array_map(fn ($key) => self::FASTBRIDGE_MAPS[$key] ?? $key, $keys)));
            $out['distances'] = collect($catalog)->filter(fn ($label, $key) => in_array((string) $key, array_map('strval', $keys), true))
                ->map(fn ($label, $key) => ['key' => (string) $key, 'label' => $label, 'records' => $entries->where('map', (string) $key)->filter($isRanked)->count()])->values()->all();
            $map = $filters['distance'] ?? collect($out['distances'])->first(fn ($d) => $d['records'] > 0)['key'] ?? '16x1';
            $out['distance'] = $map;
            $all = $entries->where('map', $map)->values();
            $records = $all->filter($isRanked);
            $out['summary'] = ['players' => $all->count(), 'records' => $records->count(), 'attempts24' => $all->sum('attempts24'), 'finishes24' => $all->sum('finishes24'), 'online' => $data['online'] ?? 0];
            $players = $records->sort(fn ($a, $b) => ($map === 'inf' ? ($b['best'] <=> $a['best']) : ($a['best'] <=> $b['best'])) ?: strcasecmp($a['name'], $b['name']))->values();
            $out['tables'] = collect(['current' => 'Текущие трассы', 'previous' => 'Архив · предыдущий мир', 'plates' => 'Архив · Akina с плитами', 'islands' => 'Архив · Akina до плит', 'classic' => 'Архив · старые платформы'])->map(fn ($label, $key) => ['key' => $key, 'label' => $label, 'records' => collect($data['tables'][$key] ?? [])->filter($isRanked)->count()])->values()->all();
            $personal = $target ? $all->first(fn ($p) => $this->belongs($p, $target)) : null;
            if ($own) {
                $uuids = collect($data['tables'] ?? [])->flatten(1)->filter(fn ($p) => is_array($p) && $this->belongs($p, $target))->pluck('uuid')->unique()->all();
                if ($target->minecraft_uuid) {
                    $uuids[] = $target->minecraft_uuid;
                }
                $out['history'] = collect($data['history'] ?? [])->filter(fn ($h) => ($h['public'] ?? false) && in_array($h['uuid'], $uuids, true) && $h['map'] === $map)->sortByDesc('at')->take(20)->map(fn ($h) => array_diff_key($h, array_flip(['uuid', 'public'])))->values()->all();
            }
        }
        $out['personal'] = $personal ? array_diff_key($personal, ['uuid' => true]) : null;
        $page = (int) ($filters['page'] ?? 1);
        $out['meta'] = ['current_page' => $page, 'last_page' => max(1, (int) ceil($players->count() / 20)), 'total' => $players->count()];
        $slice = $players->slice(($page - 1) * 20, 20)->values();
        $users = User::query()->whereIn(DB::raw('lower(minecraft_username)'), $slice->pluck('name')->map(fn ($name) => mb_strtolower($name)))->get(['id', 'minecraft_username'])->keyBy(fn ($u) => mb_strtolower($u->minecraft_username));
        $out['players'] = $slice->map(function ($p, $i) use ($users, $page) {
            unset($p['uuid']);
            $p['user_id'] = $users->get(mb_strtolower($p['name']))?->id;
            $p['place'] = ($page - 1) * 20 + $i + 1;

            return $p;
        })->all();

        return $out;
    }

    private function buildffa(array $filters): array
    {
        $columns = MinecraftPlayerStats::MODES['buildffa'];
        $query = DB::table('minecraft_player_stats')->where('mode', 'buildffa')
            ->select('minecraft_username')->selectRaw('MAX(updated_at) AS updated_at')
            ->groupBy('minecraft_username');
        foreach ($columns as $column) {
            $query->selectRaw('MAX(CASE WHEN `key` = ? THEN value END) AS '.$column, [$column]);
        }
        $all = $query->get()->map(function ($row) use ($columns): array {
            $player = ['name' => $row->minecraft_username, 'updated_at' => $row->updated_at];
            foreach ($columns as $key) {
                $player[$key] = $row->$key === null ? null : (int) $row->$key;
            }

            return $player;
        })->filter(fn ($player) => $player['kills'] !== null)->values();
        $metric = $filters['metric'] ?? 'kills';
        $players = $all->sort(fn ($a, $b) => (($b[$metric] ?? -1) <=> ($a[$metric] ?? -1))
            ?: strcasecmp($a['name'], $b['name']))->values();
        $page = (int) ($filters['page'] ?? 1);
        $slice = $players->slice(($page - 1) * 20, 20)->values();
        $users = User::query()->whereIn(DB::raw('lower(minecraft_username)'), $slice->pluck('name'))
            ->get(['id', 'minecraft_username'])->keyBy(fn ($user) => mb_strtolower($user->minecraft_username));
        $target = isset($filters['user']) ? User::find($filters['user']) : null;
        $personal = $target?->minecraft_username ? $all->firstWhere('name', mb_strtolower($target->minecraft_username)) : null;
        if ($personal) {
            unset($personal['updated_at']);
            $personal['name'] = $target->minecraft_username;
        }
        $updated = $all->max('updated_at');
        $time = $updated ? CarbonImmutable::parse($updated) : null;

        return [
            'configured' => $all->isNotEmpty(),
            'updated_at' => $time?->toIso8601String(),
            'stale' => $time?->lessThan(now()->subMinutes(3)) ?? false,
            'summary' => [
                'players' => $all->count(), 'kills' => $all->sum('kills'), 'deaths' => $all->sum('deaths'),
                'assists' => $all->contains(fn ($p) => $p['assists'] !== null) ? $all->sum('assists') : null,
            ],
            'players' => $slice->map(function ($p, $i) use ($users, $page): array {
                unset($p['updated_at']);
                $user = $users->get($p['name']);
                $p['name'] = $user?->minecraft_username ?? $p['name'];
                $p['user_id'] = $user?->id;
                $p['place'] = ($page - 1) * 20 + $i + 1;

                return $p;
            })->all(),
            'personal' => $personal, 'arenas' => [], 'history' => [], 'tables' => [],
            'meta' => ['current_page' => $page, 'last_page' => max(1, (int) ceil($players->count() / 20)), 'total' => $players->count()],
        ];
    }

    private function belongs(array $player, User $user): bool
    {
        return ($user->minecraft_uuid && strcasecmp($player['uuid'], $user->minecraft_uuid) === 0)
            || ($user->minecraft_username && strcasecmp($player['name'], $user->minecraft_username) === 0);
    }
}
