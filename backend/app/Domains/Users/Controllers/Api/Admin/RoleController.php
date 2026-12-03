<?php

namespace App\Domains\Users\Controllers\Api\Admin;

use App\Http\Controllers\Controller;
use App\Domains\Users\Requests\Admin\UpdateRoleRequest;
use App\Domains\Users\Models\User;
use Illuminate\Http\JsonResponse;

class RoleController extends Controller
{
    public function update(UpdateRoleRequest $request, User $user): JsonResponse
    {
        // нельзя менять свою роль (защита от слива прав)
        abort_if($user->id === $request->user()->id, 422, 'Нельзя менять свою роль.');

        // Куратор выше всех: назначать куратора и менять роль куратора может только куратор
        $newRole = $request->string('role')->toString();
        abort_if(
            ($newRole === 'curator' || $user->role === 'curator') && $request->user()->role !== 'curator'
                && ! \App\Domains\Users\Support\StaffAccess::owner($request->user()),
            403,
            'Роль куратора выдаёт и меняет только куратор.'
        );

        $from = $user->role;
        $user->update(['role' => $request->string('role')->toString()]);

        \App\Domains\Moderation\Models\ModerationLog::record($request->user(), 'user.role', $user->id, [
            'from' => $from,
            'to' => $user->role,
        ]);

        // Ранг на сервере следует за ролью: тестер получает группу «Тестер» и теряет её со сменой роли
        app(\App\Domains\Minecraft\Services\ServerRankService::class)->syncRole($user->fresh());

        return response()->json(['user' => $user->fresh()]);
    }
}
