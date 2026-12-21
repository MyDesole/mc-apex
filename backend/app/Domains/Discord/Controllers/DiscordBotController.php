<?php

namespace App\Domains\Discord\Controllers;

use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Discord\Services\DiscordLinks;
use App\Domains\Discord\Services\DiscordPlayerStats;
use App\Domains\Discord\Services\DiscordProfile;
use App\Domains\Discord\Services\DiscordResponse;
use App\Domains\Moderation\Services\ScreenshareService;
use App\Domains\Users\Models\User;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Validator;

final class DiscordBotController
{
    public function __construct(
        private readonly DiscordProfile $profiles,
        private readonly DiscordLinks $links,
    ) {}

    public function meta(): JsonResponse
    {
        $features = ['link', 'profile', 'tickets', 'staff', 'screenshare', 'stats'];
        if (config('services.discord.punishments_enabled')) {
            $features[] = 'punish';
        }

        return response()->json(['contract' => 1, 'features' => $features]);
    }

    public function events(Request $request, DiscordEvents $events): JsonResponse
    {
        $data = $request->validate([
            'after' => ['sometimes', 'integer', 'min:0'],
            'limit' => ['sometimes', 'integer', 'between:1,500'],
        ]);

        app(ScreenshareService::class)->purge();

        return response()->json($events->after((int) ($data['after'] ?? 0), (int) ($data['limit'] ?? 100)));
    }

    public function user(string $discordId): JsonResponse
    {
        Validator::validate(['id' => $discordId], ['id' => ['required', DiscordLinks::ID_PATTERN]]);
        $user = User::query()->with(['clanMember.clan', 'aspectPvp', 'aspectBedwars', 'customStaffRoles'])->where('discord_id', $discordId)->first();

        return response()->json($user ? ['linked' => true, 'user' => $this->profiles->user($user)] : ['linked' => false]);
    }

    public function users(Request $request): JsonResponse
    {
        $data = $request->validate([
            'after_id' => ['sometimes', 'integer', 'min:0'],
            'limit' => ['sometimes', 'integer', 'between:1,500'],
        ]);
        $limit = (int) ($data['limit'] ?? 500);
        $rows = User::query()->with(['clanMember.clan', 'aspectPvp', 'aspectBedwars', 'customStaffRoles'])->whereNotNull('discord_id')
            ->where('id', '>', $data['after_id'] ?? 0)->orderBy('id')->limit($limit + 1)->get();
        $page = $rows->take($limit);

        return response()->json([
            'users' => $page->map(fn (User $user): array => ['discord_id' => $user->discord_id, 'user' => $this->profiles->user($user)]),
            'next_after_id' => $rows->count() > $limit ? $page->last()->id : null,
        ]);
    }

    public function lookup(Request $request): JsonResponse
    {
        $user = $this->findPlayer($request);

        return response()->json($user ? $this->profiles->lookup($user) : ['found' => false]);
    }

    public function stats(Request $request, DiscordPlayerStats $stats): JsonResponse
    {
        $user = $this->findPlayer($request);

        return response()->json($user ? $stats->forUser($user) : ['found' => false])
            ->header('Cache-Control', 'private, no-store');
    }

    private function findPlayer(Request $request): ?User
    {
        $data = $request->validate([
            'q' => ['required_without:discord_id', 'prohibits:discord_id', 'string', 'max:64'],
            'discord_id' => ['required_without:q', 'prohibits:q', 'string', DiscordLinks::ID_PATTERN],
        ]);

        if (isset($data['discord_id'])) {
            return User::query()->where('discord_id', $data['discord_id'])->first();
        }

        $name = mb_strtolower($data['q']);

        return User::query()->whereRaw('LOWER(username) = ?', [$name])->first()
            ?? User::query()->whereRaw('LOWER(minecraft_username) = ?', [$name])->first();
    }

    public function issue(Request $request): JsonResponse
    {
        $data = $request->validate([
            'discord_id' => ['required', 'string', DiscordLinks::ID_PATTERN],
            'discord_username' => ['required', 'string', 'max:64'],
        ]);

        return $this->links->issue($data['discord_id'], $data['discord_username']);
    }

    public function unlink(Request $request, string $discordId): JsonResponse
    {
        $data = Validator::validate($request->only('actor_discord_id') + ['id' => $discordId], [
            'id' => ['required', DiscordLinks::ID_PATTERN],
            'actor_discord_id' => ['required', 'string', DiscordLinks::ID_PATTERN],
        ]);
        $users = User::query()->whereIn('discord_id', [$data['actor_discord_id'], $discordId])
            ->orderBy('id')->lockForUpdate()->get()->keyBy('discord_id');
        $actor = $users->get($data['actor_discord_id']);
        if (! $actor) {
            return DiscordResponse::error(403, 'not_linked', 'Аккаунт Discord не привязан к сайту.');
        }
        if ($actor->isBanned()) {
            return DiscordResponse::error(403, 'actor_banned', 'Действующий аккаунт заблокирован на сайте.');
        }
        if ($discordId !== $data['actor_discord_id'] && ! $actor->isAdmin()) {
            return DiscordResponse::error(403, 'forbidden', 'Отвязать чужой аккаунт может администратор.');
        }

        $user = $users->get($discordId);
        if (! $user) {
            return DiscordResponse::error(409, 'conflict', 'Этот Discord уже отвязан.');
        }

        $this->links->unlink($user, $actor, 'discord');

        return response()->json(['ok' => true]);
    }
}
