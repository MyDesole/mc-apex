<?php

namespace App\Domains\Players\Controllers\Api;

use App\Domains\Players\Services\PetService;
use App\Domains\Users\Models\User;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

/**
 * Питомец профиля: состояние, действия гостей и имя.
 */
class PetController extends Controller
{
    public function __construct(private readonly PetService $pets)
    {
    }

    public function show(Request $request, User $user): JsonResponse
    {
        $viewer = $request->user('sanctum');
        if ($request->boolean('profile')) {
            $ids = collect($user->profile_pets ?? [])
                ->filter(fn ($pet) => ! empty($pet['pet']))
                ->take(3)
                ->pluck('inventory_id');

            if ($ids->isEmpty() && $user->profile_pet) {
                $ids->push(null);
            }

            return response()->json([
                'pets' => $ids->mapWithKeys(fn ($id) => [
                    (int) $id => $this->pets->stats($user, $viewer, $id === null ? null : (int) $id),
                ])->all(),
            ]);
        }

        return response()->json($this->pets->stats(
            $user,
            $viewer,
            $request->filled('pet') ? $request->integer('pet') : null,
        ));
    }

    public function interact(Request $request, User $user, string $action): JsonResponse
    {
        return response()->json($this->pets->interact(
            $user,
            $request->user(),
            $action,
            $request->filled('pet') ? $request->integer('pet') : null,
        ));
    }

    public function rename(Request $request): JsonResponse
    {
        $data = $request->validate([
            'name' => ['present', 'nullable', 'string', 'max:20'],
            'inventory_id' => ['nullable', 'integer'],
        ]);

        return response()->json([
            'name' => $this->pets->rename($request->user(), $data['name'], $data['inventory_id'] ?? null),
        ]);
    }
}
