<?php

namespace App\Domains\Testers\Controllers\Api\Admin;

use App\Domains\Testers\Models\TesterEarning;
use App\Domains\Testers\Models\TesterPayout;
use App\Domains\Testers\Models\TesterProfile;
use App\Domains\Testers\Services\TesterEarningsService;
use App\Domains\Testers\Services\TesterScheduleService;
use App\Domains\Testers\Support\TesterRates;
use App\Domains\Tiers\Models\TierTest;
use App\Domains\Tiers\Models\TierTestEvent;
use App\Domains\Tiers\Models\TierTestFeedback;
use App\Domains\Tiers\Models\TierTestMessage;
use App\Domains\Tiers\Services\TierTestService;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use RuntimeException;

/**
 * Управление тестерами: список, глобальный календарь, все заявки,
 * экономика, выплаты и блокировка доступа.
 */
class TesterController extends Controller
{
    public function __construct(
        private readonly TesterScheduleService $schedule,
        private readonly TesterEarningsService $earnings,
    ) {}

    /** Тестеры со сводкой: тесты, средний балл, заработок, блокировка. */
    public function index(Request $request): JsonResponse
    {
        $testers = User::query()->eligibleTierTesters()
            ->orderBy('username')
            ->get(['id', 'username', 'avatar', 'role']);

        $completed = TierTest::where('status', 'completed')->whereNotNull('tester_id')
            ->selectRaw('tester_id, COUNT(*) as total, AVG(result_score) as avg_score')
            ->groupBy('tester_id')->get()->keyBy('tester_id');

        $cancelled = TierTest::where('status', 'cancelled')->whereNotNull('claimed_by')
            ->selectRaw('claimed_by, COUNT(*) as total')
            ->groupBy('claimed_by')->get()->keyBy('claimed_by');

        $showMoney = ! StaffAccess::enabled() || StaffAccess::allows($request->user(), 'tester-payouts');

        $earned = ! $showMoney ? collect() : TesterEarning::selectRaw('user_id, SUM(rub) as rub, SUM(coins) as coins')
            ->groupBy('user_id')->get()->keyBy('user_id');

        $paid = ! $showMoney ? collect() : TesterPayout::where('status', TesterPayout::PAID)
            ->selectRaw('user_id, SUM(rub) as rub, SUM(coins) as coins')
            ->groupBy('user_id')->get()->keyBy('user_id');

        $pending = ! $showMoney ? collect() : TesterPayout::where('status', TesterPayout::PENDING)
            ->selectRaw('user_id, SUM(rub) as rub, SUM(coins) as coins')
            ->groupBy('user_id')->get()->keyBy('user_id');

        $profiles = TesterProfile::all()->keyBy('user_id');
        $feedback = TierTestFeedback::selectRaw('tester_id, COUNT(*) as total, AVG(rating) as avg_rating')
            ->groupBy('tester_id')->get()->keyBy('tester_id');

        return response()->json([
            'testers' => $testers->map(function (User $tester) use ($completed, $cancelled, $earned, $paid, $pending, $profiles, $showMoney, $feedback) {
                $profile = $profiles[$tester->id] ?? null;
                $blocked = $profile?->blocked_until?->isFuture();

                return [
                    'id' => $tester->id,
                    'username' => $tester->username,
                    'role' => $tester->role,
                    'feedback_count' => (int) ($feedback[$tester->id]->total ?? 0),
                    'feedback_rating' => isset($feedback[$tester->id]) ? round((float) $feedback[$tester->id]->avg_rating, 2) : null,
                    'completed' => (int) ($completed[$tester->id]->total ?? 0),
                    'avg_score' => round((float) ($completed[$tester->id]->avg_score ?? 0), 1),
                    'cancelled' => (int) ($cancelled[$tester->id]->total ?? 0),
                    'earned_rub' => ! $showMoney ? null : (int) ($earned[$tester->id]->rub ?? 0),
                    'earned_coins' => ! $showMoney ? null : (int) ($earned[$tester->id]->coins ?? 0),
                    'paid_rub' => ! $showMoney ? null : (int) ($paid[$tester->id]->rub ?? 0),
                    'pending_rub' => ! $showMoney ? null : (int) ($pending[$tester->id]->rub ?? 0),
                    'blocked_until' => $blocked ? $profile->blocked_until->toIso8601String() : null,
                    'blocked_reason' => $blocked ? $profile->blocked_reason : null,
                ];
            })->values(),
        ]);
    }

    public function feedback(Request $request): JsonResponse
    {
        $data = $request->validate([
            'search' => ['nullable', 'string', 'max:60'],
            'rating' => ['nullable', 'integer', 'between:1,5'],
        ]);
        $query = TierTestFeedback::query()
            ->with(['user:id,username', 'tester:id,username', 'tierTest:id,mode,completed_at'])
            ->latest('id');

        if (! empty($data['search'])) {
            $search = '%'.$data['search'].'%';
            $query->where(fn ($query) => $query
                ->whereHas('user', fn ($user) => $user->where('username', 'like', $search))
                ->orWhereHas('tester', fn ($user) => $user->where('username', 'like', $search)));
        }
        if (! empty($data['rating'])) {
            $query->where('rating', $data['rating']);
        }

        return response()->json($query->paginate(20));
    }

