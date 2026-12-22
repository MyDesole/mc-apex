<?php

namespace App\Domains\Players\Controllers\Api;

use App\Domains\Players\Services\LuckWheelService;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

final class LuckWheelController extends Controller
{
    public function show(Request $request, LuckWheelService $wheel): JsonResponse
    {
        return response()->json($wheel->state($request->user()));
    }

    public function spin(Request $request, LuckWheelService $wheel): JsonResponse
    {
        $data = $request->validate(['request_id' => ['required', 'uuid:4']]);

        return response()->json($wheel->spin($request->user(), strtolower($data['request_id'])));
    }
}
