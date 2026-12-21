<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Minecraft\Services\MinecraftLinkService;
use App\Http\Controllers\Controller;
use Illuminate\Http\Client\ConnectionException;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Http;

class LauncherAccountController extends Controller
{
    public function config(): JsonResponse
    {
        $id = (string) config('services.microsoft.client_id');

        return response()->json(['client_id' => preg_match('/^[a-f0-9-]{36}$/i', $id) ? $id : null]);
    }

    public function linkNickname(Request $request, MinecraftLinkService $links): JsonResponse
    {
        $data = $request->validate(['nickname' => ['required', 'string', 'max:16'], 'expected_user_id' => ['required', 'integer']]);
        abort_unless($data['expected_user_id'] === $request->user()->id, 403, 'Аккаунт APEX изменился');
        $user = $request->user();
        if ($user->minecraft_username !== $data['nickname']) {
            $user = $links->claimNickname($user, $data['nickname']);
        }

        return response()->json(['nickname' => $user->minecraft_username, 'user_id' => $user->id]);
    }

    public function linkMicrosoft(Request $request, MinecraftLinkService $links): JsonResponse
    {
        $data = $request->validate(['access_token' => ['required', 'string', 'min:20', 'max:4096'], 'expected_user_id' => ['required', 'integer']]);
        abort_unless($data['expected_user_id'] === $request->user()->id, 403, 'Аккаунт APEX изменился');
        try {
            $response = Http::acceptJson()->withToken($data['access_token'])->timeout(12)->get('https://api.minecraftservices.com/minecraft/profile');
        } catch (ConnectionException) {
            abort(503, 'Сервис Minecraft не ответил. Попробуйте позже.');
        }
        abort_unless($response->successful(), 422, 'Не удалось подтвердить лицензию Minecraft. Войдите в Microsoft заново.');
        $name = $response->json('name');
        $uuid = $response->json('id');
        abort_unless(is_string($name) && preg_match('/^[a-zA-Z0-9_]{3,16}$/', $name) && is_string($uuid) && preg_match('/^[a-f0-9]{32}$/i', $uuid), 422, 'У аккаунта нет профиля Minecraft Java');
        $user = $request->user();
        if ($user->minecraft_username !== $name) {
            $user = $links->claimNickname($user, $name);
        }

        return response()->json(['user_id' => $user->id, 'nickname' => $user->minecraft_username, 'uuid' => strtolower($uuid)]);
    }
}
