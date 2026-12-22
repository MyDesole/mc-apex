<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Clan\Models\Clan;
use App\Domains\Clan\Models\ClanWar;
use App\Domains\Clan\Models\ClanWarParticipant;
use App\Domains\Clan\Services\ClanWarEligibility;
use App\Domains\Clan\Services\ClanWarService;
use App\Domains\Core\Models\SiteSetting;
use App\Domains\Users\Models\User;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

/**
 * Клановые войны для игрового сервера: лидер видит принятые войны своего
 * клана, а итог матча уходит в ту же ClanWar, что и результат с сайта.
 */
class MinecraftClanWarController extends Controller
{
    public function __construct(private readonly ClanWarService $wars) {}

    /** Принятые войны клана, в котором ник - лидер или офицер. */
    public function index(Request $request): JsonResponse
    {
        $data = $request->validate([
            'leader' => ['required_without:player', 'string', 'max:32'],
            'player' => ['required_without:leader', 'string', 'max:32'],
            'war' => ['sometimes', 'integer', 'min:1'],
        ]);

        $readyOverrides = (array) SiteSetting::get('minecraft_clan_war_ready_overrides', []);

        $query = ClanWar::query()->where('status', 'accepted')
            ->with(['challenger.leader', 'opponent.leader', 'challenger.members.user', 'opponent.members.user'])
            ->orderBy('scheduled_at');
        $operator = $request->boolean('all');
        $participation = isset($data['player']);
        $user = $operator ? null : User::query()->whereRaw('LOWER(minecraft_username) = ?', [
            strtolower($data['player'] ?? $data['leader']),
        ])->first();
        $member = $user?->clanMember;
        if (! $operator && (! $user || (! $participation && ! in_array($member?->role, ['leader', 'officer'], true)))) {
            return response()->json(['wars' => []]);
        }

        $admissions = $participation || $operator ? $this->loadAdmissions() : [];
        if (! $operator) {
            $guestWars = array_keys(array_filter($admissions, fn (array $map) => isset($map[$user->id])));
            $query->where(function ($query) use ($member, $guestWars) {
                $query->whereIn('id', $guestWars);
                if ($member) {
                    $query->orWhere('challenger_clan_id', $member->clan_id)->orWhere('opponent_clan_id', $member->clan_id);
                }
            });
        }

        $wars = $query->when(isset($data['war']), fn ($query) => $query->whereKey($data['war']))
            ->limit($operator ? 20 : 10)->get()->map(function (ClanWar $war) use ($member, $user, $operator, $readyOverrides, $admissions) {
                $roster = array_filter($admissions[$war->id] ?? [], fn (array $entry) => ! in_array($entry['member_clan_id'], [$war->challenger_clan_id, $war->opponent_clan_id], true)
                    || $entry['member_clan_id'] === $entry['clan_id']);
                $clanId = $member?->clan_id;
                if (! in_array($clanId, [$war->challenger_clan_id, $war->opponent_clan_id], true)) {
                    $clanId = $roster[$user?->id]['clan_id'] ?? null;
                }
                $overrides = (array) ($readyOverrides[$war->id] ?? []);

                return [
                    'id' => $war->id,
                    'scheduled_at' => $war->scheduled_at?->toIso8601String(),
                    'my_side' => $operator || $war->challenger_clan_id === $clanId ? 'challenger' : 'opponent',
                    'challenger' => $this->clan($war->challenger, $overrides, $roster),
                    'opponent' => $this->clan($war->opponent, $overrides, $roster),
                ];
            });

        return response()->json(['wars' => $wars->all()]);
    }

