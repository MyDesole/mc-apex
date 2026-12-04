<?php

namespace App\Domains\Games\Frontier;

use Carbon\CarbonImmutable;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

final class FrontierLaunchController
{
    private static function start(): CarbonImmutable
    {
        return CarbonImmutable::parse(config('frontier.start_date'), 'Europe/Moscow')->startOfDay();
    }

    public static function schedule(): array
    {
        $start = self::start();

        return [
            'starts_at' => $start->toIso8601String(),
            'ends_at' => $start->addDay()->toIso8601String(),
        ];
    }

    public function claim(Request $request): JsonResponse
    {
        $now = CarbonImmutable::now('Europe/Moscow');
        $start = self::start();
        $show = false;

        if ($now->greaterThanOrEqualTo($start) && $now->lessThan($start->addDay())) {
            $show = (bool) DB::table('frontier_launch_impressions')->insertOrIgnore([
                'user_id' => $request->user()->id,
                'shown_at' => now(),
            ]);
        }

        return response()->json(['show' => $show]);
    }
}
