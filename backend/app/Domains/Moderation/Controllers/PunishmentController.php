<?php

namespace App\Domains\Moderation\Controllers;

use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Discord\Services\DiscordLinks;
use App\Domains\Moderation\Models\Punishment;
use App\Domains\Moderation\Services\PunishmentException;
use App\Domains\Moderation\Services\PunishmentService;
use App\Domains\Moderation\Services\ScreenshareService;
use App\Domains\Moderation\Services\StaffWarnings;
use App\Domains\Users\Models\User;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Carbon;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Illuminate\Validation\Rule;

final class PunishmentController
{
    private const NAME = ['required', 'string', 'max:64'];

    private const REASON = ['required', 'string', 'max:1000'];

    public function __construct(private readonly PunishmentService $punishments) {}

    public function index(Request $request): JsonResponse
    {
        if ($request->routeIs('site.punishments.*')) {
            $this->actor($request, allowHelper: true);
        }

        $data = $request->validate([
            'player' => ['sometimes', ...self::NAME], 'issued_by' => ['sometimes', ...self::NAME],
            'since' => ['sometimes', 'date'], 'status' => ['sometimes', Rule::in(['active', 'expired', 'lifted'])],
            'type' => ['sometimes', Rule::in(Punishment::TYPES)],
            'after_id' => ['sometimes', 'integer', 'min:0'], 'limit' => ['sometimes', 'integer', 'between:1,500'],
        ]);
        $query = Punishment::where('id', '>', $data['after_id'] ?? 0);
        if (isset($data['player'])) {
            $query->where('target_id', $this->punishments->findPlayer($data['player'])->id);
        }
        if (isset($data['issued_by'])) {
            $query->where('issued_by_id', $this->punishments->findPlayer($data['issued_by'])->id);
        }
        if (isset($data['since'])) {
            $query->where('created_at', '>=', Carbon::parse($data['since'])->setTimezone(config('app.timezone')));
        }
        if (isset($data['status'])) {
            $data['status'] === 'active' ? $query->active() : $query->where('status', $data['status']);
        }
        if (isset($data['type'])) {
            $query->where('type', $data['type']);
        }

        return response()->json($this->punishments->page($query, (int) ($data['limit'] ?? 50)));
    }

    public function show(Punishment $punishment): JsonResponse
    {
        return response()->json(['punishment' => $this->punishments->present($punishment)]);
    }

    public function issue(Request $request): JsonResponse
    {
        $actor = $this->actor($request, allowHelper: true);
        $data = $request->validate($this->issueRules() + [
            'target' => ['required_without:target_discord_id', 'prohibits:target_discord_id', 'string', 'max:64'],
            'target_discord_id' => ['required_without:target', 'string', DiscordLinks::ID_PATTERN],
        ]);

        $punishment = $this->punishments->issue($actor, $this->target($data), $this->source($request), $data);

        return response()->json(['punishment' => $this->punishments->present($punishment)], 201);
    }

    public function lift(Request $request, Punishment $punishment): JsonResponse
    {
        $actor = $this->actor($request, allowHelper: true);
        $data = $request->validate(['reason' => self::REASON]);

        return response()->json(['punishment' => $this->punishments->present(
            $this->punishments->lift($actor, $punishment, $this->source($request), $data['reason'])
        )]);
    }

    public function liftBatch(Request $request): JsonResponse
    {
        $actor = $this->actor($request, adminOnly: true);
        $data = $request->validate([
            'issued_by' => self::NAME, 'since' => ['required', 'date'], 'reason' => self::REASON,
            'dry_run' => ['required', 'boolean'],
        ]);
        $issuer = $this->punishments->findPlayer($data['issued_by']);
        $query = Punishment::query()->active()->where('issued_by_id', $issuer->id)
            ->where('created_at', '>=', Carbon::parse($data['since'])->setTimezone(config('app.timezone')));
        if ($data['dry_run']) {
            return response()->json(['count' => (clone $query)->count(), 'punishments' => $this->punishments->page($query)['punishments']]);
        }

        $count = 0;
        $query->reorder('target_id')->orderBy('id')->get()->each(function (Punishment $item) use ($actor, $data, &$count): void {
            try {
                $this->punishments->lift($actor, $item, 'discord', $data['reason']);
                $count++;
            } catch (PunishmentException $e) {
                if ($e->errorCode !== 'conflict') {
                    throw $e;
                }
            }
        });

        return response()->json(['count' => $count]);
    }

