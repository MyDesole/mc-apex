<?php

namespace App\Domains\Users\Controllers\Api\Admin;

use App\Domains\Clan\Models\ClanMember;
use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Players\Services\RatingService;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\Rule;
use Illuminate\Validation\ValidationException;

final class StaffRoleController
{
    public function index(Request $request): JsonResponse
    {
        abort_unless(StaffAccess::allows($request->user(), 'staff-permissions'), 403);

        $permissions = DB::table('staff_role_permissions')->orderBy('permission')->get()->groupBy('staff_role_id');
        $counts = DB::table('staff_role_users')->selectRaw('staff_role_id, count(*) as total')
            ->groupBy('staff_role_id')->pluck('total', 'staff_role_id');

        return response()->json(['roles' => DB::table('staff_roles')->orderBy('name')->get()
            ->map(fn ($role) => [
                'id' => $role->id,
                'name' => $role->name,
                'description' => $role->description,
                'ranking' => $role->ranking,
                'permissions' => $permissions->get($role->id, collect())->pluck('permission')->all(),
                'members_count' => (int) $counts->get($role->id, 0),
            ])]);
    }

    public function save(Request $request, ?int $role = null): JsonResponse
    {
        abort_unless(StaffAccess::allows($request->user(), 'staff-permissions'), 403);
        $data = $request->validate([
            'name' => ['required', 'string', 'max:64', Rule::unique('staff_roles', 'name')->ignore($role)],
            'description' => ['nullable', 'string', 'max:240'],
            'ranking' => ['sometimes', 'required', Rule::in(['inherit', 'include', 'exclude'])],
            'permissions' => ['present', 'array', 'max:'.count(StaffAccess::LABELS)],
            'permissions.*' => ['required', 'string', 'distinct', Rule::in(array_keys(StaffAccess::LABELS))],
        ]);
        StaffAccess::validateDependencies($data['permissions']);

        $id = DB::transaction(function () use ($request, $role, $data) {
            $record = ['name' => $data['name'], 'description' => $data['description'] ?? '', 'updated_at' => now()];
            if ($role === null) {
                $record['ranking'] = $data['ranking'] ?? 'inherit';
                $id = DB::table('staff_roles')->insertGetId([...$record, 'created_at' => now()]);
            } else {
                $previous = DB::table('staff_roles')->lockForUpdate()->find($role);
                abort_unless($previous, 404);
                $id = $role;
                $record['ranking'] = $data['ranking'] ?? $previous->ranking;
                if ($record['ranking'] !== $previous->ranking) {
                    $this->refreshRankingFor($this->clansForRole($id));
                }
                DB::table('staff_roles')->where('id', $id)->update($record);
                if ($previous->name !== $record['name']) {
                    app(DiscordEvents::class)->customRolesChanged(
                        DB::table('staff_role_users')->where('staff_role_id', $id)->pluck('user_id')->all()
                    );
                }
                DB::table('staff_role_permissions')->where('staff_role_id', $id)->delete();
            }
            if ($data['permissions'] !== []) {
                DB::table('staff_role_permissions')->insert(array_map(
                    fn ($permission) => ['staff_role_id' => $id, 'permission' => $permission], $data['permissions'],
                ));
            }
            ModerationLog::record($request->user(), $role === null ? 'staff_role.create' : 'staff_role.update',
                null, ['name' => $record['name'], 'ranking' => $record['ranking'], 'permissions' => $data['permissions']], 'staff_role', $id);

            return $id;
        });

        return response()->json(['id' => $id], $role === null ? 201 : 200);
    }

    public function delete(Request $request, int $role): JsonResponse
    {
        abort_unless(StaffAccess::allows($request->user(), 'staff-permissions'), 403);
        DB::transaction(function () use ($request, $role) {
            $record = DB::table('staff_roles')->lockForUpdate()->find($role);
            abort_unless($record, 404);
            if ($record->ranking !== 'inherit') {
                $this->refreshRankingFor($this->clansForRole($role));
            }
            $userIds = DB::table('staff_role_users')->where('staff_role_id', $role)->pluck('user_id')->all();
            $affected = count($userIds);
            DB::table('staff_roles')->where('id', $role)->delete();
            app(DiscordEvents::class)->customRolesChanged($userIds);
            ModerationLog::record($request->user(), 'staff_role.delete', null,
                ['name' => $record->name, 'affected' => $affected], 'staff_role', $role);
        });

        return response()->json(['ok' => true]);
    }

    public function assign(Request $request, User $user): JsonResponse
    {
        abort_unless(StaffAccess::allows($request->user(), 'staff-permissions'), 403);
        abort_if(StaffAccess::owner($user), 422, 'Роли владельца не меняются.');
        $data = $request->validate([
            'role_ids' => ['present', 'array', 'max:100'],
            'role_ids.*' => ['required', 'integer', 'distinct'],
            'roles_only' => ['required', 'boolean'],
        ]);

        DB::transaction(function () use ($request, $user, $data) {
            User::query()->lockForUpdate()->findOrFail($user->id);
            $ids = DB::table('staff_roles')->whereIn('id', $data['role_ids'])->orderBy('id')->lockForUpdate()->pluck('id');
            if ($ids->count() !== count($data['role_ids'])) {
                throw ValidationException::withMessages(['role_ids' => 'Одна из ролей удалена. Обновите список.']);
            }

            $assignments = DB::table('staff_role_users')->where('user_id', $user->id);
            $before = $assignments->orderBy('staff_role_id')->pluck('staff_role_id')->all();
            $rankingBefore = StaffAccess::rankingFor($user->id);
            $assignments->delete();
            if ($ids->isNotEmpty()) {
                DB::table('staff_role_users')->insert($ids->map(
                    fn ($id) => ['staff_role_id' => $id, 'user_id' => $user->id],
                )->all());
            }
            $marker = ['user_id' => $user->id, 'permission' => StaffAccess::ROLES_ONLY];
            if ($data['roles_only']) {
                DB::table('staff_permissions')->insertOrIgnore($marker);
            } else {
                DB::table('staff_permissions')->where($marker)->delete();
            }

            if ($before !== $ids->all()) {
                app(DiscordEvents::class)->customRolesChanged([$user->id]);
            }

            if ($rankingBefore !== StaffAccess::rankingFor($user->id)) {
                $this->refreshRankingFor(ClanMember::where('user_id', $user->id)->pluck('clan_id')->all());
            }
            ModerationLog::record($request->user(), 'staff_role.assign', $user->id,
                ['from' => $before, 'to' => $ids->all(), 'roles_only' => $data['roles_only']]);
        });

        return response()->json(['permissions' => StaffAccess::permissions($user)]);
    }

    private function clansForRole(int $role): array
    {
        return ClanMember::whereIn('user_id', DB::table('staff_role_users')->where('staff_role_id', $role)->select('user_id'))
            ->distinct()->pluck('clan_id')->all();
    }

    private function refreshRankingFor(array $clanIds): void
    {
        DB::afterCommit(function () use ($clanIds) {
            Cache::forget('stats:public');
            app(RatingService::class)->recalculateClans($clanIds);
        });
    }
}
