<?php

namespace App\Domains\Users\Support;

use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;

final class StaffAccess
{
    // Routes without an explicit permission remain owner-only.
    public const LABELS = [
        'users' => 'Пользователи: список и поиск',
        'dossier' => 'Досье игрока: просмотр',
        'user-moderation' => 'Бан, разбан, чистка профиля и заметки',
        'user-account' => 'Аккаунт: ник, пароль, почта, сессии и Minecraft',
        'user-roles' => 'Менять основную роль игрока',
        'user-coins' => 'Выдавать ApexCoin и смотреть операции',
        'user-items' => 'Выдавать предметы и менять инвентарь',
        'user-rating' => 'Менять аспекты, результаты тир-тестов и бриджа',
        'user-achievements' => 'Выдавать и снимать достижения игроков',
        'user-ranks' => 'Выдавать и снимать ранги сервера',
        'project-analytics' => 'Отчёты проекта и PDF',
        'control' => 'Пульт, события, раздачи и промокоды',
        'home' => 'Главная и настройки сайта',
        'staff-permissions' => 'Управлять ролями и доступами сотрудников',
        'server-console' => 'Консоль сервера и отправка команд',
        'server-files' => 'Файлы, обновления, архивы и команда запуска',

        'server-status' => 'Смотреть состояние сервера и метрики',
        'server-players' => 'Смотреть список игроков онлайн',
        'server-plugins' => 'Смотреть список и состояние плагинов',
        'server-start' => 'Запускать сервер',
        'server-stop' => 'Останавливать сервер',
        'server-restart' => 'Перезапускать сервер',
        'dashboard' => 'Дашборд',
        'support' => 'Поддержка',
        'reports' => 'Жалобы',
        'log' => 'Журнал модерации',
        'appeals' => 'Апелляции',
        'verification' => 'Верификация',
        'referrals' => 'Рефералы',
        'feed' => 'Удалять публикации и комментарии в ленте',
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
        'donate' => 'Продажи статусов и платёжные настройки',
        'achievements' => 'Каталог достижений',
    ];

    public const GROUPS = [
        'players' => ['title' => 'Игроки и досье', 'keys' => ['users', 'dossier', 'user-moderation', 'user-account', 'user-roles', 'user-coins', 'user-items', 'user-rating', 'user-achievements', 'user-ranks']],
        'admin' => ['title' => 'Админка', 'keys' => ['dashboard', 'project-analytics', 'control', 'home', 'staff-permissions', 'support', 'reports', 'log', 'appeals', 'verification', 'referrals', 'feed', 'forum', 'comments', 'events', 'news', 'project', 'tournaments', 'clans', 'shop', 'donate', 'achievements']],
        'tiers' => ['title' => 'Тир-тесты', 'keys' => ['tier-conduct', 'testers', 'tester-events', 'tester-chat', 'tester-assign', 'tester-roster', 'tester-calendar', 'tester-blocks', 'tester-rates', 'tester-rates-edit', 'tester-payouts', 'tester-payouts-manage']],
        'server' => ['title' => 'Игровой сервер', 'keys' => ['server-status', 'server-players', 'server-plugins', 'server-start', 'server-stop', 'server-restart', 'server-console', 'server-files']],
        'bridge' => ['title' => 'Бридж-тесты', 'keys' => ['bridge-queue', 'bridge-assess', 'bridge-history', 'bridge-ranks', 'bridge-catalog']],
    ];

