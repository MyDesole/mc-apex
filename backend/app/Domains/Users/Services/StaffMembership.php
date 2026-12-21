<?php

namespace App\Domains\Users\Services;

use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Discord\Services\DiscordProfile;
use App\Domains\Minecraft\Services\ServerRankService;
use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Support\Facades\DB;

final class StaffMembership
{
    public function __construct(
        private readonly DiscordEvents $events,
        private readonly DiscordProfile $profiles,
        private readonly ServerRankService $ranks,
    ) {}

    public function members(): array
    {
        return User::query()->with(['staffAddedBy:id,username,discord_id', 'customStaffRoles'])
            ->whereNotNull('staff_since')->orderBy('staff_since')->orderBy('id')
            ->get()->map($this->member(...))->all();
    }

    public function add(User $actor, User $target, string $source): array
    {
        return DB::transaction(function () use ($actor, $target, $source): array {
            [$actor, $target] = $this->lockUsers($actor, $target);

            abort_if($target->isStaffMember(), 409, 'Аккаунт уже в персонале.');
            abort_if($target->isBanned(), 409, 'Заблокированный аккаунт нельзя добавить в персонал.');

            $target->forceFill(['staff_since' => now(), 'staff_added_by' => $actor->id])->save();
            $target->setRelation('staffAddedBy', $actor);

            $result = ['member' => $this->member($target)];
            ModerationLog::record($actor, 'staff.added', $target->id, ['source' => $source]);
            $this->events->record('staff.added', $result);

            return $result;
        });
    }

    public function remove(User $actor, User $target, string $source, string $reason): array
    {
        return DB::transaction(function () use ($actor, $target, $source, $reason): array {
            [$actor, $target] = $this->lockUsers($actor, $target);

            abort_if($actor->id === $target->id || in_array($target->role, ['admin', 'curator'], true)
                || StaffAccess::owner($target), 403, 'Этот аккаунт нельзя снять с персонала.');
            abort_unless($target->isStaffMember(), 409, 'Аккаунт не в персонале.');

            $previousRole = $target->role;
            $member = $this->member($target);
            DB::table('staff_permissions')->where('user_id', $target->id)->delete();
            DB::table('staff_role_users')->where('user_id', $target->id)->delete();
            $target->forceFill(['staff_since' => null, 'staff_added_by' => null, 'role' => 'user'])->save();
            $this->ranks->syncRole($target);

            $member['role'] = $target->role;
            $result = ['member' => $member, 'previous_role' => $previousRole];
            ModerationLog::record($actor, 'staff.removed', $target->id, [
                'source' => $source, 'reason' => $reason, 'previous_role' => $previousRole,
            ]);
            $this->events->record('staff.removed', $result + [
                'removed_by' => $this->identity($actor), 'reason' => $reason,
            ]);

            return $result;
        });
    }

    /** @return array{User, User} */
    private function lockUsers(User $actor, User $target): array
    {
        $users = User::query()->whereKey([$actor->id, $target->id])->orderBy('id')->lockForUpdate()->get()->keyBy('id');
        $currentActor = $users->get($actor->id);
        abort_unless($currentActor && $currentActor->role === 'admin' && ! $currentActor->isBanned(), 403);
        abort_unless($users->has($target->id), 404);

        return [$currentActor, $users->get($target->id)];
    }

    private function member(User $user): array
    {
        return $this->identity($user) + [
            'minecraft_username' => $user->minecraft_username,
            'role' => $user->role,
            'custom_roles' => $this->profiles->customRoles($user),
            'profile_url' => $this->profiles->siteUrl('/players/'.rawurlencode($user->username)),
            'staff_since' => $user->staff_since?->toIso8601ZuluString(),
            'added_by' => $user->staffAddedBy ? $this->identity($user->staffAddedBy) : null,
        ];
    }

    private function identity(User $user): array
    {
        return ['user_id' => $user->id, 'username' => $user->username, 'discord_id' => $user->discord_id];
    }
}