    public function admissions(Request $request, int $id): JsonResponse
    {
        $data = $request->validate([
            'action' => ['required', 'in:allow,revoke,list'],
            'player' => ['required_unless:action,list', 'regex:/^[A-Za-z0-9_]{3,16}$/D'],
            'side' => ['required_if:action,allow', 'in:red,blue'],
            'actor' => ['required', 'string', 'max:32'],
        ]);

        return DB::transaction(function () use ($data, $id): JsonResponse {
            $war = ClanWar::query()->lockForUpdate()->findOrFail($id);
            abort_unless($war->status === 'accepted', 422, 'Админский допуск доступен только для принятой КВ.');
            $key = $this->admissionsKey($id);
            $entries = (array) SiteSetting::get($key, []);
            if ($data['action'] !== 'list') {
                $player = User::query()->whereRaw('LOWER(minecraft_username) = ?', [strtolower($data['player'])])->first();
                abort_unless($player, 422, 'Этот Minecraft-ник ещё не привязан к аккаунту на сайте.');
                if ($data['action'] === 'revoke') {
                    unset($entries[$player->id]);
                } else {
                    $clan = $data['side'] === 'red' ? $war->challenger : $war->opponent;
                    $rivalId = $data['side'] === 'red' ? $war->opponent_clan_id : $war->challenger_clan_id;
                    abort_if($clan->frozen_at, 422, 'Этот клан заморожен.');
                    abort_if($player->clanMember?->clan_id === $rivalId, 422, 'Игрок состоит в клане соперника.');
                    abort_if(! isset($entries[$player->id]) && count($entries) >= 100, 422, 'Список допусков заполнен.');
                    $entries[$player->id] = ['clan_id' => $clan->id, 'actor' => $data['actor']];
                }
                if ($entries === []) {
                    SiteSetting::query()->where('key', $key)->delete();
                } else {
                    SiteSetting::set($key, $entries, 'json', 'clan_war_admissions');
                }
            }

            $entries = array_map(fn (array $entry) => [
                ...$entry,
                'team' => $entry['clan_id'] === $war->challenger_clan_id ? $war->challenger->tag : $war->opponent->tag,
            ], $this->namedAdmissions($entries));

            return response()->json(['admissions' => array_values($entries)]);
        });
    }

    private function admissionsKey(int $id): string
    {
        return 'minecraft_clan_war_admissions_'.$id;
    }

    private function loadAdmissions(): array
    {
        return SiteSetting::query()->where('group', 'clan_war_admissions')->get()->mapWithKeys(fn (SiteSetting $row) => [
            (int) substr($row->key, strrpos($row->key, '_') + 1) => $this->namedAdmissions((array) json_decode($row->value, true)),
        ])->all();
    }

    private function namedAdmissions(array $entries): array
    {
        $players = User::query()->whereIn('id', array_keys($entries))
            ->with('clanMember')->get(['id', 'minecraft_username'])->keyBy('id');
        $result = [];
        foreach ($entries as $id => $entry) {
            $player = $players->get($id);
            if ($player?->minecraft_username) {
                $result[$id] = [...$entry, 'player' => $player->minecraft_username, 'member_clan_id' => $player->clanMember?->clan_id];
            }
        }

        return $result;
    }