    public const REQUIRES = [
        'users' => 'dossier',
        'user-moderation' => 'dossier',
        'user-account' => 'dossier',
        'user-roles' => 'dossier',
        'user-coins' => 'dossier',
        'user-items' => 'dossier',
        'user-rating' => 'dossier',
        'user-achievements' => 'dossier',
        'user-ranks' => 'dossier',
        'server-console' => 'server-status',
        'server-files' => 'server-status',
        'server-players' => 'server-status',
        'server-plugins' => 'server-status',
        'server-start' => 'server-status',
        'server-stop' => 'server-status',
        'server-restart' => 'server-status',
        'tester-events' => 'testers',
        'tester-chat' => 'testers',
        'tester-assign' => 'testers',
        'tester-blocks' => 'tester-roster',
        'tester-rates-edit' => 'tester-rates',
        'tester-payouts-manage' => 'tester-payouts',
        'bridge-assess' => 'bridge-queue',
    ];

    public const CUSTOM = '@custom';

    public const ROLES_ONLY = '@roles-only';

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
        if (self::owner($user)) {
            return array_keys(self::LABELS);
        }

        $stored = DB::table('staff_permissions')->where('user_id', $user->id)->pluck('permission')->all();
        $roles = self::rolePermissionQuery()->where('staff_role_users.user_id', $user->id)
            ->pluck('staff_role_permissions.permission')->all();