    public function batch(Request $request): JsonResponse
    {
        $actor = $this->actor($request);
        $data = $request->validate([
            'type' => ['required', 'in:ban'], 'target_user_ids' => ['required', 'array', 'list', 'between:1,50'],
            'target_user_ids.*' => ['required', 'integer', 'min:1', 'distinct'],
        ] + $this->issueRules());
        $group = (string) Str::uuid();
        $added = $skipped = [];
        $targets = User::whereIn('id', $data['target_user_ids'])->get()->keyBy('id');
        sort($data['target_user_ids'], SORT_NUMERIC);
        foreach ($data['target_user_ids'] as $id) {
            $target = $targets->get($id);
            try {
                if (! $target) {
                    throw new PunishmentException(404, 'not_found', 'Игрок не найден.');
                }
                $item = $this->punishments->issue($actor, $target, 'discord', $data + ['group_id' => $group]);
                $added[] = $this->punishments->present($item);
            } catch (PunishmentException $e) {
                $skipped[] = ['user_id' => (int) $id, 'code' => $e->errorCode];
            }
        }

        return response()->json(['group_id' => $group, 'punishments' => $added, 'skipped' => $skipped]);
    }

    public function active(Request $request): JsonResponse
    {
        $data = $request->validate(['minecraft_username' => self::NAME]);
        $target = User::where('minecraft_username', $data['minecraft_username'])->first();

        return response()->json(['punishments' => $target ? $this->punishments->page(
            Punishment::query()->active()->where('target_id', $target->id)
        )['punishments'] : []]);
    }

    public function commands(Request $request): JsonResponse
    {
        app(ScreenshareService::class)->purge();
        $data = $request->validate([
            'after' => ['sometimes', 'integer', 'min:0'], 'limit' => ['sometimes', 'integer', 'between:1,100'],
            'types' => ['sometimes', 'string', 'max:255'],
        ]);
        // An unacknowledged command remains eligible even when the caller sends a later cursor.
        $rows = DB::table('minecraft_commands')->whereNull('completed_at')
            ->when(isset($data['types']), fn ($query) => $query->whereIn('type', explode(',', $data['types'])))
            ->orderBy('id')->limit((int) ($data['limit'] ?? 50))->get();

        return response()->json(['commands' => $rows->map(fn (object $row) => [
            'id' => (int) $row->id, 'type' => $row->type,
            'data' => json_decode($row->data, true, flags: JSON_THROW_ON_ERROR),
        ])]);
    }

    public function commandResult(Request $request, int $command, DiscordEvents $events): JsonResponse
    {
        $data = $request->validate(['ok' => ['required', 'boolean'], 'details' => ['nullable', 'string', 'max:1000']]);
        DB::transaction(function () use ($command, $events, $data): void {
            $row = DB::table('minecraft_commands')->lockForUpdate()->find($command);
            if (! $row) {
                throw new PunishmentException(404, 'not_found', 'Команда не найдена.');
            }
            if ($row->completed_at !== null) {
                return;
            }

            if (str_starts_with($row->type, 'screenshare.')) {
                $data['details'] = $data['ok'] ? null : 'Команда проверки не выполнена.';
            }
            DB::table('minecraft_commands')->where('id', $command)->update([
                'completed_at' => now(), 'ok' => $data['ok'], 'details' => $data['details'] ?? null,
            ]);
            if (! $data['ok']) {
                $events->record($row->type === 'ranked.start' ? 'ranked.match.failed' : 'punishment.command_failed', [
                    'command_id' => $command, 'command_type' => $row->type, 'details' => $data['details'] ?? null,
                ]);
            }
        }, attempts: 3);

        return response()->json(['ok' => true]);
    }

    public function login(Request $request): JsonResponse
    {
        $data = $request->validate(['minecraft_username' => self::NAME, 'ip' => ['required', 'ip']]);
        $target = User::where('minecraft_username', $data['minecraft_username'])->first();
        if ($target) {
            $address = inet_pton($data['ip']);
            if (strlen($address) === 16 && str_starts_with($address, str_repeat("\0", 10)."\xff\xff")) {
                $address = substr($address, 12);
            }
            DB::table('minecraft_login_addresses')->upsert([[
                'user_id' => $target->id, 'address_digest' => hash_hmac('sha256', $address, (string) config('app.key')),
                'last_seen_at' => now(),
            ]], ['user_id', 'address_digest'], ['last_seen_at']);
        }

        return response()->json(['ok' => true]);
    }

