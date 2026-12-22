<?php

namespace App\Domains\Minecraft\Controllers;

use App\Domains\Minecraft\Services\MinecraftPlayerStats;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

final class MinecraftStatsController
{
    public function store(Request $request, MinecraftPlayerStats $stats): JsonResponse
    {
        $request->validate(['mode' => ['required', 'string']]);
        $mode = $request->input('mode');
        if (! array_key_exists($mode, MinecraftPlayerStats::MODES)) {
            return response()->json(['error' => ['code' => 'unknown_mode', 'message' => 'Неизвестный режим.']], 422);
        }
        $keys = MinecraftPlayerStats::MODES[$mode];
        $data = $request->validate([
            'mode' => ['required', 'string'],
            'players' => ['required', 'array', 'list', 'min:1', 'max:200'],
            'players.*' => ['required', 'array:minecraft_username,stats'],
            'players.*.minecraft_username' => ['required', 'string', 'regex:/\A[A-Za-z0-9_]{3,16}\z/'],
            'players.*.stats' => ['required', 'array:'.implode(',', $keys), 'min:1'],
            'players.*.stats.*' => ['required', 'integer:strict', 'min:0', 'max:9223372036854775807'],
        ]);

        return response()->json(['saved' => $stats->store($mode, $data['players'])]);
    }
}
