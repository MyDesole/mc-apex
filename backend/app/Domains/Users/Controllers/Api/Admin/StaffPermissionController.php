<?php

namespace App\Domains\Users\Controllers\Api\Admin;

use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\Rule;

final class StaffPermissionController
{
    public function index(Request $request): JsonResponse
    {
        abort_unless(StaffAccess::allows($request->user(), 'staff-permissions'), 403);

        $data = $request->validate([
            'search' => ['nullable', 'string', 'max:32'],
            'role_id' => ['nullable', 'integer', 'exists:staff_roles,id'],
        ]);
        $users = User::query()->whereKeyNot($request->user()->id)
            ->when($data['search'] ?? null, fn ($q, $search) => $q->where('username', 'like', $search.'%'))
            ->when($data['role_id'] ?? null, fn ($q, $id) => $q->whereIn('id',
                DB::table('staff_role_users')->where('staff_role_id', $id)->select('user_id')))
            ->orderBy('username')->paginate(25, ['id', 'username', 'role']);
        $grants = DB::table('staff_permissions')
            ->whereIn('user_id', $users->getCollection()->modelKeys())
            ->orderBy('permission')->get()->groupBy('user_id');

        $assignments = DB::table('staff_role_users')->whereIn('user_id', $users->getCollection()->modelKeys())
            ->get()->groupBy('user_id');
        $roles = StaffAccess::rolePermissionQuery()->whereIn('staff_role_users.user_id', $users->getCollection()->modelKeys())
            ->get(['staff_role_users.user_id', 'staff_role_permissions.permission'])->groupBy('user_id');

        return response()->json([
            'options' => StaffAccess::LABELS,
            'groups' => StaffAccess::GROUPS,
            'requires' => StaffAccess::REQUIRES,
            'users' => $users->through(function (User $user) use ($grants, $assignments, $roles) {
                $stored = $grants->get($user->id, collect())->pluck('permission')->all();

                return [
                    'id' => $user->id,
                    'username' => $user->username,
                    'role' => $user->role,
                    'role_label' => $user->roleLabel(),
                    'role_ids' => $assignments->get($user->id, collect())->pluck('staff_role_id')->map(fn ($id) => (int) $id)->all(),
                    'ranking_default' => ! in_array($user->role, User::UNRANKED_ROLES, true),
                    'roles_only' => in_array(StaffAccess::ROLES_ONLY, $stored, true),
                    'base_permissions' => StaffAccess::basePermissions($user, $stored),
                    'permissions' => StaffAccess::effective($user, $stored, $roles->get($user->id, collect())->pluck('permission')->all()),
                ];
            }),
        ]);
    }

    public function update(Request $request, User $user): JsonResponse
    {
        abort_unless(StaffAccess::allows($request->user(), 'staff-permissions'), 403);
        abort_if(StaffAccess::owner($user), 422, 'Права владельца не меняются.');

        $data = $request->validate([
            'permissions' => ['present', 'array', 'max:'.count(StaffAccess::LABELS)],
            'permissions.*' => ['required', 'string', 'distinct', Rule::in(array_keys(StaffAccess::LABELS))],
        ]);

        StaffAccess::validateDependencies($data['permissions']);

        DB::transaction(function () use ($request, $user, $data) {
            User::query()->lockForUpdate()->findOrFail($user->id);
            $before = StaffAccess::permissions($user);
            DB::table('staff_permissions')->where('user_id', $user->id)->where('permission', '!=', StaffAccess::ROLES_ONLY)->delete();
            DB::table('staff_permissions')->insert(array_map(
                fn (string $permission) => ['user_id' => $user->id, 'permission' => $permission],
                [StaffAccess::CUSTOM, ...$data['permissions']],
            ));
            ModerationLog::record($request->user(), 'user.staff_permissions', $user->id, [
                'from' => $before, 'to' => $data['permissions'],
            ]);
        });

        return response()->json(['permissions' => StaffAccess::permissions($user)]);
    }
}
