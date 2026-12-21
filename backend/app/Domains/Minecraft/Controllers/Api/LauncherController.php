<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Friends\Models\Friendship;
use App\Domains\Minecraft\Models\MinecraftDuel;
use App\Domains\Users\Models\User;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

class LauncherController extends Controller
{
    public function preferences(Request $request): JsonResponse
    {
        $row = DB::table('launcher_preferences')->where('user_id', $request->user()->id)->first();

        return response()->json(['preferences' => $row ? json_decode($row->preferences, true) : null, 'updated_at' => $row?->updated_at]);
    }

    public function savePreferences(Request $request): JsonResponse
    {
        $data = $request->validate(['preferences' => ['required', 'array:hud,layout,appearance,profiles'], 'preferences.hud' => ['sometimes', 'array'], 'preferences.layout' => ['sometimes', 'array'], 'preferences.appearance' => ['sometimes', 'array'], 'preferences.profiles' => ['sometimes', 'array:duels,bedwars,gemrush']]);
        $encoded = json_encode($data['preferences'], JSON_THROW_ON_ERROR);
        abort_if(strlen($encoded) > 100000, 422, 'Настройки слишком большие');
        DB::table('launcher_preferences')->updateOrInsert(['user_id' => $request->user()->id], ['preferences' => $encoded, 'updated_at' => now()]);

        return response()->json(['saved' => true]);
    }

    public function invite(Request $request): JsonResponse
    {
        $data = $request->validate(['user_id' => ['required', 'integer', 'exists:users,id'], 'kind' => ['required', 'in:party,duel']]);
        $me = $request->user();
        $target = User::findOrFail($data['user_id']);
        abort_unless($target->id !== $me->id && Friendship::where('status', 'accepted')->where(fn ($q) => $q->where(fn ($q) => $q->where('user_id', $me->id)->where('friend_id', $target->id))->orWhere(fn ($q) => $q->where('user_id', $target->id)->where('friend_id', $me->id)))->exists(), 403, 'Приглашать можно только друзей');
        abort_unless(preg_match('/^[a-zA-Z0-9_]{3,16}$/', $me->minecraft_username ?? '') && preg_match('/^[a-zA-Z0-9_]{3,16}$/', $target->minecraft_username ?? ''), 422, 'Оба игрока должны привязать Minecraft-ник');
        $id = (string) Str::uuid();
        DB::transaction(function () use ($me, $target, $data, $id): void {
            DB::table('launcher_invites')->where('expires_at', '<=', now())->delete();
            DB::table('launcher_invites')->where('sender_id', $me->id)->where('recipient_id', $target->id)->delete();
            DB::table('launcher_invites')->insert(['id' => $id, 'sender_id' => $me->id, 'recipient_id' => $target->id, 'kind' => $data['kind'], 'expires_at' => now()->addSeconds(90), 'created_at' => now()]);
        });

        return response()->json(['id' => $id, 'target' => $target->minecraft_username]);
    }

    public function invites(Request $request): JsonResponse
    {
        return response()->json(['invites' => DB::table('launcher_invites')->join('users', 'users.id', '=', 'sender_id')->where('recipient_id', $request->user()->id)->where('expires_at', '>', now())->orderByDesc('launcher_invites.created_at')->limit(20)->get(['launcher_invites.id', 'kind', 'expires_at', 'users.username', 'users.minecraft_username'])]);
    }

    public function accept(Request $request, string $invite): JsonResponse
    {
        return DB::transaction(function () use ($request, $invite): JsonResponse {
            $row = DB::table('launcher_invites')->where('id', $invite)->where('recipient_id', $request->user()->id)->where('expires_at', '>', now())->lockForUpdate()->first();
            abort_unless($row, 404, 'Приглашение истекло');
            $sender = User::findOrFail($row->sender_id);
            DB::table('launcher_invites')->where('id', $invite)->delete();

            return response()->json(['kind' => $row->kind, 'nickname' => $sender->minecraft_username]);
        });
    }

    public function matches(Request $request): JsonResponse
    {
        $me = $request->user();

        return response()->json(['matches' => MinecraftDuel::query()->where(fn ($q) => $q->where('winner_user_id', $me->id)->orWhere('loser_user_id', $me->id))->orderByDesc('played_at')->limit(10)->get()->map(fn (MinecraftDuel $match) => ['id' => $match->id, 'kit' => $match->kit, 'won' => $match->winner_user_id === $me->id, 'opponent' => $match->winner_user_id === $me->id ? $match->loser_name : $match->winner_name, 'duration' => $match->duration_seconds, 'played_at' => $match->played_at?->toIso8601String()])]);
    }
}
