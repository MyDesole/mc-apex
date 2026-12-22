<?php

namespace App\Domains\Support\Services;

use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Discord\Services\DiscordTickets;
use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Moderation\Models\Punishment;
use App\Domains\Support\Models\SupportMessage;
use App\Domains\Support\Models\SupportTicket;
use App\Domains\Support\Notifications\SupportNotification;
use App\Domains\Users\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

/**
 * Техподдержка: обращения игроков и ответы персонала.
 *
 * Игрок пишет — тикет «ждёт ответа», персонал отвечает — «ответили»,
 * и игроку приходит уведомление. Лишних уведомлений не шлём: пока
 * прежнее по этому тикету не прочитано, новое не создаём.
 */
class SupportService
{
    /** Сколько открытых обращений может держать один игрок. */
    public const MAX_OPEN = 3;

    public function __construct(
        private readonly DiscordEvents $events,
        private readonly DiscordTickets $discord,
    ) {}

    public function open(User $user, string $subject, string $category, string $body, string $source = 'site'): SupportTicket
    {
        return DB::transaction(function () use ($user, $subject, $category, $body, $source): SupportTicket {
            $user = User::query()->lockForUpdate()->findOrFail($user->id);

            if ($user->support_banned || Punishment::query()->active()
                ->where('target_id', $user->id)->where('type', 'ticketban')->exists()) {
                throw new SupportTicketException(403, 'ticket_banned', 'Вам запрещено создавать обращения.');
            }

            $this->ensureOpenLimit($user->id, $source);
            $recent = SupportTicket::where('user_id', $user->id)->where('created_at', '>=', now()->subMinutes(10))
                ->lockForUpdate()->limit(5)->get(['id']);

            if ($recent->count() >= 5) {
                throw new SupportTicketException(429, 'rate_limited', 'За 10 минут можно создать до пяти обращений.');
            }

            $ticket = SupportTicket::create([
                'user_id' => $user->id,
                'subject' => $subject,
                'category' => array_key_exists($category, SupportTicket::CATEGORIES) ? $category : 'other',
                'status' => SupportTicket::STATUS_OPEN,
                'last_message_at' => now(),
                'source' => $source,
            ]);

            $message = $ticket->messages()->create([
                'user_id' => $user->id,
                'is_staff' => false,
                'body' => $body,
                'source' => $source,
            ]);
            $ticket->setRelation('messages', collect([$message]));
            $this->events->record('ticket.created', ['ticket' => $this->discord->ticket($ticket), 'message' => $this->discord->message($message)]);

            return $ticket;
        });
    }

    public function playerReply(SupportTicket $ticket, User $user, string $body): SupportMessage
    {
        return $this->reply($ticket, $user, $body, false);
    }

    public function staffReply(SupportTicket $ticket, User $staff, string $body): SupportMessage
    {
        return $this->reply($ticket, $staff, $body, true);
    }

    public function discordReply(SupportTicket $ticket, User $actor, string $body, bool $isStaff, ?string $messageId, array $attachments): SupportMessage
    {
        return $this->reply($ticket, $actor, $body, $isStaff, 'discord', $messageId, $attachments);
    }

    private function reply(SupportTicket $ticket, User $actor, string $body, bool $isStaff, string $source = 'site', ?string $messageId = null, array $attachments = []): SupportMessage
    {
        return DB::transaction(function () use ($ticket, $actor, $body, $isStaff, $source, $messageId, $attachments): SupportMessage {
            User::query()->lockForUpdate()->findOrFail($ticket->user_id);

            $ticket = SupportTicket::query()->lockForUpdate()->findOrFail($ticket->id);
            $existing = $messageId === null ? null : $this->discordMessage($ticket, $actor, $messageId, lock: true);

            if ($existing) {
                return $existing;
            }

            $wasClosed = $ticket->status === SupportTicket::STATUS_CLOSED;
            if ($wasClosed) {
                $this->ensureOpenLimit($ticket->user_id, $source);
            }
            $assigned = $isStaff && $ticket->assigned_to === null;
            $message = $ticket->messages()->create([
                'user_id' => $actor->id,
                'is_staff' => $isStaff,
                'body' => $body,
                'source' => $source,
                'discord_message_id' => $messageId,
                'attachments' => $attachments ?: null,
            ]);

            $ticket->update([
                'status' => $isStaff ? SupportTicket::STATUS_ANSWERED : SupportTicket::STATUS_OPEN,
                'assigned_to' => $assigned ? $actor->id : $ticket->assigned_to,
                'last_message_at' => now(),
            ]);

            if ($isStaff) {
                $this->logStaff($ticket, $actor, 'reply', $source);
                $this->notifyOnce($ticket->user, 'support_reply', 'Поддержка ответила на обращение «'.Str::limit($ticket->subject, 50).'»', $ticket);
            } elseif ($ticket->assignee && $ticket->assignee->id !== $actor->id) {
                $this->notifyOnce($ticket->assignee, 'support_player_reply', "{$actor->username} ответил в обращении «".Str::limit($ticket->subject, 50).'»', $ticket);
            }

            if ($wasClosed) {
                $this->events->record('ticket.reopened', ['ticket' => $this->discord->ticket($ticket)]);
            }
            if ($assigned) {
                $this->events->record('ticket.claimed', ['ticket' => $this->discord->ticket($ticket)]);
            }

            $this->events->record('ticket.message', ['ticket_id' => $ticket->id, 'message' => $this->discord->message($message)]);

            return $message;
        });
    }