    public function linkedAccounts(Request $request): JsonResponse
    {
        $this->actor($request);
        $data = $request->validate(['player' => self::NAME]);
        $player = $this->punishments->findPlayer($data['player']);
        $since = now()->subDays(90);
        $addresses = DB::table('minecraft_login_addresses')->select('address_digest')
            ->where('user_id', $player->id)->where('last_seen_at', '>=', $since);
        $rows = DB::table('minecraft_login_addresses')->select('user_id')
            ->selectRaw('count(*) as shared_addresses, max(last_seen_at) as last_seen_at')
            ->where('user_id', '!=', $player->id)->where('last_seen_at', '>=', $since)
            ->whereIn('address_digest', $addresses)->groupBy('user_id')
            ->orderByDesc('shared_addresses')->orderByDesc('last_seen_at')->orderBy('user_id')->limit(50)->get();
        $accounts = User::whereIn('id', $rows->pluck('user_id'))->get()->keyBy('id');

        return response()->json([
            'player' => ['user_id' => $player->id, 'username' => $player->username],
            'accounts' => $rows->filter(fn ($row) => $accounts->has($row->user_id))->values()->map(fn ($row) => [
                'user_id' => (int) $row->user_id, 'username' => $accounts[$row->user_id]->username,
                'minecraft_username' => $accounts[$row->user_id]->minecraft_username,
                'shared_addresses' => (int) $row->shared_addresses,
                'last_seen_at' => Carbon::parse($row->last_seen_at)->toIso8601ZuluString(),
                'banned' => $accounts[$row->user_id]->isBanned(),
            ]),
        ]);
    }

    public function warns(Request $request, StaffWarnings $warnings): JsonResponse
    {
        if ($request->has('actor_discord_id')) {
            $this->actor($request);
        }
        $data = $request->validate(['target' => self::NAME]);

        return response()->json($warnings->listing($this->punishments->findPlayer($data['target'])));
    }

    public function warn(Request $request, StaffWarnings $warnings): JsonResponse
    {
        $actor = $this->actor($request, adminOnly: true);
        $data = $request->validate([
            'target' => ['required_without:target_discord_id', 'prohibits:target_discord_id', 'string', 'max:64'],
            'target_discord_id' => ['required_without:target', 'string', DiscordLinks::ID_PATTERN],
            'reason' => self::REASON,
        ]);

        return response()->json($warnings->issue($actor, $this->target($data), $data['reason']), 201);
    }

    public function revokeWarn(Request $request, int $warn, StaffWarnings $warnings): JsonResponse
    {
        $actor = $this->actor($request, adminOnly: true);
        $data = $request->validate(['reason' => self::REASON]);

        return response()->json($warnings->revoke($actor, $warn, $data['reason']));
    }

    private function issueRules(): array
    {
        return [
            'type' => ['required', Rule::in(Punishment::TYPES)], 'reason' => self::REASON,
            'duration_seconds' => ['nullable', 'integer', 'min:1', 'max:2147483647'],
            'evidence_url' => ['nullable', 'string', 'url:http,https', 'max:2048'],
            'screenshare_id' => ['nullable', 'integer', 'min:1'],
        ];
    }

    private function target(array $data): User
    {
        if (isset($data['target_discord_id'])) {
            return User::where('discord_id', $data['target_discord_id'])->first()
                ?? throw new PunishmentException(404, 'not_found', 'Игрок не найден.');
        }

        return $this->punishments->findPlayer($data['target']);
    }

    private function actor(Request $request, bool $adminOnly = false, bool $allowHelper = false): ?User
    {
        $source = $this->source($request);
        if ($source === 'site') {
            $this->punishments->moderator($request->user(), $adminOnly, $allowHelper);

            return $request->user();
        }
        if ($source === 'game') {
            $data = $request->validate(['actor_minecraft_username' => self::NAME]);
            if ($data['actor_minecraft_username'] === 'CONSOLE') {
                return null;
            }
            $actor = User::where('minecraft_username', $data['actor_minecraft_username'])->first();
        } else {
            $data = $request->validate(['actor_discord_id' => ['required', 'string', DiscordLinks::ID_PATTERN]]);
            $actor = User::where('discord_id', $data['actor_discord_id'])->first();
        }
        if (! $actor) {
            throw new PunishmentException(403, 'not_linked', 'Аккаунт не привязан к сайту.');
        }

        $this->punishments->moderator($actor, $adminOnly, $allowHelper);

        return $actor;
    }

    private function source(Request $request): string
    {
        return match (true) {
            $request->routeIs('site.punishments.*') => 'site',
            $request->routeIs('game.punishments.*') => 'game',
            default => 'discord',
        };
    }
}
