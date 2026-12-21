<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Minecraft\Services\ClientCosmeticService;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Cache;

class ClientCosmeticController extends Controller
{
    public function __construct(private readonly ClientCosmeticService $cosmetics) {}

    public function index(Request $request): JsonResponse
    {
        return response()->json($this->cosmetics->catalog($request->user()));
    }

    public function purchase(Request $request): JsonResponse
    {
        $data = $request->validate(['slug' => ['required', 'string', 'max:64'], 'expected_price' => ['required', 'integer', 'min:1']]);

        return response()->json($this->cosmetics->purchase($request->user(), $data['slug'], $data['expected_price']));
    }

    public function equip(Request $request): JsonResponse
    {
        $data = $request->validate(['category' => ['required', 'in:wings,hat,aura,cape'], 'slug' => ['present', 'nullable', 'string', 'max:64']]);

        return response()->json($this->cosmetics->equip($request->user(), $data['category'], $data['slug']));
    }

    public function heartbeat(Request $request): JsonResponse
    {
        abort_unless(preg_match('/^[a-zA-Z0-9_]{3,16}$/', $request->user()->minecraft_username ?? ''), 422, 'Привяжите Minecraft-ник на сайте');
        Cache::put('client:active:'.$request->user()->id, true, now()->addSeconds(90));

        return response()->json(['active' => true]);
    }

    public function players(Request $request): JsonResponse
    {
        $data = $request->validate(['nicks' => ['required', 'array', 'max:80'], 'nicks.*' => ['required', 'string', 'regex:/^[a-zA-Z0-9_]{3,16}$/']]);

        return response()->json(['players' => $this->cosmetics->players(array_values(array_unique($data['nicks'])))]);
    }
}