    public function discordMessage(SupportTicket $ticket, User $actor, string $messageId, bool $lock = false): ?SupportMessage
    {
        $existing = SupportMessage::where('discord_message_id', $messageId)->when($lock, fn ($query) => $query->lockForUpdate())->first();

        if ($existing && ($existing->ticket_id !== $ticket->id || $existing->user_id !== $actor->id)) {
            throw new SupportTicketException(409, 'conflict', 'Сообщение Discord уже привязано к другому обращению или автору.');
        }

        return $existing;
    }

    public function claim(SupportTicket $ticket, User $staff): SupportTicket
    {
        return DB::transaction(function () use ($ticket, $staff): SupportTicket {
            $ticket = SupportTicket::query()->lockForUpdate()->findOrFail($ticket->id);

            if ($ticket->status === SupportTicket::STATUS_CLOSED || ($ticket->assigned_to !== null && $ticket->assigned_to !== $staff->id)) {
                throw new SupportTicketException(409, 'conflict', 'Обращение уже закрыто или принято другим сотрудником.');
            }

            if ($ticket->assigned_to === null) {
                $ticket->update(['assigned_to' => $staff->id]);
                $this->logStaff($ticket, $staff, 'claim', 'discord');
                $this->events->record('ticket.claimed', ['ticket' => $this->discord->ticket($ticket)]);
            }

            return $ticket;
        });
    }

    public function close(SupportTicket $ticket, User $actor, bool $isStaff = false, string $source = 'site', ?string $reason = null): SupportTicket
    {
        return DB::transaction(function () use ($ticket, $actor, $isStaff, $source, $reason): SupportTicket {
            $ticket = SupportTicket::query()->lockForUpdate()->findOrFail($ticket->id);

            if ($ticket->status === SupportTicket::STATUS_CLOSED) {
                if ($source === 'discord') {
                    throw new SupportTicketException(409, 'conflict', 'Обращение уже закрыто.');
                }

                return $ticket;
            }

            $ticket->update(['status' => SupportTicket::STATUS_CLOSED]);

            if ($isStaff) {
                $this->logStaff($ticket, $actor, 'close', $source, ['reason' => $reason]);
            }

            $this->events->record('ticket.closed', [
                'ticket' => $this->discord->ticket($ticket),
                'closed_by' => $this->discord->identity($actor),
                'reason' => $reason,
            ]);

            return $ticket;
        });
    }

    public function rate(SupportTicket $ticket, User $author, int $rating): SupportTicket
    {
        return DB::transaction(function () use ($ticket, $author, $rating): SupportTicket {
            $ticket = SupportTicket::query()->lockForUpdate()->findOrFail($ticket->id);
            abort_unless($ticket->user_id === $author->id, 403);

            if ($ticket->status !== SupportTicket::STATUS_CLOSED || $ticket->rating !== null) {
                throw new SupportTicketException(409, 'conflict', 'Оценку можно поставить один раз после закрытия обращения.');
            }

            $ticket->rating = $rating;
            $ticket->save();

            return $ticket;
        });
    }

    private function ensureOpenLimit(int $userId, string $source): void
    {
        $active = SupportTicket::where('user_id', $userId)->where('status', '!=', SupportTicket::STATUS_CLOSED)
            ->lockForUpdate()->limit(self::MAX_OPEN)->get(['id']);

        if ($active->count() >= self::MAX_OPEN) {
            throw new SupportTicketException($source === 'discord' ? 429 : 422, 'rate_limited', 'У вас уже три открытых обращения.');
        }
    }

    private function logStaff(SupportTicket $ticket, User $actor, string $action, string $source, array $details = []): void
    {
        ModerationLog::record($actor, 'support.ticket_'.$action, $ticket->user_id, ['source' => $source] + $details, 'support_ticket', $ticket->id);
    }

    public function present(SupportTicket $ticket, bool $withMessages = false): array
    {
        $ticket->loadMissing('user:id,username,avatar', 'assignee:id,username');

        $data = [
            'id' => $ticket->id,
            'subject' => $ticket->subject,
            'category' => $ticket->category,
            'category_label' => SupportTicket::CATEGORIES[$ticket->category] ?? 'Другое',
            'status' => $ticket->status,
            'rating' => $ticket->rating,
            'user' => $ticket->user ? ['id' => $ticket->user->id, 'username' => $ticket->user->username, 'avatar_url' => $ticket->user->avatar_url] : null,
            'assignee' => $ticket->assignee ? ['id' => $ticket->assignee->id, 'username' => $ticket->assignee->username] : null,
            'last_message_at' => $ticket->last_message_at?->toIso8601String(),
            'created_at' => $ticket->created_at?->toIso8601String(),
        ];

        if ($withMessages) {
            $data['messages'] = $ticket->messages()
                ->with('user:id,username,avatar,role')
                ->orderBy('id')
                ->get()
                ->map(fn (SupportMessage $m) => [
                    'id' => $m->id,
                    'body' => $m->body,
                    'attachments' => SupportAttachments::links($m),
                    'is_staff' => $m->is_staff,
                    'user' => $m->user ? ['id' => $m->user->id, 'username' => $m->user->username, 'avatar_url' => $m->user->avatar_url] : null,
                    'created_at' => $m->created_at?->toIso8601String(),
                ])
                ->values();
        }

        return $data;
    }

    private function notifyOnce(?User $recipient, string $type, string $message, SupportTicket $ticket): void
    {
        if (! $recipient) {
            return;
        }

        $pending = $recipient->unreadNotifications()
            ->where('data->type', $type)
            ->where('data->ticket_id', $ticket->id)
            ->exists();

        if (! $pending) {
            $recipient->notify(new SupportNotification($type, $message, $ticket->id));
        }
    }
}
