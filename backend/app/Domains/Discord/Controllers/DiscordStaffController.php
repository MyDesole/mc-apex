<?php

namespace App\Domains\Discord\Controllers;

use App\Domains\Discord\Services\DiscordLinks;
use App\Domains\Discord\Services\DiscordResponse;
use App\Domains\Users\Models\User;
use App\Domains\Users\Services\StaffMembership;
use Illuminate\Http\Exceptions\HttpResponseException;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

final class DiscordStaffController
{
    public function __construct(private readonly StaffMembership $staff) {}

    public function index(Request $request): JsonResponse
    {
        if ($request->has('actor_discord_id')) {
            $data = $request->validate(['actor_discord_id' => ['required', 'string', DiscordLinks::ID_PATTERN]]);
            $this->actor($data['actor_discord_id']);
        }

        return response()->json(['members' => $this->staff->members()]);
    }

    public function store(Request $request): JsonResponse
    {
        $data = $this->validateTarget($request);

        return response()->json($this->staff->add($this->actor($data['actor_discord_id']), $this->target($data), 'discord'));
    }

    public function remove(Request $request): JsonResponse
    {
        $data = $this->validateTarget($request, ['reason' => ['required', 'string', 'max:1000']]);

        return response()->json($this->staff->remove(
            $this->actor($data['actor_discord_id']), $this->target($data), 'discord', $data['reason'],
        ));
    }

    private function validateTarget(Request $request, array $extraRules = []): array
    {
        return $request->validate([
            'actor_discord_id' => ['required', 'string', DiscordLinks::ID_PATTERN],
            'target' => ['required_without:target_discord_id', 'prohibits:target_discord_id', 'string', 'max:64'],
            'target_discord_id' => ['required_without:target', 'prohibits:target', 'string', DiscordLinks::ID_PATTERN],
        ] + $extraRules);
    }

    private function actor(string $discordId): User
    {
        $user = User::query()->where('discord_id', $discordId)->first();

        if (! $user) {
            throw new HttpResponseException(DiscordResponse::error(403, 'not_linked', 'Аккаунт Discord не привязан к сайту.'));
        }
        abort_unless($user->role === 'admin' && ! $user->isBanned(), 403);

        return $user;
    }

    private function target(array $data): User
    {
        if (isset($data['target_discord_id'])) {
            return User::query()->where('discord_id', $data['target_discord_id'])->firstOrFail();
        }

        $name = mb_strtolower($data['target']);

        return User::query()->whereRaw('LOWER(username) = ?', [$name])->first()
            ?? User::query()->whereRaw('LOWER(minecraft_username) = ?', [$name])->firstOrFail();
    }
}
