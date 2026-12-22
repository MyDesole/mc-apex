<?php

namespace App\Domains\Users\Controllers\Api\Admin;

use App\Domains\Users\Models\User;
use App\Domains\Users\Services\StaffMembership;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

final class StaffMembershipController
{
    public function __construct(private readonly StaffMembership $staff) {}

    public function store(Request $request, User $user): JsonResponse
    {
        return response()->json($this->staff->add($request->user(), $user, 'site'));
    }

    public function remove(Request $request, User $user): JsonResponse
    {
        $data = $request->validate(['reason' => ['required', 'string', 'max:1000']]);

        return response()->json($this->staff->remove($request->user(), $user, 'site', $data['reason']));
    }
}
