<?php

namespace App\Domains\DotInbox\Controllers;

use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

class DotInboxController
{
    public function ownerIndex(Request $request): JsonResponse
    {
        $owner = $this->requireOwner($request);
        $messages = DB::table('dot_inbox_messages')
            ->where('owner_id', $owner)->orderByDesc('id')->limit(100)
            ->get(['id', 'sender', 'body', 'created_at'])->reverse()->values();

        return $this->json(['messages' => $messages]);
    }

    public function ownerStore(Request $request): JsonResponse
    {
        return $this->store($request, $this->requireOwner($request), 'owner');
    }

    public function serviceIndex(Request $request): JsonResponse
    {
        $owner = $this->requireService($request);
        $validated = $request->validate(['after_id' => ['sometimes', 'integer', 'min:0']]);
        $rows = DB::table('dot_inbox_messages')
            ->where('owner_id', $owner)->where('sender', 'owner')
            ->where('id', '>', $validated['after_id'] ?? 0)
            ->orderBy('id')->limit(101)->get(['id', 'body', 'created_at']);

        return $this->json([
            'messages' => $rows->take(100)->values(),
            'has_more' => $rows->count() > 100,
        ]);
    }

    public function serviceStore(Request $request): JsonResponse
    {
        return $this->store($request, $this->requireService($request), 'dot');
    }

    private function requireOwner(Request $request): int
    {
        $owner = (int) config('dot_inbox.owner_id');
        abort_unless($owner > 0 && (int) $request->user()?->getAuthIdentifier() === $owner, 404);

        return $owner;
    }

    private function requireService(Request $request): int
    {
        $owner = (int) config('dot_inbox.owner_id');
        $hash = (string) config('dot_inbox.token_sha256');
        $token = (string) $request->bearerToken();
        abort_unless(
            $owner > 0 && preg_match('/\A[a-f0-9]{64}\z/', $hash)
                && preg_match('/\A[a-f0-9]{64}\z/', $token)
                && hash_equals($hash, hash('sha256', $token)),
            404
        );

        return $owner;
    }

    private function store(Request $request, int $owner, string $sender): JsonResponse
    {
        $data = $request->validate(['body' => ['required', 'string', 'max:4000']]);
        $id = DB::table('dot_inbox_messages')->insertGetId([
            'owner_id' => $owner,
            'sender' => $sender,
            'body' => $data['body'],
            'created_at' => now(),
        ]);

        return $this->json(['id' => $id], 201);
    }

    private function json(array $data, int $status = 200): JsonResponse
    {
        return response()->json($data, $status)->header('Cache-Control', 'private, no-store');
    }
}