    /** Итог войны: счёт по матчам, режим и список матчей в заметки. */
    public function result(Request $request, int $id): JsonResponse
    {
        $data = $request->validate([
            'challenger_score' => ['required', 'integer', 'min:0', 'max:100'],
            'opponent_score' => ['required', 'integer', 'min:0', 'max:100'],
            'mode' => ['nullable', 'string', 'max:32'],
            'games' => ['nullable', 'array', 'max:100'],
            'games.*.name' => ['required', 'string', 'max:64'],
            'games.*.winner' => ['required', 'in:challenger,opponent,none'],
            'roster' => ['sometimes', 'array:challenger,opponent'],
            'roster.challenger' => ['required_with:roster', 'array', 'min:1', 'max:50'],
            'roster.opponent' => ['required_with:roster', 'array', 'min:1', 'max:50'],
            'roster.*.*' => ['required', 'string', 'regex:/^[A-Za-z0-9_]{3,16}$/D', 'distinct:ignore_case'],
            'wins_to_finish' => ['required_with:roster', 'integer', 'min:1', 'max:10'],
            'finish' => ['required_with:roster', 'in:target,forfeit'],
            'player_stats' => ['sometimes', 'array', 'list', 'max:100'],
            'player_stats.*' => ['required', 'array:minecraft_username,kills,mvps'],
            'player_stats.*.minecraft_username' => ['required', 'string', 'regex:/^[A-Za-z0-9_]{3,16}$/D', 'distinct:ignore_case'],
            'player_stats.*.kills' => ['required', 'integer:strict', 'min:0', 'max:1000000'],
            'player_stats.*.mvps' => ['required', 'integer:strict', 'min:0', 'max:100'],

        ]);

        return DB::transaction(function () use ($data, $id): JsonResponse {
            $war = ClanWar::query()->lockForUpdate()->findOrFail($id);
            if ($war->status === 'completed'
                && str_contains((string) $war->notes, $this->receipt($data))) {
                return $this->resultResponse($war);
            }
            abort_unless($war->status === 'accepted', 422, 'Война не в статусе принятой.');

            $lines = [sprintf('Итог на сервере (%s): %d : %d.', $data['mode'] ?? 'дуэли', $data['challenger_score'], $data['opponent_score'])];
            foreach ($data['games'] ?? [] as $i => $game) {
                $who = ['challenger' => 'вызвавший клан', 'opponent' => 'принявший клан', 'none' => 'ничья'][$game['winner']];
                $lines[] = sprintf('%d. %s — %s.', $i + 1, $game['name'], $who);
            }

            $leader = $war->challenger?->leader;
            abort_unless($leader, 422, 'У клана нет лидера.');
            if (isset($data['roster'])) {
                $this->recordSeriesRoster($war, $data);
                $lines[] = 'До '.$data['wins_to_finish'].' побед. '.($data['finish'] === 'forfeit' ? 'Техническая победа.' : 'Серия сыграна.');
            }

            if (isset($data['player_stats'])) {
                $this->recordPersonalStats($war, $data['player_stats']);
            }

            $lines[] = $this->receipt($data);

            $completed = $this->wars->complete($leader, $war, [
                'challenger_score' => $data['challenger_score'],
                'opponent_score' => $data['opponent_score'],
                'notes' => trim(($war->notes ? $war->notes.'

' : '').implode('
', $lines)),
            ]);
            SiteSetting::query()->where('key', $this->admissionsKey($id))->delete();

            return $this->resultResponse($completed);
        });
    }

    private function recordPersonalStats(ClanWar $war, array $players): void
    {
        $admissions = $this->namedAdmissions((array) SiteSetting::get($this->admissionsKey($war->id), []));
        foreach ($players as $player) {
            $user = User::query()->whereRaw('LOWER(minecraft_username) = ?', [strtolower($player['minecraft_username'])])->first();
            abort_unless($user, 422, 'Участник статистики КВ не найден.');
            $existing = $war->participants()->where('user_id', $user->id)->first();
            $clanId = $existing?->clan_id ?? ($admissions[$user->id]['clan_id'] ?? $user->clanMember?->clan_id);
            abort_unless(in_array($clanId, [$war->challenger_clan_id, $war->opponent_clan_id], true), 422, 'Игрок не участник этой КВ.');
            $war->participants()->updateOrCreate(
                ['user_id' => $user->id],
                ['clan_id' => $clanId, 'is_guest' => $user->clanMember?->clan_id !== $clanId],
            );
        }
        DB::table('clan_wars')->where('id', $war->id)->update([
            'player_stats' => json_encode($players, JSON_THROW_ON_ERROR),
        ]);
    }

    private function resultResponse(ClanWar $war): JsonResponse
    {
        return response()->json([
            'ok' => true,
            'war' => ['id' => $war->id, 'status' => $war->status, 'outcome' => $war->outcome],
        ]);
    }

    private function receipt(array $data): string
    {
        return 'Отчёт APEX #'.hash('sha256', json_encode($data, JSON_THROW_ON_ERROR));
    }

    private function recordSeriesRoster(ClanWar $war, array $data): void
    {
        $target = $data['wins_to_finish'];
        $series = $data['games'] ?? [];
        $wins = array_count_values(array_column($series, 'winner'));
        $scoreA = $data['challenger_score'];
        $scoreB = $data['opponent_score'];
        abort_unless(($data['mode'] ?? null) === 'bedwars' && count($data['roster']['challenger']) === count($data['roster']['opponent'])
            && max($scoreA, $scoreB) === $target && min($scoreA, $scoreB) < $target, 422, 'Некорректный счёт серии.');
        abort_unless($data['finish'] === 'forfeit'
            ? (($wins['challenger'] ?? 0) <= $scoreA && ($wins['opponent'] ?? 0) <= $scoreB
                && ($scoreA === $target ? ($wins['opponent'] ?? 0) === $scoreB : ($wins['challenger'] ?? 0) === $scoreA))
            : (($wins['challenger'] ?? 0) === $scoreA && ($wins['opponent'] ?? 0) === $scoreB),
            422, 'Счёт не совпадает с раундами.');

        $rosterIds = [];
        $admissions = $this->namedAdmissions((array) SiteSetting::get($this->admissionsKey($war->id), []));
        foreach (['challenger' => $war->challenger, 'opponent' => $war->opponent] as $side => $clan) {
            $members = $clan->members()->with('user:id,minecraft_username')->get()
                ->filter(fn ($member) => $member->user?->minecraft_username)
                ->keyBy(fn ($member) => strtolower($member->user->minecraft_username));
            $rival = $side === 'challenger' ? $war->opponent_clan_id : $war->challenger_clan_id;
            $guests = collect($admissions)->filter(fn ($entry) => $entry['clan_id'] === $clan->id
                && $entry['member_clan_id'] !== $rival)->mapWithKeys(fn ($entry, $id) => [strtolower($entry['player']) => $id]);
            foreach (array_map('strtolower', $data['roster'][$side]) as $nick) {
                $id = $members->get($nick)?->user_id ?? $guests->get($nick);
                abort_unless($id, 422, 'Игрок больше не числится в составе КВ.');
                $rosterIds[] = $id;
                ClanWarParticipant::updateOrCreate(
                    ['clan_war_id' => $war->id, 'user_id' => $id],
                    ['clan_id' => $clan->id, 'is_guest' => ! $members->has($nick)],
                );
            }
        }
        $war->participants()->whereNotIn('user_id', $rosterIds)->delete();
    }

    private function clan(?Clan $clan, array $readyOverrideIds, array $admissions): ?array
    {
        if (! $clan) {
            return null;
        }

        $members = $clan->members;
        ClanWarEligibility::annotate($members, (bool) $clan->frozen_at);
        $approved = $clan->frozen_at ? collect() : collect($admissions)->filter(fn ($entry) => $entry['clan_id'] === $clan->id);
        $guestNicks = $approved->filter(fn ($entry) => $entry['member_clan_id'] !== $clan->id)->pluck('player');
        $nicks = $members->pluck('user.minecraft_username')->filter()->values();
        $eligible = $members->filter(fn ($member) => $member->war_eligibility['can_join']
                || (! $clan->frozen_at && (in_array((int) $member->user_id, $readyOverrideIds, true) || $approved->has($member->user_id))))
            ->pluck('user.minecraft_username')->filter()->values()->all();

        return [
            'id' => $clan->id,
            'name' => $clan->name,
            'tag' => $clan->tag,
            'leader' => $clan->leader?->minecraft_username,
            'members' => $nicks->all(),
            'eligible_members' => array_values(array_unique([...$eligible, ...$guestNicks])),
            'guests' => $guestNicks->values()->all(),
            'approved' => $approved->pluck('player')->values()->all(),
        ];
    }
}
