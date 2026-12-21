<?php

namespace App\Domains\Users\Concerns;

use App\Domains\Users\Support\StaffAccess;
use Illuminate\Database\Eloquent\Builder;

/**
 * Роли проекта и их правила.
 *
 * Ключевой смысл вынесен сюда, чтобы списки ролей не дублировались
 * по контроллерам: раньше «исключить персонал» было скопировано
 * в нескольких местах и любая новая роль ломала эти выборки.
 */
trait HasRoles
{
    /** Персонал: права в жалобах, профилях, правке аккаунтов. */
    public const STAFF_ROLES = ['curator', 'admin', 'moderator', 'helper', 'server_admin', 'tester', 'bridge_tester', 'bridge_curator'];

    /**
     * Роли, которые не участвуют в рейтингах и топах. Тестеры, бридж-
     * тестеры и кураторы бриджа соревнуются наравне с игроками — так
     * решил владелец сайта.
     */
    public const UNRANKED_ROLES = ['curator', 'admin', 'moderator', 'server_admin'];

    /** Роли, которым доступна админка. */
    public const ADMIN_PANEL_ROLES = ['moderator', 'admin', 'curator'];

    /**
     * Роли, которые управляют игровым сервером (панель «Сервер»).
     * Администратор сервера видит только этот раздел.
     */
    public const SERVER_ROLES = ['curator', 'admin', 'server_admin'];

    /** Роли, которые могут проводить тир-тесты. */
    public const TESTER_ROLES = ['tester', 'admin', 'curator'];

    /**
     * Роли, которые проверяют бридж-заявки.
     *
     * Куратор здесь наравне с тестером: он тоже проводит тесты и, кроме
     * того, видит все проверки остальных тестеров.
     */
    public const BRIDGE_TESTER_ROLES = ['bridge_tester', 'bridge_curator', 'admin', 'curator'];

    /** Роли, которые ведут каталог видов и подвидов бриджа. */
    public const BRIDGE_CURATOR_ROLES = ['bridge_curator', 'admin', 'curator'];

    /** Человеческие названия ролей. */
    public const ROLE_LABELS = [
        'user' => 'Игрок',
        'media' => 'Медийка',
        'tester' => 'Тестер',
        'helper' => 'Хелпер',
        'bridge_tester' => 'Бридж-тестер',
        'bridge_curator' => 'Куратор бридж-теста',
        'screensharer' => 'ScreenSharer',
        'moderator' => 'Модератор',
        'server_admin' => 'Администратор сервера',
        'admin' => 'Администратор',
        'curator' => 'Куратор',
    ];

    /** Администратор: куратор стоит выше всех и имеет все права администратора. */
    public function isAdmin(): bool
    {
        return StaffAccess::owner($this) || in_array($this->role, ['admin', 'curator'], true);
    }

    /** Куратор: высшая роль сайта, выдаёт и снимает роли администраторов. */
    public function isCurator(): bool
    {
        return $this->role === 'curator';
    }

    public function isModerator(): bool
    {
        return StaffAccess::enabled() ? StaffAccess::owner($this) : in_array($this->role, self::ADMIN_PANEL_ROLES, true);
    }

    public function canModerateForum(): bool
    {
        return StaffAccess::enabled() ? StaffAccess::allows($this, 'forum') : $this->isModerator();
    }

    /** Администратор сервера: доступ только к панели игрового сервера. */
    public function isServerAdmin(): bool
    {
        return $this->role === 'server_admin';
    }

    /** Может управлять игровым сервером (админ или администратор сайта). */
    public function canManageServer(): bool
    {
        return in_array($this->role, self::SERVER_ROLES, true);
    }

    public function isTester(): bool
    {
        return StaffAccess::enabled()
            ? StaffAccess::allows($this, 'tier-conduct')
            : in_array($this->role, self::TESTER_ROLES, true);
    }

    public function scopeEligibleTierTesters(Builder $query): Builder
    {
        if (! StaffAccess::enabled()) {
            return $query->whereIn('role', self::TESTER_ROLES);
        }

        return StaffAccess::eligible($query, 'tier-conduct');
    }

    /**
     * Медийка: ютубер, стример и т.д.
     * Участвует в топах наравне с игроками, но имеет уникальный вид профиля.
     */
    public function isMedia(): bool
    {
        return $this->role === 'media';
    }

    /** Бридж-тестер: проверяет заявки на виды бриджа. */
    public function isBridgeTester(): bool
    {
        return StaffAccess::enabled()
            ? StaffAccess::allows($this, 'bridge-assess')
            : in_array($this->role, self::BRIDGE_TESTER_ROLES, true);
    }

    /** Куратор бриджа: ведёт каталог видов и подвидов. */
    public function isBridgeCurator(): bool
    {
        return StaffAccess::enabled()
            ? StaffAccess::allows($this, 'bridge-catalog')
            : in_array($this->role, self::BRIDGE_CURATOR_ROLES, true);
    }

    /** Персонал, включая тестеров. Медийка персоналом НЕ считается. */
    public function isStaff(): bool
    {
        return in_array($this->role, self::STAFF_ROLES, true);
    }

    /** Не попадает в рейтинги, топы и статистику игроков. */
    public function isUnranked(): bool
    {
        if (! StaffAccess::enabled() || $this->id === null) {
            return in_array($this->role, self::UNRANKED_ROLES, true);
        }

        return match (StaffAccess::rankingFor($this->id)) {
            'exclude' => true,
            'include' => false,
            default => in_array($this->role, self::UNRANKED_ROLES, true),
        };
    }

    public function hasRole(string ...$roles): bool
    {
        return in_array($this->role, $roles, true);
    }

    public function roleLabel(): string
    {
        return self::ROLE_LABELS[$this->role] ?? $this->role;
    }

    /**
     * Исключить из выборки тех, кто не участвует в рейтингах и топах
     * (админы и модераторы). Тестеры и кураторы бриджа остаются.
     */
    public function scopeExcludeStaff(Builder $query): Builder
    {
        return $query->whereNotIn('role', self::UNRANKED_ROLES);
    }

    public function scopeInRanking(Builder $query): Builder
    {
        if (! StaffAccess::enabled()) {
            return $query->whereNotIn('users.role', self::UNRANKED_ROLES);
        }

        return $query->whereNotExists(StaffAccess::rankingAssignments()
            ->whereColumn('staff_role_users.user_id', 'users.id')->where('staff_roles.ranking', 'exclude'))
            ->where(fn (Builder $ranking) => $ranking->whereNotIn('users.role', self::UNRANKED_ROLES)
                ->orWhereExists(StaffAccess::rankingAssignments()
                    ->whereColumn('staff_role_users.user_id', 'users.id')->where('staff_roles.ranking', 'include')));
    }

    /**
     * Отображаемое имя роли для интерфейса (null — обычный игрок).
     */
    public function getRoleBadgeAttribute(): ?string
    {
        return $this->role === 'user' ? null : $this->roleLabel();
    }
}
