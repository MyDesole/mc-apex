<?php

namespace App\Domains\Support\Controllers;

use App\Domains\Support\Models\SupportTicket;
use App\Domains\Support\Services\SupportService;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;

/**
 * Очередь техподдержки для модератора и админа.
 */
class AdminSupportController extends Controller
{
    public function __construct(private readonly SupportService $support) {}

    public function index(Request $request): JsonResponse
    {
        $data = $request->validate([
            'status' => ['nullable', Rule::in(['open', 'answered', 'closed', 'all'])],
        ]);

        $status = $data['status'] ?? 'open';

        $tickets = SupportTicket::query()
            ->when($status !== 'all', fn ($q) => $q->where('status', $status))
            // Дольше всех ждущие — сверху
            ->orderBy($status === 'open' ? 'last_message_at' : 'id', $status === 'open' ? 'asc' : 'desc')
            ->limit(100)
            ->get();

        return response()->json([
            'tickets' => $tickets->map(fn ($t) => $this->support->present($t))->values(),
            'counts' => [
                'open' => SupportTicket::where('status', SupportTicket::STATUS_OPEN)->count(),
                'answered' => SupportTicket::where('status', SupportTicket::STATUS_ANSWERED)->count(),
            ],
        ]);
    }

    public function show(SupportTicket $ticket): JsonResponse
    {
        return response()->json(['ticket' => $this->presentTicket($ticket)]);
    }

    public function reply(Request $request, SupportTicket $ticket): JsonResponse
    {
        $data = $request->validate(['body' => ['required', 'string', 'max:4000']]);

        $this->support->staffReply($ticket, $request->user(), $data['body']);

        return response()->json(['ticket' => $this->presentTicket($ticket->refresh())]);
    }

    public function close(Request $request, SupportTicket $ticket): JsonResponse
    {
        return response()->json(['ticket' => $this->presentTicket($this->support->close($ticket, $request->user(), true))]);
    }

    private function presentTicket(SupportTicket $ticket): array
    {
        $data = $this->support->present($ticket, true);
        $data['assignee_rating'] = null;

        if ($ticket->assigned_to !== null) {
            $stats = SupportTicket::query()->where('assigned_to', $ticket->assigned_to)->whereNotNull('rating')
                ->selectRaw('COUNT(*) AS rating_count, AVG(rating) AS average_rating')->first();

            if ((int) $stats->rating_count > 0) {
                $data['assignee_rating'] = ['count' => (int) $stats->rating_count, 'average' => round((float) $stats->average_rating, 2)];
            }
        }

        return $data;
    }
}
