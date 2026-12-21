<?php

namespace App\Domains\Core\Services;

use App\Domains\Core\Models\SiteSetting;
use Illuminate\Support\Carbon;

class QuickActionsSettings
{
    public static function settings(): array
    {
        return array_replace([
            'quick_event_enabled' => (bool) config('winter.enabled') && now()->lt(Carbon::parse(config('winter.ends_at'), 'Europe/Moscow')),
            'quick_event_title' => 'Новогоднее восхождение',
            'quick_event_path' => '/winter',
            'quick_event_description' => 'Итоги 8 января · 1 000 ₽ за первое место',
        ], SiteSetting::group('quick_actions'));
    }

    public static function event(): ?array
    {
        $settings = self::settings();
        if (! $settings['quick_event_enabled']) {
            return null;
        }

        return [
            'title' => $settings['quick_event_title'],
            'path' => $settings['quick_event_path'],
            'description' => $settings['quick_event_description'],
        ];
    }
}