    /** Глобальный календарь: кто, кого и когда тестирует. */
    public function calendar(Request $request): JsonResponse
    {
        $data = $request->validate([
            'from' => ['nullable', 'date'],
            'to' => ['nullable', 'date'],
        ]);

        return response()->json([
            'slots' => $this->schedule->calendar($data['from'] ?? null, $data['to'] ?? null),
        ]);
    }

    /** Все заявки: игрок, тестер, время, статус. */
    public function tests(Request $request): JsonResponse
    {
        $data = $request->validate([
            'status' => ['nullable', 'string', 'max:20'],
            'search' => ['nullable', 'string', 'max:60'],
        ]);

        $query = TierTest::query()
            ->select(['id', 'user_id', 'tester_id', 'claimed_by', 'claimed_at', 'mode', 'status', 'created_at', 'scheduled_at', 'completed_at', 'result_tier'])
            ->with(['user:id,username', 'tester:id,username', 'claimer:id,username'])
            ->orderByDesc('id');

        if (! empty($data['status'])) {
            $query->where('status', $data['status']);
        }

        if (! empty($data['search'])) {
            $search = '%'.$data['search'].'%';

            $query->where(fn ($q) => $q
                ->whereHas('user', fn ($user) => $user->where('username', 'like', $search))
                ->orWhereHas('tester', fn ($user) => $user->where('username', 'like', $search))
                ->orWhereHas('claimer', fn ($user) => $user->where('username', 'like', $search)));
        }

        return response()->json($query->paginate(30));
    }

    public function assign(Request $request, TierTest $tierTest, TierTestService $tests): JsonResponse
    {
        $data = $request->validate(['tester' => ['present', 'nullable', 'string', 'max:32']]);
        $tester = array_key_exists('tester', $data) && $data['tester'] !== null
            ? User::query()->where('username', $data['tester'])->first() : null;
        abort_if($data['tester'] !== null && ! $tester?->isTester(), 422, 'Аккаунт тестера не найден.');
        $tests->assignByStaff($tierTest, $request->user(), $tester);

        return response()->json(['message' => 'Назначение обновлено.']);
    }

    public function events(TierTest $tierTest): JsonResponse
    {
        return response()->json(TierTestEvent::query()->where('tier_test_id', $tierTest->id)
            ->orderByDesc('id')->paginate(50, ['id', 'actor_id', 'actor_name', 'action', 'subject_name', 'created_at']));
    }

    public function messages(TierTest $tierTest): JsonResponse
    {
        // Read-only: do not mark messages read or collect unrelated conversations.
        $messages = TierTestMessage::query()->where('tier_test_id', $tierTest->id)
            ->with('user:id,username')->orderByDesc('id')
            ->paginate(50, ['id', 'user_id', 'body', 'created_at'])
            ->through(fn (TierTestMessage $message) => [
                'id' => $message->id,
                'user_id' => $message->user_id,
                'username' => $message->user?->username,
                'body' => $message->body,
                'created_at' => $message->created_at?->toIso8601String(),
            ]);

        return response()->json($messages);
    }

    /** Экономика: ставки и множители по тирам. */
    public function settings(): JsonResponse
    {
        return response()->json(TesterRates::settings());
    }

    public function updateSettings(Request $request): JsonResponse
    {
        $data = $request->validate([
            'pay_rub' => ['required', 'integer', 'min:0', 'max:100000'],
            'pay_coins' => ['required', 'integer', 'min:0', 'max:1000000'],
            'tier_multipliers' => ['required', 'array'],
            'tier_multipliers.*' => ['numeric', 'min:0', 'max:10'],
        ]);

        TesterRates::save(
            (int) $data['pay_rub'],
            (int) $data['pay_coins'],
            (array) $data['tier_multipliers'],
        );

        return response()->json(TesterRates::settings());
    }

    /** Запросы на выплату. */
    public function payouts(Request $request): JsonResponse
    {
        $status = $request->query('status');

        return response()->json([
            'payouts' => $this->earnings->allPayouts(is_string($status) ? $status : null),
        ]);
    }

    public function pay(Request $request, TesterPayout $payout): JsonResponse
    {
        return $this->decide($request, $payout, TesterPayout::PAID);
    }

    public function reject(Request $request, TesterPayout $payout): JsonResponse
    {
        return $this->decide($request, $payout, TesterPayout::REJECTED);
    }

    private function decide(Request $request, TesterPayout $payout, string $status): JsonResponse
    {
        $data = $request->validate(['comment' => ['nullable', 'string', 'max:200']]);

        try {
            $decided = $this->earnings->decide($payout, $request->user(), $status, $data['comment'] ?? null);
        } catch (RuntimeException $e) {
            return response()->json(['message' => $e->getMessage()], 422);
        }

        return response()->json(['payout' => $decided]);
    }

    /** Закрыть календарь тестеру (например, ушёл в афк). */
    public function block(Request $request, User $user): JsonResponse
    {
        $data = $request->validate([
            'until' => ['required', 'date', 'after:now'],
            'reason' => ['nullable', 'string', 'max:160'],
        ]);

        $profile = $this->schedule->block($user, (string) $data['until'], $data['reason'] ?? null);

        return response()->json(['profile' => $profile]);
    }

    public function unblock(User $user): JsonResponse
    {
        $profile = $this->schedule->block($user, null, null);

        return response()->json(['profile' => $profile]);
    }
}
