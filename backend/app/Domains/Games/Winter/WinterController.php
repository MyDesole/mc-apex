<?php

namespace App\Domains\Games\Winter;

use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;

class WinterController
{
    public function show(Request $request, WinterClimb $game): JsonResponse
    {
        // Sanctum's optional guard also recognizes a session for this public endpoint.
        return response()->json($game->board(auth('sanctum')->user()));
    }

    public function start(Request $request, WinterClimb $game): JsonResponse
    {
        abort_unless($game->enabled(), 404);

        return response()->json($game->start($request->user()));
    }

    public function buyLife(Request $request, WinterClimb $game): JsonResponse
    {
        abort_unless($game->enabled(), 404);
        $data = $request->validate(['purchase_id' => 'required|uuid', 'expected_price' => 'required|integer|min:1']);
        $data['expected_price'] = (int) $data['expected_price'];

        return response()->json($game->buyLife($request->user(), $data));
    }

    public function buyUpgrade(Request $request, WinterClimb $game): JsonResponse
    {
        abort_unless($game->enabled(), 404);
        $data = $request->validate([
            'purchase_id' => 'required|uuid',
            'upgrade' => ['required', Rule::in(array_keys(config('winter.upgrades')))],
            'expected_level' => 'required|integer|min:0|max:3',
        ]);
        $data['expected_level'] = (int) $data['expected_level'];

        return response()->json($game->buyUpgrade($request->user(), $data));
    }

    public function sync(Request $request, WinterClimb $game): JsonResponse
    {
        abort_unless($game->enabled(), 404);
        $data = $request->validate([
            'run_id' => 'required|uuid', 'sequence' => 'required|integer|min:1',
            'inputs' => 'required|array|min:1|max:240', 'inputs.*' => 'required|array|size:2',
            'inputs.*.0' => 'required|integer|between:0,31', 'inputs.*.1' => 'required|integer|between:1,240',
        ]);
        // Validation accepts numeric strings; the engine and sequence comparison use integers.
        $data['sequence'] = (int) $data['sequence'];
        $data['inputs'] = array_map(fn ($pair) => array_map('intval', $pair), $data['inputs']);

        return response()->json($game->sync($request->user(), $data));
    }
}