        return self::effective($user, $stored, $user->role === 'helper' ? [...$roles, 'support'] : $roles);
    }

    public static function rolePermissionQuery(): \Illuminate\Database\Query\Builder
    {
        return DB::table('staff_role_users')->join('staff_role_permissions', 'staff_role_permissions.staff_role_id', '=', 'staff_role_users.staff_role_id');
    }

    public static function rankingAssignments(): \Illuminate\Database\Query\Builder
    {
        return DB::table('staff_role_users')->join('staff_roles', 'staff_roles.id', '=', 'staff_role_users.staff_role_id');
    }

    public static function rankingFor(int $userId): ?string
    {
        return self::rankingAssignments()->where('staff_role_users.user_id', $userId)
            ->whereIn('staff_roles.ranking', ['exclude', 'include'])
            ->orderByRaw("CASE WHEN staff_roles.ranking = 'exclude' THEN 0 ELSE 1 END")
            ->value('staff_roles.ranking');
    }

    public static function validateDependencies(array $permissions): void
    {
        foreach (self::REQUIRES as $permission => $dependency) {
            if (in_array($permission, $permissions, true) && ! in_array($dependency, $permissions, true)) {
                throw ValidationException::withMessages([
                    'permissions' => self::LABELS[$permission].'. Сначала включите «'.self::LABELS[$dependency].'».',
                ]);
            }
        }
    }

    public static function allows(User $user, string $permission): bool
    {
        return self::owner($user) || in_array($permission, self::permissions($user), true);
    }

    public static function effective(User $user, array $stored, array $roles = []): array
    {
        $base = in_array(self::ROLES_ONLY, $stored, true) ? [] : self::basePermissions($user, $stored);

        return array_values(array_intersect(array_keys(self::LABELS), [...$base, ...$roles]));
    }

    public static function basePermissions(User $user, array $stored): array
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
            ...self::GROUPS['admin']['keys'], ...self::GROUPS['players']['keys'], ...self::GROUPS['server']['keys'],
            ...array_diff(self::GROUPS['tiers']['keys'], ['tier-conduct']),
        ]) !== [];
    }

    public static function eligible(Builder $users, string $permission): Builder
    {
        $roles = array_keys(array_filter(self::DEFAULTS, fn ($keys) => in_array($permission, $keys, true)));
        $grants = DB::table('staff_permissions')->select('user_id');

        $assigned = self::rolePermissionQuery()->select('staff_role_users.user_id')
            ->where('staff_role_permissions.permission', $permission);
        $rolesOnly = (clone $grants)->where('permission', self::ROLES_ONLY);

        return $users->where(fn (Builder $staff) => $staff->where('users.id', config('dot_inbox.owner_id'))
            ->orWhereIn('users.id', $assigned)
            ->orWhere(fn (Builder $base) => $base->whereNotIn('users.id', $rolesOnly)
                ->where(fn (Builder $match) => $match->whereIn('users.id', (clone $grants)->where('permission', $permission))
                    ->orWhere(fn (Builder $role) => $role->whereIn('users.role', $roles)
                        ->whereNotIn('users.id', $grants->where('permission', self::CUSTOM))))));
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

        if ($request->route()->uri() === 'api/admin/counters') {
            return self::hasPanel(self::permissions($user));
        }
        if ($request->isMethod('GET')) {
            $catalog = match ($request->route()->uri()) {
                'api/admin/achievements' => 'user-achievements',
                'api/admin/shop-items' => 'user-items',
                default => null,
            };
            if ($catalog !== null && self::allows($user, $catalog)) {
                return true;
            }
        }

        $permission = self::adminPermission($request);

        return $permission !== null && self::allows($user, $permission);
    }

    public static function adminPermission(Request $request): ?string
    {
        $uri = substr($request->route()->uri(), strlen('api/admin/'));
        $parts = explode('/', $uri);

        return match ($parts[0]) {
            'dashboard' => 'dashboard',
            'donate' => 'donate',
            'players' => 'dossier',
            'project-analytics', 'control' => $parts[0],
            'site-settings' => 'home',
            'staff-roles', 'staff-permissions' => 'staff-permissions',
            'coin-transactions' => 'user-coins',
            'bridge' => 'user-rating',
            'server-ranks' => 'user-ranks',
            'server' => match ($uri) {
                'server/status', 'server/metrics' => 'server-status',
                'server/players' => 'server-players',
                'server/plugins', 'server/plugins-state' => 'server-plugins',
                'server/{action}' => match ($request->route('action')) {
                    'start' => 'server-start',
                    'stop' => 'server-stop',
                    'restart' => 'server-restart',
                    default => null,
                },
                'server/console', 'server/command' => 'server-console',
                default => match (true) {
                    str_starts_with($uri, 'server/fm/'), str_starts_with($uri, 'server/archives'), str_starts_with($uri, 'server/backups/') => 'server-files',
                    in_array($uri, ['server/start-command', 'server/upload', 'server/files', 'server/file'], true) => 'server-files',
                    default => null,
                },
            },
            'counters' => null,
            'moderation-log' => 'log',
            'tier-test-appeals' => 'appeals',
            'clan-events' => 'events',
            'shop-items', 'shop-rewards', 'workshop' => 'shop',
            'support', 'reports', 'forum', 'comments', 'events', 'news', 'project',
            'tournaments', 'clans', 'achievements', 'referrals' => $parts[0],
            'users' => match ($uri) {
                'users/verified', 'users/{user}/verify', 'users/{user}/unverify' => 'verification',
                'users' => 'users',
                'users/{user}', 'users/{user}/dossier' => 'dossier',
                'users/{user}/ban', 'users/{user}/unban', 'users/{user}/remove-avatar', 'users/{user}/remove-cover',
                'users/{user}/clear-profile', 'users/{user}/note' => 'user-moderation',
                'users/{user}/rename', 'users/{user}/send-password-reset', 'users/{user}/temporary-password',
                'users/{user}/verify-email', 'users/{user}/logout-everywhere', 'users/{user}/unlink-minecraft' => 'user-account',
                'users/{user}/role', 'users/{user}/staff', 'users/{user}/staff/remove' => 'user-roles',
                'users/{user}/coins' => 'user-coins',
                'users/{user}/give-item' => 'user-items',
                'users/{user}/aspects', 'users/{user}/tier-test', 'users/{user}/bridge' => 'user-rating',
                default => match (true) {
                    str_starts_with($uri, 'users/{user}/inventory') => 'user-items',
                    str_starts_with($uri, 'users/{user}/achievements/') => 'user-achievements',
                    str_starts_with($uri, 'users/{user}/ranks') => 'user-ranks',
                    default => null,
                },
            },
            'testers' => match ($uri) {
                'testers', 'testers/feedback' => 'tester-roster',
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

    }
}
