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
        abort_unless(StaffAccess::owner($request->user()), 403);

        $data = $request->validate(['search' => ['nullable', 'string', 'max:32']]);
        $users = User::query()->whereKeyNot($request->user()->id)
            ->when($data['search'] ?? null, fn ($q, $search) => $q->where('username', 'like', $search.'%'))
            ->orderBy('username')->paginate(25, ['id', 'username', 'role']);
        $grants = DB::table('staff_permissions')
            ->whereIn('user_id', $users->getCollection()->modelKeys())
            ->orderBy('permission')->get()->groupBy('user_id');

        return response()->json([
            'options' => StaffAccess::LABELS,
            'groups' => StaffAccess::GROUPS,
            'requires' => StaffAccess::REQUIRES,
            'users' => $users->through(fn (User $user) => [
                'id' => $user->id,
                'username' => $user->username,
                'role' => $user->role,
                'role_label' => $user->roleLabel(),
                'permissions' => StaffAccess::effective($user, $grants->get($user->id, collect())->pluck('permission')->all()),
            ]),
        ]);
    }

    public function update(Request $request, User $user): JsonResponse
    {
        abort_unless(StaffAccess::owner($request->user()), 403);
        abort_if(StaffAccess::owner($user), 422, 'Права владельца не меняются.');

        $data = $request->validate([
            'permissions' => ['present', 'array', 'max:'.count(StaffAccess::LABELS)],
            'permissions.*' => ['required', 'string', 'distinct', Rule::in(array_keys(StaffAccess::LABELS))],
        ]);

        foreach (StaffAccess::REQUIRES as $permission => $dependency) {
            if (in_array($permission, $data['permissions'], true) && ! in_array($dependency, $data['permissions'], true)) {
                throw \Illuminate\Validation\ValidationException::withMessages([
                    'permissions' => StaffAccess::LABELS[$permission].'. Сначала включите «'.StaffAccess::LABELS[$dependency].'».',
                ]);
            }
        }

        DB::transaction(function () use ($request, $user, $data) {
            User::query()->lockForUpdate()->findOrFail($user->id);
            $before = StaffAccess::permissions($user);
            DB::table('staff_permissions')->where('user_id', $user->id)->delete();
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
