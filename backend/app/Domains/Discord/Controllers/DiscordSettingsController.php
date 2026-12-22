<?php

namespace App\Domains\Discord\Controllers;

use App\Domains\Discord\Services\DiscordLinks;
use App\Domains\Discord\Services\DiscordResponse;
use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Users\Models\User;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

final class DiscordSettingsController
{
    public function __construct(private readonly DiscordLinks $links) {}

    public function show(Request $request): JsonResponse
    {
        $user = $request->user();

        return response()->json([
            'linked' => $user->discord_id !== null,
            'discord_username' => $user->discord_username,
            'linked_at' => $user->discord_linked_at?->toIso8601ZuluString(),
            'relink_at' => $user->discord_relink_at?->isFuture() ? $user->discord_relink_at->toIso8601ZuluString() : null,
        ]);
    }

    public function redeem(Request $request): JsonResponse
    {
        $request->merge(['code' => is_string($request->input('code')) ? Str::upper(trim($request->input('code'))) : null]);
        $data = $request->validate(['code' => ['required', 'string', DiscordLinks::CODE_PATTERN]]);

        return $this->links->redeem($request->user(), $data['code']);
    }

    public function unlink(Request $request): JsonResponse
    {
        $account = $request->user();

        return DB::transaction(function () use ($account): JsonResponse {
            $user = User::query()->lockForUpdate()->findOrFail($account->id);
            if ($user->discord_id === null) {
                return DiscordResponse::error(409, 'conflict', 'Discord уже отвязан.');
            }

            $this->links->unlink($user, $user, 'site');

            return response()->json(['ok' => true]);
        }, attempts: 3);
    }

    public function resetCooldown(Request $request, User $user): JsonResponse
    {
        $actor = $request->user();
        abort_unless($actor->isAdmin(), 403);

        DB::transaction(function () use ($actor, $user): void {
            $target = User::query()->lockForUpdate()->findOrFail($user->id);
            $target->forceFill(['discord_relink_at' => null, 'discord_previous_id' => null])->save();
            ModerationLog::record($actor, 'user.discord_cooldown_reset', $target->id, ['source' => 'site']);
        }, attempts: 3);

        return response()->json(['ok' => true]);
    }
}
