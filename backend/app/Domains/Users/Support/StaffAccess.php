<?php

namespace App\Domains\Users\Support;

use App\Domains\Users\Models\User;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

final class StaffAccess
{
    // Null rules and routes not listed here are owner-only. Never delegate
    // account recovery, role changes, server shell or server file access.
    public const LABELS = [
        'dashboard' => 'Дашборд',
        'support' => 'Поддержка',
        'reports' => 'Жалобы',
        'log' => 'Журнал модерации',
        'appeals' => 'Апелляции',
        'verification' => 'Верификация',
        'referrals' => 'Рефералы',
        'forum' => 'Форум',
        'comments' => 'Комментарии',
        'events' => 'Клан-посты',
        'news' => 'Новости',
        'project' => 'Чейнджлог и роадмап',
        'tournaments' => 'Турниры',
        'clans' => 'Кланы',
        'testers' => 'Тир-тесты: заявки, история и чат',
        'tester-assign' => 'Тир-тесты: назначать тестера и возвращать в очередь',
        'tester-blocks' => 'Тестеры: управление блокировками',
        'tester-rates' => 'Тестеры: просмотр и изменение ставок',
        'tester-payouts' => 'Тестеры: просмотр и обработка выплат',
        'shop' => 'Каталог магазина',
        'achievements' => 'Каталог достижений',
    ];

    public static function enabled(): bool
    {
        return app()->environment('production') || (int) config('dot_inbox.owner_id') > 0;
    }

    public static function owner(?User $user): bool
    {
        return $user && self::enabled() && (int) $user->id === (int) config('dot_inbox.owner_id');
    }

    public static function permissions(User $user): array
    {
        return DB::table('staff_permissions')->where('user_id', $user->id)
            ->orderBy('permission')->pluck('permission')->all();
    }

    public static function allows(User $user, string $permission): bool
    {
        return self::owner($user) || DB::table('staff_permissions')->where([
            'user_id' => $user->id,
            'permission' => $permission,
        ])->exists();
    }

    public static function allowsAdminRoute(User $user, Request $request): bool
    {
        if (self::owner($user)) {
            return true;
        }

        $target = $request->route('user');
        $targetId = $target instanceof User ? $target->id : $target;
        if ($targetId !== null && (int) $targetId === (int) config('dot_inbox.owner_id')) {
            return false;
        }

        $uri = substr($request->route()->uri(), strlen('api/admin/'));
        $parts = explode('/', $uri);
        if ($uri === 'testers' && self::allows($user, 'tester-blocks')) {
            return true;
        }

        $permission = match ($parts[0]) {
            'dashboard', 'players' => 'dashboard',
            'counters' => null,
            'moderation-log' => 'log',
            'tier-test-appeals' => 'appeals',
            'clan-events' => 'events',
            'shop-items', 'shop-rewards' => 'shop',
            'support', 'reports', 'forum', 'comments', 'events', 'news', 'project',
            'tournaments', 'clans', 'achievements', 'referrals' => $parts[0],
            'users' => match ($uri) {
                'users/verified', 'users/{user}/verify', 'users/{user}/unverify' => 'verification',
                default => null,
            },
            'testers' => match ($uri) {
                'testers', 'testers/calendar', 'testers/tests',
                'testers/tests/{tierTest}/events', 'testers/tests/{tierTest}/messages' => 'testers',
                'testers/tests/{tierTest}/assignment' => 'tester-assign',
                'testers/{user}/block', 'testers/{user}/unblock' => 'tester-blocks',
                'testers/settings' => 'tester-rates',
                'testers/payouts', 'testers/payouts/{payout}/pay',
                'testers/payouts/{payout}/reject' => 'tester-payouts',
                default => null,
            },
            default => null,
        };

        // Counters can reveal data from several sections; do not delegate wholesale.
        return $permission !== null && self::allows($user, $permission);
    }
}
