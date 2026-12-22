<?php

namespace App\Domains\Tiers\Controllers;

use App\Domains\Control\Services\ControlService;
use App\Domains\Tiers\Models\TierTest;
use App\Domains\Tiers\Models\TierTestFeedback;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

class TierTestFeedbackController extends Controller
{
    public function pending(Request $request): JsonResponse
    {
        $test = TierTest::query()
            ->where('user_id', $request->user()->id)
            ->where('status', 'completed')
            ->whereNotNull('feedback_available_at')
            ->whereNotNull('tester_id')
            ->whereColumn('tester_id', '!=', 'user_id')
            ->whereDoesntHave('feedback')
            ->with('tester:id,username')
            ->oldest('feedback_available_at')->orderBy('id')
            ->first(['id', 'tester_id', 'mode', 'result_tier', 'completed_at']);

        return response()->json([
            'tier_test' => $test,
            'can_request_tier_test' => ControlService::enabled('tier_tests'),
        ]);
    }

    public function store(Request $request, TierTest $tierTest): JsonResponse
    {
        abort_unless((int) $tierTest->user_id === (int) $request->user()->id, 403);
        $data = $request->validate([
            'rating' => ['required', 'integer', 'between:1,5'],
            'comment' => ['nullable', 'string', 'max:2000'],
        ]);

        $feedback = DB::transaction(function () use ($tierTest, $request, $data) {
            $test = TierTest::query()->lockForUpdate()->findOrFail($tierTest->id);
            $this->assertEligible($test, $request);

            // Serialize submissions from multiple tabs; a retry returns the saved review.
            return TierTestFeedback::firstOrCreate(['tier_test_id' => $test->id], [
                'user_id' => $request->user()->id,
                'tester_id' => $test->tester_id,
                'rating' => $data['rating'],
                'comment' => trim($data['comment'] ?? '') ?: null,
            ]);
        });

        return response()->json(['feedback' => $feedback], $feedback->wasRecentlyCreated ? 201 : 200);
    }

    public function dismiss(Request $request, TierTest $tierTest): JsonResponse
    {
        abort_unless((int) $tierTest->user_id === (int) $request->user()->id, 403);
        DB::transaction(function () use ($tierTest, $request) {
            $test = TierTest::query()->lockForUpdate()->findOrFail($tierTest->id);
            $this->assertEligible($test, $request);
            abort_unless($test->feedback()->exists(), 422, 'Сначала оцени работу тестера от 1 до 5 звёзд.');
            if (! $test->feedback_dismissed_at) {
                $test->feedback_dismissed_at = now();
                $test->save();
            }
        });

        return response()->json(['message' => 'Приглашение закрыто.']);
    }

    private function assertEligible(TierTest $test, Request $request): void
    {
        abort_unless((int) $test->user_id === (int) $request->user()->id, 403);
        abort_unless($test->status === 'completed' && $test->feedback_available_at
            && $test->tester_id && (int) $test->tester_id !== (int) $test->user_id,
            422, 'Отзыв можно оставить после завершения теста.');
    }
}
