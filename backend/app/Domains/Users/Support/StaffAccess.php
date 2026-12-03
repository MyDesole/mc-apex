<?php

namespace App\Domains\Users\Support;

use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Builder;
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
        'testers' => 'Смотреть все заявки',
        'tester-events' => 'Читать журнал действий',
        'tester-chat' => 'Читать переписку по заявкам',
        'tester-assign' => 'Назначать тестера и возвращать заявки в очередь',
        'tester-roster' => 'Смотреть список и статистику тестеров',
        'tester-calendar' => 'Смотреть общий календарь',
        'tester-blocks' => 'Блокировать и открывать календарь тестера',
        'tester-rates' => 'Смотреть ставки',
        'tester-rates-edit' => 'Менять ставки и множители',
        'tester-payouts' => 'Смотреть выплаты и начисления',
        'tester-payouts-manage' => 'Подтверждать и отклонять выплаты',
        'tier-conduct' => 'Проводить тир-тесты и пользоваться кабинетом тестера',
        'bridge-queue' => 'Смотреть очередь бридж-заявок',
        'bridge-assess' => 'Оценивать и отклонять бридж-заявки',
        'bridge-history' => 'Смотреть историю проверок',
        'bridge-ranks' => 'Выдавать и снимать звания бриджеров',
        'bridge-catalog' => 'Управлять видами и подвидами бриджа',
        'shop' => 'Каталог магазина',
        'achievements' => 'Каталог достижений',
    ];

    public const GROUPS = [
        'admin' => ['title' => 'Админка', 'keys' => ['dashboard', 'support', 'reports', 'log', 'appeals', 'verification', 'referrals', 'forum', 'comments', 'events', 'news', 'project', 'tournaments', 'clans', 'shop', 'achievements']],
        'tiers' => ['title' => 'Тир-тесты', 'keys' => ['tier-conduct', 'testers', 'tester-events', 'tester-chat', 'tester-assign', 'tester-roster', 'tester-calendar', 'tester-blocks', 'tester-rates', 'tester-rates-edit', 'tester-payouts', 'tester-payouts-manage']],
        'bridge' => ['title' => 'Бридж-тесты', 'keys' => ['bridge-queue', 'bridge-assess', 'bridge-history', 'bridge-ranks', 'bridge-catalog']],
    ];

    public const REQUIRES = [
        'tester-events' => 'testers',
        'tester-chat' => 'testers',
        'tester-assign' => 'testers',
        'tester-blocks' => 'tester-roster',
        'tester-rates-edit' => 'tester-rates',
        'tester-payouts-manage' => 'tester-payouts',
        'bridge-assess' => 'bridge-queue',
    ];

    public const CUSTOM = '@custom';

    private const DEFAULTS = [
        'tester' => ['tier-conduct'],
        'bridge_tester' => ['bridge-queue', 'bridge-assess', 'bridge-history', 'bridge-ranks'],
        'bridge_curator' => ['bridge-queue', 'bridge-assess', 'bridge-history', 'bridge-ranks', 'bridge-catalog'],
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
        return self::effective($user, DB::table('staff_permissions')->where('user_id', $user->id)
            ->orderBy('permission')->pluck('permission')->all());
    }

    public static function allows(User $user, string $permission): bool
    {
        return self::owner($user) || in_array($permission, self::permissions($user), true);
    }

    public static function effective(User $user, array $stored): array
    {
        if (in_array(self::CUSTOM, $stored, true)) {
            return array_values(array_intersect($stored, array_keys(self::LABELS)));
        }

        $legacy = [
            'testers' => ['tester-events', 'tester-chat', 'tester-roster', 'tester-calendar'],
            'tester-blocks' => ['tester-roster'],
            'tester-rates' => ['tester-rates-edit'],
            'tester-payouts' => ['tester-payouts-manage'],
        ];
        $effective = [...$stored, ...(self::DEFAULTS[$user->role] ?? [])];
        foreach (array_intersect_key($legacy, array_flip($stored)) as $extra) {
            array_push($effective, ...$extra);
        }

        return array_values(array_unique(array_intersect($effective, array_keys(self::LABELS))));
    }

    public static function hasPanel(array $permissions): bool
    {
        return array_intersect($permissions, [
            ...self::GROUPS['admin']['keys'], ...array_diff(self::GROUPS['tiers']['keys'], ['tier-conduct']),
        ]) !== [];
    }

    public static function eligible(Builder $users, string $permission): Builder
    {
        $roles = array_keys(array_filter(self::DEFAULTS, fn ($keys) => in_array($permission, $keys, true)));
        $grants = DB::table('staff_permissions')->select('user_id');

        return $users->where(fn (Builder $staff) => $staff->where('users.id', config('dot_inbox.owner_id'))
            ->orWhereIn('users.id', (clone $grants)->where('permission', $permission))
            ->orWhere(fn (Builder $role) => $role->whereIn('users.role', $roles)
                ->whereNotIn('users.id', $grants->where('permission', self::CUSTOM))));
    }

    public static function operationalPermission(Request $request): ?string
    {
        return match ($request->route()->uri()) {
            'api/bridge-review/submissions' => 'bridge-queue',
            'api/bridge-review/submissions/{submission}' => 'bridge-assess',
            'api/bridge-review/history' => 'bridge-history',
            'api/bridge-review/ranks', 'api/bridge-review/players', 'api/bridge-review/players/{user}/rank' => 'bridge-ranks',
            default => match (true) {
                str_starts_with($request->route()->uri(), 'api/tester/') => 'tier-conduct',
                str_starts_with($request->route()->uri(), 'api/bridge-curator/') => 'bridge-catalog',
                default => null,
            },
        };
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
                'testers' => 'tester-roster',
                'testers/calendar' => 'tester-calendar',
                'testers/tests' => 'testers',
                'testers/tests/{tierTest}/events' => 'tester-events',
                'testers/tests/{tierTest}/messages' => 'tester-chat',
                'testers/tests/{tierTest}/assignment' => 'tester-assign',
                'testers/{user}/block', 'testers/{user}/unblock' => 'tester-blocks',
                'testers/settings' => $request->isMethod('PUT') ? 'tester-rates-edit' : 'tester-rates',
                'testers/payouts' => 'tester-payouts',
                'testers/payouts/{payout}/pay', 'testers/payouts/{payout}/reject' => 'tester-payouts-manage',
                default => null,
            },
            default => null,
        };

        // Counters can reveal data from several sections; do not delegate wholesale.
        return $permission !== null && self::allows($user, $permission);
    }
}
