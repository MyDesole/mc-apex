<?php

namespace App\Domains\Discord\Controllers;

use App\Domains\Discord\Services\DiscordLinks;
use App\Domains\Discord\Services\DiscordTickets;
use App\Domains\Support\Models\SupportTicket;
use App\Domains\Support\Services\SupportAttachments;
use App\Domains\Support\Services\SupportService;
use App\Domains\Support\Services\SupportTicketException;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;

final class DiscordTicketsController
{
    private const ACTOR_RULES = ['required', 'string', DiscordLinks::ID_PATTERN];

    public function __construct(
        private readonly SupportService $support,
        private readonly DiscordTickets $tickets,
    ) {}

    public function categories(): JsonResponse
    {
        $categories = [];

        foreach (SupportTicket::CATEGORIES as $key => $label) {
            $categories[] = ['key' => $key, 'label' => $label, 'description' => SupportTicket::CATEGORY_DESCRIPTIONS[$key]];
        }

        return response()->json(['categories' => $categories]);
    }

    public function index(Request $request): JsonResponse
    {
        $data = $request->validate([
            'status' => ['sometimes', 'string', 'regex:/^(open|claimed|closed)(,(open|claimed|closed)){0,2}$/D'],
            'after_id' => ['sometimes', 'integer', 'min:0'],
            'limit' => ['sometimes', 'integer', 'between:1,100'],
        ]);
        $statuses = explode(',', $data['status'] ?? 'open,claimed');
        $limit = (int) ($data['limit'] ?? 100);
        $rows = SupportTicket::query()->with('user', 'assignee')
            ->where('id', '>', $data['after_id'] ?? 0)
            ->where(function ($query) use ($statuses): void {
                if (in_array('closed', $statuses, true)) {
                    $query->orWhere('status', SupportTicket::STATUS_CLOSED);
                }

                $open = in_array('open', $statuses, true);
                $claimed = in_array('claimed', $statuses, true);

                if ($open || $claimed) {
                    $query->orWhere(function ($query) use ($open, $claimed): void {
                        $query->where('status', '!=', SupportTicket::STATUS_CLOSED);

                        if (! $open) {
                            $query->whereNotNull('assigned_to');
                        }
                        if (! $claimed) {
                            $query->whereNull('assigned_to');
                        }
                    });
                }
            })
            ->orderBy('id')->limit($limit + 1)->get();
        $page = $rows->take($limit);

        return response()->json([
            'tickets' => $page->map($this->tickets->ticket(...)),
            'next_after_id' => $rows->count() > $limit ? $page->last()->id : null,
        ]);
    }

    public function show(SupportTicket $ticket): JsonResponse
    {
        return response()->json([
            'ticket' => $this->tickets->ticket($ticket),
            'messages' => $ticket->messages()->with('user')->orderBy('id')->get()->map($this->tickets->message(...)),
        ]);
    }

    public function store(Request $request): JsonResponse
    {
        $data = $request->validate([
            'actor_discord_id' => self::ACTOR_RULES,
            'category' => ['required', 'string', Rule::in(array_keys(SupportTicket::CATEGORIES))],
            'subject' => ['required', 'string', 'min:3', 'max:120'],
            'text' => ['required', 'string', 'min:5', 'max:4000'],
        ]);

        $ticket = $this->support->open($this->actor($data['actor_discord_id']), $data['subject'], $data['category'], $data['text'], 'discord');

        return response()->json([
            'ticket' => $this->tickets->ticket($ticket),
            'message' => $this->tickets->message($ticket->messages->first()),
        ], 201);
    }

    public function reply(Request $request, SupportTicket $ticket, SupportAttachments $attachments): JsonResponse
    {
        $data = $request->validate([
            'actor_discord_id' => self::ACTOR_RULES,
            'text' => ['required_without:attachments', 'nullable', 'string', 'max:4000'],
            'discord_message_id' => ['nullable', 'string', DiscordLinks::ID_PATTERN],
            'attachments' => ['sometimes', 'array', 'list', 'max:'.SupportAttachments::MAX_FILES],
            'attachments.*' => ['array:name,url'],
            'attachments.*.name' => ['required', 'string', 'max:180'],
            'attachments.*.url' => ['required', 'string', 'url:https', 'max:2048'],
        ]);

        $actor = $this->actor($data['actor_discord_id']);
        $staff = $this->isStaff($actor);
        abort_unless($staff || $actor->id === $ticket->user_id, 403);

        $messageId = $data['discord_message_id'] ?? null;
        $existing = $messageId === null ? null : $this->support->discordMessage($ticket, $actor, $messageId);

        if ($existing) {
            return response()->json(['message' => $this->tickets->message($existing)]);
        }

        $stored = $attachments->download($data['attachments'] ?? []);

        try {
            $message = $this->support->discordReply($ticket, $actor, $data['text'] ?? '', $staff && $actor->id !== $ticket->user_id, $messageId, $stored);
        } finally {
            if (! isset($message) || ! $message->wasRecentlyCreated) {
                $attachments->delete($stored);
            }
        }

        return response()->json(['message' => $this->tickets->message($message)], $message->wasRecentlyCreated ? 201 : 200);
    }

    public function claim(Request $request, SupportTicket $ticket): JsonResponse
    {
        $data = $request->validate(['actor_discord_id' => self::ACTOR_RULES]);
        $actor = $this->actor($data['actor_discord_id']);
        abort_unless($this->isStaff($actor) && $actor->id !== $ticket->user_id, 403);

        return response()->json(['ticket' => $this->tickets->ticket($this->support->claim($ticket, $actor))]);
    }

    public function close(Request $request, SupportTicket $ticket): JsonResponse
    {
        $data = $request->validate([
            'actor_discord_id' => self::ACTOR_RULES,
            'reason' => ['nullable', 'string', 'max:1000'],
        ]);
        $actor = $this->actor($data['actor_discord_id']);
        $staff = $this->isStaff($actor);
        abort_unless($staff || $actor->id === $ticket->user_id, 403);

        return response()->json(['ticket' => $this->tickets->ticket(
            $this->support->close($ticket, $actor, $staff, 'discord', $data['reason'] ?? null)
        )]);
    }

    public function rate(Request $request, SupportTicket $ticket): JsonResponse
    {
        $data = $request->validate([
            'actor_discord_id' => self::ACTOR_RULES,
            'rating' => ['required', 'integer:strict', 'between:1,5'],
        ]);
        $ticket = $this->support->rate($ticket, $this->actor($data['actor_discord_id']), $data['rating']);

        return response()->json(['ticket_id' => $ticket->id, 'rating' => $ticket->rating]);
    }

    private function actor(string $discordId): User
    {
        $user = User::where('discord_id', $discordId)->first();

        if (! $user) {
            throw new SupportTicketException(403, 'not_linked', 'Аккаунт Discord не привязан к сайту.');
        }

        if ($user->isBanned()) {
            throw new SupportTicketException(403, 'actor_banned', 'Действующий аккаунт заблокирован на сайте.');
        }

        return $user;
    }

    private function isStaff(User $user): bool
    {
        return $user->role === 'helper' || (StaffAccess::enabled() ? StaffAccess::allows($user, 'support') : $user->isModerator());
    }
}
