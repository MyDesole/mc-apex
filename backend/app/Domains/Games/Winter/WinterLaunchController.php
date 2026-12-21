<?php

namespace App\Domains\Games\Winter;

use Carbon\CarbonImmutable;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\Rule;

class WinterLaunchController
{
    public static function announcement(): ?array
    {
        $game = app(WinterClimb::class);
        if (! $game->open() || ! config('winter.announcement.enabled')) {
            return null;
        }

        return [
            'id' => config('winter.announcement.id'),
            'starts_at' => CarbonImmutable::parse(config('winter.announcement.starts_at'), 'Europe/Moscow')->toIso8601String(),
            'ends_at' => $game->endsAt()->toIso8601String(),
            'first_prize_rubles' => config('winter.announcement.first_prize_rubles'),
        ];
    }

    public function claim(Request $request): JsonResponse
    {
        $announcement = self::announcement();
        abort_unless($announcement, 404);
        $show = false;
        if (now()->gte(CarbonImmutable::parse($announcement['starts_at']))) {
            $query = DB::table('winter_launch_impressions')->where('user_id', $request->user()->id)->where('campaign', $announcement['id']);
            $show = ! $query->value('dismissed_at');
            DB::table('winter_launch_impressions')->insertOrIgnore([
                'user_id' => $request->user()->id,
                'campaign' => $announcement['id'],
                'shown_at' => now(),
            ]);
        }

        return response()->json(['show' => $show]);
    }

    public function dismiss(Request $request): JsonResponse
    {
        abort_unless(config('winter.enabled') && config('winter.announcement.enabled'), 404);
        $data = $request->validate(['campaign' => ['required', Rule::in([config('winter.announcement.id')])]]);
        DB::table('winter_launch_impressions')->insertOrIgnore([
            'user_id' => $request->user()->id, 'campaign' => $data['campaign'], 'shown_at' => now(),
        ]);
        DB::table('winter_launch_impressions')->where('user_id', $request->user()->id)->where('campaign', $data['campaign'])
            ->whereNull('dismissed_at')->update(['dismissed_at' => now()]);

        return response()->json(['dismissed' => true]);
    }
}
