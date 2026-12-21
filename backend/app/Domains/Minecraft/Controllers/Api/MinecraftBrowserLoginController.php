<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Minecraft\Services\MinecraftBrowserLogin;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

final class MinecraftBrowserLoginController
{
    public function __construct(private readonly MinecraftBrowserLogin $login) {}

    public function start(Request $request): JsonResponse
    {
        $data = $request->validate([
            'nickname' => ['required', 'string', 'regex:/^[A-Za-z0-9_]{3,16}$/'],
            'uuid' => ['required', 'uuid'],
            'ip' => ['required', 'ip'],
        ]);

        return $this->json($this->login->start($data['nickname'], $data['uuid'], $data['ip']));
    }

    public function poll(Request $request): JsonResponse
    {
        $data = $request->validate(['poll_token' => ['required', 'string', 'regex:/^[a-f0-9]{64}$/']]);

        return $this->json($this->login->poll($data['poll_token'], $request->routeIs('minecraft.browser.cancel')));
    }

    public function inspect(Request $request): JsonResponse
    {
        return $this->json($this->login->inspect($request->user(), $this->token($request)));
    }

    public function approve(Request $request): JsonResponse
    {
        $token = $this->token($request);
        $data = $request->validate(['code' => ['required', 'string', 'regex:/^[0-9]{6}$/']]);

        return $this->json($this->login->approve($request->user(), $token, $data['code']));
    }

    private function token(Request $request): string
    {
        return $request->validate(['token' => ['required', 'string', 'regex:/^[a-f0-9]{64}$/']])['token'];
    }

    private function json(array $data): JsonResponse
    {
        return response()->json($data, headers: ['Cache-Control' => 'no-store']);
    }
}
